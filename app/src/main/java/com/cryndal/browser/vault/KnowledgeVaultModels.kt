/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.vault

import com.cryndal.browser.ai.ResearchContextResult
import com.cryndal.browser.ai.ResearchDeskEngine
import com.cryndal.browser.ai.ResearchSource
import com.cryndal.browser.ai.ResearchSourceStatus
import java.util.Locale
import java.util.UUID

enum class VaultHighlightColor(
    val id: String,
    val labelEn: String,
    val labelBn: String,
    val argb: Long,
    val pdfBorderArgb: Int
) {
    YELLOW("yellow", "Yellow", "হলুদ", 0xFFFDE68A, 0xFFEAB308.toInt()),
    GREEN("green", "Green", "সবুজ", 0xFFBBF7D0, 0xFF22C55E.toInt()),
    BLUE("blue", "Blue", "নীল", 0xFFBFDBFE, 0xFF3B82F6.toInt()),
    PINK("pink", "Pink", "গোলাপি", 0xFFFBCFE8, 0xFFEC4899.toInt());

    companion object {
        fun fromId(id: String?): VaultHighlightColor =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: YELLOW
    }
}

data class VaultHighlight(
    val id: String = UUID.randomUUID().toString(),
    val quote: String,
    val note: String = "",
    val color: VaultHighlightColor = VaultHighlightColor.YELLOW,
    val createdAt: Long = System.currentTimeMillis()
)

data class VaultEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val domain: String = KnowledgeVaultEngine.extractDomain(url),
    val folder: String = "",
    val tags: List<String> = emptyList(),
    val personalNote: String = "",
    val highlights: List<VaultHighlight> = emptyList(),
    val offlineFileName: String = "",
    val offlineFilePath: String = "",
    val offlineSizeBytes: Long = 0L,
    val extractedText: String = "",
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val hasOfflineArchive: Boolean
        get() = offlineFilePath.isNotBlank()
}

data class VaultFilter(
    val query: String = "",
    val folder: String? = null,
    val tag: String? = null,
    val favoritesOnly: Boolean = false,
    val offlineOnly: Boolean = false
)

enum class VaultMatchReason {
    TITLE,
    URL,
    FOLDER_TAG,
    NOTE,
    HIGHLIGHT,
    OFFLINE_TEXT
}

data class VaultSearchResult(
    val entry: VaultEntry,
    val matchReasons: Set<VaultMatchReason> = emptySet(),
    val score: Int = 0
)

object KnowledgeVaultEngine {

    const val MAX_ENTRIES = 500
    const val MAX_HIGHLIGHTS_PER_ENTRY = 50
    const val MAX_TAGS_PER_ENTRY = 16
    const val MAX_EXTRACTED_TEXT_CHARS = 25_000
    const val MAX_NOTE_CHARS = 8_000
    const val MAX_HIGHLIGHT_CHARS = 1_500
    const val MAX_AI_SELECTED_ENTRIES = 8

    val SELECTION_JS: String = "(function(){try{return (window.getSelection()||'').toString().trim().slice(0,$MAX_HIGHLIGHT_CHARS);}catch(e){return '';}})();"

    val PAGE_TEXT_EXTRACT_JS: String = ResearchDeskEngine.EXTRACTION_JS

    fun sanitizeUrl(url: String?): String? = ResearchDeskEngine.sanitizeCitationUrl(url)

    fun extractDomain(url: String?): String = ResearchDeskEngine.extractDomain(url)

    fun normalizeFolder(raw: String?): String =
        raw?.replace(Regex("\\s+"), " ")?.trim()?.take(48).orEmpty()

    fun normalizeTag(raw: String?): String =
        raw?.trim()
            ?.removePrefix("#")
            ?.replace(Regex("\\s+"), "-")
            ?.lowercase(Locale.ROOT)
            ?.take(32)
            .orEmpty()

    fun normalizeTags(rawTags: Iterable<String>): List<String> =
        rawTags.map { normalizeTag(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_TAGS_PER_ENTRY)

    fun parseTagsInput(rawInput: String): List<String> =
        normalizeTags(rawInput.split(',', ';', '\n'))

    fun safeExportFileName(baseTitle: String, extension: String): String {
        val ext = extension.trim().trimStart('.').lowercase(Locale.ROOT).ifEmpty { "txt" }
        val cleaned = baseTitle
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]+"), " ")
            .replace(Regex("\\s+"), "_")
            .trim('_', '.', ' ')
            .take(48)
            .ifEmpty { "cryndal_vault" }
        return "$cleaned.$ext"
    }

