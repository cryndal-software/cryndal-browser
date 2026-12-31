/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.webapps

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.cryndal.browser.MainActivity
import com.cryndal.browser.R
import com.cryndal.browser.security.Creds
import com.cryndal.browser.security.WebSecurity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.UUID

data class WebAppManifestInfo(
    val name: String = "",
    val shortName: String = "",
    val startUrl: String = "",
    val display: String = "browser",
    val themeColor: String = "",
    val iconUrl: String = "",
    val hasManifest: Boolean = false
) {
    val isInstallablePwa: Boolean
        get() = hasManifest && (display.equals("standalone", true) || display.equals("fullscreen", true) || display.equals("minimal-ui", true))
}

data class SavedWebApp(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val startUrl: String,
    val scopeOrigin: String = Creds.originOf(startUrl).orEmpty(),
    val iconStyle: String = ICON_MONOGRAM, // "monogram", "favicon", "default"
    val themeColorHex: String = "#1D4ED8",
    val standalone: Boolean = true,
    val hasManifest: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val ICON_MONOGRAM = "monogram"
        const val ICON_FAVICON = "favicon"
        const val ICON_DEFAULT = "default"
    }
}

object WebAppManifestExtractor {
    const val EXTRA_WEB_APP_ID = "com.cryndal.browser.extra.WEB_APP_ID"

    val EXTRACT_JS: String = """
        (async function(){
          try{
            var res = {
              name: document.title || '',
              shortName: '',
              startUrl: window.location.href || '',
              display: 'browser',
              themeColor: '',
              iconUrl: '',
              hasManifest: false
            };
            var tc = document.querySelector('meta[name="theme-color"]');
            if(tc && tc.content) res.themeColor = tc.content.trim();
            var ai = document.querySelector('link[rel~="apple-touch-icon"], link[rel~="icon"]');
            if(ai && ai.href) res.iconUrl = ai.href;
            var ml = document.querySelector('link[rel="manifest"]');
            if(ml && ml.href){
              var mu = new URL(ml.href, window.location.href);
              if(mu.origin === window.location.origin && (mu.protocol==='https:' || mu.protocol==='http:')){
                var ctrl = new AbortController();
                var tid = setTimeout(function(){ ctrl.abort(); }, 3500);
                var r = await fetch(mu.href, { credentials: 'omit', signal: ctrl.signal });
                clearTimeout(tid);
                if(r.ok){
                  var m = await r.json();
                  res.hasManifest = true;
                  if(m.name) res.name = String(m.name);
                  if(m.short_name) res.shortName = String(m.short_name);
                  if(m.display) res.display = String(m.display);
                  if(m.theme_color) res.themeColor = String(m.theme_color);
                  if(m.start_url){
                    var su = new URL(String(m.start_url), mu.href);
                    if(su.origin === window.location.origin) res.startUrl = su.href;
                  }
                  if(Array.isArray(m.icons) && m.icons.length > 0){
                    var best = m.icons[m.icons.length - 1];
                    if(best && best.src) res.iconUrl = new URL(String(best.src), mu.href).href;
                  }
                }
              }
            }
            return JSON.stringify(res);
          }catch(e){
            return JSON.stringify({
              name: document.title || '',
              startUrl: window.location.href || '',
              hasManifest: false
            });
          }
        })();
    """.trimIndent()

    // Synchronous fallback JS for WebView evaluateJavascript (promises return {} in older WebViews)
    val SYNC_METADATA_JS: String = """
        (function(){
          try{
            var tc = document.querySelector('meta[name="theme-color"]');
            var appTitle = document.querySelector('meta[name="application-name"], meta[name="apple-mobile-web-app-title"]');
            var mobileCap = document.querySelector('meta[name="mobile-web-app-capable"], meta[name="apple-mobile-web-app-capable"]');
            var ml = document.querySelector('link[rel="manifest"]');
            var icon = document.querySelector('link[rel~="apple-touch-icon"], link[rel~="icon"]');
            return JSON.stringify({
              name: (appTitle && appTitle.content) ? appTitle.content.trim() : (document.title || ''),
              shortName: (appTitle && appTitle.content) ? appTitle.content.trim() : '',
              startUrl: window.location.href || '',
              display: (mobileCap && /^yes$/i.test(mobileCap.content || '')) ? 'standalone' : (ml ? 'standalone' : 'browser'),
              themeColor: (tc && tc.content) ? tc.content.trim() : '',
              iconUrl: (icon && icon.href) ? icon.href : '',
              hasManifest: !!ml
            });
          }catch(e){
            return JSON.stringify({ name: document.title || '', startUrl: window.location.href || '', hasManifest: false });
          }
        })();
    """.trimIndent()

