/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.core

import android.app.Activity
import android.content.Context
import android.os.Build
import android.view.Display

object RefreshRate {

    fun max(activity: Activity?): Float {
        return try {
            if (activity == null) return 0f
            @Suppress("DEPRECATION")
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display ?: activity.windowManager.defaultDisplay
            } else {
                activity.windowManager.defaultDisplay
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val modes = display?.supportedModes ?: return 0f
                modes.maxOfOrNull { it.refreshRate } ?: 0f
            } else {
                display?.refreshRate ?: 0f
            }
        } catch (_: Throwable) {
            0f
        }
    }

    fun current(activity: Activity?): Float {
        return try {
            if (activity == null) return 0f
            @Suppress("DEPRECATION")
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display ?: activity.windowManager.defaultDisplay
            } else {
                activity.windowManager.defaultDisplay
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                display?.mode?.refreshRate ?: 0f
            } else {
                display?.refreshRate ?: 0f
            }
        } catch (_: Throwable) {
            0f
        }
    }

    fun apply(activity: Activity?) {
        try {
            if (activity == null) return
            val enabled = activity.getSharedPreferences(PrefsStore.PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean("maxrefresh", true)
            if (!enabled) return
            @Suppress("DEPRECATION")
            val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                activity.display ?: activity.windowManager.defaultDisplay
            } else {
                activity.windowManager.defaultDisplay
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val modes = display?.supportedModes ?: return
                if (modes.size < 2) return
                var best: Display.Mode? = null
                var bestRate = 0f
                for (m in modes) {
                    if (m != null && m.refreshRate > bestRate) {
                        bestRate = m.refreshRate
                        best = m
                    }
                }
                if (best == null) return
                val lp = activity.window.attributes
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    lp.preferredRefreshRate = bestRate
                }
                lp.preferredDisplayModeId = best.modeId
                activity.window.attributes = lp
            }
        } catch (_: Throwable) {
        }
    }
}