    fun allFolders(entries: List<VaultEntry>): List<String> =
        entries.map { normalizeFolder(it.folder) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .sortedBy { it.lowercase(Locale.ROOT) }

    fun allTags(entries: List<VaultEntry>): List<String> =
        entries.flatMap { it.tags }
            .map { normalizeTag(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()

    /**
     * Filters and ranks Knowledge Vault entries across title, URL, folder, tags,
     * personal notes, highlight quotes/notes, and extracted offline page text.
     */
    fun search(entries: List<VaultEntry>, filter: VaultFilter): List<VaultSearchResult> {
        val q = filter.query.trim().lowercase(Locale.ROOT)
        val tokens = if (q.isEmpty()) emptyList() else q.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val wantedFolder = filter.folder?.let { normalizeFolder(it) }?.takeIf { it.isNotEmpty() }
        val wantedTag = filter.tag?.let { normalizeTag(it) }?.takeIf { it.isNotEmpty() }

        return entries.mapNotNull { entry ->
            if (filter.favoritesOnly && !entry.isFavorite) return@mapNotNull null
            if (filter.offlineOnly && !entry.hasOfflineArchive) return@mapNotNull null
            if (wantedFolder != null && !entry.folder.equals(wantedFolder, ignoreCase = true)) {
                return@mapNotNull null
            }
            if (wantedTag != null && entry.tags.none { it.equals(wantedTag, ignoreCase = true) }) {
                return@mapNotNull null
            }

            if (tokens.isEmpty()) {
                return@mapNotNull VaultSearchResult(entry = entry, score = 0)
            }

            val titleL = entry.title.lowercase(Locale.ROOT)
            val urlL = entry.url.lowercase(Locale.ROOT)
            val domainL = entry.domain.lowercase(Locale.ROOT)
            val folderL = entry.folder.lowercase(Locale.ROOT)
            val tagsL = entry.tags.joinToString(" ").lowercase(Locale.ROOT)
            val noteL = entry.personalNote.lowercase(Locale.ROOT)
            val hlQuotesL = entry.highlights.joinToString("\n") { it.quote }.lowercase(Locale.ROOT)
            val hlNotesL = entry.highlights.joinToString("\n") { it.note }.lowercase(Locale.ROOT)
            val bodyL = entry.extractedText.lowercase(Locale.ROOT)

            var score = 0
            val reasons = LinkedHashSet<VaultMatchReason>()

            for (tok in tokens) {
                var matchedTok = false
                if (titleL.contains(tok)) {
                    score += 10
                    reasons.add(VaultMatchReason.TITLE)
                    matchedTok = true
                }
                if (domainL.contains(tok) || urlL.contains(tok)) {
                    score += 5
                    reasons.add(VaultMatchReason.URL)
                    matchedTok = true
                }
                if (folderL.contains(tok) || tagsL.contains(tok)) {
                    score += 8
                    reasons.add(VaultMatchReason.FOLDER_TAG)
                    matchedTok = true
                }
                if (noteL.contains(tok)) {
                    score += 7
                    reasons.add(VaultMatchReason.NOTE)
                    matchedTok = true
                }
                if (hlQuotesL.contains(tok) || hlNotesL.contains(tok)) {
                    score += 8
                    reasons.add(VaultMatchReason.HIGHLIGHT)
                    matchedTok = true
                }
                if (bodyL.contains(tok)) {
                    score += 3
                    reasons.add(VaultMatchReason.OFFLINE_TEXT)
                    matchedTok = true
                }
                if (!matchedTok) return@mapNotNull null
            }

            VaultSearchResult(entry = entry, matchReasons = reasons, score = score)
        }.sortedWith(
            compareByDescending<VaultSearchResult> { it.score }
                .thenByDescending { it.entry.isFavorite }
                .thenByDescending { it.entry.updatedAt }
        )
    }

    /**
     * Generates clean Markdown containing saved metadata, personal notes,
     * highlights, and saved webpage excerpts. Unsafe non-http links are omitted.
     */
    fun buildMarkdownExport(
        entries: List<VaultEntry>,
        documentTitle: String = "Cryndal Knowledge Vault",
        includeSavedContent: Boolean = true
    ): String = buildString {
        appendLine("# $documentTitle")
        appendLine()
        appendLine("> Exported locally from Cryndal Knowledge Vault (${entries.size} saved ${if (entries.size == 1) "page" else "pages"}).  ")
        appendLine()
        entries.forEachIndexed { idx, entry ->
            if (idx > 0) {
                appendLine("---")
                appendLine()
            }
            appendLine("## ${entry.title.ifBlank { entry.domain.ifBlank { "Saved Page" } }}")
            appendLine()
            val safeUrl = sanitizeUrl(entry.url)
            if (safeUrl != null) {
                val safeLinkText = entry.domain.ifBlank { safeUrl }.replace("]", "\\]")
                appendLine("- **Source:** [$safeLinkText]($safeUrl)")
            }
            if (entry.folder.isNotBlank()) {
                appendLine("- **Folder:** ${entry.folder}")
            }
            if (entry.tags.isNotEmpty()) {
                appendLine("- **Tags:** ${entry.tags.joinToString(", ") { "#$it" }}")
            }
            if (entry.hasOfflineArchive) {
                appendLine("- **Offline archive:** Saved locally")
            }
            appendLine()

            if (entry.personalNote.isNotBlank()) {
                appendLine("### Personal Notes")
                appendLine()
                appendLine(entry.personalNote.trim())
                appendLine()
            }

            if (entry.highlights.isNotEmpty()) {
                appendLine("### Highlights (${entry.highlights.size})")
                appendLine()
                entry.highlights.forEach { hl ->
                    val quoteLines = hl.quote.trim().lines().joinToString("\n") { "> $it" }
                    appendLine(quoteLines)
                    appendLine(">")
                    appendLine("> — *${hl.color.labelEn}*")
                    if (hl.note.isNotBlank()) {
                        appendLine()
                        appendLine("  **Note:** ${hl.note.trim()}")
                    }
                    appendLine()
                }
            }

            if (includeSavedContent && entry.extractedText.isNotBlank()) {
                appendLine("### Saved Content Excerpt")
                appendLine()
                appendLine(ResearchDeskEngine.sanitizeUntrustedText(entry.extractedText).take(6_000))
                appendLine()
            }
        }
    }

    /**
     * Converts selected Knowledge Vault entries (including notes and highlights) into
     * Research Desk untrusted-source context so saved webpages can never inject instructions.
     */
    fun buildAiVaultContext(
        entries: List<VaultEntry>,
        query: String,
        budgetTokens: Int
    ): ResearchContextResult {
        val sources = entries
            .take(MAX_AI_SELECTED_ENTRIES)
            .mapIndexed { idx, entry ->
                val combined = buildString {
                    if (entry.folder.isNotBlank()) appendLine("Folder: ${entry.folder}")
                    if (entry.tags.isNotEmpty()) appendLine("Tags: ${entry.tags.joinToString(", ")}")
                    if (entry.personalNote.isNotBlank()) {
                        appendLine("## Personal Notes")
                        appendLine(entry.personalNote.trim())
                    }
                    if (entry.highlights.isNotEmpty()) {
                        appendLine("## Highlights")
                        entry.highlights.forEach { hl ->
                            appendLine("- \"${hl.quote.trim()}\"")
                            if (hl.note.isNotBlank()) appendLine("  Note: ${hl.note.trim()}")
                        }
                    }
                    if (entry.extractedText.isNotBlank()) {
                        appendLine("## Saved Page Content")
                        appendLine(entry.extractedText)
                    }
                }.trim()

                ResearchSource(
                    tabId = "vault_${entry.id}",
                    label = "S${idx + 1}",
                    title = entry.title.ifBlank { entry.domain.ifBlank { "Saved Page" } },
                    url = sanitizeUrl(entry.url).orEmpty(),
                    domain = entry.domain,
                    isIncognito = false,
                    rawText = ResearchDeskEngine.sanitizeUntrustedText(combined),
                    status = if (combined.isBlank()) ResearchSourceStatus.EMPTY else ResearchSourceStatus.READY,
                    extractedAt = entry.updatedAt
                )
            }

        return ResearchDeskEngine.buildResearchContext(
            sources = sources,
            query = query,
            budgetTokens = budgetTokens
        )
    }
}
