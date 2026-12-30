/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.cryndal.browser.MainActivity
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

object Notify {
    private const val CHANNEL = "downloads"
    const val WEB_CHANNEL = "web_sites"
    private const val WEB_BG_CHANNEL = "web_bg_sync"
    private const val WATCH_CHANNEL = "cryndal_watch"
    private const val INTERNAL_PREFS = "cryndal_internal"
    private const val KEY_WEB_NOTIF_TOKEN = "web_notif_token"
    private const val WEB_NOTIF_TOKEN_BYTES = 32
    private const val WEB_NOTIF_TOKEN_HEX_LEN = WEB_NOTIF_TOKEN_BYTES * 2
    const val ID = 7401
    const val WEB_BG_SERVICE_ID = 7402
    const val ACTION_STOP_WEB_BG_SERVICE = "com.cryndal.browser.action.STOP_WEB_BG_SERVICE"
    const val ACTION_OPEN_WEB_NOTIFICATION = "com.cryndal.browser.OPEN_WEB_NOTIFICATION"
    const val EXTRA_WEB_NOTIF_URL = "com.cryndal.browser.EXTRA_WEB_NOTIF_URL"
    const val EXTRA_WEB_NOTIF_TOKEN = "com.cryndal.browser.EXTRA_WEB_NOTIF_TOKEN"
    const val ACTION_OPEN_WATCH_ALERT = "com.cryndal.browser.OPEN_WATCH_ALERT"
    const val EXTRA_WATCH_ID = "com.cryndal.browser.EXTRA_WATCH_ID"
    const val EXTRA_WATCH_TOKEN = "com.cryndal.browser.EXTRA_WATCH_TOKEN"

    private val webNotifIds = ConcurrentHashMap<String, Int>()
    private val untaggedNotifSeq = AtomicInteger(0)
    private val tokenLock = Any()

    private fun webNotifToken(context: Context): String = synchronized(tokenLock) {
        val prefs = context.getSharedPreferences(INTERNAL_PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_WEB_NOTIF_TOKEN, null)
        if (!existing.isNullOrEmpty() && existing.length == WEB_NOTIF_TOKEN_HEX_LEN) {
            return existing
        }
        val bytes = ByteArray(WEB_NOTIF_TOKEN_BYTES)
        SecureRandom().nextBytes(bytes)
        val hexChars = "0123456789abcdef"
        val generated = buildString(WEB_NOTIF_TOKEN_HEX_LEN) {
            for (b in bytes) {
                val v = b.toInt() and 0xFF
                append(hexChars[v ushr 4])
                append(hexChars[v and 0x0F])
            }
        }
        prefs.edit().putString(KEY_WEB_NOTIF_TOKEN, generated).commit()
        generated
    }

