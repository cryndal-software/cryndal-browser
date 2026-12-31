/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.preview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.Html
import com.cryndal.browser.security.Creds
import com.cryndal.browser.security.CryndalShield
import com.cryndal.browser.security.PinnedHttpClient
import com.cryndal.browser.security.ShieldRiskLevel
import com.cryndal.browser.security.ShieldVerdict
import com.cryndal.browser.security.WebSecurity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.util.Locale

data class LinkPreviewData(
    val originalUrl: String,
    val finalUrl: String,
    val domain: String,
    val title: String,
    val description: String = "",
    val contentType: String = "",
    val thumbnail: Bitmap? = null,
    val thumbnailUrl: String = "",
    val isLoading: Boolean = false,
    val errorReason: String? = null,
    val shieldVerdict: ShieldVerdict? = null,
    val wasRedirected: Boolean = false
)

/**
 * Cookie-free, credential-free, SSRF-safe link preview fetcher.
 * Uses PinnedHttpClient (DNS-pinned once, TLS verified, manual public-only redirect checks)
 * and strips all Cookie / Authorization headers before making any remote request.
 */
object LinkPreviewFetcher {

    private const val MAX_HTML_BYTES = 180 * 1024
    private const val MAX_IMAGE_BYTES = 600 * 1024
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 7_000

    private val FORBIDDEN_HEADERS = setOf("cookie", "authorization", "proxy-authorization", "x-auth-token")

