/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.os.Build
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet6Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * DNS-rebinding-safe HTTP/1.1 client for userscript/extension requests.
 * Resolves DNS exactly once, rejects any private/loopback/reserved IP, pins the TCP socket
 * directly to the validated IP, and performs full TLS certificate + hostname verification
 * for HTTPS (no automatic redirects).
 */
internal object PinnedHttpClient {
    data class Response(
        val status: Int,
        val statusText: String,
        val body: String,
        val finalUrl: String,
        val location: String? = null,
        val etag: String? = null,
        val lastModified: String? = null,
        val retryAfter: String? = null,
        val xRobotsTag: String? = null,
        val contentType: String? = null,
        val rawBytes: ByteArray = ByteArray(0)
    )

    private val FORBIDDEN_REQUEST_HEADERS = setOf(
        "host",
        "content-length",
        "transfer-encoding",
        "connection",
        "accept-encoding"
    )

    private const val MAX_HEADER_BYTES = 64 * 1024
    private const val MAX_REQUEST_BODY_BYTES = 256 * 1024
    private const val MAX_REDIRECT_HOPS = 5

    fun executeFollowingPublicRedirects(
        method: String,
        urlStr: String,
        headers: Map<String, String> = emptyMap(),
        body: String = "",
        maxResponseBytes: Int,
        connectTimeoutMs: Int = 10_000,
        readTimeoutMs: Int = 12_000,
        allowHttpsDowngrade: Boolean = false
    ): Response {
        var currentUrl = urlStr.trim()
        var currentHeaders = headers
        for (hop in 0..MAX_REDIRECT_HOPS) {
            val resp = execute(
                method = method,
                urlStr = currentUrl,
                headers = currentHeaders,
                body = body,
                maxResponseBytes = maxResponseBytes,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs
            )
            if (resp.status !in 300..399) return resp
            val loc = resp.location?.takeIf { it.isNotBlank() } ?: return resp
            val curParsed = URL(currentUrl)
            val nextParsed = URL(curParsed, loc)
            val curProto = curParsed.protocol.lowercase(Locale.ROOT)
            val nextProto = nextParsed.protocol.lowercase(Locale.ROOT)
            if (nextProto != "http" && nextProto != "https") {
                throw SecurityException("Blocked redirect scheme")
            }
            if (!allowHttpsDowngrade && curProto == "https" && nextProto == "http") {
                throw SecurityException("Blocked HTTPS downgrade redirect")
            }
            val nextUrl = nextParsed.toString()
            if (!WebSecurity.isAllowedExtensionRequestUrl(nextUrl)) {
                throw SecurityException("Blocked redirect destination")
            }
            // Do not forward Cookie/Authorization headers to a different origin on redirect.
            if (Creds.originOf(nextUrl) != Creds.originOf(currentUrl)) {
                currentHeaders = currentHeaders.filterKeys { k ->
                    val lk = k.lowercase(Locale.ROOT)
                    lk != "cookie" && lk != "authorization"
                }
            }
            currentUrl = nextUrl
        }
        throw IllegalStateException("Too many redirects")
    }

    fun execute(
        method: String,
        urlStr: String,
        headers: Map<String, String>,
        body: String,
        maxResponseBytes: Int,
        connectTimeoutMs: Int = 10_000,
        readTimeoutMs: Int = 12_000
    ): Response {
        val safeMethod = WebSecurity.sanitizeHttpMethod(method)
            ?: throw IllegalArgumentException("Unsupported HTTP method")
        if (!WebSecurity.isAllowedExtensionRequestUrl(urlStr)) {
            throw SecurityException("Blocked URL")
        }
        val parsed = URL(urlStr.trim())
        val scheme = parsed.protocol.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            throw SecurityException("Blocked scheme")
        }
        val host = parsed.host?.trim().orEmpty()
        if (host.isEmpty()) throw SecurityException("Missing host")
        val defaultPort = if (scheme == "https") 443 else 80
        val port = if (parsed.port > 0) parsed.port else defaultPort

        // Single DNS lookup + strict public-address verification to eliminate TOCTOU DNS rebinding.
        val pinnedIp = WebSecurity.resolvePublicAddress(host)
            ?: throw SecurityException("Blocked destination address")

