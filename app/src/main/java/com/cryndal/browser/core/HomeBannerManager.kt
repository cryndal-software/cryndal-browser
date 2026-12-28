/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.core

import android.content.Context
import com.cryndal.browser.media.TubeInstaller
import com.cryndal.browser.security.SystemTls
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.regex.Pattern

data class LiveHomeBanner(
    val id: String,
    val mode: String, // "note" or "banner"
    val badge: String,
    val title: String,
    val message: String,
    val icon: String,
    val imageUrl: String,
    val actionLabel: String,
    val actionUrl: String,
    val accentColor: String,
    val dismissible: Boolean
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
        put("accentColor", accentColor)
        put("dismissible", dismissible)
    }
}

object HomeBannerManager {
    const val DEFAULT_FEED_URL =
        "https://raw.githubusercontent.com/cryndal-software/cryndal-browser/main/home-banner.json"
    const val PREF_FEED_URL = "home_banner_feed_url"
    private const val PREF_CACHE_JSON = "home_banner_cache_json"
    private const val PREF_FETCHED_AT = "home_banner_fetched_at"
    private const val PREF_DISMISSED_ID = "home_banner_dismissed_id"
    private const val REFRESH_INTERVAL_MS = 30L * 60L * 1000L
    private const val MAX_JSON_BYTES = 64 * 1024
    private const val MAX_REDIRECTS = 4
    private const val UA = "CryndalBrowser-Banner/1.0 (Android)"

    private val HEX_COLOR = Pattern.compile("^#[0-9a-fA-F]{6}$")

    @Volatile
    private var fetchInFlight = false

    fun getActiveBanner(context: Context, nowMs: Long = System.currentTimeMillis()): LiveHomeBanner? {
        val prefs = PrefsStore.prefs(context)
        val raw = prefs.getString(PREF_CACHE_JSON, null) ?: return null
        val dismissedId = prefs.getString(PREF_DISMISSED_ID, "").orEmpty()
        return parseBannerJson(
            rawJson = raw,
            langCode = Lang.code(),
            dismissedId = dismissedId,
            nowMs = nowMs
        )
    }

    fun dismiss(context: Context, id: String) {
        val clean = id.trim().take(80)
        if (clean.isEmpty()) return
        PrefsStore.prefs(context).edit()
            .putString(PREF_DISMISSED_ID, clean)
            .apply()
    }

    fun refreshIfDue(context: Context, force: Boolean = false, onUpdated: ((LiveHomeBanner?) -> Unit)? = null) {
        val appCtx = context.applicationContext
        val prefs = PrefsStore.prefs(appCtx)
        val now = System.currentTimeMillis()
        val lastFetch = prefs.getLong(PREF_FETCHED_AT, 0L)
        if (!force && (now - lastFetch) < REFRESH_INTERVAL_MS) return
        if (fetchInFlight) return

        val customUrl = prefs.getString(PREF_FEED_URL, null)?.trim().orEmpty()
        val targetUrl = customUrl.ifEmpty { DEFAULT_FEED_URL }
        val isCustom = customUrl.isNotEmpty() && customUrl != DEFAULT_FEED_URL

        fetchInFlight = true
        Thread {
            try {
                val body = fetchFeed(targetUrl, allowAnyHttpsHost = isCustom)
                if (body != null) {
                    val trimmed = body.trim()
                    // Validate JSON before caching
                    if (trimmed.startsWith("{")) {
                        JSONObject(trimmed)
                        prefs.edit()
                            .putString(PREF_CACHE_JSON, trimmed)
                            .putLong(PREF_FETCHED_AT, System.currentTimeMillis())
                            .apply()
                        val banner = getActiveBanner(appCtx)
                        onUpdated?.invoke(banner)
                    }
                }
            } catch (_: Exception) {
            } finally {
                fetchInFlight = false
            }
        }.start()
    }

