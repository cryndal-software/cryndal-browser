/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.watch

import android.content.Context
import com.cryndal.browser.ai.AiConfigState
import com.cryndal.browser.ai.AiRepository
import com.cryndal.browser.ai.AiThinkingLevel
import com.cryndal.browser.ai.CryndalAiRepository
import com.cryndal.browser.ai.CustomApiProvider
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.security.AiKeyStore

/**
 * Generates concise AI summaries of detected page changes using Cryndal Browser's
 * existing configured AI provider and Keystore-encrypted API key.
 * Sends only bounded change excerpts (never cookies, credentials, or unrelated tabs).
 */
object WatchAiSummarizer {

    fun loadActiveConfig(context: Context): AiConfigState {
        val prefs = PrefsStore.prefs(context)
        val provider = CustomApiProvider.fromId(
            prefs.getString("ai_custom_provider", CustomApiProvider.OPENAI.id)
        )
        val apiKey = AiKeyStore.getKey(context, AiKeyStore.KEY_ACTIVE, prefs)
            .ifBlank { AiKeyStore.getKey(context, AiKeyStore.providerSlot(provider.id), prefs) }
        val modelId = prefs.getString("ai_custom_model", "").orEmpty()
            .ifBlank { prefs.getString("ai_model_${provider.id}", "").orEmpty() }
            .ifBlank { provider.defaultModel }
        val baseUrl = prefs.getString("ai_custom_base_url", "").orEmpty()
            .ifBlank { prefs.getString("ai_url_${provider.id}", "").orEmpty() }
            .ifBlank { provider.defaultBaseUrl }
        return AiConfigState(
            customProvider = provider,
            customApiKey = apiKey,
            customModelId = modelId,
            customBaseUrl = baseUrl,
            thinkingLevel = AiThinkingLevel.OFF
        )
    }

    fun isConfigured(context: Context): Boolean {
        val cfg = loadActiveConfig(context)
        return !cfg.customProvider.requiresApiKey || cfg.customApiKey.isNotBlank()
    }

    fun providerLabel(context: Context): String {
        val cfg = loadActiveConfig(context)
        return "${cfg.customProvider.label} (${cfg.customModelId})"
    }

    suspend fun summarizeChange(
        context: Context,
        monitorTitle: String,
        diffResult: WatchDiffResult,
        beforeText: String,
        afterText: String,
        repository: AiRepository = CryndalAiRepository()
    ): Result<String> {
        val cfg = loadActiveConfig(context)
        if (cfg.customProvider.requiresApiKey && cfg.customApiKey.isBlank()) {
            return Result.failure(IllegalStateException("Configure an AI API key in Cryndal AI first."))
        }
        val prompt = buildDiffPrompt(monitorTitle, diffResult, beforeText, afterText)
        return try {
            val resp = repository.askPageAssistant(
                config = cfg,
                title = "",
                url = "",
                pageText = "",
                history = emptyList(),
                prompt = prompt,
                attachments = emptyList(),
                includePageContext = false,
                onStreamChunk = {}
            )
            val cleaned = resp.text.replace(Regex("\\s+"), " ").trim().take(420)
            if (cleaned.isEmpty()) {
                Result.failure(IllegalStateException("Empty AI summary"))
            } else {
                Result.success(cleaned)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    internal fun buildDiffPrompt(
        monitorTitle: String,
        diffResult: WatchDiffResult,
        beforeText: String,
        afterText: String
    ): String {
        val removed = diffResult.lines
            .filter { it.type == WatchDiffLineType.REMOVED }
            .take(15)
            .joinToString("\n") { "- ${it.text.take(160)}" }
        val added = diffResult.lines
            .filter { it.type == WatchDiffLineType.ADDED }
            .take(15)
            .joinToString("\n") { "+ ${it.text.take(160)}" }

        val diffSnippet = buildString {
            if (removed.isNotBlank()) {
                appendLine("Removed lines:")
                appendLine(removed)
            }
            if (added.isNotBlank()) {
                appendLine("Added lines:")
                appendLine(added)
            }
            if (removed.isBlank() && added.isBlank()) {
                appendLine("Before: ${beforeText.take(800)}")
                appendLine("After: ${afterText.take(800)}")
            }
        }.take(2400)

        return buildString {
            appendLine("Summarize the key change on the monitored webpage below in 1-2 short, plain sentences.")
            appendLine("Focus on concrete updates such as prices, availability, version numbers, dates, or announcements.")
            if (monitorTitle.isNotBlank()) {
                appendLine("Monitor: ${monitorTitle.take(100)}")
            }
            appendLine()
            append(diffSnippet)
        }
    }
}