        val rawSocket = Socket()
        var activeSocket: Socket = rawSocket
        try {
            rawSocket.soTimeout = readTimeoutMs
            rawSocket.connect(InetSocketAddress(pinnedIp, port), connectTimeoutMs)

            if (scheme == "https") {
                val baseFactory = SystemTls.systemSocketFactoryOrNull()
                    ?: (SSLSocketFactory.getDefault() as SSLSocketFactory)
                val sslSocket = baseFactory.createSocket(rawSocket, host, port, true) as SSLSocket
                activeSocket = sslSocket
                sslSocket.soTimeout = readTimeoutMs
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val params = sslSocket.sslParameters
                    params.endpointIdentificationAlgorithm = "HTTPS"
                    sslSocket.sslParameters = params
                }
                sslSocket.startHandshake()
                val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
                if (!verifier.verify(host, sslSocket.session)) {
                    throw SSLHandshakeException("Hostname verification failed")
                }
            }

            val pathPart = parsed.path.orEmpty().ifEmpty { "/" }
            val requestTarget = if (!parsed.query.isNullOrEmpty()) "$pathPart?${parsed.query}" else pathPart
            val hostHeader = buildHostHeader(host, port, defaultPort, pinnedIp is Inet6Address && host.contains(':'))

            val payload = if (safeMethod == "POST" || safeMethod == "PUT" || safeMethod == "PATCH") {
                val bytes = body.toByteArray(StandardCharsets.UTF_8)
                if (bytes.size > MAX_REQUEST_BODY_BYTES) {
                    throw IllegalArgumentException("Request body too large")
                }
                bytes
            } else {
                ByteArray(0)
            }

            val req = StringBuilder(256)
            req.append(safeMethod).append(' ').append(sanitizeHeaderValue(requestTarget)).append(" HTTP/1.1\r\n")
            req.append("Host: ").append(hostHeader).append("\r\n")
            req.append("User-Agent: CryndalBrowser/3.0\r\n")
            req.append("Accept-Encoding: identity\r\n")
            req.append("Connection: close\r\n")

            for ((k, v) in headers) {
                val cleanName = k.trim()
                if (cleanName.isEmpty() || !isValidHeaderName(cleanName)) continue
                if (cleanName.lowercase(Locale.ROOT) in FORBIDDEN_REQUEST_HEADERS) continue
                req.append(cleanName).append(": ").append(sanitizeHeaderValue(v)).append("\r\n")
            }

            if (payload.isNotEmpty()) {
                req.append("Content-Length: ").append(payload.size).append("\r\n")
            }
            req.append("\r\n")

            val out: OutputStream = activeSocket.getOutputStream()
            out.write(req.toString().toByteArray(StandardCharsets.ISO_8859_1))
            if (payload.isNotEmpty()) out.write(payload)
            out.flush()

            val input = BufferedInputStream(activeSocket.getInputStream())
            val headerBytes = readHeaders(input)
            val headerText = headerBytes.toString(StandardCharsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            if (lines.isEmpty() || !lines[0].startsWith("HTTP/")) {
                throw IllegalStateException("Invalid HTTP response")
            }
            val statusParts = lines[0].split(' ', limit = 3)
            val status = statusParts.getOrNull(1)?.toIntOrNull()
                ?: throw IllegalStateException("Invalid HTTP status")
            val statusText = statusParts.getOrNull(2).orEmpty()

            var contentLength = -1L
            var isChunked = false
            var locationHeader: String? = null
            var etagHeader: String? = null
            var lastModifiedHeader: String? = null
            var retryAfterHeader: String? = null
            var xRobotsHeader: String? = null
            var contentTypeHeader: String? = null
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                val name = line.substring(0, colon).trim().lowercase(Locale.ROOT)
                val value = line.substring(colon + 1).trim()
                when (name) {
                    "content-length" -> contentLength = value.toLongOrNull() ?: -1L
                    "transfer-encoding" -> if (value.lowercase(Locale.ROOT).contains("chunked")) isChunked = true
                    "location" -> locationHeader = value
                    "etag" -> etagHeader = value
                    "last-modified" -> lastModifiedHeader = value
                    "retry-after" -> retryAfterHeader = value
                    "x-robots-tag" -> xRobotsHeader = value
                    "content-type" -> contentTypeHeader = value
                }
            }

