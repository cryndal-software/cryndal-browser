/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.watch

import android.net.Uri
import com.cryndal.browser.security.WebSecurity
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

enum class WatchInterval(
    val minutes: Int,
    val shortLabel: String,
    val label: String
) {
    MIN_15(15, "15m", "Every 15 min"),
    MIN_30(30, "30m", "Every 30 min"),
    HOUR_1(60, "1h", "Every 1 hour"),
    HOUR_3(180, "3h", "Every 3 hours"),
    HOUR_6(360, "6h", "Every 6 hours"),
    HOUR_12(720, "12h", "Every 12 hours"),
    DAY_1(1440, "24h", "Every 24 hours");

    companion object {
        fun fromMinutes(min: Int): WatchInterval {
            return entries.minByOrNull { kotlin.math.abs(it.minutes - min) } ?: HOUR_1
        }
    }
}

enum class WatchDiffLineType {
    UNCHANGED,
    ADDED,
    REMOVED
}

data class WatchDiffLine(
    val type: WatchDiffLineType,
    val beforeLine: Int?,
    val afterLine: Int?,
    val text: String
)

data class WatchDiffResult(
    val hasMeaningfulChange: Boolean,
    val addedLines: Int,
    val removedLines: Int,
    val summaryLabel: String,
    val lines: List<WatchDiffLine>
)

data class WatchChangeEvent(
    val id: String,
    val detectedAt: Long,
    val beforeText: String,
    val afterText: String,
    val diffSummary: String,
    val aiSummary: String = ""
)

data class WatchMonitor(
    val id: String,
    val title: String,
    val url: String,
    val cssSelector: String = "",
    val sectionLabel: String = "",
    val intervalMinutes: Int = WatchInterval.HOUR_1.minutes,
    val enabled: Boolean = true,
    val aiSummaryEnabled: Boolean = false,
    val notifyOnChange: Boolean = true,
    val requireUnmetered: Boolean = false,
    val ignoreNumbersNoise: Boolean = false,
    val respectRobotsTxt: Boolean = true,
    val lastSnapshotText: String = "",
    val lastSnapshotHash: String = "",
    val previousSnapshotText: String = "",
    val latestDiffSummary: String = "",
    val latestAiSummary: String = "",
    val hasUnreadChange: Boolean = false,
    val history: List<WatchChangeEvent> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val lastCheckedAt: Long = 0L,
    val lastChangedAt: Long = 0L,
    val nextAllowedCheckAt: Long = 0L,
    val consecutiveErrors: Int = 0,
    val lastError: String = "",
    val lastHttpStatus: Int = 0,
    val etag: String = "",
    val lastModified: String = ""
) {
    val host: String
        get() = try {
            Uri.parse(url).host?.lowercase(Locale.ROOT).orEmpty()
        } catch (_: Exception) {
            ""
        }

    val isFullPage: Boolean
        get() = cssSelector.isBlank()
}

data class WatchSectionCandidate(
    val url: String,
    val title: String,
    val cssSelector: String,
    val previewText: String
)

data class WatchCheckOutcome(
    val monitorId: String,
    val status: OutcomeStatus,
    val message: String = "",
    val changed: Boolean = false
) {
    enum class OutcomeStatus {
        INITIALIZED,
        UNCHANGED,
        CHANGED,
        NOT_MODIFIED,
        SKIPPED_COOLDOWN,
        SKIPPED_NETWORK_POLICY,
        BLOCKED_RESTRICTED,
        ERROR
    }
}

object WatchUrlGuard {
    const val MAX_URL_LENGTH = 2048
    const val MAX_SELECTOR_LENGTH = 256
    const val MAX_SNAPSHOT_CHARS = 8192

    /**
     * Normalizes a candidate Watch URL: removes embedded credentials (userinfo),
     * drops URL fragment, trims whitespace, and enforces public HTTP(S) only.
     */
    fun sanitizeUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH) return null
        val parsed = try {
            Uri.parse(trimmed)
        } catch (_: Exception) {
            return null
        }
        val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = parsed.host?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (host.isEmpty()) return null

        val rebuilt = parsed.buildUpon()
            .scheme(scheme)
            .encodedAuthority(if (parsed.port > 0) "$host:${parsed.port}" else host)
            .fragment(null)
            .build()
            .toString()

        return if (WebSecurity.isAllowedExtensionRequestUrl(rebuilt)) rebuilt else null
    }

    fun sanitizeSelector(raw: String?): String {
        val cleaned = raw.orEmpty()
            .replace(Regex("[\\r\\n\\u0000]"), " ")
            .trim()
            .take(MAX_SELECTOR_LENGTH)
        // Reject CSS injection / JS-like characters
        if (cleaned.any { it == '{' || it == '}' || it == ';' || it == '<' || it == '>' && !cleaned.contains(" > ") }) {
            return cleaned.replace("{", "").replace("}", "").replace(";", "").trim()
        }
        return cleaned
    }

    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(StandardCharsets.UTF_8))
        val hex = CharArray(digest.size * 2)
        val chars = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            hex[i * 2] = chars[v ushr 4]
            hex[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(hex)
    }
}
