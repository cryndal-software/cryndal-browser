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

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import com.cryndal.browser.core.Trace
import org.json.JSONArray
import org.json.JSONTokener
import java.lang.ref.WeakReference

object Pot {
    const val UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private val lock = Object()
    private val cache = HashMap<String, List<Array<String>>?>()
    private val busy = HashSet<String>()

    @Volatile
    private var pageUa: String = UA

    @Volatile
    private var activityRef: WeakReference<Activity>? = null

    fun setHostActivity(activity: Activity?) {
        activityRef = if (activity == null) null else WeakReference(activity)
    }

    fun ua(): String = pageUa

    fun warm(activity: Activity?, id: String?) {
        val act = activity ?: activityRef?.get() ?: return
        if (id == null || id.length != 11) return
        synchronized(lock) {
            if (cache.containsKey(id) || busy.contains(id)) return
            busy.add(id)
        }
        act.runOnUiThread {
            if (act.isFinishing || act.isDestroyed) {
                put(id, null)
                return@runOnUiThread
            }
            load(act, id)
        }
    }

    fun waitLink(activity: Activity?, id: String?, itag: Int, millis: Long): String? {
        if (id == null || id.length != 11 || itag <= 0) return null
        warm(activity, id)
        val end = System.currentTimeMillis() + millis
        var rows: List<Array<String>>?
        synchronized(lock) {
            while (!cache.containsKey(id) && System.currentTimeMillis() < end) {
                try {
                    val waitMs = (end - System.currentTimeMillis()).coerceIn(200L, 2000L)
                    lock.wait(waitMs)
                } catch (_: InterruptedException) {
                    return null
                }
            }
            rows = cache[id]
        }
        if (rows == null) return null
        for (r in rows) {
            if ((r[1].toIntOrNull() ?: 0) != itag) continue
            if (r[0].isNotEmpty()) return r[0]
        }
        return null
    }

    private fun put(id: String, rows: List<Array<String>>?) {
        synchronized(lock) {
            cache[id] = rows
            busy.remove(id)
            lock.notifyAll()
        }
    }

    private fun load(act: Activity, id: String) {
        val web = WebView(act)
        val ui = Handler(Looper.getMainLooper())
        val started = System.currentTimeMillis()
        val done = booleanArrayOf(false)
        val urls = arrayOf(
            "https://m.youtube.com/watch?v=$id",
            "https://www.youtube.com/embed/$id?autoplay=1",
            "https://www.youtube.com/watch?v=$id"
        )
        val windows = longArrayOf(15000, 15000, 15000)
        val which = intArrayOf(0)
        val attemptStart = longArrayOf(started)

        val finish = Runnable {
            ui.removeCallbacksAndMessages(null)
            try { web.stopLoading() } catch (_: Exception) {}
            try { web.loadUrl("about:blank") } catch (_: Exception) {}
            try { (web.parent as? ViewGroup)?.removeView(web) } catch (_: Exception) {}
            try { web.destroy() } catch (_: Exception) {}
        }

        lateinit var poll: Runnable
        poll = Runnable {
            if (done[0]) return@Runnable
            val now = System.currentTimeMillis()
            if (now - started > 42000) {
                Trace.w("pot", "gave up, no links")
                done[0] = true
                finish.run()
                put(id, null)
                return@Runnable
            }
            if (now - attemptStart[0] > windows[which[0]] && which[0] < urls.size - 1) {
                which[0]++
                Trace.w("pot", "no links yet, trying ${urls[which[0]]}")
                attemptStart[0] = now
                try { web.loadUrl(urls[which[0]]) } catch (_: Exception) {}
                ui.postDelayed(poll, 6000)
                return@Runnable
            }
            val js = "(function(){try{" +
                "var p=window.ytInitialPlayerResponse;" +
                "var m=document.getElementById('movie_player');" +
                "if((!p||!p.streamingData)&&m&&m.getPlayerResponse){try{p=m.getPlayerResponse();}catch(e){}}" +
                "if(!p||!p.streamingData)return '';" +
                "var o=[],af=p.streamingData.adaptiveFormats||[],fm=p.streamingData.formats||[],i,f;" +
                "var all=af.concat(fm);" +
                "for(i=0;i<all.length;i++){f=all[i];" +
                "if(!f||!f.url)continue;" +
                "o.push([f.url.replace(/&amp;/g,'&'),String(f.itag||'')," +
                "(f.mimeType||'').indexOf('audio/')==0?'1':'0']);}" +
                "if(!o.length)return '';" +
                "return JSON.stringify(o);" +
                "}catch(e){return '';}})()"
            web.evaluateJavascript(js) { value ->
                if (done[0]) return@evaluateJavascript
                val rows = parse(value)
                if (rows.isNullOrEmpty()) {
                    ui.postDelayed(poll, 900)
                    return@evaluateJavascript
                }
                Trace.w("pot", "links ${rows.size} from ${web.url}")
                done[0] = true
                try {
                    val uaNow = web.settings.userAgentString
                    if (!uaNow.isNullOrEmpty()) pageUa = uaNow
                } catch (_: Exception) {}
                put(id, rows)
                finish.run()
            }
        }

        Trace.w("pot", "loading ${urls[0]}")
        try {
            web.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                loadsImagesAutomatically = false
                blockNetworkImage = true
                userAgentString = UA
                mediaPlaybackRequiresUserGesture = false
            }
            web.visibility = View.INVISIBLE
            web.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    Trace.w("pot", "page finished $url")
                    ui.postDelayed(poll, 800)
                }

                @Suppress("DEPRECATION")
                override fun onReceivedError(
                    view: WebView?,
                    errorCode: Int,
                    description: String?,
                    failingUrl: String?
                ) {
                    Trace.w("pot", "page error $errorCode $description $failingUrl")
                }

                @SuppressLint("NewApi")
                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    Trace.w("pot", "render process gone")
                    if (!done[0]) {
                        done[0] = true
                        put(id, null)
                    }
                    finish.run()
                    return true
                }
            }
            web.layout(0, 0, 1, 1)
            web.measure(
                View.MeasureSpec.makeMeasureSpec(1, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1, View.MeasureSpec.EXACTLY)
            )
            act.addContentView(web, ViewGroup.LayoutParams(1, 1))
            web.loadUrl(urls[0])
            ui.postDelayed(poll, 5000)
            ui.postDelayed({
                if (done[0]) return@postDelayed
                done[0] = true
                finish.run()
                put(id, null)
            }, 44000)
        } catch (_: Exception) {
            put(id, null)
        }
    }

    private fun parse(value: String?): List<Array<String>>? {
        if (value == null) return null
        return try {
            val s = JSONTokener(value).nextValue() as? String ?: return null
            if (s.length < 3) return null
            val arr = JSONArray(s)
            val rows = mutableListOf<Array<String>>()
            for (i in 0 until arr.length()) {
                val f = arr.optJSONArray(i) ?: continue
                if (f.length() < 2) continue
                val url = f.optString(0, "")
                if (url.isEmpty()) continue
                rows.add(arrayOf(url, f.optString(1, "0"), f.optString(2, "0")))
            }
            rows
        } catch (_: Exception) {
            null
        }
    }
}
