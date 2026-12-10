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

package com.cryndal.browser.core

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

object BrowserRole {

    fun isDefault(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                rm != null &&
                    rm.isRoleAvailable(RoleManager.ROLE_BROWSER) &&
                    rm.isRoleHeld(RoleManager.ROLE_BROWSER)
            } else {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))
                val ri = context.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
                ri?.activityInfo != null && context.packageName == ri.activityInfo.packageName
            }
        } catch (_: Exception) {
            false
        }
    }

    fun requestIntent(context: Context): Intent? {
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = context.getSystemService(Context.ROLE_SERVICE) as? RoleManager
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                    return rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
                }
            }
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            )
        } catch (_: Exception) {
            null
        }
    }
}
