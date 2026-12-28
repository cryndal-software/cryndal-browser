/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.RequiresApi
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class VaultStatus {
    OK,
    ENCRYPTION_UNAVAILABLE,
    DECRYPTION_FAILED,
    LEGACY_PLAINTEXT_PENDING_MIGRATION
}

class VaultEncryptionException(message: String) : GeneralSecurityException(message)

internal interface VaultCipher {
    fun isAvailable(): Boolean
    fun seal(plain: String): String?
    fun unseal(blob: String): String?
}

object Creds {
    internal const val PREFS = "cryndal_vault"
    internal const val KEY = "entries"
    internal const val BLOB = "blob"
    internal const val BLOB_TAG_V1 = "v1:"
    internal const val BLOB_TAG_V2 = "v2:"
    private val AAD_V2 = "cryndal_vault:v2".toByteArray(StandardCharsets.UTF_8)

    private const val KEYSTORE = "AndroidKeyStore"
    private const val KS_ALIAS = "cryndal_vault_key"
    private const val MAX_ENTRIES = 2000
    private const val PBKDF2_ITER = 120000
    private const val PBKDF2_ITER_V2 = 210000
    private const val PBKDF2_KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = 16
    private const val IV_BYTES = 12
    private const val SALT_BYTES = 16

    private val vaultLock = Any()

    private val defaultCipher: VaultCipher = AndroidKeystoreVaultCipher()

    @Volatile
    private var activeCipher: VaultCipher = defaultCipher

    internal fun setCipherForTesting(cipher: VaultCipher?) {
        synchronized(vaultLock) {
            activeCipher = cipher ?: defaultCipher
        }
    }

