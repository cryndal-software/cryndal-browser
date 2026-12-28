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
import android.security.KeyPairGeneratorSpec
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.RequiresApi
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Arrays
import java.util.Calendar
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.security.auth.x500.X500Principal

object AiKeyStore {
    internal const val PREFS = "cryndal_ai_keys"
    internal const val KEY_ACTIVE = "ai_custom_key"
    internal const val KEY_PREFIX = "ai_key_"
    private const val WRAPPED_DEK_KEY = "__wrapped_dek_v2"
    internal const val BLOB_TAG_V1 = "v1:"
    internal const val BLOB_TAG_V2_RSA = "v2-rsa:"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val KS_ALIAS = "cryndal_ai_keys_master"
    private const val KS_RSA_ALIAS = "cryndal_ai_keys_rsa_wrap"
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = 16
    private const val IV_BYTES = 12
    private const val DEK_BYTES = 32

    internal interface KeyCipher {
        fun isAvailable(): Boolean
        fun seal(plain: String, aad: String): String?
        fun unseal(blob: String, aad: String): String?
    }

    internal interface RsaKeyWrapper {
        fun wrap(dek: ByteArray): ByteArray?
        fun unwrap(wrapped: ByteArray): ByteArray?
        fun hasExistingKey(): Boolean
    }

    private val lock = Any()
    private val defaultApi23Cipher: KeyCipher = AndroidKeystoreAesCipher()

    @Volatile
    private var overrideCipher: KeyCipher? = null

    @Volatile
    private var overrideRsaWrapper: RsaKeyWrapper? = null

    internal fun setCipherForTesting(cipher: KeyCipher?) {
        synchronized(lock) {
            overrideCipher = cipher
        }
    }

    internal fun setRsaWrapperForTesting(wrapper: RsaKeyWrapper?) {
        synchronized(lock) {
            overrideRsaWrapper = wrapper
        }
    }

    private fun isKeystoreAesSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean {
        return sdkInt >= Build.VERSION_CODES.M
    }

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    private fun isValidSlot(slot: String): Boolean {
        return slot == KEY_ACTIVE || (slot.startsWith(KEY_PREFIX) && slot.length > KEY_PREFIX.length)
    }

    private fun aadFor(slot: String): String = "cryndal_ai_keys:v1|$slot"

    fun providerSlot(providerId: String): String = "$KEY_PREFIX$providerId"

    private fun activeSealCipher(store: SharedPreferences, context: Context?): KeyCipher {
        overrideCipher?.let { return it }
        return if (isKeystoreAesSupported()) {
            defaultApi23Cipher
        } else {
            RsaEnvelopeCipher(store, overrideRsaWrapper ?: AndroidKeystoreRsaWrapper(context?.applicationContext))
        }
    }

    private fun unsealBlob(
        store: SharedPreferences,
        blob: String,
        slot: String,
        context: Context?
    ): String? {
        val aad = aadFor(slot)
        overrideCipher?.let { return it.unseal(blob, aad) }
        return when {
            blob.startsWith(BLOB_TAG_V1) -> {
                if (isKeystoreAesSupported()) defaultApi23Cipher.unseal(blob, aad) else null
            }
            blob.startsWith(BLOB_TAG_V2_RSA) -> {
                RsaEnvelopeCipher(store, overrideRsaWrapper ?: AndroidKeystoreRsaWrapper(context?.applicationContext))
                    .unseal(blob, aad)
            }
            else -> null
        }
    }