    fun isValidWebNotificationIntent(context: Context, intent: Intent?): Boolean {
        if (intent == null || intent.action != ACTION_OPEN_WEB_NOTIFICATION) return false
        val provided = intent.getStringExtra(EXTRA_WEB_NOTIF_TOKEN) ?: return false
        if (provided.length != WEB_NOTIF_TOKEN_HEX_LEN) return false
        val expected = context.getSharedPreferences(INTERNAL_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_WEB_NOTIF_TOKEN, null) ?: return false
        if (expected.length != WEB_NOTIF_TOKEN_HEX_LEN) return false
        return MessageDigest.isEqual(
            provided.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
    }

    fun isValidWatchNotificationIntent(context: Context, intent: Intent?): Boolean {
        if (intent == null || intent.action != ACTION_OPEN_WATCH_ALERT) return false
        val provided = intent.getStringExtra(EXTRA_WATCH_TOKEN) ?: return false
        if (provided.length != WEB_NOTIF_TOKEN_HEX_LEN) return false
        val expected = context.getSharedPreferences(INTERNAL_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_WEB_NOTIF_TOKEN, null) ?: return false
        if (expected.length != WEB_NOTIF_TOKEN_HEX_LEN) return false
        return MessageDigest.isEqual(
            provided.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
    }

    fun hasRuntimePermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return try {
            context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") ==
                PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            true
        }
    }

    fun allowed(context: Context): Boolean {
        if (!hasRuntimePermission(context)) return false
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null && Build.VERSION.SDK_INT >= 24) {
                nm.areNotificationsEnabled()
            } else {
                true
            }
        } catch (_: Exception) {
            true
        }
    }

    fun isWebChannelEnabled(context: Context): Boolean {
        if (!allowed(context)) return false
        return try {
            val nm = webManager(context) ?: return false
            if (Build.VERSION.SDK_INT >= 26) {
                val ch = nm.getNotificationChannel(WEB_CHANNEL)
                ch == null || ch.importance != NotificationManager.IMPORTANCE_NONE
            } else {
                true
            }
        } catch (_: Exception) {
            true
        }
    }

    fun start(context: Context, task: Downloader.Task) {
        postProgress(context, task)
    }

    fun tick(context: Context, task: Downloader.Task) {
        val p = task.percent()
        val phase = task.phase
        val paused = task.paused
        if (p == task.notified && phase == task.notifiedPhase && paused == task.notifiedPaused) return
        task.notified = p
        task.notifiedPhase = phase
        task.notifiedPaused = paused
        postProgress(context, task)
    }

    fun postProgress(context: Context, task: Downloader.Task) {
        if (!allowed(context)) return
        try {
            val nm = manager(context) ?: return
            nm.notify(ID, buildProgressNotification(context, task))
        } catch (_: Exception) {
        }
    }

    fun done(context: Context, task: Downloader.Task, uri: Uri?, mime: String?) {
        finish(context, task.name, Lang.t("ডাউনলোড সম্পন্ন"), uri, mime)
        DownloadService.sync(context, keepNotification = false)
    }

    fun fail(context: Context, name: String, why: String?) {
        val suffix = if (why.isNullOrEmpty()) "" else " · $why"
        finish(context, name, Lang.t("ডাউনলোড হয়নি") + suffix, null, null)
        DownloadService.sync(context, keepNotification = false)
    }

    fun cancel(context: Context) {
        try {
            manager(context)?.cancel(ID)
        } catch (_: Exception) {
        }
        DownloadService.sync(context, keepNotification = false)
    }

    fun postWebNotification(
        context: Context,
        jsId: String,
        originHost: String,
        pageUrl: String,
        title: String,
        body: String,
        tag: String,
        silent: Boolean = false
    ): Boolean {
        if (!isWebChannelEnabled(context)) return false
        return try {
            val nm = webManager(context) ?: return false
            val notifId = if (tag.isNotEmpty()) {
                9000 + (("$originHost|$tag".hashCode() and 0x7FFFFFFF) % 40000)
            } else {
                9000 + ((untaggedNotifSeq.getAndIncrement() and 0x7FFFFFFF) % 40000)
            }
            webNotifIds["$originHost|$jsId"] = notifId

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_WEB_NOTIFICATION
                putExtra(EXTRA_WEB_NOTIF_URL, pageUrl)
                putExtra(EXTRA_WEB_NOTIF_TOKEN, webNotifToken(context))
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
            }
            val pi = PendingIntent.getActivity(
                context,
                notifId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            @Suppress("DEPRECATION")
            val b = if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(context, WEB_CHANNEL)
            } else {
                Notification.Builder(context).setPriority(
                    if (silent) Notification.PRIORITY_LOW else Notification.PRIORITY_HIGH
                )
            }
            val cleanTitle = title.trim().ifEmpty { originHost.ifEmpty { "Cryndal Browser" } }
            val cleanBody = body.trim()
            b.setSmallIcon(R.drawable.ic_notifications)
                .setContentTitle(cleanTitle)
                .setAutoCancel(true)
                .setOnlyAlertOnce(silent)
                .setContentIntent(pi)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
            if (Build.VERSION.SDK_INT < 26 && !silent) {
                b.setDefaults(Notification.DEFAULT_ALL)
            }
            b.setCategory(Notification.CATEGORY_MESSAGE)
            if (originHost.isNotEmpty()) {
                b.setSubText(originHost)
            }
            if (cleanBody.isNotEmpty()) {
                b.setContentText(cleanBody)
                b.setStyle(Notification.BigTextStyle().bigText(cleanBody))
            } else if (originHost.isNotEmpty()) {
                b.setContentText(originHost)
            }
            nm.notify(notifId, b.build())
            true
        } catch (_: Exception) {
            false
        }
    }

    fun cancelWebNotification(context: Context, originHost: String, jsId: String) {
        val notifId = webNotifIds.remove("$originHost|$jsId") ?: return
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(notifId)
        } catch (_: Exception) {
        }
    }

    fun postWatchNotification(
        context: Context,
        monitorId: String,
        title: String,
        host: String,
        summaryText: String
    ): Boolean {
        if (!allowed(context)) return false
        return try {
            val nm = watchManager(context) ?: return false
            val notifId = 50000 + (abs(monitorId.hashCode()) % 30000)
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_WATCH_ALERT
                putExtra(EXTRA_WATCH_ID, monitorId)
                putExtra(EXTRA_WATCH_TOKEN, webNotifToken(context))
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                )
            }
            val pi = PendingIntent.getActivity(
                context,
                notifId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            @Suppress("DEPRECATION")
            val b = if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(context, WATCH_CHANNEL)
            } else {
                Notification.Builder(context).setPriority(Notification.PRIORITY_DEFAULT)
            }
            val cleanTitle = title.trim().ifEmpty { host.ifEmpty { "Cryndal Watch" } }
            val cleanSummary = summaryText.trim().ifEmpty { Lang.t("ওয়েবসাইটে পরিবর্তন পাওয়া গেছে") }
            b.setSmallIcon(R.drawable.ic_watch)
                .setContentTitle(cleanTitle)
                .setContentText(cleanSummary)
                .setStyle(Notification.BigTextStyle().bigText(cleanSummary))
                .setAutoCancel(true)
                .setContentIntent(pi)
            if (host.isNotEmpty()) {
                b.setSubText("Cryndal Watch · $host")
            } else {
                b.setSubText("Cryndal Watch")
            }
            nm.notify(notifId, b.build())
            true
        } catch (_: Exception) {
            false
        }
    }

    fun cancelWatchNotification(context: Context, monitorId: String) {
        val notifId = 50000 + (abs(monitorId.hashCode()) % 30000)
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(notifId)
        } catch (_: Exception) {
        }
    }

    fun buildIdleNotification(context: Context): Notification {
        manager(context)
        return builder(context)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Cryndal Browser")
            .setContentText(Lang.t("ডাউনলোড"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
    }

    @Suppress("DEPRECATION")
    fun buildProgressNotification(context: Context, task: Downloader.Task): Notification {
        manager(context)
        val count = Downloader.activeCount()
        val percent = if (task.total > 0) task.percent() else -1
        val title = if (count > 1) "${task.name} (+${count - 1})" else task.name

        val sizeProgress = if (task.total > 0) {
            "${Downloader.sizeText(task.done)} / ${Downloader.sizeText(task.total)}"
        } else if (task.done > 0) {
            Downloader.sizeText(task.done)
        } else {
            ""
        }
        val isWaiting = task.waitingForNetwork && !task.paused
        val speedPart = if (!task.paused && !isWaiting && task.speed > 0) " · ${Downloader.sizeText(task.speed)}/s" else ""
        val etaPart = if (!task.paused && !isWaiting && task.etaText().isNotEmpty()) " · ${task.etaText()}" else ""

        val content = when {
            task.paused -> buildString {
                append(Lang.t("বিরতি দেওয়া হয়েছে"))
                if (percent >= 0) append(" · $percent%")
                if (sizeProgress.isNotEmpty()) append(" · $sizeProgress")
            }
            isWaiting -> buildString {
                append(Lang.t("নেটওয়ার্কের অপেক্ষায়…"))
                if (percent >= 0) append(" · $percent%")
                if (sizeProgress.isNotEmpty()) append(" · $sizeProgress")
            }
            percent >= 0 -> buildString {
                append("$percent%")
                if (sizeProgress.isNotEmpty()) append(" · $sizeProgress")
                append(speedPart)
                append(etaPart)
            }
            else -> buildString {
                append(task.phase.ifEmpty { Lang.t("চলছে") })
                if (sizeProgress.isNotEmpty()) append(" · $sizeProgress")
                append(speedPart)
            }
        }

        val pauseLabel = if (task.paused) Lang.t("চালিয়ে যান") else Lang.t("বিরতি")
        val pauseIcon = if (task.paused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause
        val pausePi = serviceActionPendingIntent(
            context = context,
            requestCode = 101,
            intent = DownloadService.pauseResumeIntent(context, task.id)
        )
        val cancelPi = serviceActionPendingIntent(
            context = context,
            requestCode = 102,
            intent = DownloadService.cancelIntent(context, task.id)
        )

        return builder(context)
            .setSmallIcon(
                if (task.paused || isWaiting) android.R.drawable.ic_media_pause else android.R.drawable.stat_sys_download
            )
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setProgress(100, percent.coerceAtLeast(0), !task.paused && !isWaiting && percent < 0)
            .setContentIntent(openIntent(context))
            .addAction(pauseIcon, pauseLabel, pausePi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, Lang.t("বাতিল"), cancelPi)
            .build()
    }

    private fun finish(context: Context, name: String, text: String, uri: Uri?, mime: String?) {
        if (!allowed(context)) return
        try {
            val nm = manager(context) ?: return
            if (Downloader.activeCount() == 0) {
                nm.cancel(ID)
            }
            val doneId = 7500 + (abs(name.hashCode()) % 400)
            val b = builder(context)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(name)
                .setContentText(text)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openIntent(context))
            if (uri != null) {
                try {
                    val view = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, if (mime.isNullOrEmpty()) "*/*" else mime)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val pi = PendingIntent.getActivity(
                        context,
                        doneId,
                        view,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    @Suppress("DEPRECATION")
                    b.addAction(android.R.drawable.ic_menu_view, Lang.t("ওপেন"), pi)
                } catch (_: Exception) {
                }
            }
            nm.notify(doneId, b.build())
        } catch (_: Exception) {
        }
    }

    private fun serviceActionPendingIntent(
        context: Context,
        requestCode: Int,
        intent: Intent
    ): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (Build.VERSION.SDK_INT >= 26) {
            PendingIntent.getForegroundService(context, requestCode, intent, flags)
        } else {
            PendingIntent.getService(context, requestCode, intent, flags)
        }
    }

    private fun manager(context: Context): NotificationManager? {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
        return nm
    }

    private fun webManager(context: Context): NotificationManager? {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(
                WEB_CHANNEL,
                Lang.t("ওয়েবসাইট নোটিফিকেশন"),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                setShowBadge(true)
                enableVibration(true)
                enableLights(true)
            }
            nm.createNotificationChannel(ch)
        }
        return nm
    }

    private fun webBgManager(context: Context): NotificationManager? {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(
                WEB_BG_CHANNEL,
                Lang.t("ওয়েবসাইট নোটিফিকেশন সিঙ্ক"),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
                description = "Keeps website notification connections active in background"
            }
            nm.createNotificationChannel(ch)
        }
        return nm
    }

    fun buildWebBgNotification(context: Context, siteCount: Int): Notification {
        webBgManager(context)
        val stopIntent = Intent(context, WebNotificationService::class.java).apply {
            action = ACTION_STOP_WEB_BG_SERVICE
        }
        val stopPi = serviceActionPendingIntent(
            context = context,
            requestCode = 201,
            intent = stopIntent
        )

        val contentText = if (siteCount > 1) {
            "${Lang.t("ওয়েবসাইট নোটিফিকেশন চালু আছে")} ($siteCount)"
        } else {
            Lang.t("ওয়েবসাইট নোটিফিকেশন চালু আছে")
        }

        @Suppress("DEPRECATION")
        val b = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(context, WEB_BG_CHANNEL)
        } else {
            Notification.Builder(context).setPriority(Notification.PRIORITY_LOW)
        }

        return b.setSmallIcon(R.drawable.ic_notifications)
            .setContentTitle("Cryndal Browser")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openIntent(context))
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                Lang.t("বন্ধ করুন"),
                stopPi
            )
            .build()
    }

    private fun watchManager(context: Context): NotificationManager? {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null && Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(
                WATCH_CHANNEL,
                "Cryndal Watch",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when monitored web pages change"
                setShowBadge(true)
            }
            nm.createNotificationChannel(ch)
        }
        return nm
    }

    @Suppress("DEPRECATION")
    private fun builder(context: Context): Notification.Builder {
        return if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(context, CHANNEL)
        } else {
            Notification.Builder(context).setPriority(Notification.PRIORITY_LOW)
        }
    }

    private fun openIntent(context: Context): PendingIntent {
        val i = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return PendingIntent.getActivity(
            context,
            0,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
