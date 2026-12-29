/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.widget.Toast
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.PrefsStore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.net.URLDecoder
import java.util.Collections
import java.util.Locale
import java.util.UUID

data class ActiveDownloadSnapshot(
    val id: String,
    val name: String,
    val mime: String,
    val url: String,
    val total: Long,
    val done: Long,
    val speed: Long,
    val phase: String,
    val percent: Int,
    val isPaused: Boolean,
    val etaText: String
)

data class DownloadCompletedEvent(
    val name: String,
    val uri: Uri?,
    val mime: String,
    val selfUpdate: Boolean
)

object Downloader {
    class Task(
        val name: String,
        mime: String?,
        val url: String = "",
        val id: String = UUID.randomUUID().toString()
    ) {
        val mime: String = mime ?: ""
        @Volatile var total: Long = 0L
        @Volatile var done: Long = 0L
        @Volatile var speed: Long = 0L
        @Volatile var notified: Int = -1
        @Volatile var notifiedPhase: String = ""
        @Volatile var notifiedPaused: Boolean = false
        @Volatile var selfUpdate: Boolean = false
        @Volatile var stop: Boolean = false
        @Volatile var paused: Boolean = false
        @Volatile var phase: String = Lang.t("সংযোগ হচ্ছে…")

        fun percent(): Int = if (total <= 0) 0 else ((done * 100L) / total).toInt().coerceIn(0, 100)

        fun etaText(): String {
            if (paused || total <= 0L || speed <= 0L || done >= total) return ""
            val secs = ((total - done) / speed).coerceAtLeast(1L)
            return when {
                secs < 60L -> "${secs}s ${Lang.t("বাকি ")}"
                secs < 3600L -> "${secs / 60L}m ${secs % 60L}s"
                else -> "${secs / 3600L}h ${(secs % 3600L) / 60L}m"
            }.trim()
        }

        fun snapshot() = ActiveDownloadSnapshot(
            id = id,
            name = name,
            mime = mime,
            url = url,
            total = total,
            done = done,
            speed = speed,
            phase = phase,
            percent = percent(),
            isPaused = paused,
            etaText = etaText()
        )
    }

    private val activeList = Collections.synchronizedList(mutableListOf<Task>())
    private val _activeFlow = MutableStateFlow<List<ActiveDownloadSnapshot>>(emptyList())
    val activeFlow: StateFlow<List<ActiveDownloadSnapshot>> = _activeFlow.asStateFlow()

    private val _completedEvents = MutableSharedFlow<DownloadCompletedEvent>(extraBufferCapacity = 8)
    val completedEvents: SharedFlow<DownloadCompletedEvent> = _completedEvents.asSharedFlow()

    fun activeCount(): Int = activeList.size

    fun primaryTask(): Task? = synchronized(activeList) { activeList.firstOrNull() }

    fun publishSnapshots() {
        synchronized(activeList) {
            _activeFlow.value = activeList.map { it.snapshot() }
        }
    }

    fun pause(context: Context, id: String) {
        var target: Task? = null
        synchronized(activeList) {
            target = activeList.firstOrNull { it.id == id }
            target?.let {
                it.paused = true
                it.speed = 0L
                it.phase = Lang.t("বিরতি দেওয়া হয়েছে")
            }
        }
        publishSnapshots()
        target?.let { Notify.tick(context.applicationContext, it) }
    }

    fun resume(context: Context, id: String) {
        var target: Task? = null
        synchronized(activeList) {
            target = activeList.firstOrNull { it.id == id }
            target?.let {
                it.paused = false
                it.phase = Lang.t("সংযোগ হচ্ছে…")
            }
        }
        publishSnapshots()
        target?.let { Notify.tick(context.applicationContext, it) }
    }

    fun togglePause(context: Context, id: String) {
        val pausedNow = synchronized(activeList) {
            activeList.firstOrNull { it.id == id }?.paused
        } ?: return
        if (pausedNow) resume(context, id) else pause(context, id)
    }

    fun cancel(id: String) {
        synchronized(activeList) {
            activeList.firstOrNull { it.id == id }?.let {
                it.stop = true
                it.paused = false
            }
        }
        publishSnapshots()
    }

    fun cancel(context: Context, id: String) {
        cancel(id)
        val primary = primaryTask()
        if (primary != null) {
            Notify.postProgress(context.applicationContext, primary)
        } else {
            Notify.cancel(context.applicationContext)
        }
    }

    fun addTask(task: Task) {
        activeList.add(task)
        publishSnapshots()
    }

