/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.content.Intent
import android.net.Uri
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

object WebSecurity {
    const val MAX_URL_LENGTH = 4096
    const val MAX_DATA_URL_LENGTH = 25 * 1024 * 1024 // 25 MiB
    const val BRIDGE_TOKEN_BYTES = 32
    const val BRIDGE_TOKEN_HEX_LEN = BRIDGE_TOKEN_BYTES * 2

    private const val TRANSLATE_ORIGIN = "https://translate.googleapis.com"

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
    private val SCRIPT_ID_REGEX = Regex("^[a-zA-Z0-9._-]{1,64}$")
    private val ALLOWED_HTTP_METHODS = setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS")
    private val SAFE_EXTERNAL_SCHEMES = setOf(
        "tel", "mailto", "sms", "smsto", "mms", "mmsto", "geo", "market", "tg", "whatsapp", "upi"
    )
    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    fun newBridgeToken(): String {
        val bytes = ByteArray(BRIDGE_TOKEN_BYTES)
        SecureRandom().nextBytes(bytes)
        val out = CharArray(BRIDGE_TOKEN_HEX_LEN)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = HEX_CHARS[v ushr 4]
            out[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(out)
    }

    fun tokenEquals(expected: String?, provided: String?): Boolean {
        if (expected.isNullOrEmpty() || provided.isNullOrEmpty()) return false
        if (expected.length != BRIDGE_TOKEN_HEX_LEN || provided.length != BRIDGE_TOKEN_HEX_LEN) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            provided.toByteArray(Charsets.UTF_8)
        )
    }

    fun isSafeHttpUrl(url: String?, maxLength: Int = MAX_URL_LENGTH): Boolean {
        if (url.isNullOrBlank() || url.length > maxLength) return false
        return Creds.originOf(url) != null
    }

    fun isSafeAssetHomeUrl(url: String?, homeAsset: String): Boolean {
        if (url.isNullOrEmpty() || url.length > MAX_URL_LENGTH) return false
        if (!url.startsWith(homeAsset)) return false
        if (hasControlChars(url) || url.contains('\\')) return false
        val lowered = url.lowercase(Locale.ROOT)
        if (lowered.contains("..") || lowered.contains("%2e%2e")) return false
        if (url.length == homeAsset.length) return true
        val next = url[homeAsset.length]
        return next == '#' || next == '?'
    }

    fun isSafeExternalScheme(scheme: String?): Boolean {
        val s = scheme?.lowercase(Locale.ROOT)?.trim().orEmpty()
        return s in SAFE_EXTERNAL_SCHEMES
    }

