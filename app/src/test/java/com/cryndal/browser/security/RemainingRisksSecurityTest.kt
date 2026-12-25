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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.security.KeyPairGenerator
import javax.crypto.Cipher
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RemainingRisksSecurityTest {

    private fun newSoftwareRsaWrapper(): AiKeyStore.RsaKeyWrapper {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        return object : AiKeyStore.RsaKeyWrapper {
            override fun hasExistingKey(): Boolean = true
            override fun wrap(dek: ByteArray): ByteArray? = try {
                Cipher.getInstance("RSA/ECB/PKCS1Padding").run {
                    init(Cipher.ENCRYPT_MODE, kp.public)
                    doFinal(dek)
                }
            } catch (_: Exception) {
                null
            }

            override fun unwrap(wrapped: ByteArray): ByteArray? = try {
                Cipher.getInstance("RSA/ECB/PKCS1Padding").run {
                    init(Cipher.DECRYPT_MODE, kp.private)
                    doFinal(wrapped)
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    @Test
    fun dnsResolution_blocksPrivateLoopbackReservedAndMixedAnswers() {
        val blockedHosts = listOf(
            "127.0.0.1",
            "10.0.0.5",
            "172.16.0.1",
            "192.168.1.1",
            "169.254.169.254",
            "100.64.0.1",
            "192.0.0.1",
            "198.18.0.1",
            "224.0.0.1",
            "255.255.255.255",
            "::1",
            "::ffff:127.0.0.1",
            "::ffff:169.254.169.254",
            "fc00::1",
            "2002:7f00:0001::"
        )
        for (ip in blockedHosts) {
            val resolved = WebSecurity.resolvePublicAddress("rebind.example") {
                arrayOf(InetAddress.getByName(ip))
            }
            assertNull("Expected blocked IP $ip to be rejected", resolved)
        }

        // Mixed answer containing one public + one private IP must be rejected (DNS rebinding guard).
        val mixed = WebSecurity.resolvePublicAddress("rebind.example") {
            arrayOf(InetAddress.getByName("93.184.216.34"), InetAddress.getByName("127.0.0.1"))
        }
        assertNull(mixed)

        // Trailing-dot localhost and .local hostnames must be rejected.
        assertNull(WebSecurity.resolvePublicAddress("localhost.") { arrayOf(InetAddress.getByName("93.184.216.34")) })
        assertNull(WebSecurity.resolvePublicAddress("printer.local.") { arrayOf(InetAddress.getByName("93.184.216.34")) })
        assertFalse(WebSecurity.isAllowedExtensionRequestUrl("https://localhost./secret"))
        assertFalse(WebSecurity.isAllowedExtensionRequestUrl("https://router.local./admin"))

        // Empty DNS response must fail closed.
        assertNull(WebSecurity.resolvePublicAddress("empty.example") { emptyArray() })

        // Valid public IPv4 is accepted.
        val ok = WebSecurity.resolvePublicAddress("example.com") {
            arrayOf(InetAddress.getByName("93.184.216.34"))
        }
        assertNotNull(ok)
        assertEquals("93.184.216.34", ok?.hostAddress)
    }

    @Test
    fun pinnedHttpClient_blocksLoopbackAndPrivateUrlsBeforeConnect() {
        var threw = false
        try {
            PinnedHttpClient.execute(
                method = "GET",
                urlStr = "http://127.0.0.1:8080/internal",
                headers = emptyMap(),
                body = "",
                maxResponseBytes = 1024
            )
        } catch (_: SecurityException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun api21RsaEnvelopeCipher_encryptsBindsAadAndFailsClosed() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("test_rsa_envelope", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val rsa = newSoftwareRsaWrapper()
        val cipher = AiKeyStore.RsaEnvelopeCipher(prefs, rsa)
        assertTrue(cipher.isAvailable())

        val secret = "sk-api21-envelope-secret"
        val aadA = "cryndal_ai_keys:v1|ai_key_openai"
        val aadB = "cryndal_ai_keys:v1|ai_key_gemini"
        val blob = cipher.seal(secret, aadA)
        assertNotNull(blob)
        assertTrue(blob!!.startsWith(AiKeyStore.BLOB_TAG_V2_RSA))
        assertNotEquals(secret, blob)
        assertFalse(blob.contains(secret))

        assertEquals(secret, cipher.unseal(blob, aadA))
        assertNull(cipher.unseal(blob, aadB))

        // Failing RSA wrapper on fresh prefs must fail closed without storing a DEK.
        val prefs2 = ctx.getSharedPreferences("test_rsa_envelope_fail", Context.MODE_PRIVATE)
        prefs2.edit().clear().commit()
        val brokenRsa = object : AiKeyStore.RsaKeyWrapper {
            override fun hasExistingKey(): Boolean = false
            override fun wrap(dek: ByteArray): ByteArray? = null
            override fun unwrap(wrapped: ByteArray): ByteArray? = null
        }
        val failingCipher = AiKeyStore.RsaEnvelopeCipher(prefs2, brokenRsa)
        assertFalse(failingCipher.isAvailable())
        assertNull(failingCipher.seal(secret, aadA))
        assertTrue(prefs2.all.isEmpty())
    }

    @Test
    fun networkSecurityConfig_locksDownAppOwnedDomainsToSystemCasOnly() {
        val file = resolveProjectFile("src/main/res/xml/network_security_config.xml")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val domainConfigs = doc.getElementsByTagName("domain-config")
        assertTrue("Expected at least one domain-config", domainConfigs.length > 0)

        val lockedDomains = mutableSetOf<String>()
        var foundSystemOnlyNoCleartext = false
        for (i in 0 until domainConfigs.length) {
            val cfg = domainConfigs.item(i)
            val cleartext = cfg.attributes?.getNamedItem("cleartextTrafficPermitted")?.nodeValue
            val children = cfg.childNodes
            val certSources = mutableSetOf<String>()
            val domains = mutableSetOf<String>()
            for (j in 0 until children.length) {
                val child = children.item(j)
                when (child.nodeName) {
                    "domain" -> domains.add(child.textContent.trim())
                    "trust-anchors" -> {
                        val anchors = child.childNodes
                        for (k in 0 until anchors.length) {
                            val anchor = anchors.item(k)
                            if (anchor.nodeName == "certificates") {
                                anchor.attributes?.getNamedItem("src")?.nodeValue?.let { certSources.add(it) }
                            }
                        }
                    }
                }
            }
            if (cleartext == "false" && certSources == setOf("system")) {
                foundSystemOnlyNoCleartext = true
                lockedDomains.addAll(domains)
            }
        }
        assertTrue(foundSystemOnlyNoCleartext)
        val required = setOf("github.com", "githubusercontent.com", "googleapis.com", "api.openai.com", "api.anthropic.com", "api.cohere.com")
        assertTrue("Missing locked domains: ${required - lockedDomains}", lockedDomains.containsAll(required))
    }

    @Test
    fun staticChecks_incognitoProfileDnsPinningNoSilentDowngradeAndSystemTls() {
        val vmSrc = resolveProjectFile("src/main/java/com/cryndal/browser/ui/browser/BrowserViewModel.kt").readText()
        assertTrue(vmSrc.contains("WebViewCompat.setProfile(this, INCOGNITO_PROFILE_NAME)"))
        assertTrue(vmSrc.contains("store.deleteProfile(INCOGNITO_PROFILE_NAME)"))
        assertFalse(vmSrc.contains("private fun tryPlainHttp("))
        assertTrue(vmSrc.contains("cryndal://open-http"))
        assertFalse(vmSrc.contains("cm.removeSessionCookies(null)"))

        val extSrc = resolveProjectFile("src/main/java/com/cryndal/browser/extensions/ExtensionsEngine.kt").readText()
        assertTrue(extSrc.contains("PinnedHttpClient.execute("))
        assertFalse(extSrc.contains(".openConnection()"))

        val aiSrc = resolveProjectFile("src/main/java/com/cryndal/browser/ai/AiAssistant.kt").readText()
        assertTrue(aiSrc.contains("SystemTls.applySystemOnlyTrust(this)"))
        assertTrue(aiSrc.contains("ensureSafeApiTransport("))

        val tubeSrc = resolveProjectFile("src/main/java/com/cryndal/browser/media/TubeInstaller.kt").readText()
        assertTrue(tubeSrc.contains("SystemTls.applySystemOnlyTrust(this)"))

        val updaterSrc = resolveProjectFile("src/main/java/com/cryndal/browser/media/Updater.kt").readText()
        assertTrue(updaterSrc.contains("SystemTls.applySystemOnlyTrust(this)"))
    }

    private fun resolveProjectFile(relative: String): File {
        val f1 = File(relative)
        if (f1.exists()) return f1
        return File("app/$relative")
    }
}
