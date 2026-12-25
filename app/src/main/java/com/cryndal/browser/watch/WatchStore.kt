/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.watch

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID

object WatchStore {
    private const val FILE_NAME = "cryndal_watch.json"
    private const val MAX_MONITORS = 40
    private const val MAX_HISTORY_PER_MONITOR = 10

    private val lock = Any()
    private val _monitors = MutableStateFlow<List<WatchMonitor>>(emptyList())
    val monitors: StateFlow<List<WatchMonitor>> = _monitors.asStateFlow()

    @Volatile
    private var loaded = false

    fun init(context: Context): List<WatchMonitor> {
        synchronized(lock) {
            if (!loaded) {
                _monitors.value = readFromDisk(context)
                loaded = true
            }
            return _monitors.value
        }
    }

    fun list(context: Context): List<WatchMonitor> = init(context)

    fun get(context: Context, id: String): WatchMonitor? {
        return init(context).firstOrNull { it.id == id }
    }

    fun createMonitor(
        context: Context,
        title: String,
        url: String,
        cssSelector: String = "",
        sectionLabel: String = "",
        intervalMinutes: Int = WatchInterval.HOUR_1.minutes,
        aiSummaryEnabled: Boolean = false,
        notifyOnChange: Boolean = true,
        requireUnmetered: Boolean = false,
        ignoreNumbersNoise: Boolean = false,
        respectRobotsTxt: Boolean = true,
        initialSnapshotText: String = ""
    ): WatchMonitor? {
        val cleanUrl = WatchUrlGuard.sanitizeUrl(url) ?: return null
        val cleanSelector = WatchUrlGuard.sanitizeSelector(cssSelector)
        val cleanTitle = title.trim().ifEmpty { cleanUrl }.take(140)
        val cleanLabel = sectionLabel.trim().take(120)
        val cleanInterval = intervalMinutes.coerceIn(15, 1440)
        val cleanSnapshot = initialSnapshotText.trim().take(WatchUrlGuard.MAX_SNAPSHOT_CHARS)
        val hash = if (cleanSnapshot.isNotEmpty()) WatchUrlGuard.sha256Hex(cleanSnapshot) else ""

        val monitor = WatchMonitor(
            id = UUID.randomUUID().toString(),
            title = cleanTitle,
            url = cleanUrl,
            cssSelector = cleanSelector,
            sectionLabel = cleanLabel,
            intervalMinutes = cleanInterval,
            enabled = true,
            aiSummaryEnabled = aiSummaryEnabled,
            notifyOnChange = notifyOnChange,
            requireUnmetered = requireUnmetered,
            ignoreNumbersNoise = ignoreNumbersNoise,
            respectRobotsTxt = respectRobotsTxt,
            lastSnapshotText = cleanSnapshot,
            lastSnapshotHash = hash,
            lastCheckedAt = if (cleanSnapshot.isNotEmpty()) System.currentTimeMillis() else 0L
        )
        upsert(context, monitor)
        return monitor
    }

    fun upsert(context: Context, monitor: WatchMonitor): Boolean {
        val cleanUrl = WatchUrlGuard.sanitizeUrl(monitor.url) ?: return false
        val sanitized = monitor.copy(
            url = cleanUrl,
            title = monitor.title.trim().ifEmpty { cleanUrl }.take(140),
            cssSelector = WatchUrlGuard.sanitizeSelector(monitor.cssSelector),
            sectionLabel = monitor.sectionLabel.trim().take(120),
            intervalMinutes = monitor.intervalMinutes.coerceIn(15, 1440),
            lastSnapshotText = monitor.lastSnapshotText.take(WatchUrlGuard.MAX_SNAPSHOT_CHARS),
            previousSnapshotText = monitor.previousSnapshotText.take(WatchUrlGuard.MAX_SNAPSHOT_CHARS),
            history = monitor.history.take(MAX_HISTORY_PER_MONITOR)
        )
        synchronized(lock) {
            val current = init(context).toMutableList()
            val idx = current.indexOfFirst { it.id == sanitized.id }
            if (idx >= 0) {
                current[idx] = sanitized
            } else {
                if (current.size >= MAX_MONITORS) {
                    current.removeAt(current.lastIndex)
                }
                current.add(0, sanitized)
            }
            persist(context, current)
            return true
        }
    }