    fun sanitizeExternalIntent(rawIntent: Intent, ownPackage: String): Intent? {
        val action = rawIntent.action
        if (!action.isNullOrEmpty() && action != Intent.ACTION_VIEW) {
            return null
        }
        val data = rawIntent.data ?: return null
        val scheme = data.scheme?.lowercase(Locale.ROOT) ?: return null
        val allowed = if (scheme == "http" || scheme == "https") {
            isSafeHttpUrl(data.toString())
        } else {
            isSafeExternalScheme(scheme)
        }
        if (!allowed) return null

        val targetPkg = rawIntent.`package`
        if (!targetPkg.isNullOrEmpty() && targetPkg.equals(ownPackage, ignoreCase = true)) {
            return null
        }

        // Prevent intent-redirection attacks: strip component, selector, clipData, and URI grant flags.
        return Intent(Intent.ACTION_VIEW, data).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            if (!targetPkg.isNullOrBlank()) {
                `package` = targetPkg
            }
        }
    }

    fun isAllowedTranslateUrl(url: String?): Boolean {
        val u = url?.trim() ?: return false
        if (!isSafeHttpUrl(u)) return false
        if (Creds.originOf(u) != TRANSLATE_ORIGIN) return false
        return try {
            val uri = Uri.parse(u)
            uri.userInfo.isNullOrEmpty() &&
                uri.scheme?.equals("https", ignoreCase = true) == true &&
                uri.host?.equals("translate.googleapis.com", ignoreCase = true) == true
        } catch (_: Exception) {
            false
        }
    }

    fun isValidScriptId(scriptId: String?): Boolean {
        return !scriptId.isNullOrEmpty() && SCRIPT_ID_REGEX.matches(scriptId)
    }

    fun sanitizeHttpMethod(method: String?): String? {
        val m = method?.trim()?.uppercase(Locale.US)?.ifBlank { "GET" } ?: "GET"
        return if (m in ALLOWED_HTTP_METHODS) m else null
    }

    fun isAllowedExtensionRequestUrl(url: String?): Boolean {
        val u = url?.trim() ?: return false
        if (!isSafeHttpUrl(u)) return false
        val parsed = try {
            Uri.parse(u)
        } catch (_: Exception) {
            return false
        }
        if (!parsed.userInfo.isNullOrEmpty()) return false
        val host = parsed.host?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (host.isEmpty()) return false
        val bareHost = host.removePrefix("[").removeSuffix("]").trimEnd('.')
        if (bareHost.isEmpty()) return false
        if (bareHost == "localhost" || bareHost.endsWith(".localhost") || bareHost.endsWith(".local")) {
            return false
        }
        if (isPrivateOrLoopbackLiteral(bareHost)) return false
        return true
    }

    /**
     * Resolves [host] once and verifies every returned address is globally routable.
     * Rejects empty results or any response containing a loopback/private/reserved IP so callers
     * can pin the socket connection directly to the returned address without a second DNS lookup.
     */
    internal fun resolvePublicAddress(
        host: String,
        resolver: (String) -> Array<InetAddress> = { InetAddress.getAllByName(it) }
    ): InetAddress? {
        val bare = host.removePrefix("[").removeSuffix("]").trim().trimEnd('.')
        if (bare.isEmpty()) return null
        val lower = bare.lowercase(Locale.ROOT)
        if (lower == "localhost" || lower.endsWith(".localhost") || lower.endsWith(".local")) {
            return null
        }
        val addresses = try {
            resolver(bare)
        } catch (_: Exception) {
            return null
        }
        if (addresses.isEmpty()) return null
        if (addresses.any { isBlockedAddress(it) }) return null
        return addresses.firstOrNull { it is Inet4Address } ?: addresses.first()
    }

    internal fun isBlockedAddress(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress ||
            addr.isAnyLocalAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return true
        }
        val bytes = addr.address
        if (bytes.size == 4) {
            val a = bytes[0].toInt() and 0xFF
            val b = bytes[1].toInt() and 0xFF
            val c = bytes[2].toInt() and 0xFF
            return isBlockedIpv4Octets(a, b, c)
        }
        if (bytes.size == 16 && addr is Inet6Address) {
            if (isIpv6UniqueLocal(addr)) return true
            val isMapped = (0..9).all { bytes[it].toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF &&
                (bytes[11].toInt() and 0xFF) == 0xFF
            if (isMapped) {
                val a = bytes[12].toInt() and 0xFF
                val b = bytes[13].toInt() and 0xFF
                val c = bytes[14].toInt() and 0xFF
                return isBlockedIpv4Octets(a, b, c)
            }
            // Block 6to4 (2002::/16) and Teredo (2001:0000::/32) transition ranges that can tunnel private IPv4.
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            if (b0 == 0x20 && b1 == 0x02) return true
            if (b0 == 0x20 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00) return true
        }
        return false
    }

    private fun isBlockedIpv4Octets(a: Int, b: Int, c: Int): Boolean {
        return a == 0 ||
            a == 10 ||
            a == 127 ||
            (a == 100 && b in 64..127) || // CGNAT
            (a == 169 && b == 254) ||    // link-local
            (a == 172 && b in 16..31) || // RFC 1918
            (a == 192 && b == 0 && c == 0) || // IETF protocol assignments
            (a == 192 && b == 168) ||    // RFC 1918
            (a == 198 && (b == 18 || b == 19)) || // benchmarking
            a >= 224                     // multicast, reserved, broadcast
    }

    internal fun isPrivateOrLoopbackLiteral(host: String): Boolean {
        val ipv4 = IPV4_REGEX.matchEntire(host)
        if (ipv4 != null) {
            val octets = ipv4.groupValues.drop(1).map { it.toIntOrNull() ?: return true }
            if (octets.any { it !in 0..255 }) return true
            return isBlockedIpv4Octets(octets[0], octets[1], octets[2])
        }
        if (host.contains(':')) {
            return try {
                isBlockedAddress(InetAddress.getByName(host))
            } catch (_: Exception) {
                true
            }
        }
        return false
    }

    private fun isIpv6UniqueLocal(addr: InetAddress): Boolean {
        if (addr !is Inet6Address) return false
        val b0 = addr.address[0].toInt() and 0xFF
        return (b0 and 0xFE) == 0xFC
    }

    fun escapeHtml(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    private fun hasControlChars(value: String): Boolean {
        for (ch in value) {
            if (ch.code < 0x20 || ch.code == 0x7F) return true
        }
        return false
    }
}
