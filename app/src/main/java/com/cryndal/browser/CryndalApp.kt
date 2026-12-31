/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * The MPL-2.0 also grants the rights of the GNU GPL, LGPL and AGPL
 * licences under its Secondary Licences terms. Distributed as is,
 * without warranty of any kind. Cryndal Software, the Cryndal name and
 * the Cryndal logo are trademarks of Cryndal Software.
 */

package com.cryndal.browser

import android.app.Application
import android.content.Context
import android.util.Log
import android.webkit.WebView
import androidx.work.Configuration
import com.cryndal.browser.core.AdBlock
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.core.ProxyManager
import com.cryndal.browser.core.Trace
import com.cryndal.browser.security.Backup
import com.cryndal.browser.security.CryndalShield
import com.cryndal.browser.security.FormFillStore
import com.cryndal.browser.vault.KnowledgeVaultStore
import com.cryndal.browser.watch.WatchScheduler
import com.cryndal.browser.watch.WatchStore
import com.cryndal.browser.webapps.WebAppStore

class CryndalApp : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setMinimumLoggingLevel(if (BuildConfig.DEBUG) Log.DEBUG else Log.ERROR)
            .build()

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
        runSafe("attachBaseContext") { CrashReporter.install(this) }
    }

    override fun onCreate() {
        super.onCreate()
        runSafe("installCrashReporter") { CrashReporter.install(this) }
        runSafe("WebViewDebug") { WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG) }
        runSafe("Backup.applyPendingWebViewRestore") { Backup.applyPendingWebViewRestore(this) }
        runSafe("Trace.init") { Trace.init(this) }
        runSafe("Lang.init") { Lang.init(this, PrefsStore.prefs(this)) }
        runSafe("ProxyManager.init") { ProxyManager.init(this) }
        Thread {
            runSafe("AdBlock.init") { AdBlock.init(this) }
            runSafe("CryndalShield.init") { CryndalShield.init(this) }
            runSafe("FormFillStore.init") { FormFillStore.init(this) }
            runSafe("WebAppStore.init") { WebAppStore.init(this) }
            runSafe("WatchStore.init") { WatchStore.init(this) }
            runSafe("KnowledgeVaultStore.init") { KnowledgeVaultStore.init(this) }
            runSafe("WatchScheduler.sync") { WatchScheduler.sync(this) }
        }.start()
    }

    private fun runSafe(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            CrashReporter.record(this, "CryndalApp.$tag", t)
        }
    }
}
