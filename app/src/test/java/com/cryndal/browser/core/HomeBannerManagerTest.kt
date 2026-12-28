/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.core

import android.util.Base64
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.security.KeyPairGenerator
import java.security.Signature
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeBannerManagerTest {

    private fun utcMs(iso: String): Long {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.parse(iso)!!.time
    }

    @Test
    fun `disabled or empty id banner returns null`() {
        val disabled = """
            {"id":"xmas","enabled":false,"title":"Merry Christmas","message":"Joy"}
        """.trimIndent()
        assertNull(HomeBannerManager.parseBannerJson(disabled, "en", "", utcMs("2026-12-25T10:00:00Z")))

        val noId = """
            {"id":"","enabled":true,"title":"Merry Christmas","message":"Joy"}
        """.trimIndent()
        assertNull(HomeBannerManager.parseBannerJson(noId, "en", "", utcMs("2026-12-25T10:00:00Z")))
    }

    @Test
    fun `dismissed id hides banner until new id is published`() {
        val json = """
            {"id":"note-1","enabled":true,"mode":"note","title":"Hi","message":"Update live"}
        """.trimIndent()
        assertNull(HomeBannerManager.parseBannerJson(json, "en", "note-1", utcMs("2026-12-25T10:00:00Z")))
        assertNotNull(HomeBannerManager.parseBannerJson(json, "en", "note-0", utcMs("2026-12-25T10:00:00Z")))
    }

    @Test
    fun `schedule startAt and endAt control banner visibility inclusive of end date`() {
        val json = """
            {
              "id":"christmas-2026",
              "enabled":true,
              "mode":"banner",
              "title":"Merry Christmas!",
              "message":"Peace and joy",
              "startAt":"2026-12-24",
              "endAt":"2026-12-26"
            }
        """.trimIndent()

        assertNull(HomeBannerManager.parseBannerJson(json, "en", "", utcMs("2026-12-23T23:59:59Z")))
        assertNotNull(HomeBannerManager.parseBannerJson(json, "en", "", utcMs("2026-12-24T00:00:00Z")))
        assertNotNull(HomeBannerManager.parseBannerJson(json, "en", "", utcMs("2026-12-26T23:59:59Z")))
        assertNull(HomeBannerManager.parseBannerJson(json, "en", "", utcMs("2026-12-27T00:00:00Z")))
    }

    @Test
    fun `bangla localization picks _bn fields with fallback to default`() {
        val json = """
            {
              "id":"xmas-bn",
              "enabled":true,
              "mode":"banner",
              "badge":"Holiday",
              "badge_bn":"উৎসব",
              "title":"Merry Christmas!",
              "title_bn":"শুভ বড়দিন!",
              "message":"Happy browsing",
              "message_bn":"",
              "actionLabel":"Read more",
              "actionLabel_bn":"আরও দেখুন",
              "actionUrl":"https://github.com/cryndal-software/cryndal-browser"
            }
        """.trimIndent()

        val bn = HomeBannerManager.parseBannerJson(json, "bn", "", utcMs("2026-12-25T12:00:00Z"))!!
        assertEquals("উৎসব", bn.badge)
        assertEquals("শুভ বড়দিন!", bn.title)
        assertEquals("Happy browsing", bn.message)
        assertEquals("আরও দেখুন", bn.actionLabel)

        val en = HomeBannerManager.parseBannerJson(json, "en", "", utcMs("2026-12-25T12:00:00Z"))!!
        assertEquals("Holiday", en.badge)
        assertEquals("Merry Christmas!", en.title)
        assertEquals("Read more", en.actionLabel)
    }

    @Test
    fun `unsafe urls and invalid colors are stripped and long fields truncated`() {
        val longMsg = "A".repeat(400)
        val json = """
            {
              "id":"sec-test",
              "enabled":true,
              "mode":"banner",
              "title":"Check",
              "message":"$longMsg",
              "imageUrl":"http://insecure.example/img.png",
              "actionLabel":"Open",
              "actionUrl":"javascript:alert(1)",
              "accentColor":"red;background:url(x)",
              "dismissible":false
            }
        """.trimIndent()

        val b = HomeBannerManager.parseBannerJson(json, "en", "", utcMs("2026-12-25T12:00:00Z"))!!
        assertEquals("", b.imageUrl)
        assertEquals("", b.actionUrl)
        assertEquals("", b.actionLabel)
        assertEquals("", b.accentColor)
        assertFalse(b.dismissible)
        assertTrue(b.message.length == 320)
    }

    @Test
    fun `unknown mode safely falls back to note and valid https urls pass`() {
        val json = """
            {
              "id":"note-custom",
              "enabled":true,
              "mode":"popup",
              "title":"Notice",
              "message":"Live note text",
              "imageUrl":"https://raw.githubusercontent.com/cryndal-software/cryndal-browser/main/banner.png",
              "actionLabel":"Open",
              "actionUrl":"https://github.com/cryndal-software/cryndal-browser",
              "accentColor":"#C62828"
            }
        """.trimIndent()

        val b = HomeBannerManager.parseBannerJson(json, "en", "", utcMs("2026-12-25T12:00:00Z"))!!
        assertEquals("note", b.mode)
        assertEquals("#C62828", b.accentColor)
        assertEquals("https://github.com/cryndal-software/cryndal-browser", b.actionUrl)
        assertEquals("https://raw.githubusercontent.com/cryndal-software/cryndal-browser/main/banner.png", b.imageUrl)
    }

    @Test
    fun `v2 bundle sorts by priority caps at 5 and sanitizes routes and styles`() {
        val json = """
            {
              "v": 2,
              "refreshMinutes": 15,
              "items": [
                {"id":"a","enabled":true,"priority":1,"layout":"pill","title":"Low"},
                {"id":"b","enabled":true,"priority":20,"layout":"split","surfaceStyle":"glass","motif":"sparkles","title":"High","action":{"label":"Themes","label_bn":"থিম","route":"theme"},"secondaryAction":{"label":"Bad","route":"hack_shell"}},
                {"id":"c","enabled":true,"priority":10,"layout":"hero","title":"Mid1","countdownTo":"2026-12-31T23:59:00Z","countdownLabel":"Ends","countdownLabel_bn":"শেষ"},
                {"id":"d","enabled":true,"priority":5,"layout":"strip","title":"Mid2"},
                {"id":"e","enabled":true,"priority":3,"layout":"strip","title":"Mid3"},
                {"id":"f","enabled":true,"priority":2,"layout":"strip","title":"Overflow"}
              ]
            }
        """.trimIndent()

        val res = HomeBannerManager.validateAndParseBundle(
            rawJson = json,
            langCode = "bn",
            nowMs = utcMs("2026-12-25T12:00:00Z"),
            appVersion = "3.3.0"
        )
        assertEquals(2, res.schemaVersion)
        assertEquals(15, res.refreshMinutes)
        assertEquals(5, res.items.size)
        assertEquals("b", res.items[0].id)
        assertEquals("split", res.items[0].layout)
        assertEquals("glass", res.items[0].surfaceStyle)
        assertEquals("sparkles", res.items[0].motif)
        assertEquals("theme", res.items[0].actionRoute)
        assertEquals("থিম", res.items[0].actionLabel)
        assertNull(res.items[0].secondaryAction)
        assertEquals("c", res.items[1].id)
        assertEquals("শেষ", res.items[1].countdownLabel)
        assertNotNull(res.items[1].countdownTo)
        assertTrue(res.warnings.any { it.contains("hack_shell") })
        assertTrue(res.warnings.any { it.contains("More than 5") })
    }

    @Test
    fun `version filtering and dismiss modes work accurately`() {
        val json = """
            {
              "v": 2,
              "items": [
                {"id":"future-app","enabled":true,"minAppVersion":"9.0.0","title":"Future"},
                {"id":"old-app","enabled":true,"maxAppVersion":"2.0.0","title":"Old"},
                {"id":"remind-me","enabled":true,"title":"Remind"},
                {"id":"sess-only","enabled":true,"title":"Session"}
              ]
            }
        """.trimIndent()
        val now = utcMs("2026-12-25T12:00:00Z")
        val dismissedMap = mapOf("remind-me" to (now + 3_600_000L))
        val sessionSet = setOf("sess-only")

        val hidden = HomeBannerManager.validateAndParseBundle(
            rawJson = json,
            langCode = "en",
            dismissedMap = dismissedMap,
            sessionDismissed = sessionSet,
            nowMs = now,
            appVersion = "3.3.0"
        )
        assertTrue(hidden.items.isEmpty())

        val afterExpiry = HomeBannerManager.validateAndParseBundle(
            rawJson = json,
            langCode = "en",
            dismissedMap = dismissedMap,
            sessionDismissed = emptySet(),
            nowMs = now + 3_600_001L,
            appVersion = "3.3.0"
        )
        assertEquals(listOf("remind-me", "sess-only"), afterExpiry.items.map { it.id })
    }

    @Test
    fun `ecdsa signature verification accepts valid payload and rejects tampered payload`() {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(256)
        val kp = kpg.generateKeyPair()
        val pubB64 = Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP)

        val payloadJson = JSONObject("""{"v":2,"items":[{"id":"sig-1","enabled":true,"title":"Verified"}]}""")
        val bytes = HomeBannerManager.canonicalSignedBytes(payloadJson)
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(kp.private)
        signer.update(bytes)
        val sigB64 = Base64.encodeToString(signer.sign(), Base64.NO_WRAP)
        payloadJson.put("signature", sigB64)

        val valid = HomeBannerManager.validateAndParseBundle(
            rawJson = payloadJson.toString(),
            langCode = "en",
            nowMs = utcMs("2026-12-25T12:00:00Z"),
            configuredPublicKey = pubB64
        )
        assertEquals(true, valid.signatureValid)
        assertEquals(1, valid.items.size)

        // Tamper with title
        payloadJson.getJSONArray("items").getJSONObject(0).put("title", "Tampered")
        val tampered = HomeBannerManager.validateAndParseBundle(
            rawJson = payloadJson.toString(),
            langCode = "en",
            nowMs = utcMs("2026-12-25T12:00:00Z"),
            configuredPublicKey = pubB64
        )
        assertEquals(false, tampered.signatureValid)
    }

    @Test
    fun `exponential backoff grows cleanly and caps at 24h`() {
        assertEquals(0L, HomeBannerManager.computeBackoffMs(0))
        assertEquals(5L * 60_000L, HomeBannerManager.computeBackoffMs(1))
        assertEquals(10L * 60_000L, HomeBannerManager.computeBackoffMs(2))
        assertEquals(160L * 60_000L, HomeBannerManager.computeBackoffMs(6))
        assertEquals(320L * 60_000L, HomeBannerManager.computeBackoffMs(20))
    }

    @Test
    fun `themePreset resolves balanced light and dark palettes and allows explicit overrides`() {
        val json = """
            {
              "v": 2,
              "items": [
                {"id":"preset-only","enabled":true,"layout":"hero","themePreset":"emerald","title":"Eid"},
                {"id":"preset-override","enabled":true,"layout":"hero","themePreset":"crimson","accentLight":"#123456","title":"Custom"},
                {"id":"preset-unknown","enabled":true,"layout":"strip","themePreset":"neon-banana","title":"Warn"}
              ]
            }
        """.trimIndent()
        val res = HomeBannerManager.validateAndParseBundle(
            rawJson = json,
            langCode = "en",
            nowMs = utcMs("2026-12-25T12:00:00Z")
        )
        assertEquals(3, res.items.size)
        val eid = res.items[0]
        assertEquals(listOf("#065F46", "#0D9488"), eid.gradientLight)
        assertEquals(listOf("#022C22", "#115E59"), eid.gradientDark)
        assertEquals("#FBBF24", eid.accentLight)
        assertEquals("light", eid.textTone)

        val custom = res.items[1]
        assertEquals("#123456", custom.accentLight)
        assertEquals(listOf("#991B1B", "#BE123C"), custom.gradientLight)

        assertTrue(res.warnings.any { it.contains("neon-banana") })
    }

    @Test
    fun `endAtMs is exported in JSON payload for live auto-expiry back to At a Glance`() {
        val json = """
            {
              "v": 2,
              "items": [
                {
                  "id":"timed-banner",
                  "enabled":true,
                  "layout":"hero",
                  "title":"Flash Notice",
                  "startAt":"2026-12-25T10:00:00Z",
                  "endAt":"2026-12-25T18:30:00Z"
                }
              ]
            }
        """.trimIndent()
        val res = HomeBannerManager.validateAndParseBundle(
            rawJson = json,
            langCode = "en",
            nowMs = utcMs("2026-12-25T12:00:00Z")
        )
        assertEquals(1, res.items.size)
        val expectedEnd = utcMs("2026-12-25T18:30:00Z")
        assertEquals(expectedEnd, res.items[0].endAtMs)
        assertEquals(expectedEnd, res.items[0].toJsonObject().getLong("endAtMs"))
    }
}