    fun removeTask(task: Task) {
        activeList.remove(task)
        publishSnapshots()
    }

    fun emitCompleted(name: String, uri: Uri?, mime: String, selfUpdate: Boolean) {
        _completedEvents.tryEmit(DownloadCompletedEvent(name, uri, mime, selfUpdate))
    }

    fun sizeText(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
    }

    @Suppress("DEPRECATION")
    fun publishFile(context: Context, src: File, name: String, mime: String?): Uri? {
        var publicUri: Uri? = null
        var file: File? = null
        val safeName = sanitizeFileName(name)
        val safeMime = normalizeMimeForMediaStore(mime)
        if (Build.VERSION.SDK_INT >= 29) {
            publicUri = insertDownloadEntry(context, safeName, safeMime) ?: return null
        } else {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            val dirPrefix = dir.canonicalPath + File.separator
            var candidate = File(dir, safeName)
            var n = 1
            while (candidate.exists()) {
                candidate = File(dir, numbered(safeName, n++))
            }
            if (!candidate.canonicalPath.startsWith(dirPrefix)) {
                return null
            }
            file = candidate
        }
        val out: OutputStream = if (publicUri != null) {
            context.contentResolver.openOutputStream(publicUri)
                ?: run {
                    deleteTarget(context, publicUri, null)
                    return null
                }
        } else {
            FileOutputStream(file)
        }
        try {
            FileInputStream(src).use { input ->
                out.use { o ->
                    val buf = ByteArray(65536)
                    var read: Int
                    while (input.read(buf).also { read = it } > 0) o.write(buf, 0, read)
                }
            }
        } catch (t: Throwable) {
            deleteTarget(context, publicUri, file)
            throw t
        }
        if (publicUri != null) {
            val done = ContentValues().apply { put("is_pending", 0) }
            context.contentResolver.update(publicUri, done, null, null)
            return publicUri
        }
        return file?.let { Uri.fromFile(it) }
    }

    fun saveDataUrl(
        context: Context,
        dataUrl: String,
        suggestedName: String?,
        fallbackMime: String?,
        isIncognito: Boolean = false
    ) {
        val appCtx = context.applicationContext
        Lang.init(appCtx, PrefsStore.prefs(appCtx))
        Thread {
            try {
                val comma = dataUrl.indexOf(',')
                if (comma < 0) return@Thread
                val header = dataUrl.substring(5, comma)
                val payload = dataUrl.substring(comma + 1)
                val isBase64 = ";base64" in header.lowercase(Locale.US)
                val parsedMime = normalizeMimeForMediaStore(
                    header.substringBefore(';').trim().ifEmpty { fallbackMime }
                )
                val bytes = if (isBase64) {
                    android.util.Base64.decode(payload, android.util.Base64.DEFAULT)
                } else {
                    URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
                }
                val rawName = suggestedName?.takeIf { it.isNotBlank() }
                    ?: fileName("download", null, parsedMime)
                val name = sanitizeFileName(rawName)
                val temp = File(appCtx.cacheDir, "dl_blob_${System.currentTimeMillis()}.tmp")
                val uri = try {
                    FileOutputStream(temp).use { it.write(bytes) }
                    publishFile(appCtx, temp, name, parsedMime)
                } finally {
                    temp.delete()
                }
                if (uri == null) {
                    toast(appCtx, Lang.t("ফোনে ফাইল রাখার জায়গা পাওয়া যায়নি"))
                    return@Thread
                }
                if (!isIncognito) {
                    PrefsStore.addDownloadRecord(
                        context = appCtx,
                        name = name,
                        uri = uri.toString(),
                        mime = parsedMime,
                        size = bytes.size.toLong(),
                        sourceUrl = ""
                    )
                }
                emitCompleted(name, uri, parsedMime, false)
            } catch (_: Exception) {
                toast(appCtx, Lang.t("নেটওয়ার্ক সমস্যা, ফাইলটা নামানো যায়নি"))
            }
        }.start()
    }

