/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import java.net.HttpURLConnection
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.SecureRandom
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Provides a system-CA-only [SSLSocketFactory] for app-owned HTTPS requests (updates, AI APIs)
 * so user-installed CAs allowed for general WebView browsing cannot intercept app secrets or updates.
 */
object SystemTls {
    private const val ANDROID_CA_STORE = "AndroidCAStore"
    private const val SYSTEM_PREFIX = "system:"

    private val lock = Any()

    @Volatile
    private var cachedFactory: SSLSocketFactory? = null

    @Volatile
    private var androidStoreUnavailable = false

    fun applySystemOnlyTrust(conn: HttpURLConnection) {
        if (conn !is HttpsURLConnection) return
        val factory = systemSocketFactoryOrNull() ?: return
        conn.sslSocketFactory = factory
    }

    internal fun systemSocketFactoryOrNull(): SSLSocketFactory? {
        cachedFactory?.let { return it }
        if (androidStoreUnavailable) return null
        synchronized(lock) {
            cachedFactory?.let { return it }
            if (androidStoreUnavailable) return null
            val androidStore = try {
                KeyStore.getInstance(ANDROID_CA_STORE).apply { load(null, null) }
            } catch (_: KeyStoreException) {
                // Non-Android JVM (e.g., local unit tests); keep default JVM truststore.
                androidStoreUnavailable = true
                return null
            } catch (e: Exception) {
                throw SSLException("Unable to load Android system CA store", e)
            }
            val systemOnlyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
            }
            var count = 0
            val aliases = androidStore.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                if (alias.startsWith(SYSTEM_PREFIX)) {
                    val cert = androidStore.getCertificate(alias)
                    if (cert != null) {
                        systemOnlyStore.setCertificateEntry(alias, cert)
                        count++
                    }
                }
            }
            if (count == 0) {
                throw SSLException("No system root CAs found")
            }
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(systemOnlyStore)
            val trustManagers = tmf.trustManagers.filterIsInstance<X509TrustManager>()
            if (trustManagers.isEmpty()) {
                throw SSLException("No X509TrustManager available for system CAs")
            }
            val sslCtx = SSLContext.getInstance("TLS")
            sslCtx.init(null, trustManagers.toTypedArray(), SecureRandom())
            val factory = sslCtx.socketFactory
            cachedFactory = factory
            return factory
        }
    }
}
