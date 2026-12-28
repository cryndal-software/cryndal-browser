/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.core

import android.content.Context
import android.provider.Settings
import android.util.Base64
import com.cryndal.browser.BuildConfig
import com.cryndal.browser.media.TubeInstaller
import com.cryndal.browser.security.SystemTls
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Collections
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

data class BannerAction(
    val label: String,
    val url: String = "",
    val route: String = ""
) {
    val isValid: Boolean
        get() = label.isNotBlank() && (url.isNotBlank() || route.isNotBlank())

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("label", label)
        put("url", url)
        put("route", route)
    }
}

data class BannerEffects(
    val snowfall: Boolean = false,
    val fireworks: Boolean = false,
    val christmasLights: Boolean = false,
    val christmasTree: Boolean = false,
    val sparkles: Boolean = false
) {
    val hasAny: Boolean
        get() = snowfall || fireworks || christmasLights || christmasTree || sparkles

    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("snowfall", snowfall)
        put("fireworks", fireworks)
        put("christmasLights", christmasLights)
        put("christmasTree", christmasTree)
        put("sparkles", sparkles)
    }
}

data class LiveHomeBanner(
    val id: String,
    val mode: String, // legacy: "note" or "banner"
    val badge: String,
    val title: String,
    val message: String,
    val icon: String,
    val imageUrl: String,
    val actionLabel: String,
    val actionUrl: String,
    val accentColor: String,
    val dismissible: Boolean,
    // v2 customizable fields with safe defaults
    val layout: String = if (mode == "banner") "hero" else "strip",
    val surfaceStyle: String = "gradient",
    val gradientLight: List<String> = emptyList(),
    val gradientDark: List<String> = emptyList(),
    val gradientAngle: Int = 135,
    val accentLight: String = accentColor,
    val accentDark: String = accentColor,
    val textTone: String = "auto",
    val motif: String = "none",
    val align: String = "start",
    val radius: Int = 24,
    val scrimOpacity: Int = 45,
    val countdownTo: Long? = null,
    val countdownLabel: String = "",
    val actionRoute: String = "",
    val secondaryAction: BannerAction? = null,
    val dismissMode: String = "permanent",
    val remindAfterHours: Int = 24,
    val priority: Int = 0,
    val endAtMs: Long? = null,
    val effects: BannerEffects = BannerEffects()
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("id", id)
        put("mode", mode)
        put("badge", badge)
        put("title", title)
        put("message", message)
        put("icon", icon)
        put("imageUrl", imageUrl)
        put("actionLabel", actionLabel)
        put("actionUrl", actionUrl)
        put("actionRoute", actionRoute)
        put("accentColor", accentColor)
        put("accentLight", accentLight)
        put("accentDark", accentDark)
        put("dismissible", dismissible)
        put("layout", layout)
        put("surfaceStyle", surfaceStyle)
        put("gradientLight", JSONArray(gradientLight))
        put("gradientDark", JSONArray(gradientDark))
        put("gradientAngle", gradientAngle)
        put("textTone", textTone)
        put("motif", motif)
        put("align", align)
        put("radius", radius)
        put("scrimOpacity", scrimOpacity)
        if (countdownTo != null) put("countdownTo", countdownTo) else put("countdownTo", JSONObject.NULL)
        put("countdownLabel", countdownLabel)
        if (secondaryAction != null && secondaryAction.isValid) {
            put("secondaryAction", secondaryAction.toJsonObject())
        } else {
            put("secondaryAction", JSONObject.NULL)
        }
        put("dismissMode", dismissMode)
        put("remindAfterHours", remindAfterHours)
        put("priority", priority)
        if (endAtMs != null) put("endAtMs", endAtMs) else put("endAtMs", JSONObject.NULL)
        put("effects", effects.toJsonObject())
    }
}

data class BannerBundle(
    val version: Int = 2,
    val refreshMinutes: Int = 30,
    val items: List<LiveHomeBanner> = emptyList(),
    val displayMode: String = HomeBannerManager.DISPLAY_AUTO,
    val reducedMotion: Boolean = false,
    val isPreview: Boolean = false
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("v", version)
        put("refreshMinutes", refreshMinutes)
        put("displayMode", displayMode)
        put("reducedMotion", reducedMotion)
        put("isPreview", isPreview)
        put("items", JSONArray().apply {
            items.forEach { put(it.toJsonObject()) }
        })
    }
}

data class BannerValidationResult(
    val items: List<LiveHomeBanner>,
    val warnings: List<String>,
    val refreshMinutes: Int,
    val signed: Boolean,
    val signatureValid: Boolean?,
    val schemaVersion: Int
)

enum class BannerSyncStatus {
    UPDATED,
    NOT_MODIFIED,
    FALLBACK_UPDATED,
    SKIPPED,
    INVALID_SIGNATURE,
    INVALID_JSON,
    FAILED
}

data class BannerSyncResult(
    val status: BannerSyncStatus,
    val message: String,
    val bundle: BannerBundle?
)

object HomeBannerManager {
    const val DEFAULT_FEED_URL =
        "https://raw.githubusercontent.com/cryndal-software/cryndal-browser/main/home-banner.json"

    const val PREF_FEED_URL = "home_banner_feed_url"
    const val PREF_MIRROR_URL = "home_banner_mirror_url"
    const val PREF_DISPLAY_MODE = "home_banner_display_mode"
    const val PREF_REDUCED_MOTION = "home_banner_reduced_motion"
    const val PREF_PUBLIC_KEY = "home_banner_public_key"
    const val PREF_LAST_STATUS = "home_banner_last_status"
    const val PREF_PREVIEW_OVERRIDE_JSON = "home_banner_preview_override_json"

    private const val PREF_CACHE_JSON = "home_banner_cache_json"
    private const val PREF_FETCHED_AT = "home_banner_fetched_at"
    private const val PREF_ETAG = "home_banner_etag"
    private const val PREF_LAST_SYNC_URL = "home_banner_last_sync_url"
    private const val PREF_REFRESH_MINUTES = "home_banner_refresh_minutes"
    private const val PREF_BACKOFF_COUNT = "home_banner_backoff_count"
    private const val PREF_NEXT_RETRY_AT = "home_banner_next_retry_at"
    private const val PREF_DISMISSED_ID = "home_banner_dismissed_id"
    private const val PREF_DISMISS_MAP_JSON = "home_banner_dismiss_map_json"

    const val DISPLAY_AUTO = "auto"
    const val DISPLAY_COMPACT = "compact"
    const val DISPLAY_MINIMAL = "minimal"
    const val DISPLAY_HIDDEN = "hidden"

