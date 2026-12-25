/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.cryndal.browser.core.AdBlock
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.ui.browser.BrowserViewModel
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AtoZBackupAndBrowserFixesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Creds.setCipherForTesting(SoftwareVaultCipher())
        AiKeyStore.setCipherForTesting(SoftwareAiCipher())
        clearAppState()
    }

    @After
    fun tearDown() {
        clearAppState()
        Creds.setCipherForTesting(null)
        AiKeyStore.setCipherForTesting(null)
    }

    private fun clearAppState() {
        PrefsStore.prefs(context).edit().clear().commit()
        context.getSharedPreferences(Creds.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(AiKeyStore.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        File(context.applicationInfo.dataDir, "app_webview").deleteRecursively()
        File(context.filesDir, "pending_webview_restore").deleteRecursively()
        File(context.filesDir, "saved_pages").deleteRecursively()
        File(context.filesDir, "adblock_my_filters.txt").delete()
    }

    @Test
    fun backupRoundTrip_preservesAtoZDataIncludingAiKeysFiltersAndModernWebViewLoginState() {
        val p = PrefsStore.prefs(context)
        p.edit()
            .putString("profile.name", "Cryndal User")
            .putString("bookmarks", """[{"t":"Example","u":"https://example.com/"}]""")
            .putString("history", """[{"t":"Account","u":"https://app.example.com/account"}]""")
            .putString("session_tabs", """[{"id":"t1","u":"https://app.example.com/account"}]""")
            .putString("ua_preset", "desktop")
            .commit()

        assertTrue(Creds.save(context, "https://app.example.com", "alice@example.com", "VaultPass!99"))
        assertTrue(AiKeyStore.putKey(context, AiKeyStore.KEY_ACTIVE, "sk-active-secret-123"))
        assertTrue(AiKeyStore.putKey(context, AiKeyStore.providerSlot("openai"), "sk-openai-456"))
        AdBlock.saveMyFilters(context, "example.com##.promo-banner\n")

        // Populate modern Chromium WebView storage (Default/Network/Cookies + storage dirs)
        val wvDefault = File(context.applicationInfo.dataDir, "app_webview/Default")
        val networkDir = File(wvDefault, "Network").apply { mkdirs() }
        val cookiesDbFile = File(networkDir, "Cookies")
        SQLiteDatabase.openOrCreateDatabase(cookiesDbFile, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE cookies(
                    host_key TEXT NOT NULL,
                    name TEXT NOT NULL,
                    value TEXT NOT NULL,
                    path TEXT NOT NULL,
                    expires_utc INTEGER NOT NULL,
                    is_secure INTEGER NOT NULL,
                    is_httponly INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT INTO cookies VALUES('.app.example.com', 'sid', 'session-token-xyz', '/', 13500000000000000, 1, 1)"
            )
        }
        val leveldbFile = File(wvDefault, "Local Storage/leveldb/000005.ldb").apply {
            parentFile?.mkdirs()
            writeText("local-storage-login-state")
        }
        val sessionFile = File(wvDefault, "Session Storage/000003.log").apply {
            parentFile?.mkdirs()
            writeText("session-storage-state")
        }
        val idbFile = File(wvDefault, "IndexedDB/https_app.example.com_0.indexeddb.leveldb/CURRENT").apply {
            parentFile?.mkdirs()
            writeText("MANIFEST-000001\n")
        }

        val out = ByteArrayOutputStream()
        Backup.save(context, out, "StrongBackupPass!2026", BackupOptions())
        val backupBytes = out.toByteArray()

        // Wipe state completely to simulate fresh install before restore
        clearAppState()
        assertEquals(0, Creds.count(context))
        assertEquals("", AiKeyStore.getKey(context, AiKeyStore.KEY_ACTIVE))
        assertEquals("", AdBlock.getMyFilters(context))

        // Add stale WAL/LOCK files in target dir to confirm restore cleans them
        val staleWal = File(wvDefault, "Network/Cookies-wal").apply {
            parentFile?.mkdirs()
            writeText("stale-wal")
        }

        val summary = Backup.restore(context, ByteArrayInputStream(backupBytes), "StrongBackupPass!2026")
        assertEquals(1, summary[0]) // passwords
        assertEquals(1, summary[1]) // bookmarks
        assertEquals(1, summary[2]) // history
        assertEquals(1, summary[3]) // tabs

        // Verify prefs, vault, AI keys, and AdBlock custom filters restored
        val restoredPrefs = PrefsStore.prefs(context)
        assertEquals("Cryndal User", restoredPrefs.getString("profile.name", ""))
        assertEquals("desktop", restoredPrefs.getString("ua_preset", ""))
        assertTrue(restoredPrefs.getBoolean("restore", false))

        val cred = Creds.findForOrigin(context, "https://app.example.com")
        assertEquals("alice@example.com", cred?.user)
        assertEquals("VaultPass!99", cred?.pass)

        assertEquals("sk-active-secret-123", AiKeyStore.getKey(context, AiKeyStore.KEY_ACTIVE))
        assertEquals("sk-openai-456", AiKeyStore.getKey(context, AiKeyStore.providerSlot("openai")))
        assertTrue(AdBlock.getMyFilters(context).contains("example.com##.promo-banner"))

        // Verify pending WebView restore staged and applied cleanly
        assertTrue(restoredPrefs.getBoolean("pending_webview_restore", false))
        Backup.applyPendingWebViewRestore(context)
        assertFalse(restoredPrefs.getBoolean("pending_webview_restore", false))
        assertFalse(staleWal.exists())
        assertTrue(File(wvDefault, "Network/Cookies").exists())
        assertEquals("local-storage-login-state", leveldbFile.readText())
        assertEquals("session-storage-state", sessionFile.readText())
        assertEquals("MANIFEST-000001\n", idbFile.readText())
    }

    @Test
    fun desktopEquivalentUrl_mapsMobileSubdomainsAndPreservesNormalUrls() {
        assertEquals(
            "https://www.youtube.com/watch?v=abc",
            BrowserViewModel.desktopEquivalentUrl("https://m.youtube.com/watch?v=abc")
        )
        assertEquals(
            "https://www.facebook.com/login",
            BrowserViewModel.desktopEquivalentUrl("https://m.facebook.com/login")
        )
        assertEquals(
            "https://www.facebook.com/profile.php?id=1",
            BrowserViewModel.desktopEquivalentUrl("https://mbasic.facebook.com/profile.php?id=1")
        )
        assertEquals(
            "https://en.wikipedia.org/wiki/Android",
            BrowserViewModel.desktopEquivalentUrl("https://en.m.wikipedia.org/wiki/Android")
        )
        assertEquals(
            "https://x.com/home",
            BrowserViewModel.desktopEquivalentUrl("https://mobile.x.com/home")
        )
        assertEquals(
            "https://www.imdb.com:8443/title/tt123",
            BrowserViewModel.desktopEquivalentUrl("https://m.imdb.com:8443/title/tt123")
        )
        assertEquals(
            "https://example.com/page",
            BrowserViewModel.desktopEquivalentUrl("https://example.com/page")
        )
        assertEquals(
            "file:///android_asset/home.html",
            BrowserViewModel.desktopEquivalentUrl("file:///android_asset/home.html")
        )
    }

    @Test
    fun browserViewModel_containsStalePlayerFixAndDesktopModeClientHintsViewport() {
        val f1 = File("src/main/java/com/cryndal/browser/ui/browser/BrowserViewModel.kt")
        val src = (if (f1.exists()) f1 else File("app/src/main/java/com/cryndal/browser/ui/browser/BrowserViewModel.kt")).readText()

        // Stale fullscreen player fix: sniffed map & player dedup state cleared on navigation/SPA/destroy
        assertTrue(src.contains("clearSniffed(view)"))
        assertTrue(src.contains("clearSniffed(wv)"))
        assertTrue(src.contains("private fun clearSniffed(view: WebView?)"))

        // Desktop mode fix: User-Agent Client Hints, viewport rewrite, no-cache reload & mobile host upgrade
        assertTrue(src.contains("WebViewFeature.USER_AGENT_METADATA"))
        assertTrue(src.contains("applyUserAgentMetadata(s, desktopActive)"))
        assertTrue(src.contains("injectDesktopViewport(view)"))
        assertTrue(src.contains("reloadActiveForDesktopChange()"))
        assertTrue(src.contains("desktopEquivalentUrl(curUrl)"))
    }

    private class SoftwareVaultCipher : VaultCipher {
        private val aad = "cryndal_vault:v2".toByteArray(StandardCharsets.UTF_8)
        private val rng = SecureRandom()
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256, rng) }.generateKey()

        override fun isAvailable(): Boolean = true

        override fun seal(plain: String): String? = try {
            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            Creds.BLOB_TAG_V2 + Base64.encodeToString(iv + ct, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }

        override fun unseal(blob: String): String? {
            if (!blob.startsWith(Creds.BLOB_TAG_V2)) return null
            return try {
                val all = Base64.decode(blob.substring(Creds.BLOB_TAG_V2.length), Base64.NO_WRAP)
                val iv = all.copyOfRange(0, 12)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.updateAAD(aad)
                String(cipher.doFinal(all, 12, all.size - 12), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }

    private class SoftwareAiCipher : AiKeyStore.KeyCipher {
        private val rng = SecureRandom()
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256, rng) }.generateKey()

        override fun isAvailable(): Boolean = true

        override fun seal(plain: String, aad: String): String? = try {
            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
            val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            AiKeyStore.BLOB_TAG_V1 + Base64.encodeToString(iv + ct, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }

        override fun unseal(blob: String, aad: String): String? {
            if (!blob.startsWith(AiKeyStore.BLOB_TAG_V1)) return null
            return try {
                val all = Base64.decode(blob.substring(AiKeyStore.BLOB_TAG_V1.length), Base64.NO_WRAP)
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
