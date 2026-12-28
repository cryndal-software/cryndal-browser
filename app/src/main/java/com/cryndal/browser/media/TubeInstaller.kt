/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.media

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.cryndal.browser.BuildConfig
import com.cryndal.browser.security.SystemTls
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.regex.Pattern

object TubeInstaller {
    private const val REPO = "https://github.com/cryndal-software/cryndal-tube"
    private const val RELEASES_LATEST = "$REPO/releases/latest"
    private const val API_LATEST = "https://api.github.com/repos/cryndal-software/cryndal-tube/releases/latest"
    private const val ATOM = "$REPO/releases.atom"
    private const val UA = "CryndalBrowser-TubeInstaller/1.0 (Android)"
    private const val MAX_REDIRECTS = 6
    private const val MIN_APK_BYTES = 50_000L
    internal const val MAX_APK_BYTES = 150L * 1024L * 1024L
    private const val MAX_TEXT_BYTES = 5 * 1024 * 1024
    private val ALLOWED_TUBE_PACKAGES = setOf("com.cryndal.tube", "com.skyble.tube")

    private val TAG_PATTERN = Pattern.compile("releases/tag/([A-Za-z0-9._-]+)")
    private val APK_LINK_PATTERN = Pattern.compile("href=\"([^\"]+\\.apk)\"", Pattern.CASE_INSENSITIVE)

    data class ReleaseInfo(
        val version: String,
        val apkUrl: String
    )

    internal fun isAllowedGitHubHttpsUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val parsed = URL(url.trim())
            if (!parsed.protocol.equals("https", ignoreCase = true)) return false
            if (parsed.userInfo != null) return false
            if (parsed.port != -1 && parsed.port != 443) return false
            val host = parsed.host?.lowercase(Locale.US).orEmpty()
            host == "github.com" ||
                host == "api.github.com" ||
                host.endsWith(".githubusercontent.com")
        } catch (_: Exception) {
            false
        }
    }

    fun resolveLatestRelease(): ReleaseInfo? {
        if (BuildConfig.FDROID) return null
        fromGitHubApi()?.let { return it }
        val tag = tagFromRedirect() ?: tagFromAtom() ?: return null
        val apkUrl = apkFromExpandedAssets(tag) ?: return null
        return ReleaseInfo(
            version = cleanVersion(tag),
            apkUrl = apkUrl
        )
    }

    fun downloadApk(
        context: Context,
        apkUrl: String,
        isCancelled: () -> Boolean,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): File? {
        if (BuildConfig.FDROID) return null
        if (!isAllowedGitHubHttpsUrl(apkUrl)) return null
        val targetFile = File(context.cacheDir, "cryndal-tube-latest.apk")
        val partFile = File(context.cacheDir, "cryndal-tube-latest.apk.part")
        if (partFile.exists()) partFile.delete()

        var cn: HttpURLConnection? = null
        try {
            var currentUrl = apkUrl
            for (hop in 0 until MAX_REDIRECTS) {
                if (isCancelled()) return null
                if (!isAllowedGitHubHttpsUrl(currentUrl)) return null
                cn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    SystemTls.applySystemOnlyTrust(this)
                    connectTimeout = 12_000
                    readTimeout = 25_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", UA)
                    setRequestProperty("Accept", "application/vnd.android.package-archive,application/octet-stream,*/*")
                }
                val code = cn.responseCode
                if (code in 300..399) {
                    val loc = cn.getHeaderField("Location")
                    cn.disconnect()
                    cn = null
                    if (loc.isNullOrBlank()) return null
                    val nextUrl = URL(URL(currentUrl), loc).toString()
                    if (!isAllowedGitHubHttpsUrl(nextUrl)) return null
                    currentUrl = nextUrl
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) return null
                val ct = cn.contentType?.lowercase(Locale.US).orEmpty()
                if (ct.contains("text/html")) return null

                val rawLen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    cn.contentLengthLong
                } else {
                    cn.contentLength.toLong()
                }
                val totalBytes = rawLen.takeIf { it > 0L } ?: -1L
                if (totalBytes > MAX_APK_BYTES) return null
                var downloaded = 0L
                var lastEmitMs = 0L

                onProgress(0L, totalBytes)
                cn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            if (isCancelled()) {
                                partFile.delete()
                                return null
                            }
                            val read = input.read(buf)
                            if (read <= 0) break
                            downloaded += read
                            if (downloaded > MAX_APK_BYTES) {
                                partFile.delete()
                                return null
                            }
                            output.write(buf, 0, read)
                            val now = System.currentTimeMillis()
                            if (now - lastEmitMs >= 100L) {
                                lastEmitMs = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(downloaded, if (totalBytes > 0L) totalBytes else downloaded)

                if (isCancelled() || !isValidApkFile(context, partFile)) {
                    partFile.delete()
                    return null
                }
                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                return targetFile
            }
            return null
        } catch (_: Exception) {
            partFile.delete()
            return null
        } finally {
            cn?.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    private fun isValidApkFile(context: Context, file: File): Boolean {
        if (!file.exists() || file.length() < MIN_APK_BYTES || file.length() > MAX_APK_BYTES) return false
        val hasZipMagic = try {
            FileInputStream(file).use { fis ->
                val magic = ByteArray(4)
                val n = fis.read(magic)
                n == 4 &&
                    magic[0] == 0x50.toByte() && // 'P'
                    magic[1] == 0x4B.toByte() && // 'K'
                    magic[2] == 0x03.toByte() &&
                    magic[3] == 0x04.toByte()
            }
        } catch (_: Exception) {
            false
        }
        if (!hasZipMagic) return false
        return try {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                pm.getPackageArchiveInfo(file.absolutePath, 0)
            }
            pkgInfo?.packageName in ALLOWED_TUBE_PACKAGES
        } catch (_: Exception) {
            false
        }
    }

    private fun fromGitHubApi(): ReleaseInfo? {
        val raw = httpGetText(API_LATEST, accept = "application/vnd.github+json") ?: return null
        return try {
            val obj = JSONObject(raw)
            val tag = obj.optString("tag_name", "").trim()
            if (tag.isEmpty()) return null
            val assets = obj.optJSONArray("assets") ?: return null
            val apkUrls = mutableListOf<String>()
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val dl = asset.optString("browser_download_url", "").trim()
                if (dl.lowercase(Locale.US).endsWith(".apk") && isAllowedGitHubHttpsUrl(dl)) {
                    apkUrls.add(dl)
                }
            }
            val picked = pickBestApk(apkUrls) ?: return null
            ReleaseInfo(version = cleanVersion(tag), apkUrl = picked)
        } catch (_: Exception) {
            null
        }
    }

    private fun tagFromRedirect(): String? {
        var cn: HttpURLConnection? = null
        return try {
            var url = RELEASES_LATEST
            for (i in 0 until MAX_REDIRECTS) {
                if (!isAllowedGitHubHttpsUrl(url)) return null
                cn = (URL(url).openConnection() as HttpURLConnection).apply {
                    SystemTls.applySystemOnlyTrust(this)
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", UA)
                }
                val code = cn.responseCode
                if (code in 300..399) {
                    val loc = cn.getHeaderField("Location")
                    cn.disconnect()
                    cn = null
                    if (loc.isNullOrBlank()) return null
                    val nextUrl = URL(URL(url), loc).toString()
                    if (!isAllowedGitHubHttpsUrl(nextUrl)) return null
                    url = nextUrl
                    continue
                }
                return if (code == HttpURLConnection.HTTP_OK) firstTag(url) else null
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            cn?.disconnect()
        }
    }

    private fun tagFromAtom(): String? {
        val body = httpGetText(ATOM) ?: return null
        return firstTag(body)
    }

    private fun firstTag(text: String): String? {
        val m = TAG_PATTERN.matcher(text)
        return if (m.find()) m.group(1) else null
    }

    private fun apkFromExpandedAssets(tag: String): String? {
        val body = httpGetText("$REPO/releases/expanded_assets/$tag") ?: return null
        val m = APK_LINK_PATTERN.matcher(body)
        val links = mutableListOf<String>()
        while (m.find()) {
            var href = m.group(1) ?: continue
            if (href.startsWith("/")) href = "https://github.com$href"
            if (isAllowedGitHubHttpsUrl(href)) {
                links.add(href)
            }
        }
        return pickBestApk(links)
    }

    private fun pickBestApk(urls: List<String>): String? {
        if (urls.isEmpty()) return null
        val supportedAbis = Build.SUPPORTED_ABIS.map { it.lowercase(Locale.US) }
        val knownAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        return urls.maxByOrNull { url ->
            val low = url.lowercase(Locale.US)
            var score = 0
            if (low.contains("unsigned") || low.contains("debug")) score -= 200
            if (low.contains("universal")) score += 40
            val mentionsKnownAbi = knownAbis.any { low.contains(it) }
            if (!mentionsKnownAbi) {
                score += 50
            } else {
                val abiIdx = supportedAbis.indexOfFirst { low.contains(it) }
                score += if (abiIdx >= 0) 100 - abiIdx * 10 else -150
            }
            score
        }
    }

    private fun cleanVersion(tag: String): String =
        tag.removePrefix("v").removePrefix("V").trim()

    private fun httpGetText(url: String, accept: String? = null): String? {
        var cn: HttpURLConnection? = null
        return try {
            var currentUrl = url
            for (i in 0 until MAX_REDIRECTS) {
                if (!isAllowedGitHubHttpsUrl(currentUrl)) return null
                cn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    SystemTls.applySystemOnlyTrust(this)
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", UA)
                    if (!accept.isNullOrEmpty()) {
                        setRequestProperty("Accept", accept)
                    }
                }
                val code = cn.responseCode
                if (code in 300..399) {
                    val loc = cn.getHeaderField("Location")
                    cn.disconnect()
                    cn = null
                    if (loc.isNullOrBlank()) return null
                    val nextUrl = URL(URL(currentUrl), loc).toString()
                    if (!isAllowedGitHubHttpsUrl(nextUrl)) return null
                    currentUrl = nextUrl
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) return null
                cn.inputStream.use { input ->
                    val bos = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    var n: Int
                    while (input.read(buf).also { n = it } > 0) {
                        total += n
                        if (total > MAX_TEXT_BYTES) return null
                        bos.write(buf, 0, n)
                    }
                    return bos.toString("UTF-8")
                }
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            cn?.disconnect()
        }
    }
}
