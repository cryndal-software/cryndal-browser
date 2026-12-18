/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.core

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.WebView

/**
 * Helper for managing browser engine mode (built-in WebView vs Chrome Custom Tabs)
 * and inspecting/opening Android's system WebView provider settings.
 */
object WebEngine {
    const val PREF_KEY = "browser_engine"
    const val ENGINE_WEBVIEW = "webview"
    const val ENGINE_CUSTOM_TAB = "custom_tab"

    private const val CHROME_PACKAGE = "com.android.chrome"
    private const val WEBVIEW_PACKAGE = "com.google.android.webview"

    private const val EXTRA_SESSION = "android.support.customtabs.extra.SESSION"
    private const val EXTRA_TOOLBAR_COLOR = "android.support.customtabs.extra.TOOLBAR_COLOR"
    private const val EXTRA_TITLE_VISIBILITY = "android.support.customtabs.extra.TITLE_VISIBILITY"
    private const val EXTRA_ENABLE_URLBAR_HIDING = "android.support.customtabs.extra.ENABLE_URLBAR_HIDING"
    private const val ACTION_WEBVIEW_SETTINGS = "android.settings.WEBVIEW_SETTINGS"

    fun currentMode(prefs: SharedPreferences): String {
        val raw = prefs.getString(PREF_KEY, ENGINE_WEBVIEW)
        return if (raw == ENGINE_CUSTOM_TAB) ENGINE_CUSTOM_TAB else ENGINE_WEBVIEW
    }

    fun isCustomTabMode(prefs: SharedPreferences): Boolean =
        currentMode(prefs) == ENGINE_CUSTOM_TAB

    fun isChromeInstalled(context: Context): Boolean {
        return getPackageInfoCompat(context, CHROME_PACKAGE) != null
    }

    fun currentProviderLabel(context: Context): String {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                WebView.getCurrentWebViewPackage()
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        } ?: getPackageInfoCompat(context, WEBVIEW_PACKAGE)
            ?: getPackageInfoCompat(context, CHROME_PACKAGE)

        if (pkgInfo == null) return "Android WebView"

        val pm = context.packageManager
        val appLabel = try {
            pkgInfo.applicationInfo?.let { pm.getApplicationLabel(it).toString() }
        } catch (_: Throwable) {
            null
        }.orEmpty().ifBlank {
            when (pkgInfo.packageName) {
                CHROME_PACKAGE -> "Google Chrome"
                WEBVIEW_PACKAGE -> "Android System WebView"
                else -> pkgInfo.packageName
            }
        }
        val ver = pkgInfo.versionName?.substringBefore(".")?.takeIf { it.isNotBlank() }
        return if (ver != null) "$appLabel ($ver)" else appLabel
    }

    fun openCustomTab(context: Context, url: String, toolbarColor: Int? = null): Boolean {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        val uri = try {
            Uri.parse(url)
        } catch (_: Throwable) {
            return false
        }
        val chromeInstalled = isChromeInstalled(context)
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtras(Bundle().apply {
                putBinder(EXTRA_SESSION, null)
            })
            putExtra(EXTRA_TITLE_VISIBILITY, 1)
            putExtra(EXTRA_ENABLE_URLBAR_HIDING, true)
            if (toolbarColor != null) {
                putExtra(EXTRA_TOOLBAR_COLOR, toolbarColor)
            }
            if (chromeInstalled) {
                setPackage(CHROME_PACKAGE)
            }
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            if (chromeInstalled) {
                // Retry without explicit package in case Chrome is disabled
                val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtras(Bundle().apply {
                        putBinder(EXTRA_SESSION, null)
                    })
                }
                try {
                    context.startActivity(fallback)
                    true
                } catch (_: Throwable) {
                    false
                }
            } else {
                false
            }
        }
    }

    fun openSystemWebViewSettings(context: Context): Boolean {
        val candidates = listOf(
            Intent(ACTION_WEBVIEW_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        for (intent in candidates) {
            try {
                context.startActivity(intent)
                return true
            } catch (_: Throwable) {
                // Try next fallback
            }
        }
        return false
    }

    @Suppress("DEPRECATION")
    private fun getPackageInfoCompat(context: Context, packageName: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                context.packageManager.getPackageInfo(packageName, 0)
            }
        } catch (_: Throwable) {
            null
        }
    }
}
