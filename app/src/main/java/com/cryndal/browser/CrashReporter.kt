/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

object CrashReporter {
    private const val TAG = "CryndalCrash"
    private const val FILE_NAME = "Cryndal-Browser-crash.txt"
    private const val DIR_NAME = "CryndalBrowser"
    private val handling = AtomicBoolean(false)
    private var installed = false
    @Volatile
    private var appContext: Context? = null

    fun install(context: Context) {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        if (installed) return
        synchronized(this) {
            if (installed) return
            installed = true
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                try {
                    writeReport(ctx, thread, throwable, "Uncaught")
                } catch (_: Throwable) {
                }
                try {
                    previous?.uncaughtException(thread, throwable)
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun record(context: Context?, tag: String, throwable: Throwable) {
        try {
            Log.e(TAG, "$tag: ${throwable.stackTraceToString()}")
        } catch (_: Throwable) {
        }
        try {
            val ctx = context?.applicationContext ?: appContext ?: return
            writeReport(ctx, Thread.currentThread(), throwable, tag)
        } catch (_: Throwable) {
        }
    }

    private fun writeReport(context: Context, thread: Thread, throwable: Throwable, tag: String) {
        if (!handling.compareAndSet(false, true)) return
        try {
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            val body = buildString {
                appendLine("Cryndal Browser crash report")
                appendLine("Time: $time")
                appendLine("Kind: $tag")
                appendLine("Thread: ${thread.name}")
                appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
                appendLine()
                appendLine(Log.getStackTraceString(throwable))
                val cause = throwable.cause
                if (cause != null && cause !== throwable) {
                    appendLine()
                    appendLine("Cause:")
                    appendLine(Log.getStackTraceString(cause))
                }
            }
            try {
                val dir = File(context.filesDir, "crash").apply { mkdirs() }
                File(dir, "last-crash.txt").writeText(body, Charsets.UTF_8)
            } catch (_: Throwable) {
            }
            saveToDownloads(context, body)
        } finally {
            handling.set(false)
        }
    }

    private fun saveToDownloads(context: Context, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, FILE_NAME)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + DIR_NAME)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    return
                }
            }
        } catch (_: Throwable) {
        }
        try {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                DIR_NAME
            )
            if (!dir.exists()) dir.mkdirs()
            File(dir, FILE_NAME).writeBytes(bytes)
        } catch (_: Throwable) {
        }
    }
}
