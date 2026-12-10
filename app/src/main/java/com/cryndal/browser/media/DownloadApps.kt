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

package com.cryndal.browser.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Locale

object DownloadApps {

    data class App(val pkg: String, val label: String)

    fun list(context: Context, url: String, mime: String?): List<App> {
        val out = mutableListOf<App>()
        val m = if (mime.isNullOrEmpty()) "*/*" else mime
        add(context, out, url, m)
        if (m != "*/*") add(context, out, url, "*/*")
        return out
    }

    private fun add(context: Context, out: MutableList<App>, url: String, mime: String) {
        try {
            val probe = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(url), mime)
            }
            val found = context.packageManager.queryIntentActivities(probe, 0)
            for (ri in found) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || isBrowser(pkg)) continue
                if (out.any { it.pkg == pkg }) continue
                val label = ri.loadLabel(context.packageManager)?.toString() ?: pkg
                out.add(App(pkg, label))
            }
        } catch (_: Exception) {
        }
    }

    fun label(context: Context, pkg: String): String {
        return try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    fun open(context: Context, pkg: String, url: String, mime: String?): Boolean {
        return try {
            val i = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(url), if (mime.isNullOrEmpty()) "*/*" else mime)
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(i)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isBrowser(pkg: String): Boolean {
        val p = pkg.lowercase(Locale.US)
        return p.contains("browser") || p.contains("chrome") || p.contains("firefox") ||
            p.contains("opera") || p.contains("brave") || p.contains("vivaldi") ||
            p.contains("duckduckgo") || p.contains("microsoft.emmx") ||
            p.contains("yandex") || p.contains("ucmobile") || p.contains("quark") ||
            p.contains("webview")
    }
}
