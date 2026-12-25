/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.cryndal.browser.media.Downloader
import com.cryndal.browser.media.TubeInstaller
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppSecurityAuditTest {

    private lateinit var context: Context

    private val unavailableCipher = object : AiKeyStore.KeyCipher {
        override fun isAvailable(): Boolean = false
        override fun seal(plain: String, aad: String): String? = null
        override fun unseal(blob: String, aad: String): String? = null
    }

    private fun newSoftwareAesGcmCipher(): AiKeyStore.KeyCipher {
        val kg = KeyGenerator.getInstance("AES")
        kg.init(256)
        val key: SecretKey = kg.generateKey()
        val rng = SecureRandom()
        return object : AiKeyStore.KeyCipher {
            override fun isAvailable(): Boolean = true

            override fun seal(plain: String, aad: String): String? = try {
                val iv = ByteArray(12).also { rng.nextBytes(it) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
                val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
                val out = iv + ct
                "v1:" + Base64.getEncoder().encodeToString(out)
            } catch (_: Exception) {
                null
            }

            override fun unseal(blob: String, aad: String): String? {
                return try {
                    if (!blob.startsWith("v1:")) return null
                    val all = Base64.getDecoder().decode(blob.removePrefix("v1:"))
                    val iv = all.copyOfRange(0, 12)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                    cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
                    String(cipher.doFinal(all, 12, all.size - 12), StandardCharsets.UTF_8)
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(AiKeyStore.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("cryndal_browser", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        AiKeyStore.setCipherForTesting(null)
    }

    @Test
    fun aiKeyStore_failsClosedWhenEncryptionUnavailable() {
        AiKeyStore.setCipherForTesting(unavailableCipher)
        val legacy = context.getSharedPreferences("cryndal_browser", Context.MODE_PRIVATE)
        val secret = "sk-test-secret-do-not-store"

        val saved = AiKeyStore.putKey(context, AiKeyStore.KEY_ACTIVE, secret, legacy)
        assertFalse(saved)

        val store = context.getSharedPreferences(AiKeyStore.PREFS, Context.MODE_PRIVATE)
        assertNull(store.getString(AiKeyStore.KEY_ACTIVE, null))
        assertNull(legacy.getString(AiKeyStore.KEY_ACTIVE, null))
    }

    @Test
    fun aiKeyStore_encryptsAndBindsToSlotAad() {
        AiKeyStore.setCipherForTesting(newSoftwareAesGcmCipher())
        val legacy = context.getSharedPreferences("cryndal_browser", Context.MODE_PRIVATE)
        val secret = "AIzaTestKeyExample123456"

        assertTrue(AiKeyStore.putKey(context, AiKeyStore.providerSlot("gemini"), secret, legacy))

        val store = context.getSharedPreferences(AiKeyStore.PREFS, Context.MODE_PRIVATE)
        val rawBlob = store.getString(AiKeyStore.providerSlot("gemini"), null).orEmpty()
        assertTrue(rawBlob.startsWith("v1:"))
        assertNotEquals(secret, rawBlob)
        assertFalse(rawBlob.contains(secret))

        assertEquals(secret, AiKeyStore.getKey(context, AiKeyStore.providerSlot("gemini"), legacy))

        // Copy ciphertext to a different slot; AAD mismatch must prevent decryption.
        store.edit().putString(AiKeyStore.providerSlot("openai"), rawBlob).commit()
        assertEquals("", AiKeyStore.getKey(context, AiKeyStore.providerSlot("openai"), legacy))
    }

    @Test
    fun aiKeyStore_migratesLegacyKeyOnlyWhenEncryptionSucceeds() {
        val legacy = context.getSharedPreferences("cryndal_browser", Context.MODE_PRIVATE)
        val secret = "sk-legacy-migration-value"
        legacy.edit().putString(AiKeyStore.KEY_ACTIVE, secret).commit()

        // Encryption unavailable: legacy key must NOT be deleted.
        AiKeyStore.setCipherForTesting(unavailableCipher)
        AiKeyStore.migrateLegacyKeys(context, legacy)
        assertEquals(secret, legacy.getString(AiKeyStore.KEY_ACTIVE, null))
        assertEquals(secret, AiKeyStore.getKey(context, AiKeyStore.KEY_ACTIVE, legacy))

        // Encryption available: legacy key migrates and is removed from unencrypted prefs.
        AiKeyStore.setCipherForTesting(newSoftwareAesGcmCipher())
        AiKeyStore.migrateLegacyKeys(context, legacy)
        assertNull(legacy.getString(AiKeyStore.KEY_ACTIVE, null))
        assertEquals(secret, AiKeyStore.getKey(context, AiKeyStore.KEY_ACTIVE, legacy))
    }

    @Test
    fun backupRules_excludeAllSensitiveSharedPrefs() {
        val requiredExcludes = setOf(
            "cryndal_vault.xml",
            "cryndal_ai_keys.xml",
            "cryndal_internal.xml",
            "cryndal_extensions.xml"
        )
        val backupRules = parseExcludes(resolveProjectFile("src/main/res/xml/backup_rules.xml"), "full-backup-content")
        assertTrue("backup_rules.xml missing excludes: ${requiredExcludes - backupRules}", backupRules.containsAll(requiredExcludes))

        val extractionFile = resolveProjectFile("src/main/res/xml/data_extraction_rules.xml")
        val cloudExcludes = parseExcludes(extractionFile, "cloud-backup")
        val transferExcludes = parseExcludes(extractionFile, "device-transfer")
        assertTrue("cloud-backup missing excludes: ${requiredExcludes - cloudExcludes}", cloudExcludes.containsAll(requiredExcludes))
        assertTrue("device-transfer missing excludes: ${requiredExcludes - transferExcludes}", transferExcludes.containsAll(requiredExcludes))
    }

    @Test
    fun gitHubUrlValidator_enforcesHttpsAndAllowedHosts() {
        assertTrue(TubeInstaller.isAllowedGitHubHttpsUrl("https://github.com/cryndal-software/cryndal-tube/releases/latest"))
        assertTrue(TubeInstaller.isAllowedGitHubHttpsUrl("https://api.github.com/repos/cryndal-software/cryndal-tube/releases/latest"))
        assertTrue(TubeInstaller.isAllowedGitHubHttpsUrl("https://objects.githubusercontent.com/github-production-release-asset/foo.apk"))

        assertFalse(TubeInstaller.isAllowedGitHubHttpsUrl("http://github.com/cryndal-software/cryndal-tube/releases/latest"))
        assertFalse(TubeInstaller.isAllowedGitHubHttpsUrl("https://github.com.evil.com/foo.apk"))
        assertFalse(TubeInstaller.isAllowedGitHubHttpsUrl("https://evil.com/cryndal-tube.apk"))
        assertFalse(TubeInstaller.isAllowedGitHubHttpsUrl("https://user@github.com/cryndal-software/cryndal-tube"))
        assertFalse(TubeInstaller.isAllowedGitHubHttpsUrl("https://github.com:8443/cryndal-software/cryndal-tube"))
        assertFalse(TubeInstaller.isAllowedGitHubHttpsUrl("javascript:alert(1)"))
    }

    @Test
    fun downloader_restrictsAppUpdateAndSanitizesFilenames() {
        assertTrue(
            Downloader.isAppUpdate(
                "https://github.com/cryndal-software/cryndal-browser/releases/download/v3.2/CryndalBrowser-3.2.apk",
                "CryndalBrowser-3.2.apk"
            )
        )
        assertFalse(
            Downloader.isAppUpdate(
                "https://evil.com/cryndal-browser/fake.apk",
                "CryndalBrowser-9.9.apk"
            )
        )
        assertFalse(
            Downloader.isAppUpdate(
                "http://github.com/cryndal-software/cryndal-browser/releases/download/v3.2/app.apk",
                "app.apk"
            )
        )

        val cleaned = Downloader.fileName(
            url = "https://example.com/file.pdf",
            cd = "attachment; filename=\"..\\..\\.hidden\r\nname/test.pdf\"",
            mime = "application/pdf"
        )
        assertFalse(cleaned.contains(".."))
        assertFalse(cleaned.contains("/"))
        assertFalse(cleaned.contains("\\"))
        assertFalse(cleaned.contains("\r"))
        assertFalse(cleaned.contains("\n"))
        assertFalse(cleaned.startsWith("."))
    }

    @Test
    fun staticChecks_noGeminiQueryKeyAndNoAutoRedirectInDownloader() {
        val aiSrc = resolveProjectFile("src/main/java/com/cryndal/browser/ai/AiAssistant.kt").readText()
        assertFalse(aiSrc.contains("?key="))
        assertTrue(aiSrc.contains("setRequestProperty(\"x-goog-api-key\", apiKey)"))
        assertTrue(aiSrc.contains("instanceFollowRedirects = false"))

        val dlSrc = resolveProjectFile("src/main/java/com/cryndal/browser/media/Downloader.kt").readText()
        assertFalse(dlSrc.contains("instanceFollowRedirects = true"))
        assertTrue(dlSrc.contains("instanceFollowRedirects = false"))
    }

    private fun resolveProjectFile(relative: String): File {
        val f1 = File(relative)
        if (f1.exists()) return f1
        return File("app/$relative")
    }

    private fun parseExcludes(file: File, sectionTag: String): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val sections = doc.getElementsByTagName(sectionTag)
        val out = mutableSetOf<String>()
        for (i in 0 until sections.length) {
            val section = sections.item(i)
            val children = section.childNodes
            for (j in 0 until children.length) {
                val node = children.item(j)
                if (node.nodeName == "exclude") {
                    val attrs = node.attributes
                    val domain = attrs?.getNamedItem("domain")?.nodeValue
                    val path = attrs?.getNamedItem("path")?.nodeValue
                    if (domain == "sharedpref" && path != null) {
                        out.add(path)
                    }
                }
            }
        }
        return out
    }
}
