/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.core

data class SearchEngineSpec(
    val id: String,
    val label: String,
    val urlTemplate: String,
    val privacyFocused: Boolean = false
) {
    fun buildUrl(encodedQuery: String): String = urlTemplate.replace("{q}", encodedQuery)
}

object SearchEngines {
    val all: List<SearchEngineSpec> = listOf(
        SearchEngineSpec("google", "Google", "https://www.google.com/search?q={q}"),
        SearchEngineSpec("google_ai", "Google AI", "https://www.google.com/search?udm=50&q={q}"),
        SearchEngineSpec("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q={q}", privacyFocused = true),
        SearchEngineSpec("brave", "Brave Search", "https://search.brave.com/search?q={q}", privacyFocused = true),
        SearchEngineSpec("startpage", "Startpage", "https://www.startpage.com/do/search?query={q}", privacyFocused = true),
        SearchEngineSpec("qwant", "Qwant", "https://www.qwant.com/?q={q}", privacyFocused = true),
        SearchEngineSpec("ecosia", "Ecosia", "https://www.ecosia.org/search?q={q}", privacyFocused = true),
        SearchEngineSpec("mojeek", "Mojeek", "https://www.mojeek.com/search?q={q}", privacyFocused = true),
        SearchEngineSpec("swisscows", "Swisscows", "https://swisscows.com/web?query={q}", privacyFocused = true),
        SearchEngineSpec("metager", "MetaGer", "https://metager.org/meta/meta.ger3?eingabe={q}", privacyFocused = true),
        SearchEngineSpec("bing", "Bing", "https://www.bing.com/search?q={q}")
    )

    fun resolveUrl(engineId: String?, encodedQuery: String): String {
        val normalized = when (engineId?.trim()?.lowercase()) {
            "ddg" -> "duckduckgo"
            else -> engineId?.trim()?.lowercase().orEmpty()
        }
        return (all.firstOrNull { it.id == normalized } ?: all.first()).buildUrl(encodedQuery)
    }

    fun labelFor(engineId: String?): String = when (engineId?.trim()?.lowercase()) {
        "google_ai" -> Lang.t("গুগল এআই মোড")
        "ddg" -> "DuckDuckGo"
        else -> all.firstOrNull { it.id == engineId?.trim()?.lowercase() }?.label ?: "Google"
    }

    fun settingsOptions(): List<Pair<String, String>> = all.map { spec ->
        val label = when {
            spec.id == "google_ai" -> Lang.t("গুগল এআই মোড")
            spec.privacyFocused -> "${spec.label} · ${Lang.t("প্রাইভেসি")}"
            else -> spec.label
        }
        spec.id to label
    }

    fun quickChips(): List<Pair<String, String>> = all.map { it.id to it.label }
}
