/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL
 * licences under its Secondary Licences terms. Distributed as is,
 * without warranty of any kind. Cryndal Software, the Cryndal name and
 * the Cryndal logo are trademarks of Cryndal Software.
 */

package com.cryndal.browser.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object Favicon {
    private val mem = LruCache<String, Bitmap>(120)

    fun hostOf(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return try {
            val h = Uri.parse(url).host ?: return ""
            if (h.startsWith("www.")) h.substring(4) else h
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun load(context: Context, pageUrl: String?): Bitmap? {
        val host = hostOf(pageUrl)
        if (host.isEmpty()) return null
        mem.get(host)?.let { return it }

        val app = context.applicationContext
        val dir = File(app.cacheDir, "favicons").apply { if (!exists()) mkdirs() }
        val disk = File(dir, "$host.png")

        return withContext(Dispatchers.IO) {
            if (disk.exists()) {
                BitmapFactory.decodeFile(disk.absolutePath)?.let { bm ->
                    mem.put(host, bm)
                    return@withContext bm
                }
            }
            val fetched = fetch(host) ?: return@withContext null
            try {
                FileOutputStream(disk).use { out ->
                    fetched.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            } catch (_: Exception) {
            }
            mem.put(host, fetched)
            fetched
        }
    }

    private fun fetch(host: String): Bitmap? {
        var cn: HttpURLConnection? = null
        return try {
            val url = "https://www.google.com/s2/favicons?sz=64&domain=${URLEncoder.encode(host, "UTF-8")}"
            cn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
            cn.inputStream.use { BitmapFactory.decodeStream(it) }
        } catch (_: Exception) {
            null
        } finally {
            try {
                cn?.disconnect()
            } catch (_: Exception) {
            }
        }
    }
}
