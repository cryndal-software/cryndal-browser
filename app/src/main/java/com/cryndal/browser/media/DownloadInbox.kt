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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cryndal.browser.core.PrefsStore

class DownloadInbox : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (intent == null || context == null) return
        val name = intent.getStringExtra("name")?.takeIf { it.isNotEmpty() } ?: "video.mp4"
        val uri = intent.getStringExtra("uri") ?: ""
        val mime = intent.getStringExtra("mime")?.takeIf { it.isNotEmpty() } ?: "video/mp4"
        val size = intent.getLongExtra("size", 0L)
        PrefsStore.addDownloadRecord(context, name, uri, mime, size)
    }
}