    internal fun parseBannerJson(
        rawJson: String,
        langCode: String,
        dismissedId: String,
        nowMs: Long
    ): LiveHomeBanner? {
        return try {
            val obj = JSONObject(rawJson)
            if (!obj.optBoolean("enabled", false)) return null

            val id = obj.optString("id", "").trim().take(80)
            if (id.isEmpty()) return null
            if (id == dismissedId) return null

            val startMs = parseScheduleTimestamp(obj.optString("startAt", ""), isEnd = false)
            if (startMs != null && nowMs < startMs) return null
            val endMs = parseScheduleTimestamp(obj.optString("endAt", ""), isEnd = true)
            if (endMs != null && nowMs > endMs) return null

            val isBn = langCode.startsWith("bn", ignoreCase = true)
            val title = pickLocalized(obj, "title", isBn, 120)
            val message = pickLocalized(obj, "message", isBn, 320)
            if (title.isEmpty() && message.isEmpty()) return null

            val badge = pickLocalized(obj, "badge", isBn, 28)
            val actionLabel = pickLocalized(obj, "actionLabel", isBn, 32)
            val icon = obj.optString("icon", "").trim().take(8)
            val rawMode = obj.optString("mode", "note").trim().lowercase(Locale.US)
            val mode = if (rawMode == "banner") "banner" else "note"

            val rawImage = obj.optString("imageUrl", "").trim()
            val imageUrl = if (isSafeHttpsUrl(rawImage)) rawImage else ""

            val rawAction = obj.optString("actionUrl", "").trim()
            val actionUrl = if (isSafeHttpOrHttpsUrl(rawAction)) rawAction else ""

            val rawAccent = obj.optString("accentColor", "").trim()
            val accentColor = if (HEX_COLOR.matcher(rawAccent).matches()) rawAccent else ""

            val dismissible = obj.optBoolean("dismissible", true)

            LiveHomeBanner(
                id = id,
                mode = mode,
                badge = badge,
                title = title,
                message = message,
                icon = icon,
                imageUrl = imageUrl,
                actionLabel = if (actionUrl.isNotEmpty()) actionLabel else "",
                actionUrl = if (actionLabel.isNotEmpty()) actionUrl else "",
                accentColor = accentColor,
                dismissible = dismissible
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun pickLocalized(obj: JSONObject, key: String, isBn: Boolean, maxLen: Int): String {
        if (isBn) {
            val bn = obj.optString("${key}_bn", "").trim()
            if (bn.isNotEmpty()) return bn.take(maxLen)
        }
        return obj.optString(key, "").trim().take(maxLen)
    }

    internal fun parseScheduleTimestamp(raw: String?, isEnd: Boolean): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val patterns = if (text.length == 10) {
            listOf("yyyy-MM-dd")
        } else {
            listOf("yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm'Z'")
        }
        for (p in patterns) {
            try {
                val fmt = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }
                val date = fmt.parse(text) ?: continue
                val ms = date.time
                return if (text.length == 10 && isEnd) ms + 86_399_999L else ms
            } catch (_: Exception) {
            }
        }
        return null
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

    private fun fetchFeed(url: String, allowAnyHttpsHost: Boolean): String? {
        var cn: HttpURLConnection? = null
        return try {
            var current = url
            for (hop in 0 until MAX_REDIRECTS) {
                val allowed = if (allowAnyHttpsHost) {
                    isSafeHttpsUrl(current)
                } else {
                    TubeInstaller.isAllowedGitHubHttpsUrl(current)
                }
                if (!allowed) return null
                cn = (URL(current).openConnection() as HttpURLConnection).apply {
                    SystemTls.applySystemOnlyTrust(this)
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", UA)
                    setRequestProperty("Accept", "application/json")
                }
                val code = cn.responseCode
                if (code in 300..399) {
                    val loc = cn.getHeaderField("Location")
                    cn.disconnect()
                    cn = null
                    if (loc == null) return null
                    current = URL(URL(current), loc).toString()
                    continue
                }
                if (code != 200) return null
                cn.inputStream.use { input ->
                    val bos = ByteArrayOutputStream()
                    val buf = ByteArray(4096)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_JSON_BYTES) return null
                        bos.write(buf, 0, n)
                    }
                    return bos.toString("UTF-8")
                }
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            cn?.disconnect()
        }
    }
}