    fun setEnabled(context: Context, id: String, enabled: Boolean): WatchMonitor? {
        synchronized(lock) {
            val current = init(context).toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            if (idx < 0) return null
            val updated = current[idx].copy(
                enabled = enabled,
                consecutiveErrors = if (enabled) 0 else current[idx].consecutiveErrors,
                nextAllowedCheckAt = if (enabled) 0L else current[idx].nextAllowedCheckAt
            )
            current[idx] = updated
            persist(context, current)
            return updated
        }
    }

    fun markRead(context: Context, id: String) {
        synchronized(lock) {
            val current = init(context).toMutableList()
            val idx = current.indexOfFirst { it.id == id }
            if (idx < 0 || !current[idx].hasUnreadChange) return
            current[idx] = current[idx].copy(hasUnreadChange = false)
            persist(context, current)
        }
    }

    fun delete(context: Context, id: String): Boolean {
        synchronized(lock) {
            val current = init(context).toMutableList()
            val removed = current.removeAll { it.id == id }
            if (removed) persist(context, current)
            return removed
        }
    }

    fun clearAll(context: Context) {
        synchronized(lock) {
            persist(context, emptyList())
        }
    }

    fun reload(context: Context): List<WatchMonitor> {
        synchronized(lock) {
            _monitors.value = readFromDisk(context)
            loaded = true
            return _monitors.value
        }
    }

    fun exportBackupJson(context: Context): JSONArray {
        val list = init(context)
        val arr = JSONArray()
        for (m in list) {
            arr.put(toJson(m))
        }
        return arr
    }

    fun restoreBackupJson(context: Context, arr: JSONArray?): Int {
        if (arr == null) return 0
        val parsed = mutableListOf<WatchMonitor>()
        for (i in 0 until arr.length()) {
            if (parsed.size >= MAX_MONITORS) break
            val obj = arr.optJSONObject(i) ?: continue
            fromJson(obj)?.let { parsed.add(it) }
        }
        synchronized(lock) {
            val existing = init(context).associateBy { it.id }.toMutableMap()
            for (m in parsed) {
                existing[m.id] = m
            }
            val merged = existing.values.take(MAX_MONITORS)
            persist(context, merged)
        }
        return parsed.size
    }