    /**
     * Migrates any legacy plaintext API keys from [legacyPrefs] into the Keystore-encrypted
     * [PREFS] file (using native AES-256-GCM on API 23+ or RSA-wrapped AES-256-GCM envelope
     * encryption on API 21–22). Legacy entries are removed only after verified round-trip.
     */
    fun migrateLegacyKeys(context: Context, legacyPrefs: SharedPreferences) {
        val appCtx = context.applicationContext
        synchronized(lock) {
            val legacyKeys = try {
                legacyPrefs.all.keys.filter { it == KEY_ACTIVE || it.startsWith(KEY_PREFIX) }
            } catch (_: Exception) {
                return
            }
            if (legacyKeys.isEmpty()) return

            val store = prefs(appCtx)
            val cipher = activeSealCipher(store, appCtx)
            val removeEditor = legacyPrefs.edit()
            var removedAny = false

            for (slot in legacyKeys) {
                val raw = try {
                    legacyPrefs.getString(slot, null)
                } catch (_: Exception) {
                    null
                }
                if (raw.isNullOrBlank()) {
                    removeEditor.remove(slot)
                    removedAny = true
                    continue
                }
                if (!cipher.isAvailable()) continue
                val aad = aadFor(slot)
                val sealed = cipher.seal(raw, aad) ?: continue
                val verified = unsealBlob(store, sealed, slot, appCtx)
                if (verified != raw) continue
                if (store.edit().putString(slot, sealed).commit()) {
                    removeEditor.remove(slot)
                    removedAny = true
                }
            }
            if (removedAny) {
                removeEditor.apply()
            }
        }
    }

    fun getKey(context: Context, slot: String, legacyPrefs: SharedPreferences? = null): String {
        val appCtx = context.applicationContext
        if (!isValidSlot(slot)) return ""
        synchronized(lock) {
            if (legacyPrefs != null) {
                migrateLegacyKeys(appCtx, legacyPrefs)
            }
            val store = prefs(appCtx)
            val sealed = store.getString(slot, null)
            if (!sealed.isNullOrBlank()) {
                val plain = unsealBlob(store, sealed, slot, appCtx) ?: return ""
                // Transparently upgrade API 21-22 RSA-envelope blobs to native API 23+ AES-GCM.
                if (overrideCipher == null &&
                    isKeystoreAesSupported() &&
                    sealed.startsWith(BLOB_TAG_V2_RSA) &&
                    defaultApi23Cipher.isAvailable()
                ) {
                    val aad = aadFor(slot)
                    val upgraded = defaultApi23Cipher.seal(plain, aad)
                    if (upgraded != null && defaultApi23Cipher.unseal(upgraded, aad) == plain) {
                        store.edit().putString(slot, upgraded).apply()
                    }
                }
                return plain
            }
            if (legacyPrefs != null) {
                return legacyPrefs.getString(slot, "").orEmpty()
            }
            return ""
        }
    }

    /**
     * Encrypts and persists an API key for [slot]. Fails closed (returns false without writing
     * plaintext) if Keystore encryption is unavailable or fails.
     * Blank values clear the stored key.
     */
    fun putKey(
        context: Context,
        slot: String,
        apiKey: String,
        legacyPrefs: SharedPreferences? = null
    ): Boolean {
        val appCtx = context.applicationContext
        if (!isValidSlot(slot)) return false
        synchronized(lock) {
            val store = prefs(appCtx)
            if (apiKey.isEmpty()) {
                val cleared = store.edit().remove(slot).commit()
                legacyPrefs?.edit()?.remove(slot)?.apply()
                return cleared
            }
            val cipher = activeSealCipher(store, appCtx)
            if (!cipher.isAvailable()) return false
            val aad = aadFor(slot)
            val sealed = cipher.seal(apiKey, aad) ?: return false
            if (unsealBlob(store, sealed, slot, appCtx) != apiKey) return false
            val saved = store.edit().putString(slot, sealed).commit()
            if (saved) {
                legacyPrefs?.edit()?.remove(slot)?.apply()
            }
            return saved
        }
    }

