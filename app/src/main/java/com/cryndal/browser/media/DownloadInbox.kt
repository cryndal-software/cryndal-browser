/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.media

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.cryndal.browser.core.ApkProvider
import com.cryndal.browser.core.PrefsStore
import java.io.File
import java.util.Locale

class DownloadInbox : BroadcastReceiver() {

    companion object {
        const val ACTION_DOWNLOAD_DONE = "com.cryndal.browser.DOWNLOAD_DONE"
        const val PERMISSION_POST_DOWNLOAD = "com.cryndal.browser.permission.POST_DOWNLOAD"

        private const val MAX_URI_LENGTH = 2048
        private const val MAX_NAME_LENGTH = 255
        private const val MAX_MIME_LENGTH = 128
        private const val MAX_SIZE_BYTES = 100L * 1024L * 1024L * 1024L // 100 GiB
        private val MIME_REGEX = Regex("^[a-z0-9!#\$&^_.+-]+/[a-z0-9!#\$&^_.+-]+$")
        private val CONTENT_AUTHORITY_REGEX = Regex("^[a-zA-Z0-9._:-]+$")

        private fun hasControlChars(value: String): Boolean {
            for (ch in value) {
                if (ch.code < 0x20 || ch.code == 0x7F) return true
            }
            return false
        }

        internal fun validateUri(context: Context, rawUri: String?): String? {
            if (rawUri.isNullOrBlank() || rawUri.length > MAX_URI_LENGTH) return null
            val trimmed = rawUri.trim()
            if (hasControlChars(trimmed)) return null

            val parsed = try {
                Uri.parse(trimmed)
            } catch (_: Exception) {
                return null
            }
            val scheme = parsed.scheme?.lowercase(Locale.ROOT) ?: return null
            return when (scheme) {
                "content" -> {
                    val colonSlashSlash = trimmed.indexOf("://")
                    if (colonSlashSlash < 0) return null
                    val afterScheme = trimmed.substring(colonSlashSlash + 3)
                    val endIdx = afterScheme.indexOfFirst { it == '/' || it == '?' || it == '#' }
                    val rawAuthority = if (endIdx >= 0) afterScheme.substring(0, endIdx) else afterScheme
                    if (rawAuthority.isEmpty() || !CONTENT_AUTHORITY_REGEX.matches(rawAuthority)) {
                        return null
                    }
                    val authority = parsed.authority?.trim().orEmpty()
                    if (authority.isEmpty() ||
                        !authority.equals(rawAuthority, ignoreCase = false) ||
                        hasControlChars(authority)
                    ) {
                        return null
                    }
                    // Block references to our internal ApkProvider authority.
                    if (authority.equals(ApkProvider.AUTHORITY, ignoreCase = true)) {
                        return null
                    }
                    trimmed
                }
                "file" -> {
                    val rawPath = parsed.path ?: return null
                    if (rawPath.isBlank() || hasControlChars(rawPath) || rawPath.contains('\u0000')) {
                        return null
                    }
                    val lowered = trimmed.lowercase(Locale.ROOT)
                    if (lowered.contains("/../") || lowered.endsWith("/..") ||
                        lowered.contains("%2e%2e") || lowered.contains("%2f..") || lowered.contains("..%2f")
                    ) {
                        return null
                    }
                    val canonical = try {
                        File(rawPath).canonicalPath
                    } catch (_: Exception) {
                        return null
                    }
                    if (isInsidePrivateAppStorage(context, canonical)) {
                        return null
                    }
                    trimmed
                }
                else -> null
            }
        }

        @SuppressLint("SdCardPath")
        private fun isInsidePrivateAppStorage(context: Context, canonicalPath: String): Boolean {
            val pkg = context.packageName
            val privateRoots = buildList {
                context.applicationInfo?.dataDir?.let { add(it) }
                context.filesDir?.path?.let { add(it) }
                context.cacheDir?.path?.let { add(it) }
                add("/data/data/$pkg")
            }
            for (root in privateRoots) {
                val canonicalRoot = try {
                    File(root).canonicalPath
                } catch (_: Exception) {
                    root
                }
                if (canonicalPath == canonicalRoot || canonicalPath.startsWith("$canonicalRoot/")) {
                    return true
                }
            }
            // Also block multi-user private data dirs (/data/user/<id>/<pkg>).
            if (Regex("^/data/user/\\d+/${Regex.escape(pkg)}(/|$)").containsMatchIn(canonicalPath)) {
                return true
            }
            return false
        }

        internal fun sanitizeName(rawName: String?): String {
            if (rawName.isNullOrBlank()) return "video.mp4"
            val cleaned = buildString(rawName.length.coerceAtMost(MAX_NAME_LENGTH)) {
                for (ch in rawName) {
                    if (ch.code >= 0x20 && ch.code != 0x7F) append(ch)
                }
            }
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .trim()
                .take(MAX_NAME_LENGTH)
            if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") return "video.mp4"
            return cleaned
        }

        internal fun sanitizeMime(rawMime: String?): String {
            if (rawMime.isNullOrBlank()) return "video/mp4"
            val normalized = rawMime.trim().lowercase(Locale.ROOT)
            if (normalized.length > MAX_MIME_LENGTH || !MIME_REGEX.matches(normalized)) {
                return "application/octet-stream"
            }
            return normalized
        }

        internal fun isValidSize(size: Long): Boolean {
            return size in 0L..MAX_SIZE_BYTES
        }
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        if (intent.action != ACTION_DOWNLOAD_DONE) return

        val safeUri = validateUri(context, intent.getStringExtra("uri")) ?: return
        val size = intent.getLongExtra("size", 0L)
        if (!isValidSize(size)) return

        val name = sanitizeName(intent.getStringExtra("name"))
        val mime = sanitizeMime(intent.getStringExtra("mime"))
        PrefsStore.addDownloadRecord(context, name, safeUri, mime, size)
    }
}
