/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.vault

import android.content.Context
import com.cryndal.browser.ai.ResearchDeskEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Local-only persistent store for Cryndal Knowledge Vault.
 * Uses atomic JSON writes in private app storage (matching WatchStore) and
 * integrates directly with Backup.kt for encrypted manual backup and restore.
 */
object KnowledgeVaultStore {
    private const val FILE_NAME = "cryndal_knowledge_vault.json"

    private val lock = Any()
    private val _entries = MutableStateFlow<List<VaultEntry>>(emptyList())
    val entries: StateFlow<List<VaultEntry>> = _entries.asStateFlow()

    @Volatile
    private var loaded = false

    fun init(context: Context): List<VaultEntry> {
        synchronized(lock) {
            if (!loaded) {
                _entries.value = readFromDisk(context)
                loaded = true
            }
            return _entries.value
        }
    }

    fun reload(context: Context): List<VaultEntry> {
        synchronized(lock) {
            _entries.value = readFromDisk(context)
            loaded = true
            return _entries.value
        }
    }

    fun list(context: Context): List<VaultEntry> = init(context)

    fun get(context: Context, id: String): VaultEntry? = init(context).firstOrNull { it.id == id }

    fun findByUrl(context: Context, url: String): VaultEntry? {
        val clean = KnowledgeVaultEngine.sanitizeUrl(url) ?: return null
        return init(context).firstOrNull { it.url.equals(clean, ignoreCase = true) }
    }

    fun saveOrUpdatePage(
        context: Context,
        title: String,
        url: String,
        folder: String? = null,
        tags: List<String>? = null,
        personalNote: String? = null,
        extractedText: String? = null,
        offlineFileName: String? = null,
        offlineFilePath: String? = null,
        offlineSizeBytes: Long? = null,
        initialHighlightQuote: String? = null,
        initialHighlightColor: VaultHighlightColor = VaultHighlightColor.YELLOW
    ): VaultEntry? {
        val cleanUrl = KnowledgeVaultEngine.sanitizeUrl(url) ?: return null
        val cleanTitle = title.trim().ifBlank { KnowledgeVaultEngine.extractDomain(cleanUrl) }.take(180)
        val now = System.currentTimeMillis()

        synchronized(lock) {
            val current = init(context).toMutableList()
            val idx = current.indexOfFirst { it.url.equals(cleanUrl, ignoreCase = true) }
            val existing = if (idx >= 0) current[idx] else null

            val mergedHighlights = existing?.highlights?.toMutableList() ?: mutableListOf()
            val cleanQuote = initialHighlightQuote?.trim()?.take(KnowledgeVaultEngine.MAX_HIGHLIGHT_CHARS).orEmpty()
            if (cleanQuote.isNotEmpty() && mergedHighlights.none { it.quote.equals(cleanQuote, ignoreCase = false) }) {
                mergedHighlights.add(
                    0,
                    VaultHighlight(
                        quote = cleanQuote,
                        color = initialHighlightColor,
                        createdAt = now
                    )
                )
            }

            val cleanExtracted = extractedText
                ?.let { ResearchDeskEngine.sanitizeUntrustedText(it).take(KnowledgeVaultEngine.MAX_EXTRACTED_TEXT_CHARS) }
                ?.takeIf { it.isNotBlank() }
                ?: existing?.extractedText.orEmpty()

            val updated = VaultEntry(
                id = existing?.id ?: UUID.randomUUID().toString(),
                title = cleanTitle.ifBlank { existing?.title.orEmpty() },
                url = cleanUrl,
                domain = KnowledgeVaultEngine.extractDomain(cleanUrl),
                folder = folder?.let { KnowledgeVaultEngine.normalizeFolder(it) } ?: existing?.folder.orEmpty(),
                tags = tags?.let { KnowledgeVaultEngine.normalizeTags(it) } ?: existing?.tags.orEmpty(),
                personalNote = personalNote?.take(KnowledgeVaultEngine.MAX_NOTE_CHARS) ?: existing?.personalNote.orEmpty(),
                highlights = mergedHighlights.take(KnowledgeVaultEngine.MAX_HIGHLIGHTS_PER_ENTRY),
                offlineFileName = offlineFileName?.takeIf { it.isNotBlank() } ?: existing?.offlineFileName.orEmpty(),
                offlineFilePath = offlineFilePath?.takeIf { it.isNotBlank() } ?: existing?.offlineFilePath.orEmpty(),
                offlineSizeBytes = offlineSizeBytes?.takeIf { it > 0L } ?: existing?.offlineSizeBytes ?: 0L,
                extractedText = cleanExtracted,
                isFavorite = existing?.isFavorite ?: false,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now
            )

            if (idx >= 0) {
                current[idx] = updated
            } else {
                if (current.size >= KnowledgeVaultEngine.MAX_ENTRIES) {
                    current.removeAt(current.lastIndex)
                }
                current.add(0, updated)
            }
            persist(context, current)
            return updated
        }
    }

