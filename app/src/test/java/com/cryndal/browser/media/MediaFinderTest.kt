/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaFinderTest {

    @Test
    fun `inferPlayerMime resolves common audio and video formats`() {
        assertEquals("audio/mpeg", MediaFinder.inferPlayerMime("https://cdn.example/track.mp3"))
        assertEquals("audio/mp4", MediaFinder.inferPlayerMime("https://cdn.example/track.m4a"))
        assertEquals("audio/aac", MediaFinder.inferPlayerMime("https://cdn.example/track.aac"))
        assertEquals("audio/ogg", MediaFinder.inferPlayerMime("https://cdn.example/track.ogg"))
        assertEquals("audio/ogg", MediaFinder.inferPlayerMime("https://cdn.example/voice.opus"))
        assertEquals("audio/wav", MediaFinder.inferPlayerMime("https://cdn.example/sound.wav"))
        assertEquals("audio/flac", MediaFinder.inferPlayerMime("https://cdn.example/lossless.flac"))
        assertEquals("audio/webm", MediaFinder.inferPlayerMime("https://cdn.example/clip.weba"))
        assertNull(MediaFinder.inferPlayerMime("https://cdn.example/photo.webp"))
    }

    @Test
    fun `classifyUrl and badgeFor distinguish photos and audio`() {
        assertEquals("photo", MediaFinder.classifyUrl("https://img.example/pic.webp?w=800"))
        assertEquals("audio", MediaFinder.classifyUrl("https://audio.example/podcast.opus?dl=1"))
        assertEquals("WEBP", MediaFinder.badgeFor("https://img.example/pic.webp?w=800", "photo"))
        assertEquals("OPUS", MediaFinder.badgeFor("https://audio.example/podcast.opus?dl=1", "audio"))
    }
}
