/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class DownloadRecord(
    val name: String,
    val uri: String,
    val mime: String,
    val size: Long,
    val timestamp: Long,
    val sourceUrl: String = ""
)

object PrefsStore {
    const val PREFS_NAME = "cryndal_browser"
    const val KEY_DOWNLOADS = "downloads"

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _records = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val records: StateFlow<List<DownloadRecord>> = _records.asStateFlow()

    fun refreshDownloads(context: Context) {
        _records.value = loadDownloads(context)
    }

    fun loadDownloads(context: Context): List<DownloadRecord> {
        val out = mutableListOf<DownloadRecord>()
        try {
            val raw = prefs(context).getString(KEY_DOWNLOADS, "[]") ?: "[]"
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    DownloadRecord(
                        name = o.optString("n", "file"),
                        uri = o.optString("u", ""),
                        mime = o.optString("m", ""),
                        size = o.optLong("s", 0L),
                        timestamp = o.optLong("t", 0L),
                        sourceUrl = o.optString("src", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun addDownloadRecord(
        context: Context,
        name: String,
        uri: String,
        mime: String?,
        size: Long,
        sourceUrl: String = ""
    ) {
        try {
            val p = prefs(context)
            val arr = JSONArray(p.getString(KEY_DOWNLOADS, "[]") ?: "[]")
            val entry = JSONObject().apply {
                put("n", name)
                put("u", uri)
                put("m", mime ?: "")
                put("s", size)
                put("t", System.currentTimeMillis())
                if (sourceUrl.isNotEmpty()) put("src", sourceUrl)
            }
            val next = JSONArray()
            next.put(entry)
            var i = 0
            while (i < arr.length() && i < 99) {
                next.put(arr.get(i))
                i++
            }
            p.edit().putString(KEY_DOWNLOADS, next.toString()).apply()
            refreshDownloads(context)
        } catch (_: Exception) {
        }
    }

    fun removeDownloadRecord(context: Context, record: DownloadRecord) {
        try {
            val p = prefs(context)
            val arr = JSONArray(p.getString(KEY_DOWNLOADS, "[]") ?: "[]")
            val next = JSONArray()
            var removed = false
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val matches = !removed &&
                    o.optLong("t", -1L) == record.timestamp &&
                    o.optString("u", "") == record.uri
                if (matches) {
                    removed = true
                    continue
                }
                next.put(o)
            }
            p.edit().putString(KEY_DOWNLOADS, next.toString()).apply()
            refreshDownloads(context)
        } catch (_: Exception) {
        }
    }

    fun clearDownloads(context: Context) {
        prefs(context).edit().remove(KEY_DOWNLOADS).apply()
        _records.value = emptyList()
    }
}
