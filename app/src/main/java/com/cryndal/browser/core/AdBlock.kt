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

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.Locale

object AdBlock {
    private const val ASSET = "adblock.txt"
    private val lock = Any()

    @Volatile
    private var domains: Set<String>? = null

    @Volatile
    private var loaded = false

    fun init(context: Context?) {
        if (loaded || context == null) return
        synchronized(lock) {
            if (loaded) return
            val set = HashSet<String>(8192)
            try {
                BufferedReader(
                    InputStreamReader(context.assets.open(ASSET), StandardCharsets.UTF_8)
                ).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        val host = line?.trim().orEmpty()
                        if (host.isEmpty() || host[0] == '#') continue
                        set.add(host.lowercase(Locale.US))
                    }
                }
            } catch (_: Exception) {
            }
            domains = set
            loaded = true
        }
    }

    fun isBlocked(host: String?): Boolean {
        val set = domains ?: return false
        if (host == null) return false
        var h = host.trim().lowercase(Locale.US)
        if (h.endsWith(".")) h = h.dropLast(1)
        if (h.isEmpty()) return false
        if (set.contains(h)) return true
        var dot = h.indexOf('.')
        var step = 0
        while (dot >= 0 && step < 5) {
            h = h.substring(dot + 1)
            if (h.isEmpty()) return false
            if (set.contains(h)) return true
            dot = h.indexOf('.')
            step++
        }
        return false
    }

    fun size(): Int = domains?.size ?: 0
}
