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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AutofillSecurityTest {

    private lateinit var context: Context
    private lateinit var prefs: SharedPreferences

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = context.getSharedPreferences(Creds.PREFS, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        Creds.setCipherForTesting(AesGcmTestCipher())
    }

    @After
    fun tearDown() {
        Creds.setCipherForTesting(null)
        prefs.edit().clear().commit()
    }

    @Test
    fun `originOf canonicalizes scheme host port and rejects unsafe urls`() {
        assertEquals("https://example.com", Creds.originOf("https://Example.COM:443/login?x=1"))
        assertEquals("http://example.com", Creds.originOf("http://example.com:80/"))
        assertEquals("https://example.com:8443", Creds.originOf("https://example.com:8443/signin"))
        assertEquals("https://www.example.com", Creds.originOf("https://www.example.com/login"))
        assertEquals("http://localhost:3000", Creds.originOf("http://localhost:3000/auth"))
        assertEquals("https://[::1]:8443", Creds.originOf("https://[::1]:8443/login"))
        assertEquals("https://evil.com", Creds.originOf("https://trusted.com@evil.com/login"))

        assertNull(Creds.originOf("https://evil.com\\@trusted.com/login"))
        assertNull(Creds.originOf("https://example.com/a\nb"))
        assertNull(Creds.originOf("javascript:alert(1)"))
        assertNull(Creds.originOf("file:///etc/passwd"))
        assertNull(Creds.originOf("data:text/html,<input type=password>"))
        assertNull(Creds.originOf("about:blank"))
    }

    @Test
    fun `exact origin matching blocks scheme downgrade subdomain and port mismatch`() {
        assertTrue(Creds.saveForOrigin(context, "https://example.com/login", "alice", "HttpsPass!"))

        // Exact origin matches
        assertEquals("HttpsPass!", Creds.findForOrigin(context, "https://example.com/other")?.pass)
        assertEquals("HttpsPass!", Creds.findForOrigin(context, "https://EXAMPLE.COM:443/signin")?.pass)

        // Scheme downgrade (HTTPS -> HTTP) blocked
        assertNull(Creds.findForOrigin(context, "http://example.com/login"))
        assertNull(Creds.findForOrigin(context, "http://example.com:443/login"))

        // Subdomains blocked (no www stripping, no wildcard subdomain matching)
        assertNull(Creds.findForOrigin(context, "https://www.example.com/login"))
        assertNull(Creds.findForOrigin(context, "https://evil.example.com/login"))
        assertNull(Creds.findForOrigin(context, "https://sub.example.com/login"))
        assertNull(Creds.find(context, "evil.example.com"))
        assertNull(Creds.find(context, "www.example.com"))

        // Non-default port blocked
        assertNull(Creds.findForOrigin(context, "https://example.com:8443/login"))
        assertNull(Creds.findForOrigin(context, "https://example.com:8080/login"))
    }

    @Test
    fun `different ports and schemes on same host remain isolated`() {
        assertTrue(Creds.saveForOrigin(context, "https://app.example", "alice", "Https443"))
        assertTrue(Creds.saveForOrigin(context, "https://app.example:8443", "alice", "Https8443"))
        assertTrue(Creds.saveForOrigin(context, "http://app.example:8080", "alice", "Http8080"))

        assertEquals(3, Creds.count(context))
        assertEquals("Https443", Creds.findForOrigin(context, "https://app.example")?.pass)
        assertEquals("Https8443", Creds.findForOrigin(context, "https://app.example:8443")?.pass)
        assertEquals("Http8080", Creds.findForOrigin(context, "http://app.example:8080")?.pass)
        assertNull(Creds.findForOrigin(context, "http://app.example"))
    }

    @Test
    fun `legacy saved passwords are preserved and restricted to https exact host default port`() {
        val legacyJson = JSONArray().put(
            JSONObject().apply {
                put("h", "bank.example")
                put("u", "alice")
                put("p", "LegacyBankPass!")
                put("t", 1000L)
            }
        ).toString()
        prefs.edit().putString(Creds.KEY, legacyJson).commit()

        // Preserved and readable on exact HTTPS origin (default port 443)
        assertEquals("LegacyBankPass!", Creds.findForOrigin(context, "https://bank.example/login")?.pass)
        assertEquals("LegacyBankPass!", Creds.findForOrigin(context, "https://bank.example:443")?.pass)

        // Never autofilled on HTTP, non-default port, or subdomains
        assertNull(Creds.findForOrigin(context, "http://bank.example/login"))
        assertNull(Creds.findForOrigin(context, "https://bank.example:8443/login"))
        assertNull(Creds.findForOrigin(context, "https://evil.bank.example/login"))
        assertNull(Creds.findForOrigin(context, "https://www.bank.example/login"))

        // Saving from HTTP must NOT overwrite or downgrade the legacy HTTPS credential
        assertTrue(Creds.saveForOrigin(context, "http://bank.example/login", "alice", "HttpOnlyPass!"))
        assertEquals(2, Creds.count(context))
        assertEquals("LegacyBankPass!", Creds.findForOrigin(context, "https://bank.example")?.pass)
        assertEquals("HttpOnlyPass!", Creds.findForOrigin(context, "http://bank.example")?.pass)

        // Saving from HTTPS default port upgrades the legacy entry in-place
        assertTrue(Creds.saveForOrigin(context, "https://bank.example/login", "alice", "UpgradedPass!"))
        assertEquals(2, Creds.count(context))
        val upgraded = Creds.findForOrigin(context, "https://bank.example")
        assertNotNull(upgraded)
        assertEquals("https://bank.example", upgraded!!.origin)
        assertEquals("UpgradedPass!", upgraded.pass)
    }

    @Test
    fun `chrome csv import preserves distinct scheme and port origins`() {
        val csv = buildString {
            appendLine("name,url,username,password")
            appendLine("Prod,https://portal.example/login,alice,HttpsPortal!")
            appendLine("Staging,https://portal.example:8443/login,alice,StagingPortal!")
            appendLine("Dev,http://portal.example:3000/login,alice,DevPortal!")
        }
        val imported = Creds.importChromeCsv(
            context,
            ByteArrayInputStream(csv.toByteArray(StandardCharsets.UTF_8))
        )
        assertEquals(3, imported)
        assertEquals("HttpsPortal!", Creds.findForOrigin(context, "https://portal.example")?.pass)
        assertEquals("StagingPortal!", Creds.findForOrigin(context, "https://portal.example:8443")?.pass)
        assertEquals("DevPortal!", Creds.findForOrigin(context, "http://portal.example:3000")?.pass)
        assertNull(Creds.findForOrigin(context, "http://portal.example"))
    }

    @Test
    fun `backup export and restore preserves exact origins`() {
        assertTrue(Creds.saveForOrigin(context, "https://alpha.example:8443", "alice", "Alpha8443!"))
        assertTrue(Creds.saveForOrigin(context, "https://alpha.example", "alice", "Alpha443!"))

        val out = ByteArrayOutputStream()
        Creds.backup(context, out, "BackupPassphrase99")
        Creds.clear(context)
        assertEquals(0, Creds.count(context))

        val restored = Creds.restore(
            context,
            ByteArrayInputStream(out.toByteArray()),
            "BackupPassphrase99"
        )
        assertEquals(2, restored)
        assertEquals("Alpha8443!", Creds.findForOrigin(context, "https://alpha.example:8443")?.pass)
        assertEquals("Alpha443!", Creds.findForOrigin(context, "https://alpha.example")?.pass)
        assertNull(Creds.findForOrigin(context, "http://alpha.example"))
    }

    @Test
    fun `autofill scripts enforce top-frame exact origin form action and bridge token`() {
        val token = "a".repeat(64)
        val origin = "https://secure.example:8443"

        val fill = Autofill.fillScript(origin, "alice", "Secret!")
        assertTrue(fill.contains("window!==window.top"))
        assertTrue(fill.contains("window.location.origin!==exp"))
        assertTrue(fill.contains("window.location.protocol!=='https:'"))
        assertTrue(fill.contains("f.getAttribute('action')"))
        assertTrue(fill.contains("formaction"))
        assertTrue(fill.contains("return 'blocked'"))

        val query = Autofill.loginQuery(origin)
        assertTrue(query.contains("window!==window.top"))
        assertTrue(query.contains("window.location.origin!==exp"))
        assertTrue(query.contains("!safeForm(el)"))

        val save = Autofill.saveScript(token, origin)
        assertTrue(save.contains("window!==window.top"))
        assertTrue(save.contains("window.BBCreds.offer(tok,u,p)"))
        assertTrue(save.contains("window.location.origin!==exp"))

        val detect = Autofill.detectScript(token, origin)
        assertTrue(detect.contains("window!==window.top"))
        assertTrue(detect.contains("window.BBCreds.login(tok)"))
        assertTrue(detect.contains("window.location.origin!==exp"))
    }

    @Test
    fun `findAllForOrigin returns multiple accounts newest first and isolates origins`() {
        assertTrue(Creds.saveForOrigin(context, "https://accounts.example/login", "first@example.com", "Pass1!"))
        Thread.sleep(5)
        assertTrue(Creds.saveForOrigin(context, "https://accounts.example/login", "second@example.com", "Pass2!"))
        Thread.sleep(5)
        assertTrue(Creds.saveForOrigin(context, "https://accounts.example/login", "third@example.com", "Pass3!"))
        // Distinct origins must not bleed in
        assertTrue(Creds.saveForOrigin(context, "http://accounts.example/login", "http@example.com", "HttpPass!"))
        assertTrue(Creds.saveForOrigin(context, "https://accounts.example:8443/login", "port@example.com", "PortPass!"))
        assertTrue(Creds.saveForOrigin(context, "https://sub.accounts.example/login", "sub@example.com", "SubPass!"))

        val matches = Creds.findAllForOrigin(context, "https://ACCOUNTS.EXAMPLE:443/signin")
        assertEquals(3, matches.size)
        assertEquals(listOf("third@example.com", "second@example.com", "first@example.com"), matches.map { it.user })
        assertEquals("third@example.com", Creds.findForOrigin(context, "https://accounts.example/signin")?.user)

        assertEquals(1, Creds.findAllForOrigin(context, "http://accounts.example").size)
        assertEquals(1, Creds.findAllForOrigin(context, "https://accounts.example:8443").size)
        assertEquals(1, Creds.findAllForOrigin(context, "https://sub.accounts.example").size)
        assertTrue(Creds.findAllForOrigin(context, "https://other.example").isEmpty())
    }

    @Test
    fun `findAllForOrigin returns pinned entries before legacy https entries`() {
        val legacyJson = JSONArray().put(
            JSONObject().apply {
                put("h", "multi.example")
                put("u", "legacy@example.com")
                put("p", "LegacyPass!")
                put("t", 9999999999999L)
            }
        ).toString()
        prefs.edit().putString(Creds.KEY, legacyJson).commit()
        assertTrue(Creds.saveForOrigin(context, "https://multi.example/login", "pinned@example.com", "PinnedPass!"))

        val httpsMatches = Creds.findAllForOrigin(context, "https://multi.example/login")
        assertEquals(2, httpsMatches.size)
        assertEquals("pinned@example.com", httpsMatches[0].user)
        assertEquals("legacy@example.com", httpsMatches[1].user)

        assertTrue(Creds.findAllForOrigin(context, "http://multi.example/login").isEmpty())
        assertTrue(Creds.findAllForOrigin(context, "https://multi.example:8443/login").isEmpty())
    }

    @Test
    fun `fillScript supports user pass and both modes with blur dispatch`() {
        val origin = "https://login.example"
        val userOnly = Autofill.fillScript(origin, "alice", "Secret!", "user")
        val passOnly = Autofill.fillScript(origin, "alice", "Secret!", "pass")
        val both = Autofill.fillScript(origin, "alice", "Secret!", "invalid")

        assertTrue(userOnly.contains("\"user\""))
        assertTrue(passOnly.contains("\"pass\""))
        assertTrue(both.contains("\"both\""))
        assertTrue(both.contains("new Event('blur',{bubbles:true})"))
        assertTrue(both.contains("isLoginUserField"))
        assertTrue(Autofill.loginQuery(origin).contains("isLoginUserField"))
        assertTrue(Autofill.detectScript("tok123", origin).contains("isLoginUserField"))
    }

    private class AesGcmTestCipher : VaultCipher {
        private val aad = "cryndal_vault:v2".toByteArray(StandardCharsets.UTF_8)
        private val rng = SecureRandom()
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply {
            init(256, rng)
        }.generateKey()

        override fun isAvailable(): Boolean = true

        override fun seal(plain: String): String? {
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

        override fun unseal(blob: String): String? {
            if (!blob.startsWith(Creds.BLOB_TAG_V2)) return null
            return try {
                val all = Base64.decode(blob.substring(Creds.BLOB_TAG_V2.length), Base64.NO_WRAP)
                if (all.size < 28) return null
                val iv = all.copyOfRange(0, 12)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.updateAAD(aad)
                val pt = cipher.doFinal(all, 12, all.size - 12)
                String(pt, StandardCharsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }
}
