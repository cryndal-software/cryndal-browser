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
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CredsSecurityTest {

    private lateinit var context: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var testCipher: AesGcmTestCipher

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = context.getSharedPreferences(Creds.PREFS, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        testCipher = AesGcmTestCipher()
        Creds.setCipherForTesting(testCipher)
    }

    @After
    fun tearDown() {
        Creds.setCipherForTesting(null)
        prefs.edit().clear().commit()
    }

    @Test
    fun `save stores encrypted v2 blob with no plaintext password`() {
        val secret = "S3cur3!Pass#2026"
        assertTrue(Creds.save(context, "https://www.Example.com/login", "alice@example.com", secret))

        assertTrue(Creds.isEncrypted(context))
        assertFalse(Creds.hasLegacyPlaintext(context))
        assertEquals(VaultStatus.OK, Creds.vaultStatus(context))

        val blob = prefs.getString(Creds.BLOB, null)
        assertNotNull(blob)
        assertTrue(blob!!.startsWith(Creds.BLOB_TAG_V2))
        assertFalse(blob.contains(secret))
        assertFalse(prefs.contains(Creds.KEY))

        val loaded = Creds.findForOrigin(context, "https://www.example.com")
        assertNotNull(loaded)
        assertEquals("alice@example.com", loaded!!.user)
        assertEquals(secret, loaded.pass)
        assertEquals("https://www.example.com", loaded.origin)
        assertNull(Creds.findForOrigin(context, "https://example.com"))
        assertNull(Creds.findForOrigin(context, "http://www.example.com"))
    }

    @Test
    fun `save fails closed on encryption failure without plaintext fallback`() {
        testCipher.failSeal = true
        val secret = "NeverPlaintext123!"

        assertFalse(Creds.save(context, "example.com", "alice", secret))
        assertNull(prefs.getString(Creds.KEY, null))
        assertNull(prefs.getString(Creds.BLOB, null))
        assertFalse(prefs.contains(Creds.KEY))
        assertEquals(0, Creds.count(context))
    }

    @Test
    fun `save fails closed when vault encryption is unavailable on unsupported sdk`() {
        assertFalse(Creds.isKeystoreAesGcmSupported(21))
        assertFalse(Creds.isKeystoreAesGcmSupported(22))
        assertTrue(Creds.isKeystoreAesGcmSupported(23))
        assertTrue(Creds.isKeystoreAesGcmSupported(36))

        testCipher.available = false
        testCipher.failSeal = true

        assertEquals(VaultStatus.ENCRYPTION_UNAVAILABLE, Creds.vaultStatus(context))
        assertFalse(Creds.save(context, "bank.example", "bob", "TopSecret99!"))
        assertFalse(prefs.contains(Creds.KEY))
        assertFalse(prefs.contains(Creds.BLOB))
    }

    @Test
    fun `save preserves existing encrypted vault when encryption fails`() {
        assertTrue(Creds.save(context, "site1.example", "user1", "OrigPass1!"))
        val originalBlob = prefs.getString(Creds.BLOB, null)
        assertNotNull(originalBlob)

        testCipher.failSeal = true
        assertFalse(Creds.save(context, "site2.example", "user2", "NewPass2!"))

        assertEquals(originalBlob, prefs.getString(Creds.BLOB, null))
        assertFalse(prefs.contains(Creds.KEY))

        testCipher.failSeal = false
        val entries = Creds.list(context)
        assertEquals(1, entries.size)
        assertEquals("site1.example", entries[0].host)
        assertEquals("OrigPass1!", entries[0].pass)
    }

    @Test
    fun `decryption failure does not overwrite or delete existing encrypted vault`() {
        assertTrue(Creds.save(context, "mail.example", "alice", "KeepMeSafe!"))
        val originalBlob = prefs.getString(Creds.BLOB, null)
        assertNotNull(originalBlob)

        testCipher.failUnseal = true
        assertTrue(Creds.hasUnreadableVault(context))
        assertEquals(VaultStatus.DECRYPTION_FAILED, Creds.vaultStatus(context))
        assertTrue(Creds.list(context).isEmpty())

        // Attempted mutations must fail closed and keep original blob intact.
        assertFalse(Creds.save(context, "new.example", "eve", "Attempted!"))
        assertFalse(Creds.remove(context, "mail.example|alice"))
        assertEquals(originalBlob, prefs.getString(Creds.BLOB, null))
        assertFalse(prefs.contains(Creds.KEY))

        // Restore decryption and confirm original entry survived.
        testCipher.failUnseal = false
        val recovered = Creds.list(context)
        assertEquals(1, recovered.size)
        assertEquals("KeepMeSafe!", recovered[0].pass)
    }

    @Test
    fun `tampered ciphertext fails authentication and does not delete blob`() {
        assertTrue(Creds.save(context, "bank.example", "alice", "AuthTagTest!"))
        val originalBlob = prefs.getString(Creds.BLOB, null)!!
        val raw = Base64.decode(originalBlob.removePrefix(Creds.BLOB_TAG_V2), Base64.NO_WRAP)
        raw[raw.size - 1] = (raw[raw.size - 1].toInt() xor 0x01).toByte()
        val tampered = Creds.BLOB_TAG_V2 + Base64.encodeToString(raw, Base64.NO_WRAP)
        prefs.edit().putString(Creds.BLOB, tampered).commit()

        assertEquals(VaultStatus.DECRYPTION_FAILED, Creds.vaultStatus(context))
        assertTrue(Creds.list(context).isEmpty())
        assertFalse(Creds.save(context, "other.example", "u", "p"))
        assertEquals(tampered, prefs.getString(Creds.BLOB, null))
    }

    @Test
    fun `legacy plaintext vault migrates atomically to encrypted v2 blob`() {
        val legacyJson = JSONArray().put(
            JSONObject().apply {
                put("h", "old.example")
                put("u", "legacyUser")
                put("p", "LegacySecret!")
                put("t", 1000L)
            }
        ).toString()
        prefs.edit().putString(Creds.KEY, legacyJson).commit()

        assertTrue(Creds.hasLegacyPlaintext(context))
        assertFalse(Creds.isEncrypted(context))
        assertEquals(VaultStatus.LEGACY_PLAINTEXT_PENDING_MIGRATION, Creds.vaultStatus(context))

        val loaded = Creds.list(context)
        assertEquals(1, loaded.size)
        assertEquals("LegacySecret!", loaded[0].pass)

        assertTrue(Creds.isEncrypted(context))
        assertFalse(Creds.hasLegacyPlaintext(context))
        assertFalse(prefs.contains(Creds.KEY))
        val blob = prefs.getString(Creds.BLOB, null)!!
        assertTrue(blob.startsWith(Creds.BLOB_TAG_V2))
        assertFalse(blob.contains("LegacySecret!"))
    }

    @Test
    fun `legacy plaintext is preserved without deletion when migration encryption fails`() {
        val legacyJson = JSONArray().put(
            JSONObject().apply {
                put("h", "old.example")
                put("u", "legacyUser")
                put("p", "KeepLegacyPass!")
                put("t", 1000L)
            }
        ).toString()
        prefs.edit().putString(Creds.KEY, legacyJson).commit()

        testCipher.available = false
        testCipher.failSeal = true

        // Read returns existing legacy entry without deleting it.
        val loaded = Creds.list(context)
        assertEquals(1, loaded.size)
        assertEquals("KeepLegacyPass!", loaded[0].pass)
        assertEquals(legacyJson, prefs.getString(Creds.KEY, null))

        // New save fails closed and does not modify or overwrite legacy plaintext.
        assertFalse(Creds.save(context, "new.example", "bob", "MustNotWritePlain!"))
        assertEquals(legacyJson, prefs.getString(Creds.KEY, null))
        assertFalse(prefs.contains(Creds.BLOB))
    }

    @Test
    fun `corrupt legacy plaintext key is not silently deleted`() {
        val corrupt = "{not-a-json-array"
        prefs.edit().putString(Creds.KEY, corrupt).commit()

        assertTrue(Creds.list(context).isEmpty())
        assertEquals(corrupt, prefs.getString(Creds.KEY, null))

        assertTrue(Creds.save(context, "fresh.example", "alice", "FreshPass!"))
        assertEquals(corrupt, prefs.getString(Creds.KEY, null))
        assertTrue(prefs.contains(Creds.BLOB))
    }

    @Test
    fun `dual encrypted blob and legacy plaintext merges without losing entries`() {
        assertTrue(Creds.save(context, "enc.example", "alice", "EncPass!"))
        val legacyJson = JSONArray().put(
            JSONObject().apply {
                put("h", "legacy.example")
                put("u", "bob")
                put("p", "LegacyOnly!")
                put("t", 2000L)
            }
        ).toString()
        prefs.edit().putString(Creds.KEY, legacyJson).commit()

        val loaded = Creds.list(context)
        assertEquals(2, loaded.size)
        assertFalse(prefs.contains(Creds.KEY))
        assertTrue(Creds.isEncrypted(context))
    }

    @Test
    fun `legacy v1 encrypted blob decrypts and upgrades to v2`() {
        val json = JSONArray().put(
            JSONObject().apply {
                put("h", "v1.example")
                put("u", "alice")
                put("p", "OldV1Pass!")
                put("t", 500L)
            }
        ).toString()
        val v1Blob = testCipher.sealV1(json)
        prefs.edit().putString(Creds.BLOB, v1Blob).commit()

        val entries = Creds.list(context)
        assertEquals(1, entries.size)
        assertEquals("OldV1Pass!", entries[0].pass)

        val upgraded = prefs.getString(Creds.BLOB, null)!!
        assertTrue(upgraded.startsWith(Creds.BLOB_TAG_V2))
    }

    @Test
    fun `importChromeCsv fails closed with generic error message exposing no secret`() {
        val secret = "SuperSecretCsvPass987!"
        val csv = "name,url,username,password\nSite,https://csv.example/login,alice,$secret\n"
        testCipher.failSeal = true

        try {
            Creds.importChromeCsv(context, ByteArrayInputStream(csv.toByteArray(StandardCharsets.UTF_8)))
            fail("Expected VaultEncryptionException")
        } catch (e: VaultEncryptionException) {
            assertFalse(e.message.orEmpty().contains(secret))
            assertFalse(e.message.orEmpty().contains("alice"))
        }

        assertFalse(prefs.contains(Creds.KEY))
        assertFalse(prefs.contains(Creds.BLOB))
    }

    @Test
    fun `backup restore and export fail closed on encryption or decryption failure`() {
        assertTrue(Creds.save(context, "vault.example", "alice", "BackupSecret!"))
        val out = ByteArrayOutputStream()
        Creds.backup(context, out, "StrongPassphrase123")
        val backupBytes = out.toByteArray()

        // Wrong passphrase must fail with generic error message.
        try {
            Creds.restore(context, ByteArrayInputStream(backupBytes), "WrongPassphrase")
            fail("Expected GeneralSecurityException")
        } catch (e: GeneralSecurityException) {
            assertFalse(e.message.orEmpty().contains("BackupSecret!"))
            assertFalse(e.message.orEmpty().contains("WrongPassphrase"))
        }

        // Export fails closed if vault cannot be decrypted.
        testCipher.failUnseal = true
        try {
            Creds.exportArray(context)
            fail("Expected VaultEncryptionException")
        } catch (e: VaultEncryptionException) {
            assertFalse(e.message.orEmpty().contains("BackupSecret!"))
        }

        // Restore into empty vault fails closed when encryption fails.
        testCipher.failUnseal = false
        Creds.clear(context)
        testCipher.failSeal = true
        try {
            Creds.restore(context, ByteArrayInputStream(backupBytes), "StrongPassphrase123")
            fail("Expected VaultEncryptionException")
        } catch (e: VaultEncryptionException) {
            assertFalse(e.message.orEmpty().contains("BackupSecret!"))
        }
        assertFalse(prefs.contains(Creds.KEY))
        assertFalse(prefs.contains(Creds.BLOB))
    }

    private class AesGcmTestCipher : VaultCipher {
        private val aad = "cryndal_vault:v2".toByteArray(StandardCharsets.UTF_8)
        private val rng = SecureRandom()
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply {
            init(256, rng)
        }.generateKey()

        var available: Boolean = true
        var failSeal: Boolean = false
        var failUnseal: Boolean = false

        override fun isAvailable(): Boolean = available

        override fun seal(plain: String): String? {
            if (!available || failSeal) return null
            return try {
                val iv = ByteArray(12).also { rng.nextBytes(it) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.updateAAD(aad)
                val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
                val out = ByteArray(iv.size + ct.size)
                System.arraycopy(iv, 0, out, 0, iv.size)
                System.arraycopy(ct, 0, out, iv.size, ct.size)
                Creds.BLOB_TAG_V2 + Base64.encodeToString(out, Base64.NO_WRAP)
            } catch (_: Exception) {
                null
            }
        }

        fun sealV1(plain: String): String {
            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            val out = ByteArray(iv.size + ct.size)
            System.arraycopy(iv, 0, out, 0, iv.size)
            System.arraycopy(ct, 0, out, iv.size, ct.size)
            return Creds.BLOB_TAG_V1 + Base64.encodeToString(out, Base64.NO_WRAP)
        }

        override fun unseal(blob: String): String? {
            if (failUnseal) return null
            val useAad = blob.startsWith(Creds.BLOB_TAG_V2)
            val prefix = when {
                useAad -> Creds.BLOB_TAG_V2
                blob.startsWith(Creds.BLOB_TAG_V1) -> Creds.BLOB_TAG_V1
                else -> return null
            }
            return try {
                val all = Base64.decode(blob.substring(prefix.length), Base64.NO_WRAP)
                if (all.size < 28) return null
                val iv = all.copyOfRange(0, 12)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                if (useAad) cipher.updateAAD(aad)
                val pt = cipher.doFinal(all, 12, all.size - 12)
                String(pt, StandardCharsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }
}