    fun updateOrganizationAndNote(
        context: Context,
        entryId: String,
        folder: String,
        tags: List<String>,
        personalNote: String
    ): VaultEntry? {
        synchronized(lock) {
            val current = init(context).toMutableList()
            val idx = current.indexOfFirst { it.id == entryId }
            if (idx < 0) return null
            val updated = current[idx].copy(
                folder = KnowledgeVaultEngine.normalizeFolder(folder),
                tags = KnowledgeVaultEngine.normalizeTags(tags),
                personalNote = personalNote.take(KnowledgeVaultEngine.MAX_NOTE_CHARS),
                updatedAt = System.currentTimeMillis()
            )
            current[idx] = updated
            persist(context, current)
            return updated
        }
    }

    fun addHighlight(
        context: Context,
        entryId: String,
        quote: String,
        note: String = "",
        color: VaultHighlightColor = VaultHighlightColor.YELLOW
    ): VaultEntry? {
        val cleanQuote = quote.trim().take(KnowledgeVaultEngine.MAX_HIGHLIGHT_CHARS)
        if (cleanQuote.isEmpty()) return null
        val now = System.currentTimeMillis()

        synchronized(lock) {
            val current = init(context).toMutableList()
            val idx = current.indexOfFirst { it.id == entryId }
            if (idx < 0) return null
            val entry = current[idx]
            val hl = VaultHighlight(
                quote = cleanQuote,
                note = note.trim().take(KnowledgeVaultEngine.MAX_NOTE_CHARS),
                color = color,
                createdAt = now
            )
            val updated = entry.copy(
                highlights = (listOf(hl) + entry.highlights).take(KnowledgeVaultEngine.MAX_HIGHLIGHTS_PER_ENTRY),
                updatedAt = now
            )
            current[idx] = updated
            persist(context, current)
            return updated
        }
    }

    fun updateHighlightNote(
        context: Context,
        entryId: String,
        highlightId: String,
        note: String,
        color: VaultHighlightColor? = null
    ): VaultEntry? {
        synchronized(lock) {
            val current = init(context).toMutableList()
            val idx = current.indexOfFirst { it.id == entryId }
            if (idx < 0) return null
            val entry = current[idx]
            val nextHighlights = entry.highlights.map { hl ->
                if (hl.id == highlightId) {
                    hl.copy(
                        note = note.trim().take(KnowledgeVaultEngine.MAX_NOTE_CHARS),
                        color = color ?: hl.color
                    )
                } else hl
            }
            val updated = entry.copy(
                highlights = nextHighlights,
                updatedAt = System.currentTimeMillis()
            )
            current[idx] = updated
            persist(context, current)
            return updated
        }
    }

    fun deleteHighlight(context: Context, entryId: String, highlightId: String): VaultEntry? {
        synchronized(lock) {
            val current = init(context).toMutableList()
            val idx = current.indexOfFirst { it.id == entryId }
            if (idx < 0) return null
            val entry = current[idx]
            val updated = entry.copy(
                highlights = entry.highlights.filterNot { it.id == highlightId },
                updatedAt = System.currentTimeMillis()
            )
            current[idx] = updated
            persist(context, current)
            return updated
        }
    }

    fun toggleFavorite(context: Context, entryId: String): VaultEntry? {
        synchronized(lock) {
            val current = init(context).toMutableList()
            val idx = current.indexOfFirst { it.id == entryId }
            if (idx < 0) return null
            val updated = current[idx].copy(
                isFavorite = !current[idx].isFavorite,
                updatedAt = System.currentTimeMillis()
            )
            current[idx] = updated
            persist(context, current)
            return updated
        }
    }

    fun delete(context: Context, entryId: String): Boolean {
        synchronized(lock) {
            val current = init(context).toMutableList()
            val removed = current.removeAll { it.id == entryId }
            if (removed) persist(context, current)
            return removed
        }
    }

    fun clearAll(context: Context) {
        synchronized(lock) {
            persist(context, emptyList())
        }
    }

    fun exportBackupJson(context: Context): JSONArray {
        val arr = JSONArray()
        init(context).forEach { arr.put(toJson(it)) }
        return arr
    }

    /**
     * Safely merges restored Knowledge Vault entries from encrypted backup JSON.
     * Validates URLs, sanitizes extracted text, and remaps offline file paths strictly
     * inside [savedPagesDir] by basename only to prevent path traversal.
     */
    fun restoreBackupJson(context: Context, arr: JSONArray?, savedPagesDir: File? = null): Int {
        if (arr == null) return 0
        val parsed = mutableListOf<VaultEntry>()
        for (i in 0 until arr.length()) {
            if (parsed.size >= KnowledgeVaultEngine.MAX_ENTRIES) break
            val obj = arr.optJSONObject(i) ?: continue
            fromJson(obj, savedPagesDir)?.let { parsed.add(it) }
        }
        synchronized(lock) {
            val existing = init(context).associateBy { it.id }.toMutableMap()
            for (entry in parsed) {
                existing[entry.id] = entry
            }
            val merged = existing.values
                .sortedByDescending { it.updatedAt }
                .take(KnowledgeVaultEngine.MAX_ENTRIES)
            persist(context, merged)
        }
        return parsed.size
    }

