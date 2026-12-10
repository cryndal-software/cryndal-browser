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

package com.skyble.tube.plugin;

import android.content.Context;
import android.content.Intent;

/**
 * ডাউনলোড শেষ হলে ব্রাউজারকে খবর দেয়, যাতে ফাইলটা ব্রাউজারের ডাউনলোড
 * তালিকাতেও দেখা যায়। ব্রাউজার না থাকলে চুপচাপ কিছুই হয় না।
 */
final class Bridge {

    static final String ACTION = "com.skyble.browser.DOWNLOAD_DONE";
    private static final String BROWSER = "com.skyble.browser";

    private Bridge() { }

    static void post(Context ctx, String name, Object uri, String mime, long size) {
        if (ctx == null) return;
        try {
            Intent i = new Intent(ACTION);
            i.setPackage(BROWSER);
            i.putExtra("name", name == null ? "video.mp4" : name);
            i.putExtra("uri", uri == null ? "" : uri.toString());
            i.putExtra("mime", mime == null || mime.length() == 0 ? "video/mp4" : mime);
            i.putExtra("size", size);
            ctx.sendBroadcast(i);
        } catch (Exception ignored) { }
    }
}
