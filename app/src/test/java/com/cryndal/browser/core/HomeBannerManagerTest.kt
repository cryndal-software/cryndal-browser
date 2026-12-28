/*
 * Copyright (c) 2026 Cryndal Software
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
}