    internal fun exportKeysForBackup(
        context: Context,
        legacyPrefs: SharedPreferences? = null
    ): org.json.JSONObject {
        val appCtx = context.applicationContext
        val out = org.json.JSONObject()
        synchronized(lock) {
            if (legacyPrefs != null) {
                migrateLegacyKeys(appCtx, legacyPrefs)
            }
            val store = prefs(appCtx)
            val candidateSlots = linkedSetOf<String>()
            store.all.keys.filterTo(candidateSlots) { isValidSlot(it) }
            legacyPrefs?.all?.keys?.filterTo(candidateSlots) { isValidSlot(it) }
            for (slot in candidateSlots) {
                val secret = getKey(context, slot, legacyPrefs)
                if (secret.isNotBlank()) {
                    out.put(slot, secret)
                }
            }
        }
        return out
    }

    internal fun restoreKeysFromBackup(
        context: Context,
        keysObj: org.json.JSONObject?,
        legacyPrefs: SharedPreferences? = null
    ): Int {
        if (keysObj == null || keysObj.length() == 0) return 0
        var restored = 0
        val keys = keysObj.keys()
        while (keys.hasNext()) {
            val slot = keys.next()
            if (!isValidSlot(slot)) continue
            val value = keysObj.optString(slot, "").trim()
            if (value.isNotEmpty() && putKey(context, slot, value, legacyPrefs)) {
                restored++
            }
        }
        return restored
    }

