/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.watch

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.cryndal.browser.CrashReporter

class WatchWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val singleId = inputData.getString(KEY_SINGLE_MONITOR_ID)?.takeIf { it.isNotBlank() }
        val isManual = inputData.getBoolean(KEY_IS_MANUAL, false)

        return try {
            if (singleId != null) {
                WatchEngine.checkMonitor(applicationContext, singleId, isManual = isManual)
            } else {
                WatchEngine.runDueMonitors(applicationContext, isManual = isManual)
            }
            WatchScheduler.sync(applicationContext)
            Result.success()
        } catch (t: Throwable) {
            CrashReporter.record(applicationContext, "WatchWorker.doWork", t)
            Result.retry()
        }
    }

    companion object {
        const val KEY_SINGLE_MONITOR_ID = "single_monitor_id"
        const val KEY_IS_MANUAL = "is_manual"
    }
}
