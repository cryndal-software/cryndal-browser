/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.watch

import android.content.Context
import android.net.ConnectivityManager
import com.cryndal.browser.media.Notify
import com.cryndal.browser.security.PinnedHttpClient
import java.util.UUID

/**
 * Executes privacy-preserving, restriction-compliant checks for Cryndal Watch monitors.
 * - Anonymous HTTP(S) via PinnedHttpClient (never sends browser cookies or credentials)
 * - Checks site robots.txt, Crawl-delay, Retry-After, X-Robots-Tag, and per-host cooldowns
 * - Uses conditional headers (If-None-Match / If-Modified-Since) to save bandwidth & battery
 */
object WatchEngine {

    private const val MAX_HTML_BYTES = 512 * 1024

    internal fun interface HttpFetcher {
        fun fetch(url: String, headers: Map<String, String>): PinnedHttpClient.Response
    }

    private val defaultFetcher = HttpFetcher { url, headers ->
        PinnedHttpClient.executeFollowingPublicRedirects(
            method = "GET",
            urlStr = url,
            headers = headers,
            maxResponseBytes = MAX_HTML_BYTES,
            connectTimeoutMs = 10_000,
            readTimeoutMs = 15_000
        )
    }

    internal suspend fun runDueMonitors(
        context: Context,
        isManual: Boolean = false,
        fetcher: HttpFetcher = defaultFetcher
    ): List<WatchCheckOutcome> {
        val list = WatchStore.init(context)
        val now = System.currentTimeMillis()
        val results = mutableListOf<WatchCheckOutcome>()
        for (monitor in list) {
            if (!monitor.enabled) continue
            val intervalMs = monitor.intervalMinutes.coerceIn(15, 1440) * 60_000L
            val dueAt = if (monitor.lastCheckedAt > 0L) monitor.lastCheckedAt + intervalMs else 0L
            if (!isManual && now < dueAt) continue
            if (!isManual && now < monitor.nextAllowedCheckAt) {
                results.add(WatchCheckOutcome(monitor.id, WatchCheckOutcome.OutcomeStatus.SKIPPED_COOLDOWN))
                continue
            }
            results.add(checkMonitor(context, monitor.id, isManual = isManual, fetcher = fetcher))
        }
        return results
    }