    const val MAX_ITEMS = 5
    private const val DEFAULT_REFRESH_MINUTES = 30
    private const val MIN_REFRESH_MINUTES = 5
    private const val MAX_REFRESH_MINUTES = 24 * 60
    private const val BASE_BACKOFF_MS = 5L * 60L * 1000L
    private const val MAX_BACKOFF_MS = 24L * 60L * 60L * 1000L
    private const val MAX_JSON_BYTES = 96 * 1024
    private const val MAX_REDIRECTS = 4
    private const val UA = "CryndalBrowser-Banner/2.0 (Android)"

    val ALLOWED_ROUTES = setOf(
        "settings",
        "theme",
        "extensions",
        "notifications",
        "watch",
        "adblock",
        "downloads",
        "profile",
        "passwords"
    )

    private val ALLOWED_LAYOUTS = setOf("strip", "pill", "split", "hero", "carousel")
    private val ALLOWED_SURFACES = setOf("solid", "gradient", "glass", "image")
    private val ALLOWED_TEXT_TONES = setOf("auto", "light", "dark")
    private val ALLOWED_MOTIFS = setOf("none", "glow", "sparkles", "snow", "confetti", "waves", "grid")
    private val ALLOWED_ALIGNS = setOf("start", "center")
    private val ALLOWED_DISMISS_MODES = setOf("session", "permanent", "remindAfterHours")
    private val HEX_COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$")
    private val ISO_OFFSET_PATTERN =
        Pattern.compile("^(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}(?::\\d{2}(?:\\.\\d{1,3})?)?)([+-])(\\d{2}):?(\\d{2})$")

    private data class ThemePreset(
        val gradientLight: List<String>,
        val gradientDark: List<String>,
        val accentLight: String,
        val accentDark: String,
        val textTone: String,
        val surfaceStyle: String = "gradient"
    )

    private val THEME_PRESETS: Map<String, ThemePreset> = mapOf(
        "crimson" to ThemePreset(
            gradientLight = listOf("#991B1B", "#BE123C"),
            gradientDark = listOf("#450A0A", "#7F1D1D"),
            accentLight = "#F59E0B",
            accentDark = "#FBBF24",
            textTone = "light"
        ),
        "emerald" to ThemePreset(
            gradientLight = listOf("#065F46", "#0D9488"),
            gradientDark = listOf("#022C22", "#115E59"),
            accentLight = "#FBBF24",
            accentDark = "#34D399",
            textTone = "light"
        ),
        "midnight" to ThemePreset(
            gradientLight = listOf("#0F172A", "#1E3A8A"),
            gradientDark = listOf("#020617", "#172554"),
            accentLight = "#38BDF8",
            accentDark = "#60A5FA",
            textTone = "light"
        ),
        "sunset" to ThemePreset(
            gradientLight = listOf("#C2410C", "#DB2777"),
            gradientDark = listOf("#431407", "#831843"),
            accentLight = "#FDE047",
            accentDark = "#FB923C",
            textTone = "light"
        ),
        "aurora" to ThemePreset(
            gradientLight = listOf("#4F46E5", "#0EA5E9"),
            gradientDark = listOf("#1E1B4B", "#0C4A6E"),
            accentLight = "#A5F3FC",
            accentDark = "#38BDF8",
            textTone = "light"
        ),
        "gold" to ThemePreset(
            gradientLight = listOf("#FEF3C7", "#FDE68A"),
            gradientDark = listOf("#451A03", "#78350F"),
            accentLight = "#B45309",
            accentDark = "#FBBF24",
            textTone = "auto"
        ),
        "ocean" to ThemePreset(
            gradientLight = listOf("#0369A1", "#0891B2"),
            gradientDark = listOf("#082F49", "#164E63"),
            accentLight = "#67E8F9",
            accentDark = "#22D3EE",
            textTone = "light"
        ),
        "rose" to ThemePreset(
            gradientLight = listOf("#FFE4E6", "#FECDD3"),
            gradientDark = listOf("#4C0519", "#881337"),
            accentLight = "#E11D48",
            accentDark = "#FB7185",
            textTone = "auto"
        ),
        "forest" to ThemePreset(
            gradientLight = listOf("#14532D", "#15803D"),
            gradientDark = listOf("#052E16", "#166534"),
            accentLight = "#86EFAC",
            accentDark = "#4ADE80",
            textTone = "light"
        ),
        "glass" to ThemePreset(
            gradientLight = emptyList(),
            gradientDark = emptyList(),
            accentLight = "#007A5A",
            accentDark = "#34D399",
            textTone = "auto",
            surfaceStyle = "glass"
        ),
        "minimal" to ThemePreset(
            gradientLight = emptyList(),
            gradientDark = emptyList(),
            accentLight = "#0F766E",
            accentDark = "#2DD4BF",
            textTone = "auto",
            surfaceStyle = "solid"
        )
    )

    private val sessionDismissedIds: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    @Volatile
    private var fetchInFlight = false

    fun getDisplayMode(context: Context): String = DISPLAY_AUTO

    fun normalizeDisplayMode(raw: String?): String = when (raw?.trim()?.lowercase(Locale.US)) {
        DISPLAY_COMPACT -> DISPLAY_COMPACT
        DISPLAY_MINIMAL -> DISPLAY_MINIMAL
        DISPLAY_HIDDEN -> DISPLAY_HIDDEN
        else -> DISPLAY_AUTO
    }

    fun currentTimezoneSignature(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String = "${timeZone.id}@${timeZone.getOffset(nowMs)}"

    fun isReducedMotion(context: Context): Boolean {
        val prefs = PrefsStore.prefs(context)
        if (prefs.getBoolean(PREF_REDUCED_MOTION, false)) return true
        return try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
            scale == 0.0f
        } catch (_: Exception) {
            false
        }
    }

    fun hasPreviewOverride(context: Context): Boolean = false

    fun setPreviewOverride(context: Context, rawJson: String?) {
        PrefsStore.prefs(context).edit()
            .remove(PREF_PREVIEW_OVERRIDE_JSON)
            .apply()
    }

    fun getLastStatus(context: Context): String =
        PrefsStore.prefs(context).getString(PREF_LAST_STATUS, "").orEmpty()

