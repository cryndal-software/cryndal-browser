/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.browser

import android.content.SharedPreferences
import androidx.annotation.DrawableRes
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import org.json.JSONArray

sealed class BottomBarAction(val id: String) {
    data object Back : BottomBarAction("back")
    data object Forward : BottomBarAction("forward")
    data object Home : BottomBarAction("home")
    data object NewTab : BottomBarAction("new_tab")
    data object Tabs : BottomBarAction("tabs")
    data object Menu : BottomBarAction("menu")
    data class MenuItem(val action: MenuActionId) : BottomBarAction("menu:${action.name}")
}

object BottomBarConfig {
    const val PREF_ITEMS = "bottom_bar_items_v1"
    const val PREF_HIDE_PERMANENTLY = "hide_bottom_bar_permanently"
    const val PREF_LEGACY_AI = "bottom_bar_ai"
    const val MIN_BUTTONS = 2
    const val MAX_BUTTONS = 8

    val coreActions: List<BottomBarAction> = listOf(
        BottomBarAction.Back,
        BottomBarAction.Forward,
        BottomBarAction.Home,
        BottomBarAction.NewTab,
        BottomBarAction.Tabs,
        BottomBarAction.Menu
    )

    val allAvailableActions: List<BottomBarAction> by lazy {
        coreActions + MenuActionId.entries.map { BottomBarAction.MenuItem(it) }
    }

    fun defaultItems(includeAi: Boolean = true): List<BottomBarAction> = buildList {
        add(BottomBarAction.Back)
        add(BottomBarAction.Forward)
        if (includeAi) add(BottomBarAction.MenuItem(MenuActionId.AI_ASSISTANT))
        add(BottomBarAction.Home)
        add(BottomBarAction.Tabs)
        add(BottomBarAction.Menu)
    }

    fun fromId(rawId: String?): BottomBarAction? {
        val clean = rawId?.trim().orEmpty()
        if (clean.isEmpty()) return null
        return when (clean) {
            BottomBarAction.Back.id -> BottomBarAction.Back
            BottomBarAction.Forward.id -> BottomBarAction.Forward
            BottomBarAction.Home.id -> BottomBarAction.Home
            BottomBarAction.NewTab.id -> BottomBarAction.NewTab
            BottomBarAction.Tabs.id -> BottomBarAction.Tabs
            BottomBarAction.Menu.id -> BottomBarAction.Menu
            else -> {
                if (clean.startsWith("menu:")) {
                    val enumName = clean.removePrefix("menu:")
                    MenuActionId.entries.firstOrNull { it.name == enumName }
                        ?.let { BottomBarAction.MenuItem(it) }
                } else {
                    null
                }
            }
        }
    }

    fun parse(rawJson: String?, includeAiDefault: Boolean = true): List<BottomBarAction> {
        if (rawJson.isNullOrBlank()) return defaultItems(includeAiDefault)
        return try {
            val arr = JSONArray(rawJson)
            val out = mutableListOf<BottomBarAction>()
            val seen = HashSet<String>()
            for (i in 0 until arr.length()) {
                val action = fromId(arr.optString(i)) ?: continue
                if (seen.add(action.id)) {
                    out.add(action)
                    if (out.size >= MAX_BUTTONS) break
                }
            }
            if (out.size < MIN_BUTTONS) defaultItems(includeAiDefault) else out
        } catch (_: Exception) {
            defaultItems(includeAiDefault)
        }
    }

    fun serialize(items: List<BottomBarAction>): String {
        val arr = JSONArray()
        normalize(items).forEach { arr.put(it.id) }
        return arr.toString()
    }

    fun normalize(items: List<BottomBarAction>, includeAiDefault: Boolean = true): List<BottomBarAction> {
        val unique = items.distinctBy { it.id }.take(MAX_BUTTONS)
        return if (unique.size < MIN_BUTTONS) defaultItems(includeAiDefault) else unique
    }

    fun load(prefs: SharedPreferences): List<BottomBarAction> {
        val includeAi = prefs.getBoolean(PREF_LEGACY_AI, true)
        return parse(prefs.getString(PREF_ITEMS, null), includeAi)
    }

    fun save(prefs: SharedPreferences, items: List<BottomBarAction>): List<BottomBarAction> {
        val normalized = normalize(items, prefs.getBoolean(PREF_LEGACY_AI, true))
        val hasAi = normalized.any { it == BottomBarAction.MenuItem(MenuActionId.AI_ASSISTANT) }
        prefs.edit()
            .putString(PREF_ITEMS, serialize(normalized))
            .putBoolean(PREF_LEGACY_AI, hasAi)
            .apply()
        return normalized
    }

    fun toggleAiShortcut(prefs: SharedPreferences, enabled: Boolean): List<BottomBarAction> {
        val current = load(prefs).toMutableList()
        val ai = BottomBarAction.MenuItem(MenuActionId.AI_ASSISTANT)
        if (enabled) {
            if (ai !in current && current.size < MAX_BUTTONS) {
                val insertAt = current.indexOf(BottomBarAction.Home).takeIf { it >= 0 }
                    ?: current.indexOf(BottomBarAction.Forward).takeIf { it >= 0 }?.plus(1)
                    ?: current.size
                current.add(insertAt.coerceIn(0, current.size), ai)
            }
        } else {
            if (current.size > MIN_BUTTONS) {
                current.remove(ai)
            }
        }
        return save(prefs, current)
    }

    fun labelOf(action: BottomBarAction): String = when (action) {
        BottomBarAction.Back -> Lang.t("পিছনে")
        BottomBarAction.Forward -> Lang.t("সামনে")
        BottomBarAction.Home -> Lang.t("হোম")
        BottomBarAction.NewTab -> Lang.t("নতুন ট্যাব")
        BottomBarAction.Tabs -> Lang.t("ট্যাব")
        BottomBarAction.Menu -> Lang.t("মেনু")
        is BottomBarAction.MenuItem -> menuVisualFor(
            id = action.action,
            isRealPage = true,
            isDarkTheme = false,
            isIncognito = false,
            isBookmarked = false,
            desktopMode = false,
            isFullscreen = false,
            imagesEnabled = true,
            adBlockEnabled = true,
            readAloudActive = false,
            markAdActive = false,
            isAiReady = false,
            activeDownloadCount = 0,
            activeExtensionsCount = 0,
            watchUnreadCount = 0,
            isDefaultBrowser = false
        ).label
    }

    @DrawableRes
    fun iconResOf(action: BottomBarAction): Int = when (action) {
        BottomBarAction.Back -> R.drawable.ic_arrow_back
        BottomBarAction.Forward -> R.drawable.ic_arrow_forward
        BottomBarAction.Home -> R.drawable.ic_home
        BottomBarAction.NewTab -> R.drawable.ic_add
        BottomBarAction.Tabs -> R.drawable.ic_tab
        BottomBarAction.Menu -> R.drawable.ic_menu
        is BottomBarAction.MenuItem -> menuVisualFor(
            id = action.action,
            isRealPage = true,
            isDarkTheme = false,
            isIncognito = false,
            isBookmarked = false,
            desktopMode = false,
            isFullscreen = false,
            imagesEnabled = true,
            adBlockEnabled = true,
            readAloudActive = false,
            markAdActive = false,
            isAiReady = false,
            activeDownloadCount = 0,
            activeExtensionsCount = 0,
            watchUnreadCount = 0,
            isDefaultBrowser = false
        ).iconRes
    }
}