    internal fun isKeystoreAesGcmSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        return sdkInt >= Build.VERSION_CODES.M
    }

    data class Entry(
        var id: String = "",
        var host: String = "",
        var user: String = "",
        var pass: String = "",
        var updated: Long = 0L,
        var origin: String = ""
    )

    internal data class ParsedOrigin(
        val scheme: String,
        val host: String,
        val port: Int,
        val origin: String
    )

    private sealed class ReadOutcome {
        data object Empty : ReadOutcome()
        data class Loaded(
            val entries: MutableList<Entry>,
            val fromLegacyPlaintext: Boolean,
            val hasCorruptLegacy: Boolean
        ) : ReadOutcome()
        data class DecryptFailed(val hasLegacyKey: Boolean) : ReadOutcome()
    }

    private class AndroidKeystoreVaultCipher : VaultCipher {
        override fun isAvailable(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !isKeystoreAesGcmSupported()) return false
            return Api23Keystore.getOrCreateKey() != null
        }

        override fun seal(plain: String): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !isKeystoreAesGcmSupported()) return null
            return try {
                val key = Api23Keystore.getOrCreateKey() ?: return null
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv ?: return null
                if (iv.size != IV_BYTES) return null
                cipher.updateAAD(AAD_V2)
                val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
                if (ct.size < GCM_TAG_BYTES) return null
                val out = ByteArray(iv.size + ct.size)
                System.arraycopy(iv, 0, out, 0, iv.size)
                System.arraycopy(ct, 0, out, iv.size, ct.size)
                BLOB_TAG_V2 + Base64.encodeToString(out, Base64.NO_WRAP)
            } catch (_: Exception) {
                null
            }
        }

        override fun unseal(blob: String): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !isKeystoreAesGcmSupported()) return null
            val useAad: Boolean
            val payloadStart: Int
            when {
                blob.startsWith(BLOB_TAG_V2) -> {
                    useAad = true
                    payloadStart = BLOB_TAG_V2.length
                }
                blob.startsWith(BLOB_TAG_V1) -> {
                    useAad = false
                    payloadStart = BLOB_TAG_V1.length
                }
                else -> return null
            }
            return try {
                // Never generate/overwrite a Keystore key while attempting decryption.
                val key = Api23Keystore.getExistingKey() ?: return null
                val all = Base64.decode(blob.substring(payloadStart), Base64.NO_WRAP)
                if (all.size < IV_BYTES + GCM_TAG_BYTES) return null
                val iv = all.copyOfRange(0, IV_BYTES)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                if (useAad) {
                    cipher.updateAAD(AAD_V2)
                }
                val pt = cipher.doFinal(all, IV_BYTES, all.size - IV_BYTES)
                String(pt, StandardCharsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.M)
    private object Api23Keystore {
        fun getExistingKey(): SecretKey? {
            return try {
                val ks = KeyStore.getInstance(KEYSTORE)
                ks.load(null)
                if (!ks.containsAlias(KS_ALIAS)) return null
                val entry = ks.getEntry(KS_ALIAS, null)
                if (entry is KeyStore.SecretKeyEntry) entry.secretKey else null
            } catch (_: Exception) {
                null
            }
        }

        fun getOrCreateKey(): SecretKey? {
            return try {
                val ks = KeyStore.getInstance(KEYSTORE)
                ks.load(null)
                if (ks.containsAlias(KS_ALIAS)) {
                    val entry = ks.getEntry(KS_ALIAS, null)
                    return if (entry is KeyStore.SecretKeyEntry) entry.secretKey else null
                }
                val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
                kg.init(
                    KeyGenParameterSpec.Builder(
                        KS_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true)
                        .setKeySize(256)
                        .build()
                )
                kg.generateKey()
            } catch (_: Exception) {
                null
            }
        }
    }

    internal fun parseOrigin(url: String?): ParsedOrigin? {
        if (url == null) return null
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        for (ch in trimmed) {
            if (ch.code < 0x20 || ch.code == 0x7F) return null
        }
        return try {
            val schemeEnd = trimmed.indexOf("://")
            if (schemeEnd <= 0) return null
            val rawAuthority = trimmed.substring(schemeEnd + 3)
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
            // Reject backslash or whitespace inside authority to prevent URL parser differentials.
            if (rawAuthority.isEmpty() || '\\' in rawAuthority || rawAuthority.any { it.isWhitespace() }) {
                return null
            }
            val u = URL(trimmed)
            val scheme = u.protocol?.lowercase(Locale.ROOT) ?: return null
            if (scheme != "http" && scheme != "https") return null
            val rawHost = u.host?.trim()?.lowercase(Locale.ROOT) ?: return null
            if (rawHost.isEmpty() || '@' in rawHost || '\\' in rawHost || rawHost.any { it.isWhitespace() }) {
                return null
            }
            val defaultPort = if (scheme == "https") 443 else 80
            val port = if (u.port != -1) u.port else defaultPort
            if (port !in 1..65535) return null
            val formattedHost = if (':' in rawHost && !rawHost.startsWith("[")) "[$rawHost]" else rawHost
            val origin = if (port == defaultPort) {
                "$scheme://$formattedHost"
            } else {
                "$scheme://$formattedHost:$port"
            }
            ParsedOrigin(scheme = scheme, host = formattedHost, port = port, origin = origin)
        } catch (_: Exception) {
            null
        }
    }

    fun originOf(url: String?): String? = parseOrigin(url)?.origin

    fun isHttps(url: String?): Boolean = parseOrigin(url)?.scheme == "https"

    fun hostOf(url: String?): String? = parseOrigin(url)?.host

    private fun normalize(rawHost: String?): String? {
        if (rawHost == null) return null
        var host: String = rawHost.trim()
        if (host.isEmpty()) return null
        val scheme = host.indexOf("://")
        if (scheme >= 0) host = host.substring(scheme + 3)
        for (i in host.indices) {
            val ch = host[i]
            if (ch == '/' || ch == '?' || ch == '#') {
                host = host.substring(0, i)
                break
            }
        }
        val at = host.lastIndexOf('@')
        if (at >= 0) host = host.substring(at + 1)
        if ('\\' in host || host.any { it.isWhitespace() }) return null
        if ('[' !in host) {
            val port = host.lastIndexOf(':')
            if (port >= 0) {
                val p = host.substring(port + 1)
                if (p == "80" || p == "443") host = host.substring(0, port)
            }
        }
        host = host.trim().lowercase(Locale.ROOT)
        return host.ifEmpty { null }
    }

    private fun entryId(origin: String, host: String, user: String): String {
        return if (origin.isNotEmpty()) "$origin|$user" else "$host|$user"
    }

    private fun entryMatchesOrigin(entry: Entry, target: ParsedOrigin): Boolean {
        if (entry.origin.isNotEmpty()) {
            val eo = parseOrigin(entry.origin) ?: return false
            return eo.origin == target.origin
        }
        // Legacy entries without a recorded origin are restricted to HTTPS default port 443
        // and exact host match so HTTPS credentials can never leak onto HTTP or subdomains.
        if (target.scheme != "https" || target.port != 443) return false
        val legacyHost = normalize(entry.host) ?: return false
        return target.host == legacyHost
    }

    private fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun serialize(all: List<Entry>): String {
        val arr = JSONArray()
        for (e in all) {
            arr.put(
                JSONObject().apply {
                    put("h", e.host)
                    put("u", e.user)
                    put("p", e.pass)
                    put("t", e.updated)
                    if (e.origin.isNotEmpty()) {
                        put("o", e.origin)
                    }
                }
            )
        }
        return arr.toString()
    }

    private fun parseStrict(json: String?): MutableList<Entry>? {
        if (json == null) return null
        return try {
            val arr = JSONTokener(json).nextValue() as? JSONArray ?: return null
            val out = mutableListOf<Entry>()
            for (i in 0 until arr.length()) {
                val ob = arr.optJSONObject(i) ?: continue
                val h = ob.optString("h", "")
                val u = ob.optString("u", "")
                val rawOrigin = ob.optString("o", "")
                val canonicalOrigin = if (rawOrigin.isNotEmpty()) originOf(rawOrigin).orEmpty() else ""
                val host = if (canonicalOrigin.isNotEmpty()) {
                    parseOrigin(canonicalOrigin)?.host ?: h
                } else {
                    h
                }
                out.add(
                    Entry(
                        id = entryId(canonicalOrigin, host, u),
                        host = host,
                        user = u,
                        pass = ob.optString("p", ""),
                        updated = ob.optLong("t", 0L),
                        origin = canonicalOrigin
                    )
                )
            }
            out
        } catch (_: Exception) {
            null
        }
    }

    private fun mergeEntriesInPlace(base: MutableList<Entry>, incoming: List<Entry>) {
        for (inc in incoming) {
            val existing = base.firstOrNull {
                it.origin == inc.origin && it.host == inc.host && it.user == inc.user
            }
            if (existing != null) {
                if (inc.updated > existing.updated) {
                    existing.pass = inc.pass
                    existing.updated = inc.updated
                }
                existing.id = entryId(inc.origin, inc.host, inc.user)
            } else {
                base.add(
                    Entry(
                        id = entryId(inc.origin, inc.host, inc.user),
                        host = inc.host,
                        user = inc.user,
                        pass = inc.pass,
                        updated = inc.updated,
                        origin = inc.origin
                    )
                )
            }
        }
    }

    private fun sealVerified(cipher: VaultCipher, json: String): String? {
        val sealed = cipher.seal(json) ?: return null
        if (sealed.isEmpty()) return null
        val roundTrip = cipher.unseal(sealed) ?: return null
        return if (roundTrip == json) sealed else null
    }

    private fun readOutcome(c: Context): ReadOutcome {
        val p = prefs(c)
        val cipher = activeCipher
        val blob = p.getString(BLOB, null)
        val plain = p.getString(KEY, null)

        if (!blob.isNullOrEmpty()) {
            val json = cipher.unseal(blob)
                ?: return ReadOutcome.DecryptFailed(hasLegacyKey = !plain.isNullOrEmpty())
            val entries = parseStrict(json)
                ?: return ReadOutcome.DecryptFailed(hasLegacyKey = !plain.isNullOrEmpty())

            var hasCorruptLegacy = false
            var migratedLegacy = false

            if (plain != null) {
                if (plain.isBlank()) {
                    p.edit().remove(KEY).commit()
                } else {
                    val legacyEntries = parseStrict(plain)
                    if (legacyEntries == null) {
                        // Preserve unexpected/corrupt legacy data instead of silently deleting it.
                        hasCorruptLegacy = true
                    } else if (legacyEntries.isEmpty()) {
                        p.edit().remove(KEY).commit()
                    } else {
                        mergeEntriesInPlace(entries, legacyEntries)
                        val capped = capEntries(entries)
                        val upgraded = sealVerified(cipher, serialize(capped))
                        if (upgraded != null) {
                            val committed = p.edit()
                                .putString(BLOB, upgraded)
                                .remove(KEY)
                                .commit()
                            if (committed) {
                                migratedLegacy = true
                                return ReadOutcome.Loaded(
                                    entries = capped,
                                    fromLegacyPlaintext = false,
                                    hasCorruptLegacy = false
                                )
                            }
                        }
                        // Migration failed: keep KEY intact so no legacy credential is lost.
                        hasCorruptLegacy = true
                    }
                }
            }

            if (!migratedLegacy && blob.startsWith(BLOB_TAG_V1)) {
                val upgradedV2 = sealVerified(cipher, serialize(entries))
                if (upgradedV2 != null) {
                    p.edit().putString(BLOB, upgradedV2).commit()
                }
            }

            return ReadOutcome.Loaded(
                entries = entries,
                fromLegacyPlaintext = false,
                hasCorruptLegacy = hasCorruptLegacy
            )
        }

        if (!plain.isNullOrEmpty()) {
            val legacyEntries = parseStrict(plain)
                ?: return ReadOutcome.Loaded(
                    entries = mutableListOf(),
                    fromLegacyPlaintext = true,
                    hasCorruptLegacy = true
                )
            if (legacyEntries.isEmpty()) {
                p.edit().remove(KEY).commit()
                return ReadOutcome.Empty
            }

            val sealed = sealVerified(cipher, serialize(legacyEntries))
            if (sealed != null) {
                val committed = p.edit()
                    .putString(BLOB, sealed)
                    .remove(KEY)
                    .commit()
                if (committed) {
                    return ReadOutcome.Loaded(
                        entries = legacyEntries,
                        fromLegacyPlaintext = false,
                        hasCorruptLegacy = false
                    )
                }
            }
            // Encryption unavailable or failed: keep existing legacy credentials untouched (read-only).
            return ReadOutcome.Loaded(
                entries = legacyEntries,
                fromLegacyPlaintext = true,
                hasCorruptLegacy = false
            )
        }

        if (plain != null) {
            p.edit().remove(KEY).commit()
        }
        return ReadOutcome.Empty
    }

    private fun capEntries(all: MutableList<Entry>): MutableList<Entry> {
        return if (all.size > MAX_ENTRIES) {
            all.sortedBy { it.updated }.takeLast(MAX_ENTRIES).toMutableList()
        } else {
            all
        }
    }

    /**
     * Fail-closed encrypted write. Never writes plaintext credentials to SharedPreferences.
     * Returns true only when AES-GCM encryption succeeds and the write commits.
     */
    private fun writeEncrypted(
        c: Context,
        all: List<Entry>,
        removeLegacyKey: Boolean
    ): Boolean {
        val json = serialize(all)
        val blob = activeCipher.seal(json) ?: return false
        if (blob.isEmpty()) return false
        val editor = prefs(c).edit().putString(BLOB, blob)
        if (removeLegacyKey) {
            editor.remove(KEY)
        }
        return editor.commit()
    }

    fun vaultStatus(c: Context): VaultStatus = synchronized(vaultLock) {
        val p = prefs(c)
        val cipher = activeCipher
        val blob = p.getString(BLOB, null)
        val hasPlain = !p.getString(KEY, null).isNullOrEmpty()

        if (!blob.isNullOrEmpty()) {
            val decrypted = cipher.unseal(blob)
            if (decrypted == null || parseStrict(decrypted) == null) {
                return VaultStatus.DECRYPTION_FAILED
            }
            return if (hasPlain) {
                VaultStatus.LEGACY_PLAINTEXT_PENDING_MIGRATION
            } else {
                VaultStatus.OK
            }
        }
        if (hasPlain) {
            return if (cipher.isAvailable()) {
                VaultStatus.LEGACY_PLAINTEXT_PENDING_MIGRATION
            } else {
                VaultStatus.ENCRYPTION_UNAVAILABLE
            }
        }
        return if (cipher.isAvailable()) VaultStatus.OK else VaultStatus.ENCRYPTION_UNAVAILABLE
    }

    fun isEncryptionAvailable(): Boolean = synchronized(vaultLock) {
        activeCipher.isAvailable()
    }

    fun isEncrypted(c: Context): Boolean = synchronized(vaultLock) {
        val p = prefs(c)
        val blob = p.getString(BLOB, null)
        val hasPlain = !p.getString(KEY, null).isNullOrEmpty()
        blob != null &&
            (blob.startsWith(BLOB_TAG_V2) || blob.startsWith(BLOB_TAG_V1)) &&
            !hasPlain
    }

    fun hasLegacyPlaintext(c: Context): Boolean = synchronized(vaultLock) {
        !prefs(c).getString(KEY, null).isNullOrEmpty()
    }

    fun hasUnreadableVault(c: Context): Boolean = synchronized(vaultLock) {
        val blob = prefs(c).getString(BLOB, null)
        if (blob.isNullOrEmpty()) return false
        val decrypted = activeCipher.unseal(blob) ?: return true
        parseStrict(decrypted) == null
    }

    fun list(c: Context): List<Entry> = synchronized(vaultLock) {
        when (val outcome = readOutcome(c)) {
            is ReadOutcome.Loaded -> outcome.entries.sortedByDescending { it.updated }
            ReadOutcome.Empty, is ReadOutcome.DecryptFailed -> emptyList()
        }
    }

    /**
     * Finds all credentials matching the exact origin (scheme, host, port), ordered with
     * origin-pinned entries first and legacy HTTPS-only entries after, each newest-updated first.
     */
    fun findAllForOrigin(c: Context, url: String?): List<Entry> {
        val target = parseOrigin(url) ?: return emptyList()
        val all = list(c)
        val pinned = mutableListOf<Entry>()
        val legacy = mutableListOf<Entry>()
        val seenIds = LinkedHashSet<String>()
        for (e in all) {
            if (!entryMatchesOrigin(e, target)) continue
            if (!seenIds.add(e.id)) continue
            if (e.origin.isNotEmpty()) {
                pinned.add(e)
            } else {
                legacy.add(e)
            }
        }
        if (legacy.isEmpty()) return pinned
        val combined = ArrayList<Entry>(pinned.size + legacy.size)
        combined.addAll(pinned)
        combined.addAll(legacy)
        return combined
    }

    /**
     * Finds a credential matching the exact origin (scheme, host, port).
     * Legacy entries without a recorded origin only match HTTPS default port 443 with exact host equality.
     */
    fun findForOrigin(c: Context, url: String?): Entry? {
        return findAllForOrigin(c, url).firstOrNull()
    }

    /**
     * Looks up a credential by full URL (exact origin match) or bare host (exact host match only; no subdomains).
     */
    fun find(c: Context, hostOrUrl: String?): Entry? {
        if (hostOrUrl == null) return null
        if (hostOrUrl.contains("://")) {
            return findForOrigin(c, hostOrUrl)
        }
        val h = normalize(hostOrUrl) ?: return null
        val all = list(c)
        var fallback: Entry? = null
        for (e in all) {
            val entryHost = normalize(e.host) ?: continue
            if (entryHost != h) continue
            if (e.origin.startsWith("https://")) return e
            if (fallback == null) fallback = e
        }
        return fallback
    }

    /**
     * Saves or updates a credential pinned to an exact origin (scheme, host, port).
     * Fails closed and returns false if encryption fails or an existing encrypted vault cannot be decrypted.
     */
    fun saveForOrigin(c: Context, url: String?, user: String?, pass: String?): Boolean {
        val parsed = parseOrigin(url) ?: return false
        val u = user?.trim().orEmpty()
        val p = pass.orEmpty()
        val t = System.currentTimeMillis()
        synchronized(vaultLock) {
            val outcome = readOutcome(c)
            if (outcome is ReadOutcome.DecryptFailed) {
                return false
            }
            val (all, hasCorruptLegacy) = when (outcome) {
                is ReadOutcome.Loaded -> outcome.entries to outcome.hasCorruptLegacy
                ReadOutcome.Empty -> mutableListOf<Entry>() to false
                is ReadOutcome.DecryptFailed -> return false
            }
            val exactExisting = all.firstOrNull { it.origin == parsed.origin && it.user == u }
            val legacyUpgrade = if (exactExisting == null && parsed.scheme == "https" && parsed.port == 443) {
                all.firstOrNull {
                    it.origin.isEmpty() && normalize(it.host) == parsed.host && it.user == u
                }
            } else {
                null
            }
            val existing = exactExisting ?: legacyUpgrade
            if (existing != null) {
                existing.host = parsed.host
                existing.origin = parsed.origin
                existing.pass = p
                existing.updated = t
                existing.id = entryId(parsed.origin, parsed.host, u)
            } else {
                all.add(
                    Entry(
                        id = entryId(parsed.origin, parsed.host, u),
                        host = parsed.host,
                        user = u,
                        pass = p,
                        updated = t,
                        origin = parsed.origin
                    )
                )
            }
            val capped = capEntries(all)
            return writeEncrypted(c, capped, removeLegacyKey = !hasCorruptLegacy)
        }
    }

    /**
     * Saves or updates a credential using authenticated Keystore encryption.
     * Full URLs are pinned to their exact origin. Bare hostnames default to HTTPS to prevent plaintext HTTP autofill.
     * Fails closed and returns false if encryption fails or an existing encrypted vault cannot be decrypted.
     */
    fun save(c: Context, hostOrUrl: String?, user: String?, pass: String?): Boolean {
        val raw = hostOrUrl?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val targetUrl = if ("://" in raw) raw else "https://$raw"
        return saveForOrigin(c, targetUrl, user, pass)
    }

    /**
     * Removes a credential entry by ID. Fails closed if the existing vault cannot be decrypted
     * or if re-encrypting the remaining entries fails.
     */
    fun remove(c: Context, id: String?): Boolean {
        if (id == null) return false
        synchronized(vaultLock) {
            val outcome = readOutcome(c)
            if (outcome !is ReadOutcome.Loaded) return false
            val removed = outcome.entries.removeAll { it.id == id }
            if (!removed) return false
            if (outcome.entries.isEmpty()) {
                val editor = prefs(c).edit().remove(BLOB)
                if (!outcome.hasCorruptLegacy) {
                    editor.remove(KEY)
                }
                return editor.commit()
            }
            return writeEncrypted(
                c,
                outcome.entries,
                removeLegacyKey = !outcome.hasCorruptLegacy
            )
        }
    }

    fun count(c: Context): Int = list(c).size

    fun clear(c: Context) {
        synchronized(vaultLock) {
            prefs(c).edit().remove(KEY).remove(BLOB).commit()
        }
    }

    fun importChromeCsv(c: Context, input: InputStream?): Int {
        if (input == null) return 0
        val buf = ByteArrayOutputStream()
        val tmp = ByteArray(8192)
        var n: Int
        while (input.read(tmp).also { n = it } != -1) buf.write(tmp, 0, n)
        var csv = String(buf.toByteArray(), StandardCharsets.UTF_8)
        if (csv.startsWith("\uFEFF")) csv = csv.substring(1)
        val rows = parseCsv(csv)
        if (rows.isEmpty()) return 0
        val header = rows[0]
        var urlIdx = -1
        var userIdx = -1
        var passIdx = -1
        for (i in header.indices) {
            when (header[i].trim().lowercase(Locale.ROOT)) {
                "url" -> urlIdx = i
                "username" -> userIdx = i
                "password" -> passIdx = i
            }
        }
        if (urlIdx < 0 || passIdx < 0) return 0

        val parsedEntries = mutableListOf<Entry>()
        val now = System.currentTimeMillis()
        for (i in 1 until rows.size) {
            val row = rows[i]
            val url = row.getOrNull(urlIdx)
            val pass = row.getOrNull(passIdx)
            if (url.isNullOrEmpty() || pass.isNullOrEmpty()) continue
            val parsed = parseOrigin(url) ?: continue
            val u = row.getOrNull(userIdx)?.trim().orEmpty()
            parsedEntries.add(
                Entry(
                    id = entryId(parsed.origin, parsed.host, u),
                    host = parsed.host,
                    user = u,
                    pass = pass,
                    updated = now,
                    origin = parsed.origin
                )
            )
        }
        if (parsedEntries.isEmpty()) return 0

        synchronized(vaultLock) {
            val outcome = readOutcome(c)
            if (outcome is ReadOutcome.DecryptFailed) {
                throw VaultEncryptionException("vault decryption failed")
            }
            val (all, hasCorruptLegacy) = when (outcome) {
                is ReadOutcome.Loaded -> outcome.entries to outcome.hasCorruptLegacy
                ReadOutcome.Empty -> mutableListOf<Entry>() to false
                is ReadOutcome.DecryptFailed -> throw VaultEncryptionException("vault decryption failed")
            }
            for (inc in parsedEntries) {
                val existing = all.firstOrNull {
                    it.origin == inc.origin && it.host == inc.host && it.user == inc.user
                }
                if (existing != null) {
                    existing.pass = inc.pass
                    existing.updated = inc.updated
                    existing.id = inc.id
                } else {
                    all.add(inc)
                }
            }
            val capped = capEntries(all)
            val ok = writeEncrypted(c, capped, removeLegacyKey = !hasCorruptLegacy)
            if (!ok) {
                throw VaultEncryptionException("vault encryption unavailable")
            }
            return parsedEntries.size
        }
    }

    private fun parseCsv(csv: String): List<Array<String>> {
        val rows = mutableListOf<Array<String>>()
        var fields = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = csv.length
        while (i < len) {
            val ch = csv[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && csv[i + 1] == '"') {
                        cur.append('"')
                        i += 2
                        continue
                    }
                    inQuotes = false
                    i++
                    continue
                }
                cur.append(ch)
                i++
                continue
            }
            when (ch) {
                '"' -> {
                    inQuotes = true
                    i++
                }
                ',' -> {
                    fields.add(cur.toString())
                    cur.setLength(0)
                    i++
                }
                '\r' -> {
                    fields.add(cur.toString())
                    cur.setLength(0)
                    rows.add(fields.toTypedArray())
                    fields = mutableListOf()
                    if (i + 1 < len && csv[i + 1] == '\n') i++
                    i++
                }
                '\n' -> {
                    fields.add(cur.toString())
                    cur.setLength(0)
                    rows.add(fields.toTypedArray())
                    fields = mutableListOf()
                    i++
                }
                else -> {
                    cur.append(ch)
                    i++
                }
            }
        }
        if (cur.isNotEmpty() || fields.isNotEmpty()) {
            fields.add(cur.toString())
            rows.add(fields.toTypedArray())
        }
        return rows
    }

    fun backup(c: Context, out: OutputStream, passphrase: String) {
        writeWrapped(out, "passwords", exportArray(c), passphrase)
    }

    internal fun exportArray(c: Context): JSONArray = synchronized(vaultLock) {
        val outcome = readOutcome(c)
        if (outcome is ReadOutcome.DecryptFailed) {
            throw VaultEncryptionException("vault decryption failed")
        }
        val entries = when (outcome) {
            is ReadOutcome.Loaded -> outcome.entries.sortedByDescending { it.updated }
            ReadOutcome.Empty -> emptyList()
            is ReadOutcome.DecryptFailed -> throw VaultEncryptionException("vault decryption failed")
        }
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("h", e.host)
                    put("u", e.user)
                    put("p", e.pass)
                    put("t", e.updated)
                    if (e.origin.isNotEmpty()) {
                        put("o", e.origin)
                    }
                }
            )
        }
        arr
    }

    private fun deriveBackupKey(passphrase: String, salt: ByteArray, kdf: String, iter: Int): Pair<SecretKeySpec, String> {
        val chosen = if (kdf == "PBKDF2WithHmacSHA256" && Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            "PBKDF2WithHmacSHA1"
        } else {
            kdf
        }
        val factory = try {
            SecretKeyFactory.getInstance(chosen) to chosen
        } catch (_: NoSuchAlgorithmException) {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1") to "PBKDF2WithHmacSHA1"
        }
        val chars = passphrase.toCharArray()
        val spec = PBEKeySpec(chars, salt, iter, PBKDF2_KEY_BITS)
        var rawBytes: ByteArray? = null
        return try {
            val raw = factory.first.generateSecret(spec)
            rawBytes = raw.encoded
            SecretKeySpec(rawBytes, "AES") to factory.second
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
            rawBytes?.fill(0)
        }
    }

    internal fun writeWrapped(out: OutputStream, kind: String, payload: Any, passphrase: String) {
        val rawJson = payload.toString().toByteArray(StandardCharsets.UTF_8)
        val gzBuf = ByteArrayOutputStream()
        GZIPOutputStream(gzBuf).use { it.write(rawJson) }
        val plainBytes = gzBuf.toByteArray()

        val rnd = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rnd.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rnd.nextBytes(it) }
        val preferredKdf = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            "PBKDF2WithHmacSHA256"
        } else {
            "PBKDF2WithHmacSHA1"
        }
        val (key, actualKdf) = deriveBackupKey(passphrase, salt, preferredKdf, PBKDF2_ITER_V2)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val enc = cipher.doFinal(plainBytes)
        val wrap = JSONObject().apply {
            put("app", "cryndal-browser")
            put("kind", kind)
            put("v", 2)
            put("cipher", "AES-256-GCM")
            put("comp", "gzip")
            put("kdf", actualKdf)
            put("iter", PBKDF2_ITER_V2)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(enc, Base64.NO_WRAP))
        }
        out.write(wrap.toString().toByteArray(StandardCharsets.UTF_8))
        out.flush()
    }

    internal fun readWrapped(input: InputStream?, passphrase: String): Any {
        requireNotNull(input) { "no input stream" }
        val buf = ByteArrayOutputStream()
        val tmp = ByteArray(8192)
        var n: Int
        while (input.read(tmp).also { n = it } != -1) buf.write(tmp, 0, n)
        val text = String(buf.toByteArray(), StandardCharsets.UTF_8)
        val wrap = JSONObject(JSONTokener(text))
        if (wrap.optString("app", "") != "cryndal-browser") {
            throw IllegalArgumentException("unknown backup format")
        }
        val ver = (wrap.opt("v") as? Number)?.toInt() ?: 0
        if (ver != 1 && ver != 2) {
            throw IllegalArgumentException("unknown backup format")
        }
        val salt = Base64.decode(wrap.optString("salt", ""), Base64.NO_WRAP)
        val iv = Base64.decode(wrap.optString("iv", ""), Base64.NO_WRAP)
        val enc = Base64.decode(wrap.optString("data", ""), Base64.NO_WRAP)
        if (salt.isEmpty() || iv.size != IV_BYTES || enc.size < GCM_TAG_BYTES) {
            throw GeneralSecurityException("wrong passphrase or corrupt backup file")
        }
        val kdf = wrap.optString("kdf", "PBKDF2WithHmacSHA1").ifBlank { "PBKDF2WithHmacSHA1" }
        val iter = wrap.optInt("iter", if (ver == 2) PBKDF2_ITER_V2 else PBKDF2_ITER).coerceIn(10000, 1000000)
        val comp = wrap.optString("comp", "")
        val decrypted: String = try {
            val (key, _) = deriveBackupKey(passphrase, salt, kdf, iter)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = cipher.doFinal(enc)
            if (comp == "gzip") {
                GZIPInputStream(ByteArrayInputStream(plain)).use { gz ->
                    val outBytes = ByteArrayOutputStream()
                    val gTmp = ByteArray(8192)
                    var gn: Int
                    while (gz.read(gTmp).also { gn = it } != -1) outBytes.write(gTmp, 0, gn)
                    String(outBytes.toByteArray(), StandardCharsets.UTF_8)
                }
            } else {
                String(plain, StandardCharsets.UTF_8)
            }
        } catch (_: GeneralSecurityException) {
            throw GeneralSecurityException("wrong passphrase or corrupt backup file")
        }
        val o = JSONTokener(decrypted).nextValue()
        if (o !is JSONArray && o !is JSONObject) {
            throw IllegalArgumentException("corrupt backup data")
        }
        return o
    }

    internal fun mergeArray(c: Context, arr: JSONArray): Int = synchronized(vaultLock) {
        val outcome = readOutcome(c)
        if (outcome is ReadOutcome.DecryptFailed) {
            throw VaultEncryptionException("vault decryption failed")
        }
        if (arr.length() == 0) return 0
        val (all, hasCorruptLegacy) = when (outcome) {
            is ReadOutcome.Loaded -> outcome.entries to outcome.hasCorruptLegacy
            ReadOutcome.Empty -> mutableListOf<Entry>() to false
            is ReadOutcome.DecryptFailed -> throw VaultEncryptionException("vault decryption failed")
        }
        var added = 0
        for (i in 0 until arr.length()) {
            val ob = arr.optJSONObject(i) ?: continue
            val h = ob.optString("h", "")
            val u = ob.optString("u", "")
            val p = ob.optString("p", "")
            val t = ob.optLong("t", 0L)
            val rawOrigin = ob.optString("o", "")
            val o = if (rawOrigin.isNotEmpty()) originOf(rawOrigin).orEmpty() else ""
            val host = if (o.isNotEmpty()) parseOrigin(o)?.host ?: h else h
            val existing = all.firstOrNull {
                it.origin == o && it.host == host && it.user == u
            }
            if (existing != null) {
                if (t >= existing.updated) {
                    existing.pass = p
                    existing.updated = t
                }
                existing.id = entryId(o, host, u)
            } else {
                all.add(
                    Entry(
                        id = entryId(o, host, u),
                        host = host,
                        user = u,
                        pass = p,
                        updated = t,
                        origin = o
                    )
                )
            }
            added++
        }
        val capped = capEntries(all)
        val ok = writeEncrypted(c, capped, removeLegacyKey = !hasCorruptLegacy)
        if (!ok) {
            throw VaultEncryptionException("vault encryption unavailable")
        }
        added
    }

    fun restore(c: Context, input: InputStream, passphrase: String): Int {
        val o = readWrapped(input, passphrase)
        if (o is JSONObject) {
            val vault = o.optJSONArray("vault") ?: return 0
            return mergeArray(c, vault)
        }
        if (o !is JSONArray) throw IllegalArgumentException("unknown backup format")
        return mergeArray(c, o)
    }
}
