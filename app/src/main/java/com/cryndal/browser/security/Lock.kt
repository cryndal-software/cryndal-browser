/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import com.cryndal.browser.core.Lang

object Lock {
    const val REQ_CONFIRM = 8801

    @Suppress("DEPRECATION")
    fun hasLock(context: Context): Boolean {
        return try {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            if (Build.VERSION.SDK_INT >= 23) {
                km?.isDeviceSecure == true
            } else {
                km?.isKeyguardSecure == true
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun run(
        activity: Activity,
        onLegacyConfirm: (Intent) -> Unit,
        onOk: () -> Unit,
        onCancel: () -> Unit
    ) {
        if (activity.isFinishing) return
        if (!hasLock(activity)) {
            onOk()
            return
        }
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                prompt(activity, onLegacyConfirm, onOk, onCancel)
                return
            } catch (_: Throwable) {
            }
        }
        confirm(activity, onLegacyConfirm, onOk)
    }

    @Suppress("DEPRECATION")
    private fun prompt(
        activity: Activity,
        onLegacyConfirm: (Intent) -> Unit,
        onOk: () -> Unit,
        onCancel: () -> Unit
    ) {
        if (Build.VERSION.SDK_INT < 28) {
            confirm(activity, onLegacyConfirm, onOk)
            return
        }
        val b = BiometricPrompt.Builder(activity)
            .setTitle(Lang.t("পাসওয়ার্ড দেখুন"))
            .setSubtitle(Lang.t("ফোনের লক দিয়ে যাচাই করুন"))
        if (Build.VERSION.SDK_INT >= 30) {
            b.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else if (Build.VERSION.SDK_INT >= 29) {
            b.setDeviceCredentialAllowed(true)
        } else {
            confirm(activity, onLegacyConfirm, onOk)
            return
        }

        var done = false
        val cb = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                if (done) return
                done = true
                activity.runOnUiThread(onOk)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                if (done) return
                done = true
                if (errorCode == 11 || errorCode == 12 || errorCode == 7 || errorCode == 9) {
                    activity.runOnUiThread {
                        if (!activity.isFinishing) confirm(activity, onLegacyConfirm, onOk)
                    }
                    return
                }
                activity.runOnUiThread(onCancel)
            }
        }
        b.build().authenticate(CancellationSignal(), activity.mainExecutor, cb)
    }

    @Suppress("DEPRECATION")
    private fun confirm(
        activity: Activity,
        onLegacyConfirm: (Intent) -> Unit,
        onOk: () -> Unit
    ) {
        val intent = try {
            val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            km?.createConfirmDeviceCredentialIntent(
                Lang.t("পাসওয়ার্ড দেখুন"),
                Lang.t("ফোনের লক দিয়ে যাচাই করুন")
            )
        } catch (_: Throwable) {
            null
        }
        if (intent == null) {
            onOk()
            return
        }
        try {
            onLegacyConfirm(intent)
        } catch (_: Throwable) {
            onOk()
        }
    }
}