    fun getActiveBundle(context: Context, nowMs: Long = System.currentTimeMillis()): BannerBundle {
        val reducedMotion = isReducedMotion(context)
        val prefs = PrefsStore.prefs(context)
        val raw = prefs.getString(PREF_CACHE_JSON, null)
            ?: return BannerBundle(displayMode = DISPLAY_AUTO, reducedMotion = reducedMotion)

        val dismissedMap = readDismissMap(
            prefs.getString(PREF_DISMISS_MAP_JSON, null),
            prefs.getString(PREF_DISMISSED_ID, "").orEmpty()
        )
        val pubKey = prefs.getString(PREF_PUBLIC_KEY, null)?.trim().orEmpty()
        val parsed = validateAndParseBundle(
            rawJson = raw,
            langCode = Lang.code(),
            dismissedMap = dismissedMap,
            sessionDismissed = sessionDismissedIds,
            nowMs = nowMs,
            appVersion = BuildConfig.VERSION_NAME,
            configuredPublicKey = pubKey
        )
        if (pubKey.isNotEmpty() && parsed.signatureValid == false) {
            return BannerBundle(displayMode = DISPLAY_AUTO, reducedMotion = reducedMotion)
        }
        return BannerBundle(
            version = parsed.schemaVersion,
            refreshMinutes = parsed.refreshMinutes,
            items = parsed.items,
            displayMode = DISPLAY_AUTO,
            reducedMotion = reducedMotion,
            isPreview = false
        )
    }

    fun getActiveBanner(context: Context, nowMs: Long = System.currentTimeMillis()): LiveHomeBanner? {
        return getActiveBundle(context, nowMs).items.firstOrNull()
    }

    fun dismiss(
        context: Context,
        id: String,
        mode: String = "permanent",
        remindAfterHours: Int = 24,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val clean = id.trim().take(80)
        if (clean.isEmpty()) return
        val normalizedMode = normalizeDismissMode(mode)
        if (normalizedMode == "session") {
            sessionDismissedIds.add(clean)
            return
        }
        val prefs = PrefsStore.prefs(context)
        val map = readDismissMap(
            prefs.getString(PREF_DISMISS_MAP_JSON, null),
            prefs.getString(PREF_DISMISSED_ID, "").orEmpty()
        ).toMutableMap()
        if (normalizedMode == "remindAfterHours") {
            val hours = remindAfterHours.coerceIn(1, 720)
            map[clean] = nowMs + hours * 3_600_000L
        } else {
            map[clean] = -1L
        }
        // Keep map bounded without API 24+ removeIf
        pruneDismissMap(map, nowMs)
        val out = JSONObject()
        for ((k, v) in map) out.put(k, v)
        val editor = prefs.edit().putString(PREF_DISMISS_MAP_JSON, out.toString())
        if (normalizedMode == "permanent") editor.putString(PREF_DISMISSED_ID, clean)
        editor.apply()
    }

    fun clearDismissals(context: Context) {
        sessionDismissedIds.clear()
        PrefsStore.prefs(context).edit()
            .remove(PREF_DISMISSED_ID)
            .remove(PREF_DISMISS_MAP_JSON)
            .apply()
    }

    fun refreshIfDue(
        context: Context,
        force: Boolean = false,
        onUpdated: ((LiveHomeBanner?) -> Unit)? = null
    ) {
        refreshBundleIfDue(context, force) { res ->
            if (res.status == BannerSyncStatus.UPDATED ||
                res.status == BannerSyncStatus.FALLBACK_UPDATED ||
                res.status == BannerSyncStatus.NOT_MODIFIED
            ) {
                onUpdated?.invoke(res.bundle?.items?.firstOrNull())
            }
        }
    }