    fun parseManifestJson(rawJson: String?, fallbackUrl: String, fallbackTitle: String): WebAppManifestInfo {
        val safeUrl = fallbackUrl.takeIf { WebSecurity.isSafeHttpUrl(it) }.orEmpty()
        if (rawJson.isNullOrBlank()) {
            return WebAppManifestInfo(name = fallbackTitle, startUrl = safeUrl)
        }
        return try {
            val o = JSONObject(rawJson)
            val candidateUrl = o.optString("startUrl", safeUrl)
            val finalUrl = if (WebSecurity.isSafeHttpUrl(candidateUrl) &&
                (safeUrl.isEmpty() || Creds.originOf(candidateUrl) == Creds.originOf(safeUrl))
            ) {
                candidateUrl
            } else {
                safeUrl
            }
            WebAppManifestInfo(
                name = o.optString("name", fallbackTitle).trim().take(48).ifBlank { fallbackTitle },
                shortName = o.optString("shortName", "").trim().take(28),
                startUrl = finalUrl,
                display = o.optString("display", "browser").trim().lowercase(Locale.ROOT),
                themeColor = normalizeHexColor(o.optString("themeColor", "")),
                iconUrl = o.optString("iconUrl", "").takeIf { WebSecurity.isSafeHttpUrl(it) }.orEmpty(),
                hasManifest = o.optBoolean("hasManifest", false)
            )
        } catch (_: Exception) {
            WebAppManifestInfo(name = fallbackTitle, startUrl = safeUrl)
        }
    }

    fun normalizeHexColor(raw: String?): String {
        val clean = raw?.trim().orEmpty()
        return when {
            Regex("^#[0-9a-fA-F]{6}$").matches(clean) -> clean.uppercase(Locale.ROOT)
            Regex("^#[0-9a-fA-F]{3}$").matches(clean) -> {
                val r = clean[1]; val g = clean[2]; val b = clean[3]
                "#$r$r$g$g$b$b".uppercase(Locale.ROOT)
            }
            else -> ""
        }
    }

