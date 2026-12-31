/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.cryndal.browser.preview.LinkPreviewFetcher
import com.cryndal.browser.webapps.SavedWebApp
import com.cryndal.browser.webapps.WebAppManifestExtractor
import com.cryndal.browser.webapps.WebAppStore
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
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FourFeaturesSecurityTest {

    private lateinit var context: Context

    private class InMemoryAesGcmCipher(
        private val available: Boolean = true
    ) : FormFillCipher {
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        private val aad = "cryndal_formfill_v1".toByteArray(StandardCharsets.UTF_8)

        override fun isAvailable(): Boolean = available

        override fun seal(plain: String): String? {
            if (!available) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD(aad)
            val iv = cipher.iv
            val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(iv.size + ct.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ct, 0, combined, iv.size, ct.size)
            return "ff1:" + Base64.encodeToString(combined, Base64.NO_WRAP)
        }

        override fun unseal(blob: String): String? {
            if (!available || !blob.startsWith("ff1:")) return null
            val raw = Base64.decode(blob.removePrefix("ff1:"), Base64.NO_WRAP)
            if (raw.size <= 12) return null
            val iv = raw.copyOfRange(0, 12)
            val ct = raw.copyOfRange(12, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            return String(cipher.doFinal(ct), StandardCharsets.UTF_8)
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        CryndalShield.setEnabled(context, true)
        CryndalShield.clearSessionBypasses(incognitoOnly = false)
        CryndalShield.restoreBackupJson(context, null)
        FormFillStore.setCipherForTesting(InMemoryAesGcmCipher(available = true))
        FormFillStore.clear(context)
        WebAppStore.clearAll(context)
    }

    @After
    fun tearDown() {
        FormFillStore.setCipherForTesting(null)
    }

    // ------------------------------------------------------------------
    // 1. Cryndal Shield — Scam, Phishing, Homograph & Redirect Tests
    // ------------------------------------------------------------------

    @Test
    fun shieldFlagsKnownPhishingDomainAsHighRisk() {
        val verdict = CryndalShield.inspectUrl("https://paypal-security-verify.com/login", context)
        assertTrue(verdict.shouldWarn)
        assertTrue(verdict.isHighRisk)
        assertTrue(verdict.reasons.contains(ShieldRiskCode.KNOWN_PHISHING_DOMAIN))
    }

    @Test
    fun shieldFlagsMixedScriptUnicodeHomographAndPunycode() {
        // Cyrillic 'а' (U+0430) inside "pаypal.com"
        val unicodeVerdict = CryndalShield.inspectUrl("https://p\u0430ypal.com/signin", context)
        assertTrue(unicodeVerdict.shouldWarn)
        assertEquals(ShieldRiskLevel.HIGH, unicodeVerdict.level)
        assertTrue(
            unicodeVerdict.reasons.any {
                it == ShieldRiskCode.MIXED_SCRIPT_DOMAIN ||
                    it == ShieldRiskCode.UNICODE_HOMOGRAPH ||
                    it == ShieldRiskCode.PUNYCODE_IMPERSONATION
            }
        )

        // Punycode encoding of Cyrillic 'а' in "xn--pypal-4ve.com"
        val punyVerdict = CryndalShield.inspectUrl("https://xn--pypal-4ve.com/signin", context)
        assertTrue(punyVerdict.shouldWarn)
        assertEquals(ShieldRiskLevel.HIGH, punyVerdict.level)
    }

    @Test
    fun shieldFlagsUserInfoAuthorityTrickAndSubdomainSpoofing() {
        val userInfo = CryndalShield.inspectUrl("https://google.com@evil-login.example/auth", context)
        assertTrue(userInfo.shouldWarn)
        assertTrue(userInfo.isHighRisk)
        assertTrue(userInfo.reasons.contains(ShieldRiskCode.SUSPICIOUS_URL_USERINFO))

        val spoof = CryndalShield.inspectUrl("https://paypal.com.verify-account.xyz/login", context)
        assertTrue(spoof.shouldWarn)
        assertTrue(spoof.reasons.contains(ShieldRiskCode.BRAND_IMPERSONATION))
    }

    @Test
    fun shieldAllowsLegitimateSitesAndDoesNotFlagThem() {
        val google = CryndalShield.inspectUrl("https://www.google.com/search?q=android", context)
        val paypal = CryndalShield.inspectUrl("https://www.paypal.com/signin", context)
        val github = CryndalShield.inspectUrl("https://github.com/cryndal", context)
        assertFalse(google.shouldWarn)
        assertFalse(paypal.shouldWarn)
        assertFalse(github.shouldWarn)
    }

    @Test
    fun shieldChecksRedirectDestinationsAndIsolatesIncognitoBypasses() {
        val redirectVerdict = CryndalShield.inspectRedirect(
            fromUrl = "https://example.org/out",
            toUrl = "https://paypal-security-verify.com/update",
            context = context
        )
        assertTrue(redirectVerdict.shouldWarn)
        assertTrue(redirectVerdict.isHighRisk)

        // Allow only in incognito session; normal session must still warn
        CryndalShield.allowHost(context, "paypal-security-verify.com", isIncognito = true, remember = false)
        assertTrue(CryndalShield.isBypassed("paypal-security-verify.com", isIncognito = true))
        assertFalse(CryndalShield.isBypassed("paypal-security-verify.com", isIncognito = false))

        // Clearing incognito bypasses must revoke incognito bypass too
        CryndalShield.clearSessionBypasses(incognitoOnly = true)
        assertFalse(CryndalShield.isBypassed("paypal-security-verify.com", isIncognito = true))
    }

    @Test
    fun shieldSupportsLocalCustomBlocklist() {
        val host = "scam-demo-local.example"
        assertFalse(CryndalShield.inspectUrl("https://$host/offer", context).shouldWarn)
        CryndalShield.blockHost(context, host)
        val blocked = CryndalShield.inspectUrl("https://$host/offer", context)
        assertTrue(blocked.shouldWarn)
        assertTrue(blocked.reasons.contains(ShieldRiskCode.USER_BLOCKED_DOMAIN))
        CryndalShield.removeBlockedHost(context, host)
        assertFalse(CryndalShield.inspectUrl("https://$host/offer", context).shouldWarn)
    }

    // ------------------------------------------------------------------
    // 2. Cryndal FormFill — Encryption, Fail-Closed & Trust Guard Tests
    // ------------------------------------------------------------------

    @Test
    fun formFillFailsClosedWhenEncryptionUnavailable() {
        FormFillStore.setCipherForTesting(InMemoryAesGcmCipher(available = false))
        assertFalse(FormFillStore.isEncryptionAvailable())

        val profile = FormFillProfile(
            label = "Private",
            fullName = "Amina Rahman",
            email = "amina@example.org",
            phone = "+8801700000000",
            address = "123 Lake Road",
            city = "Dhaka",
            postalCode = "1205",
            country = "Bangladesh"
        )
        assertFalse(FormFillStore.save(context, profile))
        val rawPrefs = context.getSharedPreferences("cryndal_formfill_vault", Context.MODE_PRIVATE).all.toString()
        assertFalse(rawPrefs.contains("amina@example.org"))
        assertFalse(rawPrefs.contains("Amina Rahman"))
    }

    @Test
    fun formFillStoresCiphertextOnlyAndRoundTripsProfiles() {
        val p1 = FormFillProfile(
            label = "Home",
            fullName = "Tariq Hasan",
            email = "tariq.secret@example.org",
            phone = "+8801812345678",
            address = "42 Park Avenue",
            city = "Chattogram",
            postalCode = "4000",
            country = "Bangladesh",
            isDefault = true
        )
        assertTrue(FormFillStore.save(context, p1))

        val rawPrefs = context.getSharedPreferences("cryndal_formfill_vault", Context.MODE_PRIVATE).all.toString()
        assertTrue(rawPrefs.contains("ff1:"))
        assertFalse(rawPrefs.contains("tariq.secret@example.org"))
        assertFalse(rawPrefs.contains("Tariq Hasan"))
        assertFalse(rawPrefs.contains("42 Park Avenue"))

        val loaded = FormFillStore.list(context)
        assertEquals(1, loaded.size)
        assertEquals("Tariq Hasan", loaded[0].fullName)
        assertEquals("tariq.secret@example.org", loaded[0].email)
        assertEquals("4000", loaded[0].postalCode)
        assertTrue(loaded[0].isDefault)
    }

    @Test
    fun formFillEngineBlocksUntrustedSitesAndAllowsCleanHttps() {
        // Plain HTTP blocked
        assertTrue(FormFillEngine.checkTrust("http://example.org/checkout", null, null) is FormFillTrustDecision.Blocked)

        // SSL error on same origin blocked
        assertTrue(
            FormFillEngine.checkTrust("https://example.org/checkout", "https://example.org", null) is FormFillTrustDecision.Blocked
        )

        // Cryndal Shield flagged URL blocked
        val flagged = CryndalShield.inspectUrl("https://paypal-security-verify.com/form", context)
        assertTrue(
            FormFillEngine.checkTrust("https://paypal-security-verify.com/form", null, flagged) is FormFillTrustDecision.Blocked
        )

        // Clean HTTPS allowed
        val clean = CryndalShield.inspectUrl("https://shop.example.org/checkout", context)
        val decision = FormFillEngine.checkTrust("https://shop.example.org/checkout", null, clean)
        assertTrue(decision is FormFillTrustDecision.Allowed)
        assertEquals("https://shop.example.org", (decision as FormFillTrustDecision.Allowed).origin)
    }

    @Test
    fun formFillScriptEnforcesOriginAndSkipsSensitiveAuthFields() {
        val profile = FormFillProfile(
            fullName = "Nadia Karim",
            email = "nadia@example.org",
            postalCode = "1212"
        )
        val js = FormFillEngine.buildFillScript("https://shop.example.org", profile)
        assertTrue(js.contains("window!==window.top"))
        assertTrue(js.contains("location.origin!==exp"))
        assertTrue(js.contains("password"))
        assertTrue(js.contains("cvv") || js.contains("csc"))
        assertTrue(js.contains("otp"))
        assertTrue(js.contains("nadia@example.org"))
    }

    // ------------------------------------------------------------------
    // 3. Cryndal Web Apps — Manifest Parsing, Store CRUD & Icon Tests
    // ------------------------------------------------------------------

    @Test
    fun webAppManifestRejectsCrossOriginAndJavascriptStartUrls() {
        val crossOriginJson = """{"hasManifest":true,"name":"Demo App","startUrl":"https://evil.example/steal","themeColor":"#0af"}"""
        val parsedCross = WebAppManifestExtractor.parseManifestJson(
            rawJson = crossOriginJson,
            fallbackUrl = "https://app.example.org/home",
            fallbackTitle = "Fallback"
        )
        assertTrue(parsedCross.hasManifest)
        assertEquals("Demo App", parsedCross.name)
        assertEquals("https://app.example.org/home", parsedCross.startUrl)
        assertEquals("#00AAFF", parsedCross.themeColor)

        val jsSchemeJson = """{"hasManifest":false,"name":"XSS","startUrl":"javascript:alert(1)","themeColor":"invalid"}"""
        val parsedJs = WebAppManifestExtractor.parseManifestJson(
            rawJson = jsSchemeJson,
            fallbackUrl = "https://app.example.org/home",
            fallbackTitle = "Safe Fallback"
        )
        assertEquals("https://app.example.org/home", parsedJs.startUrl)
        assertEquals("", parsedJs.themeColor)
    }

    @Test
    fun webAppStoreSupportsCrudAndRejectsUnsafeSchemes() {
        assertNull(
            WebAppStore.saveOrUpdate(
                context,
                SavedWebApp(name = "Bad", startUrl = "javascript:alert(1)")
            )
        )
        assertNull(
            WebAppStore.saveOrUpdate(
                context,
                SavedWebApp(name = "BadFile", startUrl = "file:///etc/passwd")
            )
        )

        val saved = WebAppStore.saveOrUpdate(
            context,
            SavedWebApp(
                name = "Docs",
                startUrl = "https://docs.example.org/",
                iconStyle = SavedWebApp.ICON_MONOGRAM,
                themeColorHex = "#336699",
                standalone = true,
                hasManifest = true
            )
        )
        assertNotNull(saved)
        assertEquals(1, WebAppStore.list(context).size)
        assertEquals("Docs", WebAppStore.get(context, saved!!.id)?.name)

        // Icon generation creates a valid non-empty Bitmap
        val bmp = WebAppManifestExtractor.buildMonogramIcon("Docs", "#336699", sizePx = 96)
        assertEquals(96, bmp.width)
        assertEquals(96, bmp.height)

        assertTrue(WebAppStore.delete(context, saved.id))
        assertTrue(WebAppStore.list(context).isEmpty())
    }

    // ------------------------------------------------------------------
    // 4. Cryndal Link Preview — Cookie/Auth Stripping, SSRF & Metadata Tests
    // ------------------------------------------------------------------

    @Test
    fun linkPreviewStripsCookiesAndAuthHeaders() {
        val rawHeaders = mapOf(
            "Accept" to "text/html",
            "Cookie" to "session=secret123",
            "authorization" to "Bearer topsecret",
            "Proxy-Authorization" to "Basic abc",
            "X-Auth-Token" to "tok_999",
            "User-Agent" to "CryndalLinkPreview"
        )
        val clean = LinkPreviewFetcher.sanitizePreviewHeaders(rawHeaders)
        assertEquals(setOf("Accept", "User-Agent"), clean.keys)
    }

    @Test
    fun linkPreviewBlocksPrivateLoopbackLinkLocalAndUnsafeSchemes() {
        val blocked = listOf(
            "http://127.0.0.1/",
            "http://localhost:8080/admin",
            "http://10.0.0.1/internal",
            "http://192.168.1.1/",
            "http://169.254.169.254/latest/meta-data/",
            "http://[::1]/",
            "file:///data/data/com.cryndal.browser/prefs",
            "javascript:alert(1)",
            "content://settings/secure"
        )
        blocked.forEach { url ->
            assertFalse("Expected blocked URL: $url", LinkPreviewFetcher.isAllowedPreviewUrl(url))
        }
        assertTrue(LinkPreviewFetcher.isAllowedPreviewUrl("https://example.org/article"))
    }

    @Test
    fun linkPreviewParsesOpenGraphAndRejectsPrivateThumbnailUrls() {
        val html = """
            <html><head>
              <title>Fallback Title</title>
              <meta property="og:title" content="Great Article &amp; Guide" />
              <meta property="og:description" content="Helpful summary text." />
              <meta property="og:image" content="http://127.0.0.1/internal.png" />
            </head><body></body></html>
        """.trimIndent()
        val meta = LinkPreviewFetcher.parseHtmlMetadata(html, "https://example.org/post")
        assertEquals("Great Article & Guide", meta.title)
        assertEquals("Helpful summary text.", meta.description)
        assertEquals("", meta.imageUrl) // private loopback thumbnail must be rejected

        val htmlWithPublicImg = """
            <html><head>
              <title>Public Image Post</title>
              <meta property="og:image" content="/images/cover.jpg" />
            </head></html>
        """.trimIndent()
        val metaPublic = LinkPreviewFetcher.parseHtmlMetadata(htmlWithPublicImg, "https://example.org/blog/post")
        assertEquals("Public Image Post", metaPublic.title)
        assertEquals("https://example.org/images/cover.jpg", metaPublic.imageUrl)
    }

    // ------------------------------------------------------------------
    // 5. Encrypted Manual Backup & Restore Regression Test
    // ------------------------------------------------------------------

    @Test
    fun encryptedBackupAndRestorePreservesShieldFormFillAndWebApps() {
        CryndalShield.blockHost(context, "blocked-backup.example")
        FormFillStore.save(
            context,
            FormFillProfile(
                label = "Work",
                fullName = "Farhan Kabir",
                email = "farhan@company.example",
                postalCode = "1000",
                isDefault = true
            )
        )
        WebAppStore.saveOrUpdate(
            context,
            SavedWebApp(
                name = "Mail",
                startUrl = "https://mail.example.org/",
                themeColorHex = "#1A73E8",
                standalone = true
            )
        )

        val baos = ByteArrayOutputStream()
        Backup.save(context, baos, "StrongPassphrase!2026")
        val bytes = baos.toByteArray()

        // Encrypted archive must NOT contain plaintext PII
        val archiveText = String(bytes, StandardCharsets.UTF_8)
        assertFalse(archiveText.contains("farhan@company.example"))
        assertFalse(archiveText.contains("Farhan Kabir"))

        // Clear all three stores and restore
        CryndalShield.removeBlockedHost(context, "blocked-backup.example")
        FormFillStore.clear(context)
        WebAppStore.clearAll(context)
        assertFalse(CryndalShield.customBlockedHosts(context).contains("blocked-backup.example"))
        assertTrue(FormFillStore.list(context).isEmpty())
        assertTrue(WebAppStore.list(context).isEmpty())

        Backup.restore(context, ByteArrayInputStream(bytes), "StrongPassphrase!2026")

        assertTrue(CryndalShield.customBlockedHosts(context).contains("blocked-backup.example"))
        val restoredProfiles = FormFillStore.list(context)
        assertEquals(1, restoredProfiles.size)
        assertEquals("farhan@company.example", restoredProfiles[0].email)
        val restoredApps = WebAppStore.list(context)
        assertEquals(1, restoredApps.size)
        assertEquals("Mail", restoredApps[0].name)
    }

    @Test
    fun backupOptionsFormFillFlagIsIndependentlyControlled() {
        val full = BackupOptions()
        assertTrue(full.formFill)
        assertTrue(full.allSelected())

        val withoutFormFill = full.copy(formFill = false)
        assertFalse(withoutFormFill.allSelected())

        FormFillStore.save(
            context,
            FormFillProfile(label = "Solo", fullName = "Rina Das", email = "rina@example.org", isDefault = true)
        )
        val baos = ByteArrayOutputStream()
        Backup.save(context, baos, "StrongPassphrase!2026", BackupOptions(
            settings = false,
            profile = false,
            passwords = false,
            formFill = false,
            bookmarksAndSites = false,
            history = false,
            tabsAndAi = false,
            siteLogins = false
        ))
        FormFillStore.clear(context)
        Backup.restore(context, ByteArrayInputStream(baos.toByteArray()), "StrongPassphrase!2026")
        assertTrue(FormFillStore.list(context).isEmpty())
    }

    @Test
    fun webAppLaunchIntentTargetsDedicatedDocumentWindow() {
        val app = SavedWebApp(id = "docs-123", name = "Docs", startUrl = "https://docs.example.org/")
        val intent = WebAppManifestExtractor.buildLaunchIntent(context, app)
        assertEquals("cryndal-webapp://app/docs-123", intent.data?.toString())
        assertEquals("docs-123", intent.getStringExtra(WebAppManifestExtractor.EXTRA_WEB_APP_ID))
        assertTrue((intent.flags and android.content.Intent.FLAG_ACTIVITY_NEW_DOCUMENT) != 0)
        assertEquals("com.cryndal.browser.webapps.WebAppActivity", intent.component?.className)
    }

    @Test
    fun privacySearchEnginesAndTrustedVpnProvidersAreValidHttps() {
        val ids = com.cryndal.browser.core.SearchEngines.all.map { it.id }
        assertTrue(ids.containsAll(listOf("duckduckgo", "brave", "startpage", "qwant", "ecosia", "mojeek", "swisscows", "metager")))
        com.cryndal.browser.core.SearchEngines.all.forEach { engine ->
            assertTrue(engine.buildUrl("cryndal").startsWith("https://"))
        }
        val providers = com.cryndal.browser.core.ProxyManager.TRUSTED_FREE_VPN_PROVIDERS
        assertTrue(providers.any { it.id == "vpngate" })
        assertTrue(providers.any { it.id == "openvpn" })
        providers.forEach { p ->
            assertTrue("Expected https:// URL for ${p.id}", p.url.startsWith("https://"))
        }
    }
}
