/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.watch

import android.net.Uri
import com.cryndal.browser.security.Creds
import com.cryndal.browser.security.PinnedHttpClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

data class RobotsDecision(
    val allowed: Boolean,
    val crawlDelaySeconds: Long = 0L,
    val reason: String = ""
)

/**
 * Enforces site-level crawling restrictions (`robots.txt`, `Crawl-delay`, `Retry-After`,
 * `X-Robots-Tag`, and per-host request cooldowns) so Cryndal Watch stays polite and compliant.
 */
object WatchRobotsPolicy {

    private const val ROBOTS_CACHE_TTL_MS = 24L * 60L * 60L * 1000L
    private const val MIN_HOST_REQUEST_GAP_MS = 60_000L
    private const val MAX_ROBOTS_BYTES = 128 * 1024

    internal data class Rule(
        val allow: Boolean,
        val pattern: String
    )

    internal data class ParsedRobots(
        val specificRules: List<Rule>,
        val wildcardRules: List<Rule>,
        val specificDelaySec: Long,
        val wildcardDelaySec: Long
    )

    private data class CachedRobots(
        val fetchedAt: Long,
        val parsed: ParsedRobots?
    )

    private val robotsCache = ConcurrentHashMap<String, CachedRobots>()
    private val lastHostRequestAt = ConcurrentHashMap<String, Long>()

    fun evaluatePath(urlStr: String, fetchRobots: (String) -> String? = ::defaultFetchRobots): RobotsDecision {
        val origin = Creds.originOf(urlStr) ?: return RobotsDecision(allowed = false, reason = "Invalid origin")
        val parsedUri = try {
            Uri.parse(urlStr)
        } catch (_: Exception) {
            return RobotsDecision(allowed = false, reason = "Invalid URL")
        }
        val pathWithQuery = buildString {
            val p = parsedUri.encodedPath.orEmpty().ifEmpty { "/" }
            append(p)
            val q = parsedUri.encodedQuery
            if (!q.isNullOrEmpty()) append('?').append(q)
        }

        val now = System.currentTimeMillis()
        val cached = robotsCache[origin]
        val robots = if (cached != null && (now - cached.fetchedAt) < ROBOTS_CACHE_TTL_MS) {
            cached.parsed
        } else {
            val raw = fetchRobots("$origin/robots.txt")
            val parsed = raw?.let(::parseRobotsTxt)
            robotsCache[origin] = CachedRobots(now, parsed)
            parsed
        }

        if (robots == null) {
            return RobotsDecision(allowed = true, crawlDelaySeconds = 0L)
        }

        val rules = if (robots.specificRules.isNotEmpty()) robots.specificRules else robots.wildcardRules
        val delay = if (robots.specificDelaySec > 0L) robots.specificDelaySec else robots.wildcardDelaySec
        val allowed = isPathAllowed(pathWithQuery, rules)
        return RobotsDecision(
            allowed = allowed,
            crawlDelaySeconds = delay.coerceIn(0L, 3600L),
            reason = if (allowed) "" else "Disallowed by site robots.txt"
        )
    }

