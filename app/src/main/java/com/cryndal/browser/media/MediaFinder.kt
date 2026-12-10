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

import com.cryndal.browser.core.Lang
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale

data class MediaCandidate(
    val url: String,
    val kind: String,
    val label: String,
    val sizeText: String
)

object MediaFinder {
    const val JS = """(function(){
  try {
    var out = [];
    var seen = {};
    function skip(u){ return !u || /^blob:|^data:|^about:|^javascript:/i.test(u); }
    function baseName(u){ try { var x = new URL(u, location.href); var p = x.pathname; var i = p.lastIndexOf('/'); return i >= 0 ? p.slice(i + 1) : p; } catch (e) { return ''; } }
    function extOf(u){ try { var x = new URL(u, location.href); var p = x.pathname.toLowerCase(); var i = p.lastIndexOf('.'); return i >= 0 ? p.slice(i) : ''; } catch (e) { return ''; } }
    var exts = ['.mp4','.m4v','.webm','.mkv','.mp3','.m4a','.aac','.ogg','.wav','.m3u8','.mpd','.pdf','.zip','.apk'];
    function isExt(u){ return exts.indexOf(extOf(u)) >= 0; }
    function add(u, k, l, s){
      if (!u) return;
      try { u = new URL(u, location.href).href; } catch (e) {}
      if (skip(u)) return;
      if (seen[u]) return;
      if (out.length >= 40) return;
      seen[u] = true;
      l = String(l == null ? '' : l).replace(/[\r\n]+/g, ' ').trim();
      if (l.length > 70) l = l.slice(0, 70);
      var n = Number(s); if (!isFinite(n) || n < 0) n = 0;
      out.push({u: String(u), k: String(k), l: l, s: n});
    }
    try {
      var medias = document.querySelectorAll('video,audio');
      for (var i = 0; i < medias.length; i++) {
        var el = medias[i];
        var kind = (el.tagName || '').toLowerCase() === 'audio' ? 'audio' : 'video';
        var label = el.getAttribute('title') || el.getAttribute('aria-label') || '';
        if (!label) { var poster = el.getAttribute('poster'); if (poster) label = baseName(poster); }
        if (!label) label = (el.tagName || '').toLowerCase();
        var srcs = [];
        if (el.currentSrc) srcs.push(el.currentSrc);
        if (el.src) srcs.push(el.src);
        var sources = el.querySelectorAll ? el.querySelectorAll('source') : [];
        for (var j = 0; j < sources.length; j++) { if (sources[j].src) srcs.push(sources[j].src); }
        for (var j = 0; j < srcs.length; j++) add(srcs[j], kind, label, 0);
      }
    } catch (e) {}
    try {
      var as = document.querySelectorAll('a[href]');
      for (var i = 0; i < as.length; i++) {
        var a = as[i];
        var href = a.getAttribute('href');
        if (!href) continue;
        var u;
        try { u = new URL(href, location.href).href; } catch (e) { continue; }
        if (!isExt(u)) continue;
        var e = extOf(u);
        var k = (e === '.m3u8' || e === '.mpd') ? 'stream' : 'file';
        var txt = (a.textContent || '').trim();
        var label = txt || baseName(u);
        add(u, k, label, 0);
      }
    } catch (e) {}
    try {
      var entries = performance.getEntriesByType('resource');
      var perf = [];
      for (var i = 0; i < entries.length; i++) {
        var en = entries[i];
        var name = en.name;
        if (!name || !isExt(name)) continue;
        var size = en.transferSize || en.encodedBodySize || 0;
        if (!(size > 0)) continue;
        perf.push({name: name, size: size});
      }
      perf.sort(function(a, b){ return b.size - a.size; });
      for (var i = 0; i < perf.length; i++) {
        var e = extOf(perf[i].name);
        var k;
        if (['.mp4','.m4v','.webm','.mkv'].indexOf(e) >= 0) k = 'video';
        else if (['.mp3','.m4a','.aac','.ogg','.wav'].indexOf(e) >= 0) k = 'audio';
        else if (e === '.m3u8' || e === '.mpd') k = 'stream';
        else k = 'file';
        var u;
        try { u = new URL(perf[i].name, location.href).href; } catch (e2) { u = perf[i].name; }
        add(u, k, baseName(u), perf[i].size);
      }
    } catch (e) {}
    return JSON.stringify(out);
  } catch (e) { return '[]'; }
})();"""

    fun parse(jsResult: String?): List<MediaCandidate> {
        val out = mutableListOf<MediaCandidate>()
        try {
            val text = jsResult?.trim().orEmpty()
            if (text.isEmpty() || text == "null") return out
            val first = JSONTokener(text).nextValue()
            val json = when (first) {
                is String -> first
                JSONObject.NULL -> return out
                else -> text
            }
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val u = o.optString("u", "")
                val k = o.optString("k", "")
                val l = o.optString("l", "")
                val sz = o.optLong("s", 0L)
                if (u.length > 2000) continue
                if (!u.startsWith("http://") && !u.startsWith("https://")) continue
                out.add(MediaCandidate(u, k, l, if (sz > 0) humanSize(sz) else ""))
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return out
    }

    fun titleFor(kind: String?, label: String?): String {
        val trimmed = label?.trim().orEmpty()
        if (trimmed.isNotEmpty()) return trimmed
        return when (kind?.lowercase(Locale.US).orEmpty()) {
            "video" -> Lang.t("ভিডিও")
            "audio" -> Lang.t("অডিও")
            "stream" -> Lang.t("স্ট্রিম")
            else -> Lang.t("ফাইল")
        }
    }

    private fun humanSize(bytes: Long): String {
        if (bytes <= 0) return ""
        if (bytes < 1024) return "$bytes B"
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
        return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
    }
}
