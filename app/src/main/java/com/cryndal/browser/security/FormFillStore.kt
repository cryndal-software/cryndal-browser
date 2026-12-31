/*
 * Copyright © 2026 Cryndal Software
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class FormFillProfile(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "Personal",
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val address: String = "",
    val city: String = "",
    val postalCode: String = "",
    val country: String = "",
    val isDefault: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val hasAnyData: Boolean
        get() = listOf(fullName, email, phone, address, city, postalCode, country).any { it.isNotBlank() }

    val summaryLine: String
        get() = listOf(fullName, email, phone).filter { it.isNotBlank() }.joinToString(" · ")
}

internal interface FormFillCipher {
    fun isAvailable(): Boolean
    fun seal(plain: String): String?
    fun unseal(blob: String): String?
}

/**
 * Encrypted local store for Cryndal FormFill personal information profiles.
 * Uses Android Keystore-backed AES-256-GCM encryption (separate key alias and AAD from Creds)
 * and fails closed — never writing plaintext personal info to disk.
 */
object FormFillStore {
    internal const val PREFS = "cryndal_formfill_vault"
    internal const val KEY_BLOB = "profiles_blob"
    internal const val BLOB_TAG_V1 = "ff1:"
    private val AAD_V1 = "cryndal_formfill:v1".toByteArray(StandardCharsets.UTF_8)

    private const val KEYSTORE = "AndroidKeyStore"
    private const val KS_ALIAS = "cryndal_formfill_key"
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = 16
    private const val MAX_PROFILES = 30
    private const val MAX_FIELD_LEN = 240

    private val lock = Any()
    private val _profiles = MutableStateFlow<List<FormFillProfile>>(emptyList())
    val profiles: StateFlow<List<FormFillProfile>> = _profiles.asStateFlow()

    @Volatile
    private var loaded = false

    private val defaultCipher: FormFillCipher = AndroidKeystoreFormFillCipher()

    @Volatile
    private var activeCipher: FormFillCipher = defaultCipher

    internal fun setCipherForTesting(cipher: FormFillCipher?) {
        synchronized(lock) {
            activeCipher = cipher ?: defaultCipher
            loaded = false
        }
    }

    private class AndroidKeystoreFormFillCipher : FormFillCipher {
        override fun isAvailable(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
            return Api23Keystore.getOrCreateKey() != null
        }

        override fun seal(plain: String): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
            return try {
                val key = Api23Keystore.getOrCreateKey() ?: return null
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv ?: return null
                if (iv.size != IV_BYTES) return null
                cipher.updateAAD(AAD_V1)
                val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
                if (ct.size < GCM_TAG_BYTES) return null
                val combined = ByteArray(iv.size + ct.size)
                System.arraycopy(iv, 0, combined, 0, iv.size)
                System.arraycopy(ct, 0, combined, iv.size, ct.size)
                BLOB_TAG_V1 + Base64.encodeToString(combined, Base64.NO_WRAP)
            } catch (_: Exception) {
                null
            }
        }

