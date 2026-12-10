/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.content.Context
import android.util.Base64
import com.cryndal.browser.core.PrefsStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

object Backup {
    private const val MAX_AVATAR = 2L * 1024L * 1024L

    fun save(context: Context, out: OutputStream, passphrase: String) {
        val payload = JSONObject()
        val settings = JSONObject()
        val p = PrefsStore.prefs(context)
        val all = p.all
        for ((k, v) in all) {
            if (v is Boolean || v is Int || v is Long || v is Float || v is String) {
                settings.put(k, v)
            }
        }
        val profName = p.getString("profile.name", "").orEmpty()
            .ifEmpty { p.getString("profile_name", "").orEmpty() }
        if (profName.isNotEmpty()) {
            settings.put("profile.name", profName)
            payload.put("profile_name", profName)
        }
        payload.put("prefs", settings)
        payload.put("vault", Creds.exportArray(context))
        val avatar = existingAvatarFile(context)
        if (avatar != null && avatar.length() in 1..MAX_AVATAR) {
            readFile(avatar)?.let { data ->
                payload.put("avatar", Base64.encodeToString(data, Base64.NO_WRAP))
            }
        }
        Creds.writeWrapped(out, "full", payload, passphrase)
    }

    fun restore(context: Context, input: InputStream, passphrase: String): IntArray {
        val o = Creds.readWrapped(input, passphrase)
        if (o is JSONArray) {
            return intArrayOf(Creds.mergeArray(context, o), 0, 0)
        }
        if (o !is JSONObject) throw IllegalArgumentException("unknown backup format")

        val settings = o.optJSONObject("prefs")
        val ed = PrefsStore.prefs(context).edit()
        if (settings != null) {
            val keys = settings.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                when (val v = settings.opt(k)) {
                    is Boolean -> ed.putBoolean(k, v)
                    is Int -> ed.putInt(k, v)
                    is Long -> ed.putLong(k, v)
                    is Number -> ed.putLong(k, v.toLong())
                    null -> {}
                    else -> ed.putString(k, v.toString())
                }
            }
        }
        val explicitProfName = o.optString("profile_name", "")
        if (explicitProfName.isNotEmpty()) {
            ed.putString("profile.name", explicitProfName)
        }
        ed.apply()

        val vault = o.optJSONArray("vault")
        val passwords = if (vault == null) 0 else Creds.mergeArray(context, vault)

        val avatar = o.optString("avatar", "")
        if (avatar.isNotEmpty()) {
            try {
                val data = Base64.decode(avatar, Base64.NO_WRAP)
                if (data != null && data.isNotEmpty() && data.size <= MAX_AVATAR) {
                    FileOutputStream(avatarFile(context)).use { it.write(data) }
                    File(context.filesDir, "avatar.jpg").delete()
                }
            } catch (_: Exception) {
            }
        }

        return intArrayOf(passwords, countIn(settings, "bookmarks"), countIn(settings, "history"))
    }

    fun avatarFile(context: Context): File = File(context.filesDir, "avatar.png")

    fun existingAvatarFile(context: Context): File? {
        val png = File(context.filesDir, "avatar.png")
        if (png.exists() && png.length() > 0L) return png
        val jpg = File(context.filesDir, "avatar.jpg")
        if (jpg.exists() && jpg.length() > 0L) return jpg
        return null
    }

    private fun countIn(settings: JSONObject?, key: String): Int {
        if (settings == null) return 0
        return try {
            val raw = settings.optString(key, "")
            if (raw.isEmpty()) 0 else JSONArray(raw).length()
        } catch (_: Exception) {
            0
        }
    }

    private fun readFile(file: File): ByteArray? {
        return try {
            FileInputStream(file).use { input ->
                val buf = ByteArrayOutputStream()
                val tmp = ByteArray(8192)
                var n: Int
                while (input.read(tmp).also { n = it } != -1) buf.write(tmp, 0, n)
                buf.toByteArray()
            }
        } catch (_: Exception) {
            null
        }
    }
}
