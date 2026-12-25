/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.watch

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.cryndal.browser.CrashReporter
import java.util.concurrent.TimeUnit

object WatchScheduler {
    const val PERIODIC_WORK_NAME = "cryndal_watch_periodic"
    private const val PREF_LAST_SCHEDULED_INTERVAL = "watch_last_interval_min"
    private const val PREF_LAST_SCHEDULED_UNMETERED = "watch_last_unmetered"

    fun sync(context: Context) {
        try {
            syncInternal(context)
        } catch (t: Throwable) {
            CrashReporter.record(context, "WatchScheduler.sync", t)
        }
    }

    private fun syncInternal(context: Context) {
        val enabledMonitors = WatchStore.init(context).filter { it.enabled }
        val wm = try {
            WorkManager.getInstance(context.applicationContext)
        } catch (t: Throwable) {
            CrashReporter.record(context, "WatchScheduler.getInstance", t)
            return
        }

        if (enabledMonitors.isEmpty()) {
            try {
                wm.cancelUniqueWork(PERIODIC_WORK_NAME)
                saveSchedulePrefs(context, 0, false)
            } catch (t: Throwable) {
                CrashReporter.record(context, "WatchScheduler.cancel", t)
            }
            return
        }

        val minIntervalMin = enabledMonitors.minOf { it.intervalMinutes }.coerceIn(15, 1440).toLong()
        val allRequireUnmetered = enabledMonitors.all { it.requireUnmetered }
        val networkType = if (allRequireUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED

        val p = context.applicationContext.getSharedPreferences("cryndal_watch_sched", Context.MODE_PRIVATE)
        val prevInterval = p.getLong(PREF_LAST_SCHEDULED_INTERVAL, 0L)
        val prevUnmetered = p.getBoolean(PREF_LAST_SCHEDULED_UNMETERED, false)

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .setRequiresBatteryNotLow(true)
            .build()

        val flexMin = (minIntervalMin / 3L).coerceIn(5L, 60L)
        val request = PeriodicWorkRequestBuilder<WatchWorker>(
            minIntervalMin,
            TimeUnit.MINUTES,
            flexMin,
            TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .addTag(PERIODIC_WORK_NAME)
            .build()

        val policy = if (prevInterval != minIntervalMin || prevUnmetered != allRequireUnmetered) {
            ExistingPeriodicWorkPolicy.UPDATE
        } else {
            ExistingPeriodicWorkPolicy.KEEP
        }
        try {
            wm.enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, policy, request)
            saveSchedulePrefs(context, minIntervalMin, allRequireUnmetered)
        } catch (t: Throwable) {
            CrashReporter.record(context, "WatchScheduler.enqueue", t)
        }
    }

    private fun saveSchedulePrefs(context: Context, intervalMin: Long, unmetered: Boolean) {
        context.applicationContext
            .getSharedPreferences("cryndal_watch_sched", Context.MODE_PRIVATE)
            .edit()
            .putLong(PREF_LAST_SCHEDULED_INTERVAL, intervalMin)
            .putBoolean(PREF_LAST_SCHEDULED_UNMETERED, unmetered)
            .apply()
    }
}