    fun buildMonogramIcon(label: String, colorHex: String, sizePx: Int = 192): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgColor = try {
            android.graphics.Color.parseColor(normalizeHexColor(colorHex).ifEmpty { "#1D4ED8" })
        } catch (_: Exception) {
            0xFF1D4ED8.toInt()
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        val r = sizePx * 0.22f
        canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), r, r, bgPaint)

        val letter = label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "W"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = sizePx * 0.46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val baseline = sizePx / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(letter, sizePx / 2f, baseline, textPaint)
        return bmp
    }

    fun pinShortcutToHome(context: Context, webApp: SavedWebApp, favicon: Bitmap? = null): Boolean {
        if (!WebSecurity.isSafeHttpUrl(webApp.startUrl)) return false
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) return false
        val icon = when (webApp.iconStyle) {
            SavedWebApp.ICON_FAVICON -> if (favicon != null) {
                IconCompat.createWithBitmap(favicon)
            } else {
                IconCompat.createWithBitmap(buildMonogramIcon(webApp.name, webApp.themeColorHex))
            }
            SavedWebApp.ICON_DEFAULT -> IconCompat.createWithResource(context, R.mipmap.ic_launcher)
            else -> IconCompat.createWithBitmap(buildMonogramIcon(webApp.name, webApp.themeColorHex))
        }
        val launchIntent = buildLaunchIntent(context, webApp)
        val safeLabel = webApp.name.trim().ifBlank { Creds.hostOf(webApp.startUrl) ?: "Web App" }.take(28)
        val info = ShortcutInfoCompat.Builder(context, "cryndal_webapp_${webApp.id}")
            .setShortLabel(safeLabel)
            .setLongLabel(safeLabel)
            .setIcon(icon)
            .setIntent(launchIntent)
            .build()
        return try {
            ShortcutManagerCompat.requestPinShortcut(context, info, null)
        } catch (_: Exception) {
            false
        }
    }

    fun buildLaunchIntent(context: Context, webApp: SavedWebApp): Intent {
        return Intent(context, WebAppActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("cryndal-webapp://app/${Uri.encode(webApp.id)}")
            putExtra(EXTRA_WEB_APP_ID, webApp.id)
            flags = Intent.FLAG_ACTIVITY_NEW_DOCUMENT or
                Intent.FLAG_ACTIVITY_MULTIPLE_TASK or
                Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    fun launchWebApp(context: Context, webApp: SavedWebApp): Boolean {
        if (!WebSecurity.isSafeHttpUrl(webApp.startUrl)) return false
        return try {
            context.startActivity(buildLaunchIntent(context, webApp))
            true
        } catch (_: Exception) {
            false
        }
    }
}

object WebAppStore {
    private const val FILE_NAME = "cryndal_web_apps.json"
    private const val MAX_WEB_APPS = 100

    val PALETTE_HEX = listOf(
        "#1D4ED8", "#0F766E", "#7C3AED", "#DC2626", "#D97706", "#0284C7", "#059669", "#334155"
    )

    private val lock = Any()
    private val _apps = MutableStateFlow<List<SavedWebApp>>(emptyList())
    val apps: StateFlow<List<SavedWebApp>> = _apps.asStateFlow()

    @Volatile
    private var loaded = false

    fun init(context: Context): List<SavedWebApp> = synchronized(lock) {
        if (!loaded) {
            _apps.value = readFromDisk(context)
            loaded = true
        }
        _apps.value
    }

    fun list(context: Context): List<SavedWebApp> = init(context)

    fun get(context: Context, id: String?): SavedWebApp? {
        if (id.isNullOrBlank()) return null
        return init(context).firstOrNull { it.id == id }
    }

    fun saveOrUpdate(context: Context, app: SavedWebApp): SavedWebApp? {
        val cleanUrl = app.startUrl.trim()
        if (!WebSecurity.isSafeHttpUrl(cleanUrl)) return null
        val origin = Creds.originOf(cleanUrl) ?: return null
        val cleanName = app.name.trim().ifBlank { Creds.hostOf(cleanUrl) ?: "Web App" }.take(36)
        val cleanHex = WebAppManifestExtractor.normalizeHexColor(app.themeColorHex).ifEmpty { PALETTE_HEX.first() }
        val cleanStyle = when (app.iconStyle) {
            SavedWebApp.ICON_FAVICON, SavedWebApp.ICON_DEFAULT, SavedWebApp.ICON_MONOGRAM -> app.iconStyle
            else -> SavedWebApp.ICON_MONOGRAM
        }
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val current = init(context).toMutableList()
            val existingIdx = current.indexOfFirst { it.id == app.id }
            val record = app.copy(
                name = cleanName,
                startUrl = cleanUrl,
                scopeOrigin = origin,
                iconStyle = cleanStyle,
                themeColorHex = cleanHex,
                updatedAt = now,
                createdAt = if (existingIdx >= 0) current[existingIdx].createdAt else now
            )
            if (existingIdx >= 0) {
                current[existingIdx] = record
            } else {
                if (current.size >= MAX_WEB_APPS) current.removeAt(current.lastIndex)
                current.add(0, record)
            }
            persist(context, current)
            return record
        }
    }

    fun delete(context: Context, id: String): Boolean = synchronized(lock) {
        val current = init(context).toMutableList()
        val removed = current.removeAll { it.id == id }
        if (removed) persist(context, current)
        removed
    }

    fun clearAll(context: Context) = synchronized(lock) {
        persist(context, emptyList())
    }

    fun exportBackupJson(context: Context): JSONArray {
        val arr = JSONArray()
        init(context).forEach { arr.put(toJson(it)) }
        return arr
    }

    fun restoreBackupJson(context: Context, arr: JSONArray?): Int {
        if (arr == null) return 0
        val parsed = mutableListOf<SavedWebApp>()
        for (i in 0 until arr.length()) {
            if (parsed.size >= MAX_WEB_APPS) break
            val o = arr.optJSONObject(i) ?: continue
            fromJson(o)?.let { parsed.add(it) }
        }
        if (parsed.isEmpty()) return 0
        synchronized(lock) {
            val map = init(context).associateBy { it.id }.toMutableMap()
            parsed.forEach { map[it.id] = it }
            persist(context, map.values.sortedByDescending { it.updatedAt }.take(MAX_WEB_APPS))
        }
        return parsed.size
    }

    private fun readFromDisk(context: Context): List<SavedWebApp> {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists() || !file.isFile) return emptyList()
        return try {
            val arr = JSONArray(file.readText(StandardCharsets.UTF_8))
            val out = mutableListOf<SavedWebApp>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                fromJson(o)?.let { out.add(it) }
            }
            out.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persist(context: Context, list: List<SavedWebApp>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        val dir = context.applicationContext.filesDir
        val file = File(dir, FILE_NAME)
        val tmp = File(dir, "$FILE_NAME.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(arr.toString().toByteArray(StandardCharsets.UTF_8))
            fos.fd.sync()
        }
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            file.writeText(arr.toString(), StandardCharsets.UTF_8)
            tmp.delete()
        }
        _apps.value = list
    }

    private fun toJson(a: SavedWebApp): JSONObject = JSONObject()
        .put("id", a.id)
        .put("n", a.name)
        .put("u", a.startUrl)
        .put("o", a.scopeOrigin)
        .put("is", a.iconStyle)
        .put("tc", a.themeColorHex)
        .put("sa", a.standalone)
        .put("hm", a.hasManifest)
        .put("ca", a.createdAt)
        .put("ua", a.updatedAt)

    private fun fromJson(o: JSONObject): SavedWebApp? {
        val url = o.optString("u", "").trim()
        if (!WebSecurity.isSafeHttpUrl(url)) return null
        val origin = Creds.originOf(url) ?: return null
        return SavedWebApp(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = o.optString("n", "").ifBlank { Creds.hostOf(url) ?: "Web App" }.take(36),
            startUrl = url,
            scopeOrigin = origin,
            iconStyle = o.optString("is", SavedWebApp.ICON_MONOGRAM),
            themeColorHex = WebAppManifestExtractor.normalizeHexColor(o.optString("tc", "")).ifEmpty { PALETTE_HEX.first() },
            standalone = o.optBoolean("sa", true),
            hasManifest = o.optBoolean("hm", false),
            createdAt = o.optLong("ca", 0L),
            updatedAt = o.optLong("ua", 0L)
        )
    }
}
