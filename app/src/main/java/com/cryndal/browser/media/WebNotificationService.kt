/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.media

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.PrefsStore

class WebNotificationService : Service() {

    companion object {
        const val ACTION_START_OR_SYNC = "com.cryndal.browser.action.START_OR_SYNC_WEB_NOTIF"
        const val ACTION_STOP = "com.cryndal.browser.action.STOP_WEB_NOTIF"
        const val EXTRA_SITE_COUNT = "extra_site_count"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context, siteCount: Int = 1) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, WebNotificationService::class.java).apply {
                action = ACTION_START_OR_SYNC
                putExtra(EXTRA_SITE_COUNT, siteCount.coerceAtLeast(1))
            }
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (_: Throwable) {
                try {
                    appCtx.startService(intent)
                } catch (_: Throwable) {
                }
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            if (!isRunning) return
            val intent = Intent(appCtx, WebNotificationService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                appCtx.startService(intent)
            } catch (_: Throwable) {
            }
        }

        fun sync(context: Context, activeCount: Int) {
            val appCtx = context.applicationContext
            if (activeCount > 0) {
                start(appCtx, activeCount)
            } else if (isRunning) {
                stop(appCtx)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Lang.init(this, PrefsStore.prefs(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Lang.init(this, PrefsStore.prefs(this))
        val action = intent?.action
        if (action == ACTION_STOP || action == Notify.ACTION_STOP_WEB_BG_SERVICE) {
            stopServiceCleanly()
            return START_NOT_STICKY
        }

        val siteCount = intent?.getIntExtra(EXTRA_SITE_COUNT, 1) ?: 1
        if (siteCount <= 0) {
            stopServiceCleanly()
            return START_NOT_STICKY
        }

        val notification = Notify.buildWebBgNotification(this, siteCount)
        promoteForeground(notification)
        isRunning = true
        return START_STICKY
    }

    private fun stopServiceCleanly() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
            try {
                @Suppress("DEPRECATION")
                stopForeground(true)
            } catch (_: Throwable) {
            }
        }
        isRunning = false
        stopSelf()
    }

    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
    }

    private fun promoteForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= 29) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, Notify.WEB_BG_SERVICE_ID, notification, type)
        } catch (_: Throwable) {
            try {
                startForeground(Notify.WEB_BG_SERVICE_ID, notification)
            } catch (_: Throwable) {
            }
        }
    }
}
