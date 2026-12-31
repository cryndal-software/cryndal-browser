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
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.widget.Toast
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.core.ProxyManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.net.URL
import java.net.URLConnection
import java.net.URLDecoder
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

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
    val etaText: String,
    val waitingForNetwork: Boolean = false
)

data class DownloadCompletedEvent(
    val name: String,
    val uri: Uri?,
    val mime: String,
    val selfUpdate: Boolean
)

object Downloader {
    class Task(
        name: String,
        mime: String?,
        val url: String = "",
        val id: String = UUID.randomUUID().toString()
    ) {
        @Volatile var name: String = name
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
        @Volatile var waitingForNetwork: Boolean = false
        @Volatile var retryNow: Boolean = false
        @Volatile var phase: String = Lang.t("সংযোগ হচ্ছে…")
        internal val waitSignal = Object()

        internal fun wake() {
            synchronized(waitSignal) {
                waitSignal.notifyAll()
            }
        }

        fun percent(): Int = if (total <= 0) 0 else ((done * 100L) / total).toInt().coerceIn(0, 100)

        fun etaText(): String {
            if (paused || waitingForNetwork || total <= 0L || speed <= 0L || done >= total) return ""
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
            etaText = etaText(),
            waitingForNetwork = waitingForNetwork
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
                it.waitingForNetwork = false
                it.speed = 0L
                it.phase = Lang.t("বিরতি দেওয়া হয়েছে")
                it.wake()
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
                it.waitingForNetwork = false
                it.retryNow = true
                it.phase = Lang.t("পুনরায় সংযোগ হচ্ছে…")
                it.wake()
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
                it.waitingForNetwork = false
                it.wake()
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
        val effectiveUrl = normalizeGitHubRawUrl(url).ifEmpty { url }
        val hasCustomName = !customFileName.isNullOrBlank()
        val resolvedName = customFileName?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { sanitizeFileName(it) }
            ?: fileName(effectiveUrl, contentDisposition, mime)
        val task = Task(resolvedName, mime, if (isIncognito) "" else effectiveUrl)
        task.total = if (len > 0) len else 0L
        task.selfUpdate = isAppUpdate(effectiveUrl, task.name)
        addTask(task)
        DownloadService.start(appCtx)
        Notify.start(appCtx, task)

        Thread {
            runDownload(appCtx, effectiveUrl, ua, task, referer, isIncognito, cookieOverride, hasCustomName)
        }.start()
    }

    @Suppress("DEPRECATION")
    internal fun isNetworkAvailable(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val net = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(net) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                cm.activeNetworkInfo?.isConnected == true
            }
        } catch (_: Exception) {
            true
        }
    }

    private fun waitForNetworkOrRetry(ctx: Context, task: Task, backoffMs: Long) {
        if (task.stop || task.paused) return
        val startedOffline = !isNetworkAvailable(ctx)
        task.waitingForNetwork = true
        task.retryNow = false
        task.speed = 0L
        task.phase = Lang.t("নেটওয়ার্কের অপেক্ষায়…")
        publishSnapshots()
        Notify.tick(ctx, task)

        val cm = try {
            ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        } catch (_: Exception) {
            null
        }
        val networkReturned = AtomicBoolean(false)
        val callback = if (cm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    networkReturned.set(true)
                    task.wake()
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    if (networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                        networkReturned.set(true)
                        task.wake()
                    }
                }
            }
        } else {
            null
        }

        if (cm != null && callback != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                val req = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(req, callback)
            } catch (_: Exception) {
            }
        }

        try {
            val deadline = if (startedOffline) Long.MAX_VALUE else System.currentTimeMillis() + backoffMs.coerceAtLeast(500L)
            while (!task.stop && !task.paused && !task.retryNow) {
                if (startedOffline && (networkReturned.get() || isNetworkAvailable(ctx))) {
                    break
                }
                val remaining = if (startedOffline) {
                    15_000L
                } else {
                    deadline - System.currentTimeMillis()
                }
                if (!startedOffline && remaining <= 0L) break
                synchronized(task.waitSignal) {
                    if (!task.stop && !task.paused && !task.retryNow &&
                        !(startedOffline && networkReturned.get())
                    ) {
                        try {
                            task.waitSignal.wait(remaining.coerceIn(100L, 15_000L))
                        } catch (_: InterruptedException) {
                        }
                    }
                }
            }
        } finally {
            if (cm != null && callback != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                try {
                    cm.unregisterNetworkCallback(callback)
                } catch (_: Exception) {
                }
            }
            task.waitingForNetwork = false
            task.retryNow = false
            if (!task.stop && !task.paused) {
                task.phase = Lang.t("পুনরায় সংযোগ হচ্ছে…")
                publishSnapshots()
                Notify.tick(ctx, task)
            }
        }
    }

    private fun isTransientHttpStatus(code: Int): Boolean {
        return code == 408 || code == 429 || code == 500 || code == 502 || code == 503 || code == 504
    }

    private fun parseRetryAfterMs(header: String?): Long? {
        val secs = header?.trim()?.toLongOrNull() ?: return null
        if (secs <= 0L) return null
        return (secs * 1000L).coerceAtMost(30_000L)
    }

    internal fun parseContentRangeStart(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val m = Regex("^\\s*bytes\\s+(\\d+)-\\d+/(?:\\d+|\\*)\\s*$", RegexOption.IGNORE_CASE).find(header)
            ?: return null
        return m.groupValues[1].toLongOrNull()
    }

    internal fun parseContentRangeTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val m = Regex("^\\s*bytes\\s+(?:\\d+-\\d+|\\*)/(\\d+)\\s*$", RegexOption.IGNORE_CASE).find(header)
            ?: return null
        return m.groupValues[1].toLongOrNull()
    }

    @Suppress("DEPRECATION")
    private fun runDownload(
        ctx: Context,
        url: String,
        ua: String?,
        task: Task,
        referer: String?,
        isIncognito: Boolean,
        cookieOverride: String?,
        hasCustomName: Boolean = false
    ) {
        var publicUri: Uri? = null
        var file: File? = null
        var fail: String? = null
        var backoffAttempt = 0
        var effectiveMime = task.mime

        while (!task.stop) {
            while (task.paused && !task.stop) {
                synchronized(task.waitSignal) {
                    if (task.paused && !task.stop) {
                        try { task.waitSignal.wait(500L) } catch (_: InterruptedException) {}
                    }
                }
            }
            if (task.stop) break

            if (!isNetworkAvailable(ctx)) {
                waitForNetworkOrRetry(ctx, task, 2000L)
                continue
            }

            val resumeFrom = task.done
            var cn: URLConnection? = null
            var pausedMidStream = false
            var completed = false
            var currentUrl = url
            var activeCode = -1
            var activeProto = ""
            var invalidScheme = false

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
                        invalidScheme = true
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
                    val javaProxy = ProxyManager.toJavaProxy(currentUrl)
                    val nextConn = (parsed.openConnection(javaProxy) as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 20000
                        readTimeout = 30000
                        setRequestProperty("User-Agent", effectiveUa)
                        if (javaProxy != Proxy.NO_PROXY) {
                            ProxyManager.proxyAuthHeaderFor(currentUrl)?.let { auth ->
                                setRequestProperty("Proxy-Authorization", auth)
                            }
                        }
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
                if (invalidScheme) {
                    fail = Lang.t("নেটওয়ার্ক সমস্যা, ফাইলটা নামানো যায়নি")
                    break
                }
                if (cn == null) {
                    val delayMs = (1500L shl backoffAttempt.coerceAtMost(3)).coerceAtMost(15_000L)
                    backoffAttempt++
                    waitForNetworkOrRetry(ctx, task, delayMs)
                    continue
                }
                if (!isFtp && code == 416 && resumeFrom > 0L) {
                    val rangeTotal = parseContentRangeTotal(cn.getHeaderField("Content-Range"))
                    if (rangeTotal != null && rangeTotal > 0L && resumeFrom >= rangeTotal) {
                        task.total = rangeTotal
                        completed = true
                        break
                    }
                    task.done = 0L
                    backoffAttempt++
                    continue
                }
                if (!isFtp && isTransientHttpStatus(code)) {
                    val retryAfter = parseRetryAfterMs(cn.getHeaderField("Retry-After"))
                    val delayMs = retryAfter ?: (1500L shl backoffAttempt.coerceAtMost(3)).coerceAtMost(15_000L)
                    backoffAttempt++
                    waitForNetworkOrRetry(ctx, task, delayMs)
                    continue
                }
                if (!isFtp && code !in 200..299) {
                    fail = if (code > 0) "${Lang.t("সার্ভার ফাইলটা দিচ্ছে না (")}$code)" else Lang.t("নেটওয়ার্ক সমস্যা, ফাইলটা নামানো যায়নি")
                    break
                }

                var appendMode = false
                if (!isFtp && resumeFrom > 0L && code == 206) {
                    val contentRange = cn.getHeaderField("Content-Range")
                    val rangeStart = parseContentRangeStart(contentRange)
                    val rangeTotal = parseContentRangeTotal(contentRange)
                    when {
                        rangeStart == null || rangeStart == resumeFrom -> {
                            appendMode = true
                            if (rangeTotal != null && rangeTotal > 0L) {
                                task.total = rangeTotal
                            }
                        }
                        rangeStart == 0L -> {
                            appendMode = false
                            task.done = 0L
                            if (rangeTotal != null && rangeTotal > 0L) {
                                task.total = rangeTotal
                            }
                        }
                        else -> {
                            task.done = 0L
                            backoffAttempt++
                            continue
                        }
                    }
                } else if (resumeFrom > 0L && (code == 200 || isFtp)) {
                    // Server rejected Range; restart cleanly and overwrite existing target
                    appendMode = false
                    task.done = 0L
                }

                if (!isFtp) {
                    cn.getHeaderField("Content-Length")?.trim()?.toLongOrNull()?.let { parsed ->
                        if (parsed > 0) {
                            if (!appendMode) {
                                task.total = parsed
                            } else if (task.total <= 0L) {
                                task.total = resumeFrom + parsed
                            }
                        }
                    }
                    val respMime = cn.getHeaderField("Content-Type")
                    if (effectiveMime.isBlank() && !respMime.isNullOrBlank()) {
                        effectiveMime = respMime.substringBefore(';').trim()
                    }
                }

                if (publicUri == null && file == null) {
                    if (!isFtp && !hasCustomName) {
                        val respCd = cn.getHeaderField("Content-Disposition")
                        if (!respCd.isNullOrBlank()) {
                            val candidateName = fileName(currentUrl, respCd, effectiveMime.ifBlank { null })
                            val currentHasExt = '.' in task.name
                            val candidateHasExt = '.' in candidateName
                            if (task.name == "download" || (!currentHasExt && candidateHasExt)) {
                                task.name = candidateName
                                publishSnapshots()
                            }
                        }
                    }
                    if (Build.VERSION.SDK_INT >= 29) {
                        publicUri = insertDownloadEntry(ctx, task.name, effectiveMime)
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
                    if (appendMode) {
                        ctx.contentResolver.openOutputStream(activePublicUri, "wa")
                    } else {
                        try {
                            ctx.contentResolver.openOutputStream(activePublicUri, "wt")
                        } catch (_: IllegalArgumentException) {
                            ctx.contentResolver.openOutputStream(activePublicUri, "w")
                        }
                    }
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
                        task.waitingForNetwork = false
                        task.phase = Lang.t("চলছে")
                        Notify.tick(ctx, task)
                        publishSnapshots()
                        while (!task.stop && !task.paused) {
                            val n = input.read(buf)
                            if (n < 0) {
                                if (task.total > 0L && task.done < task.total && !task.paused && !task.stop) {
                                    throw IOException("Premature EOF at ${task.done}/${task.total}")
                                }
                                completed = true
                                break
                            }
                            if (n == 0) continue
                            o.write(buf, 0, n)
                            task.done += n
                            backoffAttempt = 0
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
                if (completed || task.stop) {
                    break
                }
                if (!pausedMidStream) {
                    break
                }
            } catch (_: IOException) {
                if (task.stop) break
                if (task.paused) continue
                val delayMs = (1500L shl backoffAttempt.coerceAtMost(3)).coerceAtMost(15_000L)
                backoffAttempt++
                waitForNetworkOrRetry(ctx, task, delayMs)
            } catch (_: Exception) {
                if (task.stop) break
                if (task.paused) continue
                if (!isNetworkAvailable(ctx)) {
                    val delayMs = (1500L shl backoffAttempt.coerceAtMost(3)).coerceAtMost(15_000L)
                    backoffAttempt++
                    waitForNetworkOrRetry(ctx, task, delayMs)
                    continue
                }
                fail = Lang.t("নেটওয়ার্ক সমস্যা, ফাইলটা নামানো যায়নি")
                break
            } finally {
                try { (cn as? HttpURLConnection)?.disconnect() } catch (_: Exception) {}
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

        val recordMime = effectiveMime.ifBlank { task.mime }
        val record = publicUri ?: file?.let { Uri.fromFile(it) }
        if (!isIncognito) {
            PrefsStore.addDownloadRecord(
                context = ctx,
                name = task.name,
                uri = record?.toString().orEmpty(),
                mime = recordMime,
                size = task.done,
                sourceUrl = task.url
            )
        }
        removeTask(task)
        Notify.done(ctx, task, record, recordMime)
        emitCompleted(task.name, record, recordMime, task.selfUpdate)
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

    private val extensionlessCodeNames = setOf(
        "makefile", "dockerfile", "containerfile", "gemfile", "rakefile",
        "procfile", "brewfile", "vagrantfile", "jenkinsfile", "caddyfile",
        "justfile", "license", "licence", "authors", "notice", "codeowners",
        "gradlew", "mvnw"
    )

    private val codeFileExtensions = setOf(
        "kt", "kts", "java", "py", "pyw", "pyi", "js", "mjs", "cjs", "jsx",
        "ts", "mts", "cts", "tsx", "c", "h", "cc", "cpp", "cxx", "hpp", "hh",
        "hxx", "cs", "fs", "fsx", "vb", "go", "rs", "rb", "erb", "php", "phtml",
        "swift", "m", "mm", "scala", "sc", "groovy", "gradle", "clj", "cljs",
        "cljc", "edn", "ex", "exs", "erl", "hrl", "hs", "lhs", "ml", "mli",
        "lua", "pl", "pm", "r", "rmd", "jl", "dart", "zig", "nim", "v", "sv",
        "vhdl", "vhd", "asm", "s", "sql", "graphql", "gql", "proto", "thrift",
        "avsc", "sh", "bash", "zsh", "fish", "ksh", "ps1", "psm1", "psd1",
        "bat", "cmd", "awk", "sed", "vim", "el", "lisp", "scm", "rkt", "pro",
        "sol", "vy", "move", "cairo", "html", "htm", "xhtml", "xml", "xsl",
        "xslt", "xsd", "svg", "css", "scss", "sass", "less", "styl", "vue",
        "svelte", "astro", "json", "jsonc", "json5", "jsonl", "ndjson", "yaml",
        "yml", "toml", "ini", "cfg", "conf", "properties", "env", "lock", "sum",
        "mod", "md", "markdown", "mdx", "rst", "adoc", "asciidoc", "tex", "bib",
        "csv", "tsv", "diff", "patch", "cmake", "mk", "ninja", "bazel", "bzl",
        "tf", "tfvars", "hcl", "nix", "dhall", "glsl", "hlsl", "wgsl", "metal",
        "shader", "plist", "xcconfig", "pbxproj", "manifest", "csproj", "fsproj",
        "vbproj", "sln", "pom", "ipynb", "gitignore", "gitattributes", "editorconfig"
    )

    internal fun isExtensionlessCodeFileName(name: String): Boolean {
        val base = name.trim().lowercase(Locale.US)
        return base in extensionlessCodeNames
    }

    internal fun isCodeOrConfigFileName(name: String): Boolean {
        val base = name.trim().lowercase(Locale.US)
        if (base.isEmpty()) return false
        if (base in extensionlessCodeNames) return true
        val dot = base.lastIndexOf('.')
        if (dot >= 0 && dot < base.lastIndex) {
            val ext = base.substring(dot + 1)
            if (ext in codeFileExtensions) return true
        }
        return false
    }

    internal fun resolveMediaStoreMime(displayName: String, rawMime: String?): String {
        val normalized = normalizeMimeForMediaStore(rawMime)
        if (normalized == "application/octet-stream") return normalized
        if (isCodeOrConfigFileName(displayName)) {
            val lowerName = displayName.trim().lowercase(Locale.US)
            if (lowerName in extensionlessCodeNames) {
                return "application/octet-stream"
            }
            val dot = lowerName.lastIndexOf('.')
            val ext = if (dot >= 0 && dot < lowerName.lastIndex) lowerName.substring(dot + 1) else ""
            val mapped = try {
                if (ext.isNotEmpty()) MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.lowercase(Locale.US) else null
            } catch (_: Exception) {
                null
            }
            // Prevent Android MediaStore from renaming code files (e.g. App.kt -> App.kt.txt)
            // when GitHub or a server responds with text/plain or text/html.
            if (normalized == "text/plain" && ext != "txt") {
                return "application/octet-stream"
            }
            if (normalized == "text/html" && ext != "html" && ext != "htm") {
                return "application/octet-stream"
            }
            if (mapped == null || mapped != normalized) {
                return "application/octet-stream"
            }
        }
        return normalized
    }

    internal fun normalizeGitHubRawUrl(url: String?): String {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val parsed = try {
            URI(raw)
        } catch (_: Exception) {
            return raw
        }
        val scheme = parsed.scheme?.lowercase(Locale.US).orEmpty()
        val host = parsed.host?.lowercase(Locale.US).orEmpty()
        if ((scheme != "https" && scheme != "http") || (host != "github.com" && host != "www.github.com")) {
            return raw
        }
        val rawPath = parsed.rawPath.orEmpty()
        val segments = rawPath.split('/').filter { it.isNotEmpty() }
        if (segments.size < 5) return raw
        val mode = segments[2].lowercase(Locale.US)
        if (mode != "blob" && mode != "raw") return raw
        val owner = segments[0]
        val repo = segments[1]
        val tail = segments.subList(3, segments.size).joinToString("/")
        val rawQuery = parsed.rawQuery?.takeIf { it.isNotBlank() }?.let { q ->
            val filtered = q.split('&')
                .filter { part ->
                    val lower = part.lowercase(Locale.US)
                    lower != "raw=true" && lower != "raw=1" && lower != "plain=1"
                }
            if (filtered.isNotEmpty()) "?${filtered.joinToString("&")}" else ""
        }.orEmpty()
        return "https://raw.githubusercontent.com/$owner/$repo/$tail$rawQuery"
    }

    private fun insertDownloadEntry(ctx: Context, displayName: String, mime: String?): Uri? {
        val downloadsUri = Uri.parse("content://media/external/downloads")
        val primaryMime = resolveMediaStoreMime(displayName, mime)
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
                val normalizedUrl = normalizeGitHubRawUrl(url).ifEmpty { url }
                name = Uri.parse(normalizedUrl).lastPathSegment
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
        if ('.' !in out && !isExtensionlessCodeFileName(out)) {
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