    fun refreshBundleIfDue(
        context: Context,
        force: Boolean = false,
        onResult: ((BannerSyncResult) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        val prefs = PrefsStore.prefs(appCtx)
        val now = System.currentTimeMillis()
        if (!force) {
            val lastFetch = prefs.getLong(PREF_FETCHED_AT, 0L)
            val refreshMs = prefs.getInt(PREF_REFRESH_MINUTES, DEFAULT_REFRESH_MINUTES)
                .coerceIn(MIN_REFRESH_MINUTES, MAX_REFRESH_MINUTES) * 60_000L
            val nextRetryAt = prefs.getLong(PREF_NEXT_RETRY_AT, 0L)
            if (now < nextRetryAt || (now - lastFetch) < refreshMs) {
                onResult?.invoke(BannerSyncResult(BannerSyncStatus.SKIPPED, "Cache fresh", null))
                return
            }
        }
        if (fetchInFlight) {
            onResult?.invoke(BannerSyncResult(BannerSyncStatus.SKIPPED, "Sync in progress", null))
            return
        }

        val primaryUrl = DEFAULT_FEED_URL
        val primaryIsCustom = false
        val mirrorUrl = ""
        val storedEtag = prefs.getString(PREF_ETAG, null)?.trim().orEmpty()
        val lastSyncUrl = prefs.getString(PREF_LAST_SYNC_URL, null)?.trim().orEmpty()
        val pubKey = ""

        fetchInFlight = true
        Thread {
            try {
                val primaryEtag = if (lastSyncUrl == primaryUrl) storedEtag else ""
                val primaryResp = fetchFeed(primaryUrl, allowAnyHttpsHost = primaryIsCustom, ifNoneMatch = primaryEtag)
                val result = when {
                    primaryResp.code == HttpURLConnection.HTTP_NOT_MODIFIED -> {
                        val ts = System.currentTimeMillis()
                        prefs.edit()
                            .putLong(PREF_FETCHED_AT, ts)
                            .putInt(PREF_BACKOFF_COUNT, 0)
                            .putLong(PREF_NEXT_RETRY_AT, 0L)
                            .putString(PREF_LAST_STATUS, "Not modified (304)")
                            .apply()
                        BannerSyncResult(
                            status = BannerSyncStatus.NOT_MODIFIED,
                            message = "Not modified (304)",
                            bundle = getActiveBundle(appCtx, ts)
                        )
                    }
                    primaryResp.body != null -> {
                        handleFetchedPayload(appCtx, primaryResp.body, primaryResp.etag, primaryUrl, pubKey, usedFallback = false)
                    }
                    mirrorUrl.isNotEmpty() && isSafeHttpsUrl(mirrorUrl) && mirrorUrl != primaryUrl -> {
                        val mirrorEtag = if (lastSyncUrl == mirrorUrl) storedEtag else ""
                        val mirrorResp = fetchFeed(mirrorUrl, allowAnyHttpsHost = true, ifNoneMatch = mirrorEtag)
                        when {
                            mirrorResp.code == HttpURLConnection.HTTP_NOT_MODIFIED -> {
                                val ts = System.currentTimeMillis()
                                prefs.edit()
                                    .putLong(PREF_FETCHED_AT, ts)
                                    .putInt(PREF_BACKOFF_COUNT, 0)
                                    .putLong(PREF_NEXT_RETRY_AT, 0L)
                                    .putString(PREF_LAST_STATUS, "Mirror not modified (304)")
                                    .apply()
                                BannerSyncResult(
                                    status = BannerSyncStatus.NOT_MODIFIED,
                                    message = "Mirror not modified (304)",
                                    bundle = getActiveBundle(appCtx, ts)
                                )
                            }
                            mirrorResp.body != null -> {
                                handleFetchedPayload(appCtx, mirrorResp.body, mirrorResp.etag, mirrorUrl, pubKey, usedFallback = true)
                            }
                            else -> recordFailure(appCtx, "Offline / mirror failed (${mirrorResp.code})")
                        }
                    }
                    else -> recordFailure(appCtx, if (primaryResp.code > 0) "HTTP ${primaryResp.code} — using cache" else "Offline — using cache")
                }
                onResult?.invoke(result)
            } catch (_: Exception) {
                onResult?.invoke(recordFailure(appCtx, "Network error — using cache"))
            } finally {
                fetchInFlight = false
            }
        }.start()
    }

    private fun handleFetchedPayload(
        context: Context,
        rawBody: String,
        etag: String?,
        sourceUrl: String,
        pubKey: String,
        usedFallback: Boolean
    ): BannerSyncResult {
        val prefs = PrefsStore.prefs(context)
        val trimmed = rawBody.trim()
        if (!trimmed.startsWith("{")) {
            return recordFailure(context, "Invalid JSON payload", BannerSyncStatus.INVALID_JSON)
        }
        return try {
            val validation = validateAndParseBundle(
                rawJson = trimmed,
                langCode = Lang.code(),
                dismissedMap = emptyMap(),
                sessionDismissed = emptySet(),
                nowMs = System.currentTimeMillis(),
                appVersion = BuildConfig.VERSION_NAME,
                configuredPublicKey = pubKey
            )
            if (pubKey.isNotEmpty() && validation.signatureValid != true) {
                prefs.edit()
                    .putString(PREF_LAST_STATUS, "Signature check failed — rejected")
                    .apply()
                return BannerSyncResult(
                    status = BannerSyncStatus.INVALID_SIGNATURE,
                    message = "Signature verification failed",
                    bundle = getActiveBundle(context)
                )
            }
            val ts = System.currentTimeMillis()
            val statusMsg = if (usedFallback) "Updated via mirror" else "Updated (${validation.items.size})"
            prefs.edit()
                .putString(PREF_CACHE_JSON, trimmed)
                .putLong(PREF_FETCHED_AT, ts)
                .putInt(PREF_REFRESH_MINUTES, validation.refreshMinutes)
                .putString(PREF_LAST_SYNC_URL, sourceUrl)
                .putString(PREF_ETAG, etag.orEmpty())
                .putInt(PREF_BACKOFF_COUNT, 0)
                .putLong(PREF_NEXT_RETRY_AT, 0L)
                .putString(PREF_LAST_STATUS, statusMsg)
                .apply()
            BannerSyncResult(
                status = if (usedFallback) BannerSyncStatus.FALLBACK_UPDATED else BannerSyncStatus.UPDATED,
                message = statusMsg,
                bundle = getActiveBundle(context, ts)
            )
        } catch (_: Exception) {
            recordFailure(context, "Invalid JSON format", BannerSyncStatus.INVALID_JSON)
        }
    }

    private fun recordFailure(
        context: Context,
        statusMessage: String,
        status: BannerSyncStatus = BannerSyncStatus.FAILED
    ): BannerSyncResult {
        val prefs = PrefsStore.prefs(context)
        val count = (prefs.getInt(PREF_BACKOFF_COUNT, 0) + 1).coerceAtMost(6)
        val nextRetry = System.currentTimeMillis() + computeBackoffMs(count)
        prefs.edit()
            .putInt(PREF_BACKOFF_COUNT, count)
            .putLong(PREF_NEXT_RETRY_AT, nextRetry)
            .putString(PREF_LAST_STATUS, statusMessage)
            .apply()
        return BannerSyncResult(
            status = status,
            message = statusMessage,
            bundle = getActiveBundle(context)
        )
    }

    internal fun computeBackoffMs(failureCount: Int): Long {
        if (failureCount <= 0) return 0L
        val exp = (failureCount - 1).coerceIn(0, 6)
        return (BASE_BACKOFF_MS shl exp).coerceAtMost(MAX_BACKOFF_MS)
    }

    /**
     * Backward-compatible v1 single-banner parser used by existing tests & callers.
     */
    internal fun parseBannerJson(
        rawJson: String,
        langCode: String,
        dismissedId: String,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): LiveHomeBanner? {
        val dismissedMap = if (dismissedId.isNotBlank()) mapOf(dismissedId.trim() to -1L) else emptyMap()
        val result = validateAndParseBundle(
            rawJson = rawJson,
            langCode = langCode,
            dismissedMap = dismissedMap,
            sessionDismissed = emptySet(),
            nowMs = nowMs,
            appVersion = BuildConfig.VERSION_NAME,
            timeZone = timeZone
        )
        return result.items.firstOrNull()
    }

    fun validateAndParseBundle(
        rawJson: String,
        langCode: String,
        dismissedMap: Map<String, Long> = emptyMap(),
        sessionDismissed: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        appVersion: String = BuildConfig.VERSION_NAME,
        configuredPublicKey: String = "",
        timeZone: TimeZone = TimeZone.getDefault()
    ): BannerValidationResult {
        val warnings = mutableListOf<String>()
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{")) {
            return BannerValidationResult(
                items = emptyList(),
                warnings = listOf("JSON must start with '{'."),
                refreshMinutes = DEFAULT_REFRESH_MINUTES,
                signed = false,
                signatureValid = if (configuredPublicKey.isNotBlank()) false else null,
                schemaVersion = 2
            )
        }

        val root = try {
            JSONObject(trimmed)
        } catch (e: Exception) {
            return BannerValidationResult(
                items = emptyList(),
                warnings = listOf("Invalid JSON syntax: ${e.message ?: "parse error"}"),
                refreshMinutes = DEFAULT_REFRESH_MINUTES,
                signed = false,
                signatureValid = if (configuredPublicKey.isNotBlank()) false else null,
                schemaVersion = 2
            )
        }

        val rawSig = root.optString("signature", "").trim()
        val signed = rawSig.isNotEmpty()
        val signatureValid: Boolean? = if (configuredPublicKey.isNotBlank()) {
            if (!signed) {
                warnings.add("Missing 'signature' field required by configured public key.")
                false
            } else {
                val ok = verifyPayloadSignature(root, rawSig, configuredPublicKey)
                if (!ok) warnings.add("Signature verification failed.")
                ok
            }
        } else {
            null
        }

        val refreshMinutes = root.optInt("refreshMinutes", DEFAULT_REFRESH_MINUTES)
            .coerceIn(MIN_REFRESH_MINUTES, MAX_REFRESH_MINUTES)

        val isV2 = root.optInt("v", 1) >= 2 || root.has("items")
        val schemaVersion = if (isV2) 2 else 1
        val isBn = langCode.startsWith("bn", ignoreCase = true)

        val rawItems = if (isV2) {
            if (root.has("enabled") && !root.optBoolean("enabled", true)) {
                return BannerValidationResult(emptyList(), warnings, refreshMinutes, signed, signatureValid, schemaVersion)
            }
            val arr = root.optJSONArray("items")
            if (arr == null) {
                warnings.add("v2 bundle is missing 'items' array.")
                return BannerValidationResult(emptyList(), warnings, refreshMinutes, signed, signatureValid, schemaVersion)
            }
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx)
                if (obj == null) warnings.add("items[$idx] is not a JSON object.")
                obj
            }
        } else {
            listOf(root)
        }