    internal suspend fun checkMonitor(
        context: Context,
        monitorId: String,
        isManual: Boolean = false,
        fetcher: HttpFetcher = defaultFetcher,
        robotsEvaluator: (String) -> RobotsDecision = { WatchRobotsPolicy.evaluatePath(it) }
    ): WatchCheckOutcome {
        val monitor = WatchStore.get(context, monitorId)
            ?: return WatchCheckOutcome(monitorId, WatchCheckOutcome.OutcomeStatus.ERROR, "Monitor not found")

        val cleanUrl = WatchUrlGuard.sanitizeUrl(monitor.url)
        if (cleanUrl == null) {
            val failed = monitor.copy(
                lastCheckedAt = System.currentTimeMillis(),
                consecutiveErrors = monitor.consecutiveErrors + 1,
                lastError = "Blocked or invalid URL"
            )
            WatchStore.upsert(context, failed)
            return WatchCheckOutcome(monitorId, WatchCheckOutcome.OutcomeStatus.BLOCKED_RESTRICTED, "Blocked URL")
        }

        val now = System.currentTimeMillis()
        if (!isManual && now < monitor.nextAllowedCheckAt) {
            return WatchCheckOutcome(
                monitorId,
                WatchCheckOutcome.OutcomeStatus.SKIPPED_COOLDOWN,
                "Waiting for cooldown"
            )
        }

        if (monitor.requireUnmetered && isNetworkMetered(context)) {
            return WatchCheckOutcome(
                monitorId,
                WatchCheckOutcome.OutcomeStatus.SKIPPED_NETWORK_POLICY,
                "Waiting for Wi-Fi / unmetered network"
            )
        }

        val host = monitor.host
        if (!WatchRobotsPolicy.canRequestHostNow(host, isManual = isManual, nowMs = now)) {
            return WatchCheckOutcome(
                monitorId,
                WatchCheckOutcome.OutcomeStatus.SKIPPED_COOLDOWN,
                "Host cooldown active"
            )
        }

        if (monitor.respectRobotsTxt) {
            val robots = robotsEvaluator(cleanUrl)
            if (!robots.allowed) {
                val blocked = monitor.copy(
                    lastCheckedAt = now,
                    nextAllowedCheckAt = now + 24L * 60L * 60L * 1000L,
                    lastError = robots.reason.ifBlank { "Disallowed by robots.txt" }
                )
                WatchStore.upsert(context, blocked)
                return WatchCheckOutcome(
                    monitorId,
                    WatchCheckOutcome.OutcomeStatus.BLOCKED_RESTRICTED,
                    blocked.lastError
                )
            }
            if (robots.crawlDelaySeconds > 0L) {
                val minCrawlMs = robots.crawlDelaySeconds * 1000L
                val sinceLast = now - monitor.lastCheckedAt
                if (!isManual && monitor.lastCheckedAt > 0L && sinceLast < minCrawlMs) {
                    return WatchCheckOutcome(
                        monitorId,
                        WatchCheckOutcome.OutcomeStatus.SKIPPED_COOLDOWN,
                        "Respecting Crawl-delay"
                    )
                }
            }
        }

        val headers = linkedMapOf(
            "User-Agent" to "CryndalWatch/1.0 (+https://cryndal.xyz)",
            "Accept" to "text/html,application/xhtml+xml,text/plain;q=0.9,*/*;q=0.1",
            "DNT" to "1"
        )
        // Send conditional headers when we already have a snapshot so unchanged pages return 304
        if (monitor.lastSnapshotText.isNotEmpty()) {
            if (monitor.etag.isNotEmpty()) headers["If-None-Match"] = monitor.etag
            if (monitor.lastModified.isNotEmpty()) headers["If-Modified-Since"] = monitor.lastModified
        }

        WatchRobotsPolicy.markHostRequested(host, now)

        val resp = try {
            fetcher.fetch(cleanUrl, headers)
        } catch (t: SecurityException) {
            val blocked = monitor.copy(
                lastCheckedAt = now,
                consecutiveErrors = monitor.consecutiveErrors + 1,
                nextAllowedCheckAt = now + WatchRobotsPolicy.backoffMsForErrors(monitor.consecutiveErrors + 1),
                lastError = "Restricted destination"
            )
            WatchStore.upsert(context, blocked)
            return WatchCheckOutcome(
                monitorId,
                WatchCheckOutcome.OutcomeStatus.BLOCKED_RESTRICTED,
                blocked.lastError
            )
        } catch (t: Throwable) {
            val errCount = monitor.consecutiveErrors + 1
            val failed = monitor.copy(
                lastCheckedAt = now,
                consecutiveErrors = errCount,
                nextAllowedCheckAt = now + WatchRobotsPolicy.backoffMsForErrors(errCount),
                lastError = (t.message ?: "Network error").take(140)
            )
            WatchStore.upsert(context, failed)
            return WatchCheckOutcome(
                monitorId,
                WatchCheckOutcome.OutcomeStatus.ERROR,
                failed.lastError
            )
        }

        if (resp.status == 304) {
            val updated = monitor.copy(
                lastCheckedAt = now,
                nextAllowedCheckAt = 0L,
                consecutiveErrors = 0,
                lastError = "",
                lastHttpStatus = 304,
                etag = resp.etag?.take(200) ?: monitor.etag,
                lastModified = resp.lastModified?.take(120) ?: monitor.lastModified
            )
            WatchStore.upsert(context, updated)
            return WatchCheckOutcome(monitorId, WatchCheckOutcome.OutcomeStatus.NOT_MODIFIED)
        }

        if (resp.status == 429 || resp.status == 503 || resp.status == 401 || resp.status == 403) {
            val errCount = monitor.consecutiveErrors + 1
            val backoff = WatchRobotsPolicy.backoffMsForErrors(errCount, resp.retryAfter)
            val errMsg = when (resp.status) {
                429 -> "Rate limited (HTTP 429) — backing off"
                503 -> "Service busy (HTTP 503) — backing off"
                else -> "Access restricted (HTTP ${resp.status})"
            }
            val backedOff = monitor.copy(
                lastCheckedAt = now,
                nextAllowedCheckAt = now + backoff,
                consecutiveErrors = errCount,
                lastHttpStatus = resp.status,
                lastError = errMsg
            )
            WatchStore.upsert(context, backedOff)
            val status = if (resp.status == 401 || resp.status == 403) {
                WatchCheckOutcome.OutcomeStatus.BLOCKED_RESTRICTED
            } else {
                WatchCheckOutcome.OutcomeStatus.ERROR
            }
            return WatchCheckOutcome(monitorId, status, errMsg)
        }

        if (resp.status !in 200..299) {
            val errCount = monitor.consecutiveErrors + 1
            val failed = monitor.copy(
                lastCheckedAt = now,
                nextAllowedCheckAt = now + WatchRobotsPolicy.backoffMsForErrors(errCount),
                consecutiveErrors = errCount,
                lastHttpStatus = resp.status,
                lastError = "HTTP ${resp.status}"
            )
            WatchStore.upsert(context, failed)
            return WatchCheckOutcome(monitorId, WatchCheckOutcome.OutcomeStatus.ERROR, "HTTP ${resp.status}")
        }

        val extraction = WatchHtmlExtractor.extract(resp.body, monitor.cssSelector)
        if (monitor.cssSelector.isNotBlank() && !extraction.selectorMatched) {
            val errCount = monitor.consecutiveErrors + 1
            val failed = monitor.copy(
                lastCheckedAt = now,
                nextAllowedCheckAt = now + WatchRobotsPolicy.backoffMsForErrors(errCount),
                consecutiveErrors = errCount,
                lastHttpStatus = resp.status,
                lastError = "Selected page section not found in static HTML"
            )
            WatchStore.upsert(context, failed)
            return WatchCheckOutcome(monitorId, WatchCheckOutcome.OutcomeStatus.ERROR, failed.lastError)
        }

        val extractedText = extraction.text.trim().take(WatchUrlGuard.MAX_SNAPSHOT_CHARS)
        val newHash = WatchUrlGuard.sha256Hex(extractedText)
        val updatedTitle = if (monitor.title == monitor.url && extraction.title.isNotBlank()) {
            extraction.title.take(140)
        } else {
            monitor.title
        }

        // Baseline initial snapshot
        if (monitor.lastSnapshotHash.isEmpty()) {
            val initialized = monitor.copy(
                title = updatedTitle,
                lastSnapshotText = extractedText,
                lastSnapshotHash = newHash,
                lastCheckedAt = now,
                nextAllowedCheckAt = 0L,
                consecutiveErrors = 0,
                lastError = "",
                lastHttpStatus = resp.status,
                etag = resp.etag?.take(200).orEmpty(),
                lastModified = resp.lastModified?.take(120).orEmpty()
            )
            WatchStore.upsert(context, initialized)
            return WatchCheckOutcome(monitorId, WatchCheckOutcome.OutcomeStatus.INITIALIZED, "Baseline captured")
        }

        val diffResult = WatchDiffEngine.diff(
            beforeText = monitor.lastSnapshotText,
            afterText = extractedText,
            ignoreNumbersNoise = monitor.ignoreNumbersNoise
        )
        if (!diffResult.hasMeaningfulChange) {
            val unchanged = monitor.copy(
                title = updatedTitle,
                lastSnapshotText = extractedText,
                lastSnapshotHash = newHash,
                lastCheckedAt = now,
                nextAllowedCheckAt = 0L,
                consecutiveErrors = 0,
                lastError = "",
                lastHttpStatus = resp.status,
                etag = resp.etag?.take(200) ?: monitor.etag,
                lastModified = resp.lastModified?.take(120) ?: monitor.lastModified
            )
            WatchStore.upsert(context, unchanged)
            return WatchCheckOutcome(monitorId, WatchCheckOutcome.OutcomeStatus.UNCHANGED)
        }

        val allowAiForPage = monitor.aiSummaryEnabled &&
            !extraction.disallowAiSummary &&
            !WatchRobotsPolicy.hasNoAiHeader(resp.xRobotsTag)
        val aiSummary = if (allowAiForPage) {
            WatchAiSummarizer.summarizeChange(
                context = context,
                monitorTitle = updatedTitle,
                diffResult = diffResult,
                beforeText = monitor.lastSnapshotText,
                afterText = extractedText
            ).getOrNull().orEmpty()
        } else {
            ""
        }

        val changeEvent = WatchChangeEvent(
            id = UUID.randomUUID().toString(),
            detectedAt = now,
            beforeText = monitor.lastSnapshotText,
            afterText = extractedText,
            diffSummary = diffResult.summaryLabel,
            aiSummary = aiSummary
        )
        val updatedMonitor = monitor.copy(
            title = updatedTitle,
            previousSnapshotText = monitor.lastSnapshotText,
            lastSnapshotText = extractedText,
            lastSnapshotHash = newHash,
            latestDiffSummary = diffResult.summaryLabel,
            latestAiSummary = aiSummary,
            hasUnreadChange = true,
            history = listOf(changeEvent) + monitor.history.take(9),
            lastCheckedAt = now,
            lastChangedAt = now,
            nextAllowedCheckAt = 0L,
            consecutiveErrors = 0,
            lastError = "",
            lastHttpStatus = resp.status,
            etag = resp.etag?.take(200).orEmpty(),
            lastModified = resp.lastModified?.take(120).orEmpty()
        )
        WatchStore.upsert(context, updatedMonitor)

        if (monitor.notifyOnChange) {
            val notifBody = aiSummary.ifBlank { diffResult.summaryLabel }
            Notify.postWatchNotification(
                context = context,
                monitorId = monitor.id,
                title = updatedTitle,
                host = monitor.host,
                summaryText = notifBody
            )
        }

        return WatchCheckOutcome(
            monitorId = monitorId,
            status = WatchCheckOutcome.OutcomeStatus.CHANGED,
            message = aiSummary.ifBlank { diffResult.summaryLabel },
            changed = true
        )
    }

    private fun isNetworkMetered(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.isActiveNetworkMetered == true
        } catch (_: Exception) {
            false
        }
    }
}
