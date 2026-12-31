/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProxyManagerTest {

    @Test
    fun sanitizeAndValidateHost_handlesDomainsIpAndRejectsInjection() {
        assertEquals("proxy.example.com", ProxyManager.sanitizeHost("  http://user:pass@proxy.example.com/path?x=1  "))
        assertEquals("::1", ProxyManager.sanitizeHost("[::1]"))

        assertTrue(ProxyManager.isValidHost("proxy.example.com"))
        assertTrue(ProxyManager.isValidHost("127.0.0.1"))
        assertTrue(ProxyManager.isValidHost("192.168.1.1"))
        assertTrue(ProxyManager.isValidHost("localhost"))
        assertTrue(ProxyManager.isValidHost("::1"))

        assertFalse(ProxyManager.isValidHost(""))
        assertFalse(ProxyManager.isValidHost("999.1.1.1"))
        assertFalse(ProxyManager.isValidHost("http://proxy.example.com"))
        assertFalse(ProxyManager.isValidHost("bad host.com"))
        assertFalse(ProxyManager.isValidHost("proxy.com/evil"))
        assertFalse(ProxyManager.isValidHost("user@proxy.com"))
        assertFalse(ProxyManager.isValidHost("-bad.example.com"))
    }

    @Test
    fun parsePort_validatesRange() {
        assertEquals(8080, ProxyManager.parsePort("8080"))
        assertEquals(1, ProxyManager.parsePort("1"))
        assertEquals(65535, ProxyManager.parsePort("65535"))
        assertNull(ProxyManager.parsePort("0"))
        assertNull(ProxyManager.parsePort("65536"))
        assertNull(ProxyManager.parsePort("abc"))
        assertNull(ProxyManager.parsePort(""))
    }

    @Test
    fun proxyRuleString_formatsOrbotAndCustomModesCorrectly() {
        assertNull(ProxySettings(mode = ProxyMode.OFF).proxyRuleString())

        val orbotSocks = ProxySettings(mode = ProxyMode.ORBOT, orbotProtocol = OrbotProtocol.SOCKS5)
        assertEquals("socks5://127.0.0.1:9050", orbotSocks.proxyRuleString())

        val orbotHttp = ProxySettings(mode = ProxyMode.ORBOT, orbotProtocol = OrbotProtocol.HTTP)
        assertEquals("http://127.0.0.1:8118", orbotHttp.proxyRuleString())

        val customHttps = ProxySettings(
            mode = ProxyMode.CUSTOM,
            scheme = ProxyScheme.HTTPS,
            host = "proxy.example.org",
            port = 8443
        )
        assertEquals("https://proxy.example.org:8443", customHttps.proxyRuleString())

        val customIpv6 = ProxySettings(
            mode = ProxyMode.CUSTOM,
            scheme = ProxyScheme.SOCKS5,
            host = "::1",
            port = 1080
        )
        assertEquals("socks5://[::1]:1080", customIpv6.proxyRuleString())
        assertNotNull(customIpv6.endpointLabel())
    }

    @Test
    fun bypassRules_matchLocalhostWildcardsAndSubdomains() {
        val settings = ProxySettings(
            mode = ProxyMode.CUSTOM,
            scheme = ProxyScheme.HTTP,
            host = "proxy.example.com",
            port = 8080,
            bypassList = "localhost, 127.0.0.1, 192.168.*, *.internal.local",
            bypassLocal = true
        )
        assertTrue(ProxyManager.shouldBypassUrl("http://localhost:3000/test", settings))
        assertTrue(ProxyManager.shouldBypassUrl("http://127.0.0.1/status", settings))
        assertTrue(ProxyManager.shouldBypassUrl("http://192.168.1.1/", settings))
        assertTrue(ProxyManager.shouldBypassUrl("http://router/", settings))
        assertTrue(ProxyManager.shouldBypassUrl("https://api.internal.local/v1", settings))
        assertFalse(ProxyManager.shouldBypassUrl("https://example.com/", settings))
        assertFalse(ProxyManager.shouldBypassUrl("https://github.com/cryndal-software", settings))
    }

    @Test
    fun parseBypassRules_stripsWhitespaceAndDuplicates() {
        val parsed = ProxyManager.parseBypassRules("localhost, 127.0.0.1; localhost\n192.168.*, bad rule")
        assertEquals(listOf("localhost", "127.0.0.1", "192.168.*"), parsed)
    }

    @Test
    fun quickVpn_detectsConfiguredServer_andRemembersLastActiveMode() {
        val unconfigured = ProxySettings(mode = ProxyMode.OFF, host = "", lastActiveMode = ProxyMode.OFF)
        assertFalse(ProxyManager.isServerConfigured(unconfigured))
        assertFalse(ProxyManager.isActive(unconfigured))
        assertNull(ProxyManager.preferredToggleMode(unconfigured))

        val orbotOffRemembered = ProxySettings(mode = ProxyMode.OFF, lastActiveMode = ProxyMode.ORBOT)
        assertTrue(ProxyManager.isServerConfigured(orbotOffRemembered))
        assertFalse(ProxyManager.isActive(orbotOffRemembered))
        assertEquals(ProxyMode.ORBOT, ProxyManager.preferredToggleMode(orbotOffRemembered))

        val customOffRemembered = ProxySettings(
            mode = ProxyMode.OFF,
            scheme = ProxyScheme.HTTP,
            host = "proxy.example.com",
            port = 8080,
            lastActiveMode = ProxyMode.CUSTOM
        )
        assertTrue(ProxyManager.isServerConfigured(customOffRemembered))
        assertFalse(ProxyManager.isActive(customOffRemembered))
        assertEquals(ProxyMode.CUSTOM, ProxyManager.preferredToggleMode(customOffRemembered))

        val customActive = customOffRemembered.copy(mode = ProxyMode.CUSTOM)
        assertTrue(ProxyManager.isServerConfigured(customActive))
        assertTrue(ProxyManager.isActive(customActive))

        // Orbot remembered even if an older custom host is present
        val orbotPreferred = customOffRemembered.copy(lastActiveMode = ProxyMode.ORBOT)
        assertEquals(ProxyMode.ORBOT, ProxyManager.preferredToggleMode(orbotPreferred))
    }
}
