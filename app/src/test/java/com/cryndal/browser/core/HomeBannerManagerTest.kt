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

    private fun zoneMs(isoLocal: String, tz: TimeZone = TimeZone.getDefault()): Long {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = tz
        }
        return fmt.parse(isoLocal)!!.time
    }

    @Test
    fun `schedule startAt and endAt control banner visibility inclusive of end date in local timezone`() {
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

        assertNull(HomeBannerManager.parseBannerJson(json, "en", "", zoneMs("2026-12-23T23:59:59")))
        assertNotNull(HomeBannerManager.parseBannerJson(json, "en", "", zoneMs("2026-12-24T00:00:00")))
        assertNotNull(HomeBannerManager.parseBannerJson(json, "en", "", zoneMs("2026-12-26T23:59:59")))
        assertNull(HomeBannerManager.parseBannerJson(json, "en", "", zoneMs("2026-12-27T00:00:00")))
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

    @Test
    fun `effects default to false when omitted and preserve backward compatibility`() {
        val legacyJson = """
            {
              "v": 2,
              "items": [
                {
                  "id":"legacy-card",
                  "enabled":true,
                  "layout":"hero",
                  "themePreset":"crimson",
                  "motif":"snow",
                  "title":"Legacy"
                }
              ]
            }
        """.trimIndent()
        val res = HomeBannerManager.validateAndParseBundle(
            rawJson = legacyJson,
            langCode = "en",
            nowMs = utcMs("2026-12-25T12:00:00Z")
        )
        assertEquals(1, res.items.size)
        val fx = res.items[0].effects
        assertFalse(fx.hasAny)
        assertFalse(fx.snowfall)
        assertFalse(fx.fireworks)
        assertFalse(fx.christmasLights)
        assertFalse(fx.christmasTree)
        assertFalse(fx.sparkles)
        val fxJson = res.items[0].toJsonObject().getJSONObject("effects")
        assertFalse(fxJson.getBoolean("snowfall"))
        assertFalse(fxJson.getBoolean("fireworks"))
        assertFalse(fxJson.getBoolean("christmasLights"))
        assertFalse(fxJson.getBoolean("christmasTree"))
        assertFalse(fxJson.getBoolean("sparkles"))
    }

    @Test
    fun `each effect can be enabled independently and all together`() {
        val keys = listOf("snowfall", "fireworks", "christmasLights", "christmasTree", "sparkles")
        for (key in keys) {
            val singleJson = """
                {
                  "v": 2,
                  "items": [
                    {
                      "id":"fx-$key",
                      "enabled":true,
                      "layout":"hero",
                      "title":"Effect $key",
                      "effects": {"$key": true}
                    }
                  ]
                }
            """.trimIndent()
            val item = HomeBannerManager.validateAndParseBundle(singleJson, "en").items.single()
            assertEquals(key == "snowfall", item.effects.snowfall)
            assertEquals(key == "fireworks", item.effects.fireworks)
            assertEquals(key == "christmasLights", item.effects.christmasLights)
            assertEquals(key == "christmasTree", item.effects.christmasTree)
            assertEquals(key == "sparkles", item.effects.sparkles)
        }

        val allJson = """
            {
              "v": 2,
              "items": [
                {
                  "id":"fx-all",
                  "enabled":true,
                  "layout":"hero",
                  "title":"Winter Wonderland",
                  "effects": {
                    "snowfall": true,
                    "fireworks": true,
                    "christmasLights": true,
                    "christmasTree": true,
                    "sparkles": true
                  }
                }
              ]
            }
        """.trimIndent()
        val allItem = HomeBannerManager.validateAndParseBundle(allJson, "en").items.single()
        assertTrue(allItem.effects.hasAny)
        assertTrue(allItem.effects.snowfall)
        assertTrue(allItem.effects.fireworks)
        assertTrue(allItem.effects.christmasLights)
        assertTrue(allItem.effects.christmasTree)
        assertTrue(allItem.effects.sparkles)
        val outEffects = allItem.toJsonObject().getJSONObject("effects")
        assertTrue(outEffects.getBoolean("snowfall"))
        assertTrue(outEffects.getBoolean("fireworks"))
        assertTrue(outEffects.getBoolean("christmasLights"))
        assertTrue(outEffects.getBoolean("christmasTree"))
        assertTrue(outEffects.getBoolean("sparkles"))
    }

    @Test
    fun `unknown and invalid effect values are safely ignored without crashing`() {
        val json = """
            {
              "v": 2,
              "items": [
                {
                  "id":"bad-fx-values",
                  "enabled":true,
                  "layout":"hero",
                  "title":"Safe Parse",
                  "effects": {
                    "snowfall": "yes",
                    "fireworks": 123,
                    "christmasLights": null,
                    "christmasTree": true,
                    "sparkles": [],
                    "unknownMeteorShower": true
                  }
                },
                {
                  "id":"bad-fx-shape",
                  "enabled":true,
                  "layout":"strip",
                  "title":"Non-object effects",
                  "effects": "snowfall"
                }
              ]
            }
        """.trimIndent()
        val res = HomeBannerManager.validateAndParseBundle(json, "en")
        assertEquals(2, res.items.size)
        val first = res.items[0]
        assertFalse(first.effects.snowfall)
        assertFalse(first.effects.fireworks)
        assertFalse(first.effects.christmasLights)
        assertTrue(first.effects.christmasTree)
        assertFalse(first.effects.sparkles)

        val second = res.items[1]
        assertFalse(second.effects.hasAny)
    }

    @Test
    fun `iso8601 timezone offsets parse accurately including bangladesh midnight`() {
        val bdMidnight = HomeBannerManager.parseScheduleTimestamp("2027-01-01T00:00:00+06:00", isEnd = false)
        assertEquals(utcMs("2026-12-31T18:00:00Z"), bdMidnight)

        val estTime = HomeBannerManager.parseScheduleTimestamp("2026-12-31T23:00:00-05:00", isEnd = false)
        assertEquals(utcMs("2027-01-01T04:00:00Z"), estTime)

        val compactOffset = HomeBannerManager.parseScheduleTimestamp("2027-01-01T00:00:00+0600", isEnd = false)
        assertEquals(utcMs("2026-12-31T18:00:00Z"), compactOffset)

        assertNull(HomeBannerManager.parseScheduleTimestamp("2027-01-01T00:00:00+25:00", isEnd = false))
    }

    @Test
    fun `isReducedMotion respects android animator duration scale`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val cr = context.contentResolver
        val prev = android.provider.Settings.Global.getFloat(
            cr,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1.0f
        )
        try {
            android.provider.Settings.Global.putFloat(
                cr,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                0.0f
            )
            assertTrue(HomeBannerManager.isReducedMotion(context))
            assertTrue(HomeBannerManager.getActiveBundle(context).reducedMotion)

            android.provider.Settings.Global.putFloat(
                cr,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
            assertFalse(HomeBannerManager.isReducedMotion(context))
            assertFalse(HomeBannerManager.getActiveBundle(context).reducedMotion)
        } finally {
            android.provider.Settings.Global.putFloat(
                cr,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                prev
            )
        }
    }

    @Test
    fun `local new year countdown and schedules adapt automatically across device timezones`() {
        val origTz = TimeZone.getDefault()
        try {
            val zonesAndExpectedUtc = listOf(
                "Asia/Dhaka" to "2026-12-31T18:00:00Z",
                "Europe/London" to "2027-01-01T00:00:00Z",
                "America/New_York" to "2027-01-01T05:00:00Z",
                "America/Los_Angeles" to "2027-01-01T08:00:00Z",
                "Pacific/Auckland" to "2026-12-31T11:00:00Z" // NZDT (+13:00 in Jan)
            )
            val json = """
                {
                  "v": 2,
                  "items": [
                    {
                      "id":"ny-local",
                      "enabled":true,
                      "layout":"hero",
                      "title":"Hello 2027!",
                      "startAt":"2026-12-30",
                      "endAt":"2027-01-02",
                      "countdownTo":"2027-01-01T00:00:00"
                    }
                  ]
                }
            """.trimIndent()
            for ((tzId, expectedUtc) in zonesAndExpectedUtc) {
                val tz = TimeZone.getTimeZone(tzId)
                TimeZone.setDefault(tz)
                val nowMiddayLocal = zoneMs("2026-12-31T12:00:00", tz)
                val res = HomeBannerManager.validateAndParseBundle(json, "en", nowMs = nowMiddayLocal)
                assertEquals("Banner should be active in $tzId", 1, res.items.size)
                assertEquals("Countdown mismatch in $tzId", utcMs(expectedUtc), res.items[0].countdownTo)
                assertEquals(
                    "End date should end at 23:59:59.999 local in $tzId",
                    zoneMs("2027-01-02T23:59:59", tz) + 999L,
                    res.items[0].endAtMs
                )
            }
        } finally {
            TimeZone.setDefault(origTz)
        }
    }

    @Test
    fun `dst spring forward and fall back days compute exact local boundaries`() {
        val origTz = TimeZone.getDefault()
        try {
            val ny = TimeZone.getTimeZone("America/New_York")
            TimeZone.setDefault(ny)

            // 2027-03-14 in America/New_York is Spring Forward (23-hour day: EST -> EDT)
            val springEnd = HomeBannerManager.parseScheduleTimestamp("2027-03-14", isEnd = true)
            // 2027-03-15 00:00 EDT is 2027-03-15 04:00 UTC -> 23:59:59.999 is 03:59:59.999Z
            assertEquals(utcMs("2027-03-15T03:59:59Z") + 999L, springEnd)
            val springMidday = HomeBannerManager.parseScheduleTimestamp("2027-03-14T12:00:00", isEnd = false)
            assertEquals(utcMs("2027-03-14T16:00:00Z"), springMidday)

            // 2026-11-01 in America/New_York is Fall Back (25-hour day: EDT -> EST)
            val fallEnd = HomeBannerManager.parseScheduleTimestamp("2026-11-01", isEnd = true)
            // 2026-11-02 00:00 EST is 2026-11-02 05:00 UTC -> 23:59:59.999 is 04:59:59.999Z
            assertEquals(utcMs("2026-11-02T04:59:59Z") + 999L, fallEnd)
            val fallMidday = HomeBannerManager.parseScheduleTimestamp("2026-11-01T12:00:00", isEnd = false)
            assertEquals(utcMs("2026-11-01T17:00:00Z"), fallMidday)
        } finally {
            TimeZone.setDefault(origTz)
        }
    }

    @Test
    fun `updated home-banner json preserves all items and targets local midnight for new-year-2027`() {
        val candidates = listOf(
            java.io.File("home-banner.json"),
            java.io.File("../home-banner.json")
        )
        val file = candidates.firstOrNull { it.exists() }
        assertNotNull("home-banner.json must exist in workspace", file)
        val raw = file!!.readText()
        val root = JSONObject(raw)
        assertEquals(2, root.getInt("v"))
        assertTrue(root.has("_guide"))
        assertTrue(root.getJSONObject("_guide").has("effects"))

        val itemsArr = root.getJSONArray("items")
        val ids = (0 until itemsArr.length()).map { itemsArr.getJSONObject(it).getString("id") }
        assertEquals(
            listOf(
                "quick-live-note",
                "christmas-2026",
                "new-year-2027",
                "eid-mubarak-preset",
                "feature-tip-split",
                "release-pill"
            ),
            ids
        )
        val nyRaw = (0 until itemsArr.length())
            .map { itemsArr.getJSONObject(it) }
            .first { it.getString("id") == "new-year-2027" }
        assertEquals("2027-01-01T00:00:00", nyRaw.getString("countdownTo"))

        // Test enabling every item in a copy to verify all 6 parse without errors across timezones
        for (i in 0 until itemsArr.length()) {
            itemsArr.getJSONObject(i).put("enabled", true)
        }
        val origTz = TimeZone.getDefault()
        try {
            val dec25 = utcMs("2026-12-25T12:00:00Z")

            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Dhaka"))
            val bdRes = HomeBannerManager.validateAndParseBundle(root.toString(), "en", nowMs = dec25)
            assertEquals(5, bdRes.items.size) // capped at MAX_ITEMS=5 by priority
            val nyBd = bdRes.items.first { it.id == "new-year-2027" }
            assertEquals("Hello 2027!", nyBd.title)
            assertEquals("Starts in", nyBd.countdownLabel)
            assertEquals(utcMs("2026-12-31T18:00:00Z"), nyBd.countdownTo)
            assertEquals("settings", nyBd.actionRoute)
            assertTrue(nyBd.effects.snowfall)
            assertTrue(nyBd.effects.fireworks)
            assertTrue(nyBd.effects.christmasLights)
            assertTrue(nyBd.effects.christmasTree)
            assertTrue(nyBd.effects.sparkles)

            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            val nycRes = HomeBannerManager.validateAndParseBundle(root.toString(), "bn", nowMs = dec25)
            val nyNyc = nycRes.items.first { it.id == "new-year-2027" }
            assertEquals("স্বাগতম ২০২৭!", nyNyc.title)
            assertEquals("বাকি", nyNyc.countdownLabel)
            assertEquals("দেখুন", nyNyc.actionLabel)
            assertEquals(utcMs("2027-01-01T05:00:00Z"), nyNyc.countdownTo)
        } finally {
            TimeZone.setDefault(origTz)
        }
    }
}