            val respBytes = when {
                safeMethod == "HEAD" || status == 204 || status == 304 || status in 300..399 -> ByteArray(0)
                isChunked -> readChunkedBytesBounded(input, maxResponseBytes)
                contentLength >= 0L -> readFixedBytesBounded(input, minOf(contentLength, maxResponseBytes.toLong()).toInt())
                else -> readUntilEofBytesBounded(input, maxResponseBytes)
            }
            val respBody = if (respBytes.isEmpty()) "" else String(respBytes, StandardCharsets.UTF_8)

            return Response(
                status = status,
                statusText = statusText,
                body = respBody,
                finalUrl = urlStr.trim(),
                location = locationHeader,
                etag = etagHeader,
                lastModified = lastModifiedHeader,
                retryAfter = retryAfterHeader,
                xRobotsTag = xRobotsHeader,
                contentType = contentTypeHeader,
                rawBytes = respBytes
            )
        } finally {
            try { activeSocket.close() } catch (_: Exception) {}
            if (activeSocket !== rawSocket) {
                try { rawSocket.close() } catch (_: Exception) {}
            }
        }
    }

    private fun buildHostHeader(host: String, port: Int, defaultPort: Int, isIpv6Literal: Boolean): String {
        val bare = host.removePrefix("[").removeSuffix("]")
        val formattedHost = if (isIpv6Literal || bare.contains(':')) "[$bare]" else bare
        return if (port == defaultPort) formattedHost else "$formattedHost:$port"
    }

    private fun isValidHeaderName(name: String): Boolean {
        for (ch in name) {
            if (ch.code <= 0x20 || ch.code >= 0x7F || ch == ':') return false
        }
        return true
    }

    private fun sanitizeHeaderValue(value: String): String {
        return value.filter { it != '\r' && it != '\n' && it != '\u0000' }
    }

    private fun readHeaders(input: InputStream): ByteArray {
        val bos = ByteArrayOutputStream()
        var state = 0 // 0=none, 1=\r, 2=\r\n, 3=\r\n\r
        while (bos.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b < 0) break
            bos.write(b)
            state = when {
                state == 0 && b == '\r'.code -> 1
                state == 1 && b == '\n'.code -> 2
                state == 2 && b == '\r'.code -> 3
                state == 3 && b == '\n'.code -> return bos.toByteArray()
                b == '\r'.code -> 1
                else -> 0
            }
        }
        throw IllegalStateException("Response headers missing or too large")
    }

    private fun readFixedBytesBounded(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var remaining = maxBytes
        while (remaining > 0) {
            val n = input.read(buf, 0, minOf(buf.size, remaining))
            if (n <= 0) break
            out.write(buf, 0, n)
            remaining -= n
        }
        return out.toByteArray()
    }

    private fun readUntilEofBytesBounded(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val n = input.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (n <= 0) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    private fun readLineAscii(input: InputStream): String? {
        val bos = ByteArrayOutputStream()
        while (bos.size() < 4096) {
            val b = input.read()
            if (b < 0) return if (bos.size() == 0) null else bos.toString("ISO-8859-1")
            if (b == '\n'.code) {
                val s = bos.toString("ISO-8859-1")
                return s.removeSuffix("\r")
            }
            bos.write(b)
        }
        return null
    }

    private fun readChunkedBytesBounded(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val sizeLine = readLineAscii(input) ?: break
            val chunkSize = sizeLine.substringBefore(';').trim().toIntOrNull(16) ?: break
            if (chunkSize <= 0) break
            var remaining = chunkSize
            while (remaining > 0) {
                val toRead = minOf(buf.size, remaining)
                val n = input.read(buf, 0, toRead)
                if (n <= 0) return out.toByteArray()
                val keep = minOf(n, maxBytes - total)
                if (keep > 0) {
                    out.write(buf, 0, keep)
                    total += keep
                }
                remaining -= n
            }
            readLineAscii(input) // trailing CRLF after chunk
        }
        return out.toByteArray()
    }
}