        val parsedItems = mutableListOf<LiveHomeBanner>()
        for ((idx, obj) in rawItems.withIndex()) {
            val prefix = if (isV2) "items[$idx]" else "banner"
            val item = parseSingleItem(
                obj = obj,
                prefix = prefix,
                isBn = isBn,
                dismissedMap = dismissedMap,
                sessionDismissed = sessionDismissed,
                nowMs = nowMs,
                appVersion = appVersion,
                warnings = warnings,
                timeZone = timeZone
            )
            if (item != null) parsedItems.add(item)
        }

        // Highest priority first, preserving order for ties, capped at MAX_ITEMS
        val sorted = parsedItems
            .withIndex()
            .sortedWith(compareByDescending<IndexedValue<LiveHomeBanner>> { it.value.priority }.thenBy { it.index })
            .map { it.value }
            .take(MAX_ITEMS)

        if (parsedItems.size > MAX_ITEMS) {
            warnings.add("More than $MAX_ITEMS active items; extra items ignored.")
        }

        return BannerValidationResult(
            items = sorted,
            warnings = warnings,
            refreshMinutes = refreshMinutes,
            signed = signed,
            signatureValid = signatureValid,
            schemaVersion = schemaVersion
        )
    }

    private fun parseSingleItem(
        obj: JSONObject,
        prefix: String,
        isBn: Boolean,
        dismissedMap: Map<String, Long>,
        sessionDismissed: Set<String>,
        nowMs: Long,
        appVersion: String,
        warnings: MutableList<String>,
        timeZone: TimeZone
    ): LiveHomeBanner? {
        if (!obj.optBoolean("enabled", false)) return null

        val id = obj.optString("id", "").trim().take(80)
        if (id.isEmpty()) {
            warnings.add("$prefix: missing 'id'.")
            return null
        }

        if (isDismissed(id, dismissedMap, sessionDismissed, nowMs)) return null

        val rawStart = obj.optString("startAt", "").trim()
        if (rawStart.isNotEmpty()) {
            val startMs = parseScheduleTimestamp(rawStart, isEnd = false, timeZone = timeZone)
            if (startMs == null) {
                warnings.add("$prefix: invalid startAt '$rawStart'.")
            } else if (nowMs < startMs) {
                return null
            }
        }
        val rawEnd = obj.optString("endAt", "").trim()
        val endMs: Long? = if (rawEnd.isNotEmpty()) {
            val parsedEnd = parseScheduleTimestamp(rawEnd, isEnd = true, timeZone = timeZone)
            if (parsedEnd == null) {
                warnings.add("$prefix: invalid endAt '$rawEnd'.")
            } else if (nowMs > parsedEnd) {
                return null
            }
            parsedEnd
        } else {
            null
        }

        val minVer = obj.optString("minAppVersion", "").trim()
        if (minVer.isNotEmpty() && compareVersions(appVersion, minVer) < 0) return null
        val maxVer = obj.optString("maxAppVersion", "").trim()
        if (maxVer.isNotEmpty() && compareVersions(appVersion, maxVer) > 0) return null

        val title = pickLocalized(obj, "title", isBn, 120)
        val message = pickLocalized(obj, "message", isBn, 320)
        if (title.isEmpty() && message.isEmpty()) {
            warnings.add("$prefix: both 'title' and 'message' are empty.")
            return null
        }

        val badge = pickLocalized(obj, "badge", isBn, 28)
        val icon = obj.optString("icon", "").trim().take(8)
        val rawMode = obj.optString("mode", "note").trim().lowercase(Locale.US)
        val mode = if (rawMode == "banner") "banner" else "note"

        val rawLayout = obj.optString("layout", "").trim().lowercase(Locale.US)
        val layout = when {
            rawLayout.isEmpty() -> if (mode == "banner") "hero" else "strip"
            rawLayout in ALLOWED_LAYOUTS -> rawLayout
            else -> {
                warnings.add("$prefix: unknown layout '$rawLayout', using default.")
                if (mode == "banner") "hero" else "strip"
            }
        }

        val rawPreset = obj.optString("themePreset", "").trim().lowercase(Locale.US)
        val preset = if (rawPreset.isNotEmpty()) THEME_PRESETS[rawPreset] else null
        if (rawPreset.isNotEmpty() && preset == null) {
            warnings.add("$prefix: unknown themePreset '$rawPreset'.")
        }

        val rawSurface = obj.optString("surfaceStyle", "").trim().lowercase(Locale.US)
        val surfaceStyle = when {
            rawSurface.isEmpty() -> preset?.surfaceStyle ?: "gradient"
            rawSurface in ALLOWED_SURFACES -> rawSurface
            else -> {
                warnings.add("$prefix: unknown surfaceStyle '$rawSurface'.")
                preset?.surfaceStyle ?: "gradient"
            }
        }

        val rawImage = obj.optString("imageUrl", "").trim()
        val imageUrl = when {
            rawImage.isEmpty() -> ""
            isSafeHttpsUrl(rawImage) -> rawImage
            else -> {
                warnings.add("$prefix: unsafe imageUrl stripped (HTTPS required).")
                ""
            }
        }

        // Primary action: support v2 object "action" OR legacy actionLabel/actionUrl
        val primaryObj = obj.optJSONObject("action")
        val primaryAction = if (primaryObj != null) {
            parseAction(primaryObj, "$prefix.action", isBn, warnings)
        } else {
            val legacyLabel = pickLocalized(obj, "actionLabel", isBn, 32)
            val legacyUrlRaw = obj.optString("actionUrl", "").trim()
            val legacyRouteRaw = obj.optString("actionRoute", "").trim().lowercase(Locale.US)
            val safeUrl = when {
                legacyUrlRaw.isEmpty() -> ""
                isSafeHttpOrHttpsUrl(legacyUrlRaw) -> legacyUrlRaw
                else -> {
                    warnings.add("$prefix: unsafe actionUrl stripped.")
                    ""
                }
            }
            val safeRoute = if (legacyRouteRaw in ALLOWED_ROUTES) legacyRouteRaw else {
                if (legacyRouteRaw.isNotEmpty()) warnings.add("$prefix: unknown actionRoute '$legacyRouteRaw'.")
                ""
            }
            if (legacyLabel.isNotEmpty() && (safeUrl.isNotEmpty() || safeRoute.isNotEmpty())) {
                BannerAction(legacyLabel, safeUrl, safeRoute)
            } else {
                BannerAction("")
            }
        }

        val secondaryAction = obj.optJSONObject("secondaryAction")?.let {
            val parsed = parseAction(it, "$prefix.secondaryAction", isBn, warnings)
            if (parsed.isValid) parsed else null
        }

        val legacyAccent = sanitizeHex(obj.optString("accentColor", ""), "$prefix.accentColor", warnings)
        val accentLight = sanitizeHex(obj.optString("accentLight", ""), "$prefix.accentLight", warnings)
            .ifEmpty { legacyAccent }
            .ifEmpty { preset?.accentLight.orEmpty() }
        val accentDark = sanitizeHex(obj.optString("accentDark", ""), "$prefix.accentDark", warnings)
            .ifEmpty { legacyAccent }
            .ifEmpty { preset?.accentDark.orEmpty() }

        val gradientLight = parseHexList(obj.optJSONArray("gradientLight"), "$prefix.gradientLight", warnings)
            .ifEmpty { preset?.gradientLight.orEmpty() }
        val gradientDark = parseHexList(obj.optJSONArray("gradientDark"), "$prefix.gradientDark", warnings)
            .ifEmpty { preset?.gradientDark.orEmpty() }
        val gradientAngle = obj.optInt("gradientAngle", 135).coerceIn(0, 360)

        val rawTone = obj.optString("textTone", "").trim().lowercase(Locale.US)
        val textTone = when {
            rawTone.isEmpty() -> preset?.textTone ?: "auto"
            rawTone in ALLOWED_TEXT_TONES -> rawTone
            else -> preset?.textTone ?: "auto"
        }

        val rawMotif = obj.optString("motif", "none").trim().lowercase(Locale.US)
        val motif = if (rawMotif in ALLOWED_MOTIFS) rawMotif else {
            if (rawMotif.isNotEmpty()) warnings.add("$prefix: unknown motif '$rawMotif'.")
            "none"
        }

        val rawAlign = obj.optString("align", "start").trim().lowercase(Locale.US)
        val align = if (rawAlign in ALLOWED_ALIGNS) rawAlign else "start"
        val radius = obj.optInt("radius", 24).coerceIn(10, 32)
        val scrimOpacity = obj.optInt("scrimOpacity", 45).coerceIn(0, 80)

        val rawCountdown = obj.optString("countdownTo", "").trim()
        val countdownTo = if (rawCountdown.isEmpty()) null else {
            val parsed = parseScheduleTimestamp(rawCountdown, isEnd = false, timeZone = timeZone)
            if (parsed == null) warnings.add("$prefix: invalid countdownTo '$rawCountdown'.")
            parsed
        }
        val countdownLabel = pickLocalized(obj, "countdownLabel", isBn, 32)

        val dismissible = obj.optBoolean("dismissible", true)
        val dismissMode = normalizeDismissMode(obj.optString("dismissMode", "permanent"))
        val remindAfterHours = obj.optInt("remindAfterHours", 24).coerceIn(1, 720)
        val priority = obj.optInt("priority", 0).coerceIn(-100, 1000)
        val effects = parseEffects(obj, prefix, warnings)

        return LiveHomeBanner(
            id = id,
            mode = if (layout == "hero" || layout == "split" || layout == "carousel") "banner" else mode,
            badge = badge,
            title = title,
            message = message,
            icon = icon,
            imageUrl = imageUrl,
            actionLabel = if (primaryAction.isValid) primaryAction.label else "",
            actionUrl = if (primaryAction.isValid) primaryAction.url else "",
            accentColor = accentLight.ifEmpty { accentDark },
            dismissible = dismissible,
            layout = layout,
            surfaceStyle = surfaceStyle,
            gradientLight = gradientLight,
            gradientDark = gradientDark,
            gradientAngle = gradientAngle,
            accentLight = accentLight,
            accentDark = accentDark,
            textTone = textTone,
            motif = motif,
            align = align,
            radius = radius,
            scrimOpacity = scrimOpacity,
            countdownTo = countdownTo,
            countdownLabel = countdownLabel,
            actionRoute = if (primaryAction.isValid) primaryAction.route else "",
            secondaryAction = secondaryAction,
            dismissMode = dismissMode,
            remindAfterHours = remindAfterHours,
            priority = priority,
            endAtMs = endMs,
            effects = effects
        )
    }

    private fun parseEffects(
        itemObj: JSONObject,
        prefix: String,
        warnings: MutableList<String>
    ): BannerEffects {
        if (!itemObj.has("effects") || itemObj.isNull("effects")) {
            return BannerEffects()
        }
        val raw = itemObj.opt("effects")
        if (raw !is JSONObject) {
            warnings.add("$prefix.effects: expected object, ignored.")
            return BannerEffects()
        }
        return BannerEffects(
            snowfall = safeEffectFlag(raw, "snowfall", prefix, warnings),
            fireworks = safeEffectFlag(raw, "fireworks", prefix, warnings),
            christmasLights = safeEffectFlag(raw, "christmasLights", prefix, warnings),
            christmasTree = safeEffectFlag(raw, "christmasTree", prefix, warnings),
            sparkles = safeEffectFlag(raw, "sparkles", prefix, warnings)
        )
    }

    private fun safeEffectFlag(
        effObj: JSONObject,
        key: String,
        prefix: String,
        warnings: MutableList<String>
    ): Boolean {
        if (!effObj.has(key) || effObj.isNull(key)) return false
        val raw = effObj.opt(key)
        if (raw is Boolean) return raw
        warnings.add("$prefix.effects.$key: invalid boolean '$raw' ignored.")
        return false
    }

    private fun parseAction(
        obj: JSONObject,
        prefix: String,
        isBn: Boolean,
        warnings: MutableList<String>
    ): BannerAction {
        val label = pickLocalized(obj, "label", isBn, 32)
        val rawUrl = obj.optString("url", "").trim()
        val rawRoute = obj.optString("route", "").trim().lowercase(Locale.US)
        val safeUrl = when {
            rawUrl.isEmpty() -> ""
            isSafeHttpOrHttpsUrl(rawUrl) -> rawUrl
            else -> {
                warnings.add("$prefix: unsafe URL stripped.")
                ""
            }
        }
        val safeRoute = when {
            rawRoute.isEmpty() -> ""
            rawRoute in ALLOWED_ROUTES -> rawRoute
            else -> {
                warnings.add("$prefix: unknown route '$rawRoute'.")
                ""
            }
        }
        return if (label.isNotEmpty() && (safeUrl.isNotEmpty() || safeRoute.isNotEmpty())) {
            BannerAction(label, safeUrl, safeRoute)
        } else {
            BannerAction("")
        }
    }

    private fun sanitizeHex(raw: String?, field: String, warnings: MutableList<String>): String {
        val clean = raw?.trim().orEmpty()
        if (clean.isEmpty()) return ""
        return if (HEX_COLOR.matcher(clean).matches()) clean else {
            warnings.add("$field: invalid hex color '$clean' ignored.")
            ""
        }
    }

    private fun parseHexList(arr: JSONArray?, field: String, warnings: MutableList<String>): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until arr.length().coerceAtMost(3)) {
            val c = sanitizeHex(arr.optString(i, ""), "$field[$i]", warnings)
            if (c.isNotEmpty()) out.add(c)
        }
        return out
    }

    private fun pickLocalized(obj: JSONObject, key: String, isBn: Boolean, maxLen: Int): String {
        if (isBn) {
            val bn = obj.optString("${key}_bn", "").trim()
            if (bn.isNotEmpty()) return bn.take(maxLen)
        }
        return obj.optString(key, "").trim().take(maxLen)
    }

    private fun normalizeDismissMode(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        if (clean in ALLOWED_DISMISS_MODES) return clean
        return when (clean.lowercase(Locale.US)) {
            "session" -> "session"
            "remindafterhours", "remind" -> "remindAfterHours"
            else -> "permanent"
        }
    }

    internal fun isDismissed(
        id: String,
        dismissedMap: Map<String, Long>,
        sessionDismissed: Set<String>,
        nowMs: Long
    ): Boolean {
        if (id in sessionDismissed) return true
        val expiry = dismissedMap[id] ?: return false
        return expiry == -1L || nowMs < expiry
    }

    private fun readDismissMap(rawMapJson: String?, legacyId: String): Map<String, Long> {
        val map = LinkedHashMap<String, Long>()
        if (!rawMapJson.isNullOrBlank()) {
            try {
                val obj = JSONObject(rawMapJson)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    map[k] = obj.optLong(k, -1L)
                }
            } catch (_: Exception) {
            }
        }
        val cleanLegacy = legacyId.trim()
        if (cleanLegacy.isNotEmpty() && !map.containsKey(cleanLegacy)) {
            map[cleanLegacy] = -1L
        }
        return map
    }

    private fun pruneDismissMap(map: MutableMap<String, Long>, nowMs: Long) {
        val it = map.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.value != -1L && nowMs >= e.value) {
                it.remove()
            }
        }
        while (map.size > 40) {
            val firstKey = map.keys.firstOrNull() ?: break
            map.remove(firstKey)
        }
    }

    internal fun compareVersions(current: String, target: String): Int {
        val a = parseVersionParts(current)
        val b = parseVersionParts(target)
        val len = maxOf(a.size, b.size)
        for (i in 0 until len) {
            val av = if (i < a.size) a[i] else 0
            val bv = if (i < b.size) b[i] else 0
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val clean = raw.trim().substringBefore('-').substringBefore(' ')
        if (clean.isEmpty()) return listOf(0)
        return clean.split('.').map { it.trim().toIntOrNull() ?: 0 }
    }

    internal fun parseScheduleTimestamp(
        raw: String?,
        isEnd: Boolean,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (text.length == 10) {
            val dayStart = parseDateTimeWithZone(text, listOf("yyyy-MM-dd"), timeZone) ?: return null
            if (!isEnd) return dayStart
            val cal = Calendar.getInstance(timeZone, Locale.US).apply {
                timeInMillis = dayStart
                add(Calendar.DAY_OF_MONTH, 1)
            }
            return cal.timeInMillis - 1L
        }
        val offsetMatch = ISO_OFFSET_PATTERN.matcher(text)
        if (offsetMatch.matches()) {
            val baseDateTime = offsetMatch.group(1) ?: return null
            val sign = if (offsetMatch.group(2) == "-") -1L else 1L
            val offHours = offsetMatch.group(3)?.toIntOrNull() ?: return null
            val offMins = offsetMatch.group(4)?.toIntOrNull() ?: return null
            if (offHours !in 0..23 || offMins !in 0..59) return null
            val utcBaseMs = parseDateTimeWithZone(
                baseDateTime,
                listOf("yyyy-MM-dd'T'HH:mm:ss.SSS", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm"),
                TimeZone.getTimeZone("UTC")
            ) ?: return null
            val offsetMs = sign * (offHours * 60L + offMins) * 60_000L
            return utcBaseMs - offsetMs
        }
        if (text.endsWith("Z", ignoreCase = true)) {
            val normalized = text.dropLast(1) + "Z"
            return parseDateTimeWithZone(
                normalized,
                listOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm'Z'"),
                TimeZone.getTimeZone("UTC")
            )
        }
        return parseDateTimeWithZone(
            text,
            listOf("yyyy-MM-dd'T'HH:mm:ss.SSS", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd'T'HH:mm"),
            timeZone
        )
    }

    private fun parseDateTimeWithZone(
        text: String,
        patterns: List<String>,
        timeZone: TimeZone
    ): Long? {
        for (p in patterns) {
            try {
                val fmt = SimpleDateFormat(p, Locale.US).apply {
                    this.timeZone = timeZone
                    isLenient = false
                }
                val date = fmt.parse(text) ?: continue
                return date.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    /**
     * Canonical JSON bytes with "signature" stripped and keys sorted recursively.
     * Supports SHA256withECDSA (API 21+) and Ed25519 (API 33+ / modern JVMs).
     */
    internal fun canonicalSignedBytes(root: JSONObject): ByteArray {
        val canonical = canonicalizeObject(root, dropRootSignature = true)
        return canonical.toByteArray(Charsets.UTF_8)
    }

    private fun canonicalizeValue(value: Any?): String {
        return when (value) {
            null, JSONObject.NULL -> "null"
            is JSONObject -> canonicalizeObject(value, dropRootSignature = false)
            is JSONArray -> {
                val sb = StringBuilder("[")
                for (i in 0 until value.length()) {
                    if (i > 0) sb.append(',')
                    sb.append(canonicalizeValue(value.opt(i)))
                }
                sb.append(']')
                sb.toString()
            }
            is String -> JSONObject.quote(value)
            is Boolean, is Number -> value.toString()
            else -> JSONObject.quote(value.toString())
        }
    }

    private fun canonicalizeObject(obj: JSONObject, dropRootSignature: Boolean): String {
        val keys = mutableListOf<String>()
        val it = obj.keys()
        while (it.hasNext()) {
            val k = it.next()
            if (dropRootSignature && k == "signature") continue
            keys.add(k)
        }
        keys.sort()
        val sb = StringBuilder("{")
        var first = true
        for (k in keys) {
            if (!first) sb.append(',')
            first = false
            sb.append(JSONObject.quote(k)).append(':').append(canonicalizeValue(obj.opt(k)))
        }
        sb.append('}')
        return sb.toString()
    }

    internal fun verifyPayloadSignature(
        root: JSONObject,
        signatureBase64: String,
        publicKeyBase64: String
    ): Boolean {
        val sigBytes = try {
            Base64.decode(signatureBase64.trim(), Base64.DEFAULT)
        } catch (_: Exception) {
            return false
        }
        val keyBytes = try {
            Base64.decode(publicKeyBase64.trim(), Base64.DEFAULT)
        } catch (_: Exception) {
            return false
        }
        val message = canonicalSignedBytes(root)

        // Try built-in ECDSA (API 21+) first
        try {
            val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(keyBytes))
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(key)
            verifier.update(message)
            if (verifier.verify(sigBytes)) return true
        } catch (_: Exception) {
        }

        // Try Ed25519 when platform supports it (API 33+)
        try {
            val key = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(keyBytes))
            val verifier = Signature.getInstance("Ed25519")
            verifier.initVerify(key)
            verifier.update(message)
            if (verifier.verify(sigBytes)) return true
        } catch (_: Exception) {
        }

        return false
    }

    internal fun isSafeHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank() || url.length > 1024) return false
        return try {
            val parsed = URL(url.trim())
            parsed.protocol.equals("https", ignoreCase = true) &&
                parsed.userInfo == null &&
                (parsed.port == -1 || parsed.port == 443) &&
                !parsed.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    internal fun isSafeHttpOrHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank() || url.length > 1024) return false
        return try {
            val parsed = URL(url.trim())
            val scheme = parsed.protocol?.lowercase(Locale.US)
            (scheme == "https" || scheme == "http") &&
                parsed.userInfo == null &&
                !parsed.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    private data class FetchResponse(
        val code: Int,
        val body: String?,
        val etag: String?
    )

    private fun fetchFeed(
        url: String,
        allowAnyHttpsHost: Boolean,
        ifNoneMatch: String = ""
    ): FetchResponse {
        var cn: HttpURLConnection? = null
        return try {
            var current = url
            for (hop in 0 until MAX_REDIRECTS) {
                val allowed = if (allowAnyHttpsHost) {
                    isSafeHttpsUrl(current)
                } else {
                    TubeInstaller.isAllowedGitHubHttpsUrl(current)
                }
                if (!allowed) return FetchResponse(0, null, null)
                cn = (URL(current).openConnection() as HttpURLConnection).apply {
                    SystemTls.applySystemOnlyTrust(this)
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", UA)
                    setRequestProperty("Accept", "application/json")
                    if (ifNoneMatch.isNotBlank()) {
                        setRequestProperty("If-None-Match", ifNoneMatch)
                    }
                }
                val code = cn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                    return FetchResponse(code, null, cn.getHeaderField("ETag") ?: ifNoneMatch)
                }
                if (code in 300..399) {
                    val loc = cn.getHeaderField("Location")
                    cn.disconnect()
                    cn = null
                    if (loc == null) return FetchResponse(code, null, null)
                    current = URL(URL(current), loc).toString()
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) return FetchResponse(code, null, null)
                val etag = cn.getHeaderField("ETag")
                cn.inputStream.use { input ->
                    val bos = ByteArrayOutputStream()
                    val buf = ByteArray(4096)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_JSON_BYTES) return FetchResponse(code, null, null)
                        bos.write(buf, 0, n)
                    }
                    return FetchResponse(code, bos.toString("UTF-8"), etag)
                }
            }
            FetchResponse(0, null, null)
        } catch (_: Exception) {
            FetchResponse(0, null, null)
        } finally {
            cn?.disconnect()
        }
    }

    const val SAMPLE_V2_TEMPLATE = """{
  "v": 2,
  "refreshMinutes": 30,
  "items": [
    {
      "id": "winter-note-2026",
      "enabled": true,
      "priority": 10,
      "layout": "hero",
      "surfaceStyle": "gradient",
      "gradientLight": ["#14532D", "#0F766E"],
      "gradientDark": ["#052E16", "#115E59"],
      "gradientAngle": 135,
      "accentLight": "#F59E0B",
      "accentDark": "#FBBF24",
      "textTone": "light",
      "motif": "snow",
      "badge": "Holiday",
      "badge_bn": "উৎসব",
      "icon": "❄️",
      "title": "Season's Greetings!",
      "title_bn": "শীতের শুভেচ্ছা!",
      "message": "Enjoy faster, private browsing with custom themes.",
      "message_bn": "নতুন কাস্টম থিমের সাথে দ্রুত ও নিরাপদ ব্রাউজিং উপভোগ করুন।",
      "action": {
        "label": "Themes",
        "label_bn": "থিম দেখুন",
        "route": "theme"
      },
      "dismissible": true,
      "dismissMode": "remindAfterHours",
      "remindAfterHours": 24
    }
  ]
}"""
}