        override fun unseal(blob: String): String? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
            if (!blob.startsWith(BLOB_TAG_V1)) return null
            return try {
                val key = Api23Keystore.getExistingKey() ?: return null
                val all = Base64.decode(blob.substring(BLOB_TAG_V1.length), Base64.NO_WRAP)
                if (all.size < IV_BYTES + GCM_TAG_BYTES) return null
                val iv = all.copyOfRange(0, IV_BYTES)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(AAD_V1)
                String(cipher.doFinal(all, IV_BYTES, all.size - IV_BYTES), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.M)
    private object Api23Keystore {
        fun getExistingKey(): SecretKey? = try {
            val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            if (!ks.containsAlias(KS_ALIAS)) null
            else (ks.getEntry(KS_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
        } catch (_: Exception) {
            null
        }

        fun getOrCreateKey(): SecretKey? = try {
            val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KS_ALIAS)) {
                (ks.getEntry(KS_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            } else {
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
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEncryptionAvailable(): Boolean = synchronized(lock) { activeCipher.isAvailable() }

    fun init(context: Context): List<FormFillProfile> = synchronized(lock) {
        if (!loaded) {
            _profiles.value = readProfilesLocked(context) ?: emptyList()
            loaded = true
        }
        _profiles.value
    }

    fun list(context: Context): List<FormFillProfile> = synchronized(lock) {
        val current = readProfilesLocked(context) ?: emptyList()
        _profiles.value = current
        loaded = true
        current
    }

    fun save(context: Context, profile: FormFillProfile): Boolean = synchronized(lock) {
        val cleaned = sanitize(profile)
        if (!cleaned.hasAnyData) return false
        val existing = readProfilesLocked(context)
        if (existing == null && !prefs(context).getString(KEY_BLOB, null).isNullOrEmpty()) {
            // Existing encrypted blob cannot be decrypted: fail closed instead of overwriting.
            return false
        }
        val list = (existing ?: emptyList()).toMutableList()
        val makeDefault = cleaned.isDefault || list.isEmpty()
        val normalized = cleaned.copy(isDefault = makeDefault, updatedAt = System.currentTimeMillis())

        val idx = list.indexOfFirst { it.id == normalized.id }
        if (idx >= 0) {
            list[idx] = normalized
        } else {
            if (list.size >= MAX_PROFILES) return false
            list.add(0, normalized)
        }
        val final = if (makeDefault) {
            list.map { it.copy(isDefault = it.id == normalized.id) }
        } else {
            list
        }
        writeEncryptedLocked(context, final)
    }

    fun setDefault(context: Context, profileId: String): Boolean = synchronized(lock) {
        val list = readProfilesLocked(context) ?: return false
        if (list.none { it.id == profileId }) return false
        val updated = list.map { it.copy(isDefault = it.id == profileId) }
        writeEncryptedLocked(context, updated)
    }

    fun delete(context: Context, profileId: String): Boolean = synchronized(lock) {
        val list = readProfilesLocked(context) ?: return false
        val next = list.filterNot { it.id == profileId }.toMutableList()
        if (next.size == list.size) return false
        if (next.isEmpty()) {
            val ok = prefs(context).edit().remove(KEY_BLOB).commit()
            if (ok) _profiles.value = emptyList()
            return ok
        }
        if (next.none { it.isDefault }) {
            next[0] = next[0].copy(isDefault = true)
        }
        writeEncryptedLocked(context, next)
    }

    fun clear(context: Context) {
        synchronized(lock) {
            prefs(context).edit().remove(KEY_BLOB).commit()
            _profiles.value = emptyList()
            loaded = true
        }
    }

    fun exportBackupJson(context: Context): JSONArray = synchronized(lock) {
        val arr = JSONArray()
        list(context).forEach { arr.put(toJson(it)) }
        arr
    }

    fun restoreBackupJson(context: Context, arr: JSONArray?): Int {
        if (arr == null || arr.length() == 0) return 0
        synchronized(lock) {
            val existing = readProfilesLocked(context)
            if (existing == null && !prefs(context).getString(KEY_BLOB, null).isNullOrEmpty()) {
                return 0
            }
            val map = (existing ?: emptyList()).associateBy { it.id }.toMutableMap()
            var imported = 0
            for (i in 0 until arr.length()) {
                if (map.size >= MAX_PROFILES) break
                val o = arr.optJSONObject(i) ?: continue
                val p = fromJson(o) ?: continue
                if (!p.hasAnyData) continue
                map[p.id] = p
                imported++
            }
            if (imported == 0) return 0
            val merged = map.values.sortedByDescending { it.updatedAt }.toMutableList()
            if (merged.none { it.isDefault }) merged[0] = merged[0].copy(isDefault = true)
            return if (writeEncryptedLocked(context, merged)) imported else 0
        }
    }

    private fun readProfilesLocked(context: Context): List<FormFillProfile>? {
        val blob = prefs(context).getString(KEY_BLOB, null)
        if (blob.isNullOrEmpty()) return emptyList()
        val json = activeCipher.unseal(blob) ?: return null
        return try {
            val arr = JSONArray(json)
            val out = mutableListOf<FormFillProfile>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                fromJson(obj)?.let { out.add(it) }
            }
            out.sortedWith(compareByDescending<FormFillProfile> { it.isDefault }.thenByDescending { it.updatedAt })
        } catch (_: Exception) {
            null
        }
    }

    private fun writeEncryptedLocked(context: Context, profiles: List<FormFillProfile>): Boolean {
        val arr = JSONArray()
        profiles.forEach { arr.put(toJson(it)) }
        val json = arr.toString()
        val sealed = activeCipher.seal(json) ?: return false
        if (sealed.isEmpty()) return false
        val roundTrip = activeCipher.unseal(sealed) ?: return false
        if (roundTrip != json) return false
        val ok = prefs(context).edit().putString(KEY_BLOB, sealed).commit()
        if (ok) {
            _profiles.value = profiles.sortedWith(
                compareByDescending<FormFillProfile> { it.isDefault }.thenByDescending { it.updatedAt }
            )
            loaded = true
        }
        return ok
    }

    private fun sanitize(p: FormFillProfile): FormFillProfile = p.copy(
        id = p.id.ifBlank { UUID.randomUUID().toString() },
        label = p.label.trim().ifBlank { "Personal" }.take(40),
        fullName = p.fullName.trim().take(MAX_FIELD_LEN),
        email = p.email.trim().take(MAX_FIELD_LEN),
        phone = p.phone.trim().take(60),
        address = p.address.trim().take(MAX_FIELD_LEN),
        city = p.city.trim().take(100),
        postalCode = p.postalCode.trim().take(32),
        country = p.country.trim().take(100)
    )

    private fun toJson(p: FormFillProfile): JSONObject = JSONObject()
        .put("id", p.id)
        .put("lbl", p.label)
        .put("fn", p.fullName)
        .put("em", p.email)
        .put("ph", p.phone)
        .put("ad", p.address)
        .put("ct", p.city)
        .put("pc", p.postalCode)
        .put("co", p.country)
        .put("def", p.isDefault)
        .put("ua", p.updatedAt)

    private fun fromJson(o: JSONObject): FormFillProfile? {
        val raw = FormFillProfile(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            label = o.optString("lbl", "Personal"),
            fullName = o.optString("fn", ""),
            email = o.optString("em", ""),
            phone = o.optString("ph", ""),
            address = o.optString("ad", ""),
            city = o.optString("ct", ""),
            postalCode = o.optString("pc", ""),
            country = o.optString("co", ""),
            isDefault = o.optBoolean("def", false),
            updatedAt = o.optLong("ua", 0L)
        )
        return sanitize(raw).takeIf { it.hasAnyData }
    }
}