    private val TITLE_REGEX = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val META_TAG_REGEX = Regex("<meta\\s+[^>]{1,1200}>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ATTR_REGEX = Regex("([a-zA-Z_:][a-zA-Z0-9_.:-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'=<>`]+))")

    internal fun sanitizePreviewHeaders(headers: Map<String, String>): Map<String, String> =
        headers.filterKeys { k -> k.trim().lowercase(Locale.ROOT) !in FORBIDDEN_HEADERS }

    internal fun isAllowedPreviewUrl(url: String?): Boolean =
        WebSecurity.isAllowedExtensionRequestUrl(url)

    suspend fun fetch(context: Context, rawUrl: String): LinkPreviewData = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        val domain = Creds.hostOf(trimmed).orEmpty()
        val initialShield = CryndalShield.inspectUrl(trimmed, context)

        if (!isAllowedPreviewUrl(trimmed)) {
            return@withContext LinkPreviewData(
                originalUrl = trimmed,
                finalUrl = trimmed,
                domain = domain,
                title = domain.ifBlank { trimmed },
                errorReason = "Preview blocked for private, local, or unsupported destination.",
                shieldVerdict = initialShield.takeIf { it.shouldWarn }
            )
        }

        val headers = sanitizePreviewHeaders(
            mapOf(
                "Accept" to "text/html,application/xhtml+xml;q=0.9,*/*;q=0.2",
                "Accept-Language" to "en-US,en;q=0.8",
                "Cache-Control" to "no-store",
                "DNT" to "1"
            )
        )

        val resp = try {
            PinnedHttpClient.executeFollowingPublicRedirects(
                method = "GET",
                urlStr = trimmed,
                headers = headers,
                body = "",
                maxResponseBytes = MAX_HTML_BYTES,
                connectTimeoutMs = CONNECT_TIMEOUT_MS,
                readTimeoutMs = READ_TIMEOUT_MS,
                allowHttpsDowngrade = false
            )
        } catch (e: SecurityException) {
            return@withContext LinkPreviewData(
                originalUrl = trimmed,
                finalUrl = trimmed,
                domain = domain,
                title = domain.ifBlank { trimmed },
                errorReason = "Preview blocked for safety: ${e.message ?: "unsafe destination"}.",
                shieldVerdict = initialShield.takeIf { it.shouldWarn }
            )
        } catch (_: Exception) {
            return@withContext LinkPreviewData(
                originalUrl = trimmed,
                finalUrl = trimmed,
                domain = domain,
                title = domain.ifBlank { trimmed },
                errorReason = "Could not load preview for this link.",
                shieldVerdict = initialShield.takeIf { it.shouldWarn }
            )
        }

        val finalUrl = resp.finalUrl.ifBlank { trimmed }
        val finalDomain = Creds.hostOf(finalUrl).orEmpty().ifBlank { domain }
        val finalShield = CryndalShield.inspectUrl(finalUrl, context)
        val mergedShield = when {
            finalShield.level.severity >= initialShield.level.severity -> finalShield
            else -> initialShield
        }
        val redirected = !finalUrl.equals(trimmed, ignoreCase = true)
        val ctype = resp.contentType.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)

        val isHtml = ctype.isEmpty() || ctype.contains("html") || ctype.contains("xml")
        if (!isHtml) {
            return@withContext LinkPreviewData(
                originalUrl = trimmed,
                finalUrl = finalUrl,
                domain = finalDomain,
                title = finalUrl.substringAfterLast('/').substringBefore('?').ifBlank { finalDomain },
                description = if (ctype.isNotEmpty()) "File type: $ctype" else "",
                contentType = ctype,
                shieldVerdict = mergedShield.takeIf { it.shouldWarn },
                wasRedirected = redirected
            )
        }

        val meta = parseHtmlMetadata(resp.body, finalUrl)
        val thumbBitmap = if (meta.imageUrl.isNotEmpty() &&
            isAllowedPreviewUrl(meta.imageUrl) &&
            mergedShield.level != ShieldRiskLevel.HIGH
        ) {
            fetchThumbnailSafe(meta.imageUrl, headers)
        } else {
            null
        }

        LinkPreviewData(
            originalUrl = trimmed,
            finalUrl = finalUrl,
            domain = finalDomain,
            title = meta.title.ifBlank { finalDomain.ifBlank { finalUrl } },
            description = meta.description,
            contentType = ctype,
            thumbnail = thumbBitmap,
            thumbnailUrl = meta.imageUrl,
            shieldVerdict = mergedShield.takeIf { it.shouldWarn },
            wasRedirected = redirected
        )
    }

    internal data class ParsedMeta(
        val title: String = "",
        val description: String = "",
        val imageUrl: String = ""
    )

    internal fun parseHtmlMetadata(html: String, baseUrl: String): ParsedMeta {
        val headSlice = html.take(65_536)
        var ogTitle = ""
        var ogDesc = ""
        var metaDesc = ""
        var ogImage = ""

        META_TAG_REGEX.findAll(headSlice).forEach { match ->
            val attrs = mutableMapOf<String, String>()
            ATTR_REGEX.findAll(match.value).forEach { am ->
                val k = am.groupValues[1].lowercase(Locale.ROOT)
                val v = am.groupValues[2].ifEmpty { am.groupValues[3] }.ifEmpty { am.groupValues[4] }
                attrs[k] = v
            }
            val prop = attrs["property"].orEmpty().lowercase(Locale.ROOT)
            val name = attrs["name"].orEmpty().lowercase(Locale.ROOT)
            val content = decodeEntities(attrs["content"].orEmpty()).trim()
            if (content.isEmpty()) return@forEach
            when {
                ogTitle.isEmpty() && (prop == "og:title" || name == "twitter:title") -> ogTitle = content
                ogDesc.isEmpty() && (prop == "og:description" || name == "twitter:description") -> ogDesc = content
                metaDesc.isEmpty() && name == "description" -> metaDesc = content
                ogImage.isEmpty() && (prop == "og:image" || name == "twitter:image") -> ogImage = content
            }
        }

        val fallbackTitle = TITLE_REGEX.find(headSlice)
            ?.groupValues?.getOrNull(1)
            ?.let { decodeEntities(it).replace(Regex("\\s+"), " ").trim() }
            .orEmpty()

        val resolvedImage = if (ogImage.isNotBlank()) {
            try {
                URL(URL(baseUrl), ogImage).toString().takeIf { isAllowedPreviewUrl(it) }.orEmpty()
            } catch (_: Exception) {
                ""
            }
        } else {
            ""
        }

        return ParsedMeta(
            title = ogTitle.ifBlank { fallbackTitle }.take(180),
            description = ogDesc.ifBlank { metaDesc }.replace(Regex("\\s+"), " ").take(280),
            imageUrl = resolvedImage
        )
    }

    private fun fetchThumbnailSafe(imageUrl: String, baseHeaders: Map<String, String>): Bitmap? {
        return try {
            val imgHeaders = sanitizePreviewHeaders(
                baseHeaders + mapOf("Accept" to "image/jpeg,image/png,image/webp;q=0.8")
            )
            val resp = PinnedHttpClient.executeFollowingPublicRedirects(
                method = "GET",
                urlStr = imageUrl,
                headers = imgHeaders,
                body = "",
                maxResponseBytes = MAX_IMAGE_BYTES,
                connectTimeoutMs = 4_000,
                readTimeoutMs = 5_000,
                allowHttpsDowngrade = false
            )
            val ct = resp.contentType.orEmpty().lowercase(Locale.ROOT)
            if (resp.status !in 200..299 || resp.rawBytes.isEmpty()) return null
            if (ct.isNotEmpty() && !ct.startsWith("image/")) return null

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(resp.rawBytes, 0, resp.rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > 640 || bounds.outHeight / sample > 360) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(resp.rawBytes, 0, resp.rawBytes.size, opts)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeEntities(raw: String): String = try {
        Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString()
    } catch (_: Exception) {
        raw.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
    }
}
