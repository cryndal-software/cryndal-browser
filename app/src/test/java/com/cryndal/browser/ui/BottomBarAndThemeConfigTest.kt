/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.ui.browser.BottomBarAction
import com.cryndal.browser.ui.browser.BottomBarConfig
import com.cryndal.browser.ui.browser.MenuActionId
import com.cryndal.browser.ui.theme.AvailableThemePresets
import com.cryndal.browser.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BottomBarAndThemeConfigTest {

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        PrefsStore.prefs(app).edit().clear().commit()
    }

    @Test
    fun `chrome and edge presets are removed while pure white remains and legacy prefs normalize`() {
        val ids = AvailableThemePresets.map { it.id }
        assertFalse("chrome" in ids)
        assertFalse("edge" in ids)
        assertTrue(ThemeMode.SATA in ids)
        assertEquals(ThemeMode.SATA, ThemeMode.normalize("chrome"))
        assertEquals(ThemeMode.SATA, ThemeMode.normalize("edge"))
        assertEquals(ThemeMode.DARK, ThemeMode.normalize(ThemeMode.DARK))
    }

    @Test
    fun `all menu actions and new tab are available in bottom bar config`() {
        val all = BottomBarConfig.allAvailableActions
        assertTrue(BottomBarAction.NewTab in all)
        MenuActionId.entries.forEach { menuAction ->
            assertTrue(
                "Missing menu action in bottom bar catalog: $menuAction",
                BottomBarAction.MenuItem(menuAction) in all
            )
        }
    }

    @Test
    fun `bottom bar parse enforces min 2 max 8 deduplication and preserves order`() {
        val single = BottomBarConfig.parse("""["home"]""", includeAiDefault = true)
        assertEquals(BottomBarConfig.defaultItems(true), single)

        val tooMany = """
            ["back","forward","new_tab","home","tabs","menu","menu:BOOKMARKS","menu:DOWNLOADS","menu:HISTORY","menu:SETTINGS"]
        """.trimIndent()
        val parsed = BottomBarConfig.parse(tooMany, includeAiDefault = true)
        assertEquals(BottomBarConfig.MAX_BUTTONS, parsed.size)
        assertEquals(BottomBarAction.Back, parsed[0])
        assertEquals(BottomBarAction.NewTab, parsed[2])
        assertEquals(BottomBarAction.MenuItem(MenuActionId.DOWNLOADS), parsed[7])

        val dupes = """["home","home","new_tab","new_tab","menu"]"""
        val deduped = BottomBarConfig.parse(dupes, includeAiDefault = true)
        assertEquals(listOf(BottomBarAction.Home, BottomBarAction.NewTab, BottomBarAction.Menu), deduped)
    }

    @Test
    fun `bottom bar save and toggleAiShortcut keep state synchronized`() {
        val prefs = PrefsStore.prefs(app)
        val custom = listOf(
            BottomBarAction.Home,
            BottomBarAction.NewTab,
            BottomBarAction.MenuItem(MenuActionId.BOOKMARKS),
            BottomBarAction.Tabs,
            BottomBarAction.Menu
        )
        val saved = BottomBarConfig.save(prefs, custom)
        assertEquals(custom, saved)
        assertEquals(custom, BottomBarConfig.load(prefs))
        assertFalse(prefs.getBoolean(BottomBarConfig.PREF_LEGACY_AI, true))

        val withAi = BottomBarConfig.toggleAiShortcut(prefs, true)
        assertTrue(BottomBarAction.MenuItem(MenuActionId.AI_ASSISTANT) in withAi)
        assertTrue(prefs.getBoolean(BottomBarConfig.PREF_LEGACY_AI, false))

        val withoutAi = BottomBarConfig.toggleAiShortcut(prefs, false)
        assertFalse(BottomBarAction.MenuItem(MenuActionId.AI_ASSISTANT) in withoutAi)
        assertFalse(prefs.getBoolean(BottomBarConfig.PREF_LEGACY_AI, true))
    }

    @Test
    fun `default bottom bar places AI button immediately to the left of Home`() {
        val prefs = PrefsStore.prefs(app)
        val loaded = BottomBarConfig.load(prefs)
        val expected = listOf(
            BottomBarAction.Back,
            BottomBarAction.Forward,
            BottomBarAction.MenuItem(MenuActionId.AI_ASSISTANT),
            BottomBarAction.Home,
            BottomBarAction.Tabs,
            BottomBarAction.Menu
        )
        assertEquals(expected, BottomBarConfig.defaultItems(includeAi = true))
        assertEquals(expected, loaded)

        val aiIdx = loaded.indexOf(BottomBarAction.MenuItem(MenuActionId.AI_ASSISTANT))
        val homeIdx = loaded.indexOf(BottomBarAction.Home)
        assertTrue(aiIdx >= 0 && homeIdx == aiIdx + 1)
    }
}
