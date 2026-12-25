/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import com.cryndal.browser.ui.browser.BrowserViewModel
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
class WebSecurityTest {

    @Test
    fun `bridge tokens are 64-char hex and matched strictly in constant time`() {
        val t1 = WebSecurity.newBridgeToken()
        val t2 = WebSecurity.newBridgeToken()
        assertEquals(64, t1.length)
        assertTrue(t1 != t2)
        assertTrue(WebSecurity.tokenEquals(t1, t1))
        assertFalse(WebSecurity.tokenEquals(t1, t2))
        assertFalse(WebSecurity.tokenEquals(t1, null))
        assertFalse(WebSecurity.tokenEquals(t1, ""))
        assertFalse(WebSecurity.tokenEquals(t1, t1.dropLast(1)))
    }

    @Test
    fun `isSafeAssetHomeUrl allows only exact home asset with optional hash or query`() {
        val home = BrowserViewModel.HOME_ASSET
        assertTrue(WebSecurity.isSafeAssetHomeUrl(home, home))
        assertTrue(WebSecurity.isSafeAssetHomeUrl("$home#lang=en&dark", home))
        assertTrue(WebSecurity.isSafeAssetHomeUrl("$home?foo=bar", home))

        assertFalse(WebSecurity.isSafeAssetHomeUrl(null, home))
        assertFalse(WebSecurity.isSafeAssetHomeUrl("", home))
        assertFalse(WebSecurity.isSafeAssetHomeUrl("${home}.evil", home))
        assertFalse(WebSecurity.isSafeAssetHomeUrl("$home/../secret.html", home))
        assertFalse(WebSecurity.isSafeAssetHomeUrl("$home#%2e%2e/secret", home))
        assertFalse(WebSecurity.isSafeAssetHomeUrl("file:///etc/passwd", home))
        assertFalse(WebSecurity.isSafeAssetHomeUrl("file:///android_asset/other.html", home))
    }

    @Test
    fun `sanitizeExternalIntent strips component, selector, URI grant flags, and blocks unsafe targets`() {
        val ownPkg = "com.cryndal.browser"

        val validTel = Intent(Intent.ACTION_VIEW, Uri.parse("tel:+15551234567")).apply {
            component = ComponentName(ownPkg, "com.cryndal.browser.MainActivity")
            selector = Intent(Intent.ACTION_VIEW, Uri.parse("https://evil.example"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        val cleanTel = WebSecurity.sanitizeExternalIntent(validTel, ownPkg)
        assertNotNull(cleanTel)
        assertNull(cleanTel!!.component)
        assertNull(cleanTel.selector)
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, cleanTel.flags)
        assertTrue(cleanTel.hasCategory(Intent.CATEGORY_BROWSABLE))

        val selfTargeted = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
            `package` = ownPkg
        }
        assertNull(WebSecurity.sanitizeExternalIntent(selfTargeted, ownPkg))

        val badSchemes = listOf(
            "javascript:alert(1)",
            "file:///data/data/$ownPkg/shared_prefs/cryndal_vault.xml",
            "content://com.cryndal.browser.apk/app.apk",
            "data:text/html,<script>alert(1)</script>",
            "intent://evil/#Intent;end",
            "android-app://com.cryndal.browser"
        )
        for (raw in badSchemes) {
            assertNull(
                "Expected blocked scheme for $raw",
                WebSecurity.sanitizeExternalIntent(Intent(Intent.ACTION_VIEW, Uri.parse(raw)), ownPkg)
            )
        }

        val badAction = Intent("com.evil.ARBITRARY_ACTION", Uri.parse("https://example.com"))
        assertNull(WebSecurity.sanitizeExternalIntent(badAction, ownPkg))
    }

    @Test
    fun `isAllowedTranslateUrl restricts requests strictly to https translate googleapis origin`() {
        assertTrue(WebSecurity.isAllowedTranslateUrl("https://translate.googleapis.com/translate_a/single?client=gtx&q=hi"))
        assertFalse(WebSecurity.isAllowedTranslateUrl("http://translate.googleapis.com/translate_a/single"))
        assertFalse(WebSecurity.isAllowedTranslateUrl("https://translate.googleapis.com:8443/translate_a/single"))
        assertFalse(WebSecurity.isAllowedTranslateUrl("https://translate.googleapis.com.evil.com/x"))
        assertFalse(WebSecurity.isAllowedTranslateUrl("https://user@translate.googleapis.com/x"))
        assertFalse(WebSecurity.isAllowedTranslateUrl("https://127.0.0.1/x"))
    }

    @Test
    fun `isAllowedExtensionRequestUrl blocks loopback, private IPs, userinfo, and unsafe schemes`() {
        assertTrue(WebSecurity.isAllowedExtensionRequestUrl("https://api.example.com/v1/data"))
        assertTrue(WebSecurity.isAllowedExtensionRequestUrl("http://example.org/info"))

        val blocked = listOf(
            "http://localhost/admin",
            "http://sub.localhost:8080/",
            "http://127.0.0.1:8080/",
            "http://0.0.0.0/",
            "http://10.0.0.1/secret",
            "http://172.16.0.1/secret",
            "http://192.168.1.1/router",
            "http://169.254.169.254/latest/meta-data/",
            "http://[::1]:8080/",
            "http://[fd00::1]/",
            "https://user:pass@example.com/",
            "file:///etc/passwd",
            "javascript:alert(1)"
        )
        for (url in blocked) {
            assertFalse("Expected SSRF/unsafe block for $url", WebSecurity.isAllowedExtensionRequestUrl(url))
        }
    }

    @Test
    fun `script id, http method, and html escaping helpers validate strictly`() {
        assertTrue(WebSecurity.isValidScriptId("my_script-1.2"))
        assertFalse(WebSecurity.isValidScriptId("../prefs"))
        assertFalse(WebSecurity.isValidScriptId("a b"))
        assertFalse(WebSecurity.isValidScriptId(""))

        assertEquals("GET", WebSecurity.sanitizeHttpMethod("get"))
        assertEquals("POST", WebSecurity.sanitizeHttpMethod("post"))
        assertNull(WebSecurity.sanitizeHttpMethod("CONNECT"))
        assertNull(WebSecurity.sanitizeHttpMethod("TRACE"))

        assertEquals(
            "&lt;script&gt;&quot;&#39;&amp;",
            WebSecurity.escapeHtml("<>\"'&".replace("<>", "<script>"))
        )
    }

    @Test
    fun `SSL bypass proceed call and WebView debug enabled true are absent from source`() {
        val base = listOf(java.io.File("src/main"), java.io.File("app/src/main")).first { it.isDirectory }
        val vmFile = java.io.File(base, "java/com/cryndal/browser/ui/browser/BrowserViewModel.kt")
        val vmText = vmFile.readText()
        assertFalse("handler.proceed() must never be called", vmText.contains("handler.proceed()"))
        assertTrue("onReceivedSslError must cancel", vmText.contains("handler?.cancel()"))
        assertTrue("allowFileAccess must be disabled", vmText.contains("s.allowFileAccess = false"))
        assertTrue("allowContentAccess must be disabled", vmText.contains("s.allowContentAccess = false"))
        assertTrue("mixedContentMode must be NEVER_ALLOW", vmText.contains("MIXED_CONTENT_NEVER_ALLOW"))

        val appFile = java.io.File(base, "java/com/cryndal/browser/CryndalApp.kt")
        val appText = appFile.readText()
        assertTrue(
            "WebView debugging must be tied to BuildConfig.DEBUG",
            appText.contains("WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)")
        )
    }
}