    internal fun parseRobotsTxt(raw: String): ParsedRobots {
        val specificRules = mutableListOf<Rule>()
        val wildcardRules = mutableListOf<Rule>()
        var specificDelay = 0L
        var wildcardDelay = 0L

        var inSpecificGroup = false
        var inWildcardGroup = false
        var seenNonAgentInGroup = false

        for (rawLine in raw.lineSequence()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) {
                inSpecificGroup = false
                inWildcardGroup = false
                seenNonAgentInGroup = false
                continue
            }
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val field = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = line.substring(colon + 1).trim()

            when (field) {
                "user-agent" -> {
                    if (seenNonAgentInGroup) {
                        inSpecificGroup = false
                        inWildcardGroup = false
                        seenNonAgentInGroup = false
                    }
                    val ua = value.lowercase(Locale.ROOT)
                    if (ua == "cryndalwatch" || ua == "cryndal-watch") {
                        inSpecificGroup = true
                    } else if (ua == "*") {
                        inWildcardGroup = true
                    }
                }
                "disallow", "allow" -> {
                    seenNonAgentInGroup = true
                    val isAllow = field == "allow"
                    if (value.isNotEmpty()) {
                        val rule = Rule(allow = isAllow, pattern = value)
                        if (inSpecificGroup) specificRules.add(rule)
                        if (inWildcardGroup) wildcardRules.add(rule)
                    }
                }
                "crawl-delay" -> {
                    seenNonAgentInGroup = true
                    val secs = value.toDoubleOrNull()?.toLong()?.coerceAtLeast(0L) ?: 0L
                    if (inSpecificGroup && secs > specificDelay) specificDelay = secs
                    if (inWildcardGroup && secs > wildcardDelay) wildcardDelay = secs
                }
            }
        }
        return ParsedRobots(specificRules, wildcardRules, specificDelay, wildcardDelay)
    }

    internal fun isPathAllowed(path: String, rules: List<Rule>): Boolean {
        if (rules.isEmpty()) return true
        var bestLength = -1
        var bestAllow = true
        for (rule in rules) {
            if (matchesRobotsPattern(path, rule.pattern)) {
                val len = rule.pattern.length
                if (len > bestLength || (len == bestLength && rule.allow)) {
                    bestLength = len
                    bestAllow = rule.allow
                }
            }
        }
        return bestAllow
    }

    private fun matchesRobotsPattern(path: String, pattern: String): Boolean {
        val anchorEnd = pattern.endsWith("$")
        val cleanPattern = if (anchorEnd) pattern.dropLast(1) else pattern
        val regex = buildString {
            append('^')
            for (ch in cleanPattern) {
                when (ch) {
                    '*' -> append(".*")
                    '?', '+', '.', '(', ')', '[', ']', '{', '}', '^', '$', '|', '\\' -> {
                        append('\\').append(ch)
                    }
                    else -> append(ch)
                }
            }
            if (anchorEnd) append('$')
        }
        return try {
            Regex(regex).containsMatchIn(path)
        } catch (_: Exception) {
            path.startsWith(cleanPattern.substringBefore('*'))
        }
    }

    fun hasNoAiHeader(xRobotsTag: String?): Boolean {
        val v = xRobotsTag?.lowercase(Locale.ROOT) ?: return false
        return v.contains("noai") || v.contains("noimageai")
    }

    fun parseRetryAfterMs(retryAfter: String?, nowMs: Long = System.currentTimeMillis()): Long {
        val raw = retryAfter?.trim().orEmpty()
        if (raw.isEmpty()) return 0L
        raw.toLongOrNull()?.let { seconds ->
            return (seconds.coerceIn(1L, 86_400L)) * 1000L
        }
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEEE, dd-MMM-yy HH:mm:ss zzz",
            "EEE MMM d HH:mm:ss yyyy"
        )
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }
                val date: Date? = sdf.parse(raw)
                if (date != null) {
                    val delta = date.time - nowMs
                    if (delta > 0L) return delta.coerceAtMost(24L * 60L * 60L * 1000L)
                }
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    fun backoffMsForErrors(consecutiveErrors: Int, retryAfterHeader: String? = null): Long {
        val explicit = parseRetryAfterMs(retryAfterHeader)
        val stepMinutes = when {
            consecutiveErrors <= 1 -> 30L
            consecutiveErrors == 2 -> 60L
            consecutiveErrors == 3 -> 180L
            consecutiveErrors == 4 -> 360L
            else -> 720L
        }
        return maxOf(explicit, stepMinutes * 60_000L)
    }

    fun canRequestHostNow(host: String, isManual: Boolean, nowMs: Long = System.currentTimeMillis()): Boolean {
        val key = host.lowercase(Locale.ROOT)
        val last = lastHostRequestAt[key] ?: return true
        val minGap = if (isManual) 2_000L else MIN_HOST_REQUEST_GAP_MS
        return (nowMs - last) >= minGap
    }

    fun markHostRequested(host: String, nowMs: Long = System.currentTimeMillis()) {
        val key = host.lowercase(Locale.ROOT)
        if (key.isNotEmpty()) {
            lastHostRequestAt[key] = nowMs
        }
    }

    internal fun clearCacheForTesting() {
        robotsCache.clear()
        lastHostRequestAt.clear()
    }

    private fun defaultFetchRobots(robotsUrl: String): String? {
        return try {
            val resp = PinnedHttpClient.executeFollowingPublicRedirects(
                method = "GET",
                urlStr = robotsUrl,
                headers = mapOf("User-Agent" to "CryndalWatch/1.0"),
                maxResponseBytes = MAX_ROBOTS_BYTES,
                connectTimeoutMs = 6_000,
                readTimeoutMs = 8_000
            )
            if (resp.status in 200..299) resp.body else null
        } catch (_: Exception) {
            null
        }
    }
}