    /**
     * API 21–22 envelope cipher: generates a random 256-bit AES DEK, wraps it using an
     * AndroidKeyStore RSA key pair (supported since API 18), and encrypts secrets with
     * AES-256-GCM + random 12-byte IV + slot-bound AAD.
     */
    internal class RsaEnvelopeCipher(
        private val store: SharedPreferences,
        private val rsaWrapper: RsaKeyWrapper
    ) : KeyCipher {
        override fun isAvailable(): Boolean {
            val dek = getOrCreateDek() ?: return false
            Arrays.fill(dek, 0)
            return true
        }

        override fun seal(plain: String, aad: String): String? {
            val dek = getOrCreateDek() ?: return null
            return try {
                val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(dek, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
                val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
                if (ct.size < GCM_TAG_BYTES) return null
                val out = ByteArray(iv.size + ct.size)
                System.arraycopy(iv, 0, out, 0, iv.size)
                System.arraycopy(ct, 0, out, iv.size, ct.size)
                BLOB_TAG_V2_RSA + Base64.encodeToString(out, Base64.NO_WRAP)
            } catch (_: Exception) {
                null
            } finally {
                Arrays.fill(dek, 0)
            }
        }

        override fun unseal(blob: String, aad: String): String? {
            if (!blob.startsWith(BLOB_TAG_V2_RSA)) return null
            val dek = getExistingDek() ?: return null
            return try {
                val all = Base64.decode(blob.substring(BLOB_TAG_V2_RSA.length), Base64.NO_WRAP)
                if (all.size < IV_BYTES + GCM_TAG_BYTES) return null
                val iv = all.copyOfRange(0, IV_BYTES)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(dek, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
                String(cipher.doFinal(all, IV_BYTES, all.size - IV_BYTES), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                null
            } finally {
                Arrays.fill(dek, 0)
            }
        }

        private fun getExistingDek(): ByteArray? {
            val wrappedB64 = store.getString(WRAPPED_DEK_KEY, null) ?: return null
            if (!rsaWrapper.hasExistingKey()) return null
            return try {
                val wrapped = Base64.decode(wrappedB64, Base64.NO_WRAP)
                val dek = rsaWrapper.unwrap(wrapped) ?: return null
                if (dek.size != DEK_BYTES) {
                    Arrays.fill(dek, 0)
                    return null
                }
                dek
            } catch (_: Exception) {
                null
            }
        }

        private fun getOrCreateDek(): ByteArray? {
            getExistingDek()?.let { return it }
            // Never overwrite an already-persisted wrapped DEK if unwrapping failed.
            if (store.contains(WRAPPED_DEK_KEY)) return null
            val dek = ByteArray(DEK_BYTES)
            SecureRandom().nextBytes(dek)
            val wrapped = rsaWrapper.wrap(dek) ?: run {
                Arrays.fill(dek, 0)
                return null
            }
            val verify = rsaWrapper.unwrap(wrapped)
            if (verify == null || !verify.contentEquals(dek)) {
                verify?.let { Arrays.fill(it, 0) }
                Arrays.fill(dek, 0)
                return null
            }
            Arrays.fill(verify, 0)
            val committed = store.edit()
                .putString(WRAPPED_DEK_KEY, Base64.encodeToString(wrapped, Base64.NO_WRAP))
                .commit()
            if (!committed) {
                Arrays.fill(dek, 0)
                return null
            }
            return dek
        }
    }

    @Suppress("DEPRECATION")
    private class AndroidKeystoreRsaWrapper(private val context: Context?) : RsaKeyWrapper {
        override fun hasExistingKey(): Boolean = try {
            val ks = KeyStore.getInstance(KEYSTORE)
            ks.load(null)
            ks.containsAlias(KS_RSA_ALIAS)
        } catch (_: Exception) {
            false
        }

        override fun wrap(dek: ByteArray): ByteArray? {
            return try {
                val ks = loadOrCreateRsaKey() ?: return null
                val pubKey = ks.getCertificate(KS_RSA_ALIAS)?.publicKey ?: return null
                val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
                cipher.init(Cipher.ENCRYPT_MODE, pubKey)
                cipher.doFinal(dek)
            } catch (_: Exception) {
                null
            }
        }

        override fun unwrap(wrapped: ByteArray): ByteArray? {
            return try {
                val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
                if (!ks.containsAlias(KS_RSA_ALIAS)) return null
                val entry = ks.getEntry(KS_RSA_ALIAS, null) as? KeyStore.PrivateKeyEntry ?: return null
                val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
                cipher.init(Cipher.DECRYPT_MODE, entry.privateKey)
                cipher.doFinal(wrapped)
            } catch (_: Exception) {
                null
            }
        }

        private fun loadOrCreateRsaKey(): KeyStore? {
            val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KS_RSA_ALIAS)) return ks
            val ctx = context ?: return null
            val start = Calendar.getInstance()
            val end = Calendar.getInstance().apply { add(Calendar.YEAR, 30) }
            val spec = KeyPairGeneratorSpec.Builder(ctx)
                .setAlias(KS_RSA_ALIAS)
                .setSubject(X500Principal("CN=CryndalAiKeyWrap"))
                .setSerialNumber(BigInteger.ONE)
                .setStartDate(start.time)
                .setEndDate(end.time)
                .setKeySize(2048)
                .build()
            val kpg = KeyPairGenerator.getInstance("RSA", KEYSTORE)
            kpg.initialize(spec)
            kpg.generateKeyPair()
            return ks
        }
    }

    private class AndroidKeystoreAesCipher : KeyCipher {
        override fun isAvailable(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !isKeystoreAesSupported()) return false
            return Api23Keystore.getOrCreateKey() != null
        }

        override fun seal(plain: String, aad: String): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !isKeystoreAesSupported()) return null
            return try {
                val key = Api23Keystore.getOrCreateKey() ?: return null
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv ?: return null
                if (iv.size != IV_BYTES) return null
                cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
                val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
                if (ct.size < GCM_TAG_BYTES) return null
                val out = ByteArray(iv.size + ct.size)
                System.arraycopy(iv, 0, out, 0, iv.size)
                System.arraycopy(ct, 0, out, iv.size, ct.size)
                BLOB_TAG_V1 + Base64.encodeToString(out, Base64.NO_WRAP)
            } catch (_: Exception) {
                null
            }
        }

        override fun unseal(blob: String, aad: String): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !isKeystoreAesSupported()) return null
            if (!blob.startsWith(BLOB_TAG_V1)) return null
            return try {
                val key = Api23Keystore.getExistingKey() ?: return null
                val all = Base64.decode(blob.substring(BLOB_TAG_V1.length), Base64.NO_WRAP)
                if (all.size < IV_BYTES + GCM_TAG_BYTES) return null
                val iv = all.copyOfRange(0, IV_BYTES)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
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
}