    fun start(
        context: Context,
        url: String,
        ua: String?,
        contentDisposition: String?,
        mime: String?,
        len: Long,
        referer: String? = null,
        isIncognito: Boolean = false,
        cookieOverride: String? = null,
        customFileName: String? = null
    ) {
        val appCtx = context.applicationContext
        Lang.init(appCtx, PrefsStore.prefs(appCtx))
        val resolvedName = customFileName?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { sanitizeFileName(it) }
            ?: fileName(url, contentDisposition, mime)
        val task = Task(resolvedName, mime, if (isIncognito) "" else url)
        task.total = if (len > 0) len else 0L
        task.selfUpdate = isAppUpdate(url, task.name)
        addTask(task)
        DownloadService.start(appCtx)
        Notify.start(appCtx, task)

        Thread {
            runDownload(appCtx, url, ua, task, referer, isIncognito, cookieOverride)
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun runDownload(
        ctx: Context,
        url: String,
        ua: String?,
        task: Task,
        referer: String?,
        isIncognito: Boolean,
        cookieOverride: String?
    ) {
        var publicUri: Uri? = null
        var file: File? = null
        var fail: String? = null

        try {
            while (!task.stop) {
                while (task.paused && !task.stop) {
                    try { Thread.sleep(250) } catch (_: Exception) {}
                }
                if (task.stop) break

                val resumeFrom = task.done
                var cn: URLConnection? = null
                var pausedMidStream = false
                var currentUrl = url
                var activeCode = -1
                var activeProto = ""
                try {
                    val effectiveUa = if (ua.isNullOrEmpty()) {
                        "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Chrome/122 Mobile Safari/537.36"
                    } else {
                        ua
                    }
                    for (hop in 0..8) {
                        val parsed = try { URL(currentUrl) } catch (_: Exception) { null }
                        val proto = parsed?.protocol?.lowercase(Locale.US).orEmpty()
                        activeProto = proto
                        if (parsed == null || (proto != "http" && proto != "https" && proto != "ftp" && proto != "ftps")) {
                            cn = null
                            break
                        }
                        if (proto == "ftp" || proto == "ftps") {
                            val nextConn = parsed.openConnection().apply {
                                connectTimeout = 20000
                                readTimeout = 30000
                            }
                            cn = nextConn
                            activeCode = 200
                            val clen = try { nextConn.contentLengthLong } catch (_: Exception) { -1L }
                            if (clen > 0) {
                                task.total = clen
                            }
                            break
                        }
                        val nextConn = (parsed.openConnection() as HttpURLConnection).apply {
                            instanceFollowRedirects = false
                            connectTimeout = 20000
                            readTimeout = 30000
                            setRequestProperty("User-Agent", effectiveUa)
                            val cookie = if (isIncognito) {
                                if (hop == 0) cookieOverride.orEmpty() else ""
                            } else {
                                try {
                                    CookieManager.getInstance().getCookie(currentUrl)
                                } catch (_: Exception) {
                                    null
                                }
                            }
                            if (!cookie.isNullOrEmpty()) setRequestProperty("Cookie", cookie)
                            if (!referer.isNullOrEmpty() && hop == 0) setRequestProperty("Referer", referer)
                            setRequestProperty("Accept", "*/*")
                            if (resumeFrom > 0L) {
                                setRequestProperty("Range", "bytes=$resumeFrom-")
                            }
                        }
                        cn = nextConn
                        val respCode = nextConn.responseCode
                        if (respCode in 300..399) {
                            val loc = nextConn.getHeaderField("Location")
                            nextConn.disconnect()
                            cn = null
                            if (loc.isNullOrBlank()) break
                            val nextParsed = try { URL(parsed, loc) } catch (_: Exception) { null } ?: break
                            val nextProto = nextParsed.protocol.lowercase(Locale.US)
                            if (nextProto != "http" && nextProto != "https") break
                            if (proto == "https" && nextProto == "http") break
                            currentUrl = nextParsed.toString()
                            continue
                        }
                        activeCode = respCode
                        break
                    }

                    val code = activeCode
                    val isFtp = activeProto == "ftp" || activeProto == "ftps"
                    if (cn == null || (!isFtp && code !in 200..299)) {
                        fail = if (code > 0) "${Lang.t("সার্ভার ফাইলটা দিচ্ছে না (")}$code)" else Lang.t("নেটওয়ার্ক সমস্যা, ফাইলটা নামানো যায়নি")
                        break
                    }

                    val appendMode = !isFtp && resumeFrom > 0L && code == 206
                    if (resumeFrom > 0L && code == 200) {
                        // Server rejected Range; restart cleanly into existing target
                        task.done = 0L
                    }

                    if (!isFtp) {
                        cn.getHeaderField("Content-Length")?.trim()?.toLongOrNull()?.let { parsed ->
                            if (parsed > 0) {
                                task.total = if (appendMode) resumeFrom + parsed else parsed
                            }
                        }
                    }

                    if (publicUri == null && file == null) {
                        if (Build.VERSION.SDK_INT >= 29) {
                            publicUri = insertDownloadEntry(ctx, task.name, task.mime)
                            if (publicUri == null) {
                                fail = Lang.t("ফোনে ফাইল রাখার জায়গা পাওয়া যায়নি")
                                break
                            }
                        } else {
                            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                            if (!dir.exists()) dir.mkdirs()
                            val dirPrefix = dir.canonicalPath + File.separator
                            val safeTaskName = sanitizeFileName(task.name)
                            var candidate = File(dir, safeTaskName)
                            var n = 1
                            while (candidate.exists()) candidate = File(dir, numbered(safeTaskName, n++))
                            if (!candidate.canonicalPath.startsWith(dirPrefix)) {
                                fail = Lang.t("ফোনে ফাইল রাখার জায়গা পাওয়া যায়নি")
                                break
                            }
                            file = candidate
                        }
                    }

                    val activePublicUri = publicUri
                    val out: OutputStream? = if (activePublicUri != null) {
                        val mode = if (appendMode) "wa" else "w"
                        ctx.contentResolver.openOutputStream(activePublicUri, mode)
                    } else {
                        FileOutputStream(file, appendMode)
                    }
                    if (out == null) {
                        fail = Lang.t("ফাইল লেখা যাচ্ছে না")
                        break
                    }

                    out.use { o ->
                        cn.inputStream.use { input ->
                            val buf = ByteArray(32768)
                            var lastTime = System.currentTimeMillis()
                            var lastBytes = task.done
                            task.phase = Lang.t("চলছে")
                            Notify.tick(ctx, task)
                            publishSnapshots()
                            while (!task.stop && !task.paused) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                o.write(buf, 0, n)
                                task.done += n
                                val now = System.currentTimeMillis()
                                if (now - lastTime >= 350) {
                                    task.speed = (task.done - lastBytes) * 1000L / (now - lastTime).coerceAtLeast(1)
                                    lastBytes = task.done
                                    lastTime = now
                                    Notify.tick(ctx, task)
                                    publishSnapshots()
                                }
                            }
                            o.flush()
                            if (task.paused && !task.stop) {
                                pausedMidStream = true
                            }
                        }
                    }
                    if (!pausedMidStream) {
                        break
                    }
                } finally {
                    try { (cn as? HttpURLConnection)?.disconnect() } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {
            if (!task.stop) {
                fail = Lang.t("নেটওয়ার্ক সমস্যা, ফাইলটা নামানো যায়নি")
            }
        }

        if (task.stop) {
            removeTask(task)
            deleteTarget(ctx, publicUri, file)
            Notify.cancel(ctx)
            toast(ctx, Lang.t("ডাউনলোড বাতিল হয়েছে"))
            return
        }

        if (fail != null) {
            removeTask(task)
            deleteTarget(ctx, publicUri, file)
            Notify.fail(ctx, task.name, fail)
            toast(ctx, fail)
            return
        }

        publicUri?.let { targetUri ->
            try {
                val cv = ContentValues().apply { put("is_pending", 0) }
                ctx.contentResolver.update(targetUri, cv, null, null)
            } catch (_: Exception) {}
        }

        val record = publicUri ?: file?.let { Uri.fromFile(it) }
        if (!isIncognito) {
            PrefsStore.addDownloadRecord(
                context = ctx,
                name = task.name,
                uri = record?.toString().orEmpty(),
                mime = task.mime,
                size = task.done,
                sourceUrl = task.url
            )
        }
        removeTask(task)
        Notify.done(ctx, task, record, task.mime)
        emitCompleted(task.name, record, task.mime, task.selfUpdate)
    }

    internal fun isAppUpdate(url: String?, name: String?): Boolean {
        val u = url?.trim()?.lowercase(Locale.US).orEmpty()
        return u.startsWith("https://github.com/cryndal-software/cryndal-browser/") &&
            u.substringBefore('?').substringBefore('#').endsWith(".apk")
    }

    private fun toast(ctx: Context, msg: String) {
        Handler(Looper.getMainLooper()).post {
            try { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() } catch (_: Exception) {}
        }
    }

    private fun deleteTarget(ctx: Context, uri: Uri?, file: File?) {
        try { if (uri != null) ctx.contentResolver.delete(uri, null, null) } catch (_: Exception) {}
        try { file?.delete() } catch (_: Exception) {}
    }

    private fun numbered(name: String, n: Int): String {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) "$name ($n)" else "${name.substring(0, dot)} ($n)${name.substring(dot)}"
    }

    internal fun normalizeMimeForMediaStore(rawMime: String?): String {
        val base = rawMime.orEmpty().substringBefore(';').trim().lowercase(Locale.US)
        if (base.isEmpty()) return "application/octet-stream"
        val slash = base.indexOf('/')
        if (slash <= 0 || slash >= base.lastIndex) return "application/octet-stream"
        val type = base.substring(0, slash)
        val subtype = base.substring(slash + 1)
        val validToken = { s: String ->
            s.all { ch -> ch in 'a'..'z' || ch in '0'..'9' || ch == '.' || ch == '+' || ch == '-' }
        }
        return if (validToken(type) && validToken(subtype)) base else "application/octet-stream"
    }

    private fun insertDownloadEntry(ctx: Context, displayName: String, mime: String?): Uri? {
        val downloadsUri = Uri.parse("content://media/external/downloads")
        val primaryMime = normalizeMimeForMediaStore(mime)
        val candidates = if (primaryMime == "application/octet-stream") {
            listOf(primaryMime)
        } else {
            listOf(primaryMime, "application/octet-stream")
        }
        for (candidateMime in candidates) {
            try {
                val cv = ContentValues().apply {
                    put("_display_name", displayName)
                    put("mime_type", candidateMime)
                    put("relative_path", Environment.DIRECTORY_DOWNLOADS)
                    put("is_pending", 1)
                }
                val inserted = ctx.contentResolver.insert(downloadsUri, cv)
                if (inserted != null) return inserted
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun fileName(url: String?, cd: String?, mime: String?): String {
        var name: String? = null
        try {
            if (cd != null) {
                val lowerCd = cd.lowercase(Locale.US)
                val starIdx = lowerCd.indexOf("filename*=")
                if (starIdx >= 0) {
                    var starVal = cd.substring(starIdx + 10).trim()
                    val sc = starVal.indexOf(';')
                    if (sc > 0) starVal = starVal.substring(0, sc).trim()
                    val quotePair = starVal.indexOf("''")
                    if (quotePair >= 0) {
                        starVal = starVal.substring(quotePair + 2)
                    }
                    starVal = starVal.trim().trim('"')
                    if (starVal.isNotEmpty()) {
                        name = try { URLDecoder.decode(starVal, "UTF-8") } catch (_: Exception) { starVal }
                    }
                }
                if (name.isNullOrEmpty()) {
                    val i = lowerCd.indexOf("filename=")
                    if (i >= 0) {
                        name = cd.substring(i + 9).trim()
                        if (name.startsWith("\"")) {
                            name = name.substring(1)
                            val q = name.indexOf('"')
                            if (q > 0) name = name.substring(0, q)
                        } else {
                            val sc = name.indexOf(';')
                            if (sc > 0) name = name.substring(0, sc).trim()
                        }
                        try { name = URLDecoder.decode(name, "UTF-8") } catch (_: Exception) {}
                    }
                }
            }
            if (name.isNullOrEmpty() && url != null) {
                name = Uri.parse(url).lastPathSegment
            }
        } catch (_: Exception) {}
        return appendMimeExtension(sanitizeFileName(name), mime)
    }

    internal fun sanitizeFileName(raw: String?): String {
        var out = if (raw.isNullOrEmpty()) "download" else raw
        out = out.filter { it.code >= 0x20 && it.code != 0x7F }
            .replace("/", "_")
            .replace("\\", "_")
            .replace("..", "_")
            .trim()
            .trimStart('.')
            .ifEmpty { "download" }
        if (out.length > 90) {
            val dot = out.lastIndexOf('.')
            val ext = if (dot > 0) out.substring(dot) else ""
            out = out.substring(0, 80) + ext
        }
        return out
    }

    private fun appendMimeExtension(name: String, mime: String?): String {
        var out = name
        if ('.' !in out) {
            val m = mime?.lowercase(Locale.US).orEmpty()
            out += when {
                "pdf" in m -> ".pdf"
                "png" in m -> ".png"
                "webp" in m -> ".webp"
                "gif" in m -> ".gif"
                "avif" in m -> ".avif"
                m.startsWith("image/") -> ".jpg"
                m.startsWith("audio/") && "mp4" in m -> ".m4a"
                "aac" in m -> ".aac"
                "ogg" in m -> ".ogg"
                "wav" in m -> ".wav"
                "flac" in m -> ".flac"
                m.startsWith("audio/") -> ".mp3"
                m.startsWith("video/") && "webm" in m -> ".webm"
                m.startsWith("video/") -> ".mp4"
                "zip" in m -> ".zip"
                "android.package-archive" in m -> ".apk"
                else -> ""
            }
        }
        return out
    }
}