    private fun persist(context: Context, list: List<VaultEntry>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        val dir = context.applicationContext.filesDir
        val file = File(dir, FILE_NAME)
        val tmp = File(dir, "$FILE_NAME.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(arr.toString().toByteArray(StandardCharsets.UTF_8))
            fos.fd.sync()
        }
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            file.writeText(arr.toString(), StandardCharsets.UTF_8)
            tmp.delete()
        }
        _entries.value = list
    }

    private fun readFromDisk(context: Context): List<VaultEntry> {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists() || !file.isFile) return emptyList()
        return try {
            val raw = file.readText(StandardCharsets.UTF_8)
            val arr = JSONArray(raw)
            val out = mutableListOf<VaultEntry>()
            val savedPagesDir = File(context.applicationContext.filesDir, "saved_pages")
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                fromJson(obj, savedPagesDir)?.let { out.add(it) }
            }
            out.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun toJson(e: VaultEntry): JSONObject {
        val tagsArr = JSONArray()
        e.tags.forEach { tagsArr.put(it) }
        val hlArr = JSONArray()
        e.highlights.forEach { hl ->
            hlArr.put(
                JSONObject()
                    .put("id", hl.id)
                    .put("q", hl.quote)
                    .put("n", hl.note)
                    .put("c", hl.color.id)
                    .put("ts", hl.createdAt)
            )
        }
        return JSONObject()
            .put("id", e.id)
            .put("t", e.title)
            .put("u", e.url)
            .put("d", e.domain)
            .put("f", e.folder)
            .put("tags", tagsArr)
            .put("note", e.personalNote)
            .put("hls", hlArr)
            .put("ofn", e.offlineFileName)
            .put("ofp", e.offlineFilePath)
            .put("os", e.offlineSizeBytes)
            .put("txt", e.extractedText)
            .put("fav", e.isFavorite)
            .put("ca", e.createdAt)
            .put("ua", e.updatedAt)
    }

    private fun fromJson(o: JSONObject, savedPagesDir: File?): VaultEntry? {
        val url = KnowledgeVaultEngine.sanitizeUrl(o.optString("u", "")) ?: return null
        val tags = mutableListOf<String>()
        o.optJSONArray("tags")?.let { arr ->
            for (i in 0 until arr.length()) {
                val t = arr.optString(i, "")
                if (t.isNotBlank()) tags.add(t)
            }
        }
        val highlights = mutableListOf<VaultHighlight>()
        o.optJSONArray("hls")?.let { arr ->
            for (i in 0 until arr.length()) {
                if (highlights.size >= KnowledgeVaultEngine.MAX_HIGHLIGHTS_PER_ENTRY) break
                val h = arr.optJSONObject(i) ?: continue
                val q = h.optString("q", "").trim()
                if (q.isEmpty()) continue
                highlights.add(
                    VaultHighlight(
                        id = h.optString("id").ifBlank { UUID.randomUUID().toString() },
                        quote = q.take(KnowledgeVaultEngine.MAX_HIGHLIGHT_CHARS),
                        note = h.optString("n", "").take(KnowledgeVaultEngine.MAX_NOTE_CHARS),
                        color = VaultHighlightColor.fromId(h.optString("c")),
                        createdAt = h.optLong("ts", System.currentTimeMillis())
                    )
                )
            }
        }

        val rawOfflinePath = o.optString("ofp", "")
        val safeOfflinePath = if (rawOfflinePath.isNotBlank() && savedPagesDir != null) {
            val baseName = File(rawOfflinePath).name
            if (baseName.isNotEmpty() && baseName != "." && baseName != "..") {
                File(savedPagesDir, baseName).absolutePath
            } else ""
        } else {
            rawOfflinePath
        }

        return VaultEntry(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            title = o.optString("t", "").ifBlank { KnowledgeVaultEngine.extractDomain(url) }.take(180),
            url = url,
            domain = o.optString("d", "").ifBlank { KnowledgeVaultEngine.extractDomain(url) },
            folder = KnowledgeVaultEngine.normalizeFolder(o.optString("f", "")),
            tags = KnowledgeVaultEngine.normalizeTags(tags),
            personalNote = o.optString("note", "").take(KnowledgeVaultEngine.MAX_NOTE_CHARS),
            highlights = highlights,
            offlineFileName = o.optString("ofn", ""),
            offlineFilePath = safeOfflinePath,
            offlineSizeBytes = o.optLong("os", 0L).coerceAtLeast(0L),
            extractedText = ResearchDeskEngine.sanitizeUntrustedText(
                o.optString("txt", "").take(KnowledgeVaultEngine.MAX_EXTRACTED_TEXT_CHARS)
            ),
            isFavorite = o.optBoolean("fav", false),
            createdAt = o.optLong("ca", System.currentTimeMillis()),
            updatedAt = o.optLong("ua", System.currentTimeMillis())
        )
    }
}