    private fun persist(context: Context, list: List<WatchMonitor>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        val tmp = File(context.applicationContext.filesDir, "$FILE_NAME.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(arr.toString().toByteArray(StandardCharsets.UTF_8))
            fos.fd.sync()
        }
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            file.writeText(arr.toString(), StandardCharsets.UTF_8)
            tmp.delete()
        }
        _monitors.value = list
        loaded = true
    }

    private fun readFromDisk(context: Context): List<WatchMonitor> {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists() || !file.isFile) return emptyList()
        return try {
            val raw = file.readText(StandardCharsets.UTF_8)
            val arr = JSONArray(raw)
            val out = mutableListOf<WatchMonitor>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                fromJson(obj)?.let { out.add(it) }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun toJson(m: WatchMonitor): JSONObject {
        val histArr = JSONArray()
        m.history.take(MAX_HISTORY_PER_MONITOR).forEach { ev ->
            histArr.put(JSONObject().apply {
                put("id", ev.id)
                put("detectedAt", ev.detectedAt)
                put("beforeText", ev.beforeText.take(WatchUrlGuard.MAX_SNAPSHOT_CHARS))
                put("afterText", ev.afterText.take(WatchUrlGuard.MAX_SNAPSHOT_CHARS))
                put("diffSummary", ev.diffSummary)
                put("aiSummary", ev.aiSummary)
            })
        }
        return JSONObject().apply {
            put("id", m.id)
            put("title", m.title)
            put("url", m.url)
            put("cssSelector", m.cssSelector)
            put("sectionLabel", m.sectionLabel)
            put("intervalMinutes", m.intervalMinutes)
            put("enabled", m.enabled)
            put("aiSummaryEnabled", m.aiSummaryEnabled)
            put("notifyOnChange", m.notifyOnChange)
            put("requireUnmetered", m.requireUnmetered)
            put("ignoreNumbersNoise", m.ignoreNumbersNoise)
            put("respectRobotsTxt", m.respectRobotsTxt)
            put("lastSnapshotText", m.lastSnapshotText)
            put("lastSnapshotHash", m.lastSnapshotHash)
            put("previousSnapshotText", m.previousSnapshotText)
            put("latestDiffSummary", m.latestDiffSummary)
            put("latestAiSummary", m.latestAiSummary)
            put("hasUnreadChange", m.hasUnreadChange)
            put("history", histArr)
            put("createdAt", m.createdAt)
            put("lastCheckedAt", m.lastCheckedAt)
            put("lastChangedAt", m.lastChangedAt)
            put("nextAllowedCheckAt", m.nextAllowedCheckAt)
            put("consecutiveErrors", m.consecutiveErrors)
            put("lastError", m.lastError)
            put("lastHttpStatus", m.lastHttpStatus)
            put("etag", m.etag)
            put("lastModified", m.lastModified)
        }
    }

    private fun fromJson(o: JSONObject): WatchMonitor? {
        val cleanUrl = WatchUrlGuard.sanitizeUrl(o.optString("url", "")) ?: return null
        val id = o.optString("id", "").ifBlank { UUID.randomUUID().toString() }
        val histArr = o.optJSONArray("history")
        val hist = mutableListOf<WatchChangeEvent>()
        if (histArr != null) {
            for (i in 0 until minOf(histArr.length(), MAX_HISTORY_PER_MONITOR)) {
                val eo = histArr.optJSONObject(i) ?: continue
                hist.add(
                    WatchChangeEvent(
                        id = eo.optString("id", UUID.randomUUID().toString()),
                        detectedAt = eo.optLong("detectedAt", 0L),
                        beforeText = eo.optString("beforeText", "").take(WatchUrlGuard.MAX_SNAPSHOT_CHARS),
                        afterText = eo.optString("afterText", "").take(WatchUrlGuard.MAX_SNAPSHOT_CHARS),
                        diffSummary = eo.optString("diffSummary", ""),
                        aiSummary = eo.optString("aiSummary", "")
                    )
                )
            }
        }
        return WatchMonitor(
            id = id,
            title = o.optString("title", "").ifBlank { cleanUrl }.take(140),
            url = cleanUrl,
            cssSelector = WatchUrlGuard.sanitizeSelector(o.optString("cssSelector", "")),
            sectionLabel = o.optString("sectionLabel", "").take(120),
            intervalMinutes = o.optInt("intervalMinutes", WatchInterval.HOUR_1.minutes).coerceIn(15, 1440),
            enabled = o.optBoolean("enabled", true),
            aiSummaryEnabled = o.optBoolean("aiSummaryEnabled", false),
            notifyOnChange = o.optBoolean("notifyOnChange", true),
            requireUnmetered = o.optBoolean("requireUnmetered", false),
            ignoreNumbersNoise = o.optBoolean("ignoreNumbersNoise", false),
            respectRobotsTxt = o.optBoolean("respectRobotsTxt", true),
            lastSnapshotText = o.optString("lastSnapshotText", "").take(WatchUrlGuard.MAX_SNAPSHOT_CHARS),
            lastSnapshotHash = o.optString("lastSnapshotHash", ""),
            previousSnapshotText = o.optString("previousSnapshotText", "").take(WatchUrlGuard.MAX_SNAPSHOT_CHARS),
            latestDiffSummary = o.optString("latestDiffSummary", ""),
            latestAiSummary = o.optString("latestAiSummary", ""),
            hasUnreadChange = o.optBoolean("hasUnreadChange", false),
            history = hist,
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            lastCheckedAt = o.optLong("lastCheckedAt", 0L),
            lastChangedAt = o.optLong("lastChangedAt", 0L),
            nextAllowedCheckAt = o.optLong("nextAllowedCheckAt", 0L),
            consecutiveErrors = o.optInt("consecutiveErrors", 0),
            lastError = o.optString("lastError", ""),
            lastHttpStatus = o.optInt("lastHttpStatus", 0),
            etag = o.optString("etag", ""),
            lastModified = o.optString("lastModified", "")
        )
    }
}
