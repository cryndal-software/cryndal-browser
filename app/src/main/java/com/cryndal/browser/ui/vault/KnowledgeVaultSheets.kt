/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryndal.browser.R
import com.cryndal.browser.ai.AiConfigState
import com.cryndal.browser.ai.AiMessage
import com.cryndal.browser.ai.ResearchCitation
import com.cryndal.browser.ai.ResearchDeskEngine
import com.cryndal.browser.core.Lang
import com.cryndal.browser.ui.browser.ResearchMessageBubble
import com.cryndal.browser.vault.KnowledgeVaultEngine
import com.cryndal.browser.vault.VaultEntry
import com.cryndal.browser.vault.VaultHighlight
import com.cryndal.browser.vault.VaultHighlightColor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VaultEntryDetailSheet(
    entry: VaultEntry,
    existingFolders: List<String>,
    onSaveOrganization: (folder: String, tags: List<String>, note: String) -> Unit,
    onAddHighlight: (quote: String, note: String, color: VaultHighlightColor) -> Unit,
    onDeleteHighlight: (highlightId: String) -> Unit,
    onOpenOnline: (String) -> Unit,
    onOpenOffline: (String) -> Unit,
    onExportMarkdown: () -> Unit,
    onExportPdf: () -> Unit,
    onAskAi: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDeleteEntry: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var folderText by remember(entry.id, entry.folder) { mutableStateOf(entry.folder) }
    var tagsText by remember(entry.id, entry.tags) { mutableStateOf(entry.tags.joinToString(", ")) }
    var noteText by remember(entry.id, entry.personalNote) { mutableStateOf(entry.personalNote) }
    var showAddHighlight by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 620.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            item(key = "detail_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.title.ifBlank { entry.domain },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface
                        )
                        Text(
                            text = entry.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("vault_detail_favorite")
                    ) {
                        Icon(
                            painter = painterResource(
                                if (entry.isFavorite) R.drawable.ic_star else R.drawable.ic_star_border
                            ),
                            contentDescription = Lang.t("পছন্দ"),
                            tint = if (entry.isFavorite) cs.primary else cs.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDeleteEntry,
                        modifier = Modifier.testTag("vault_detail_delete")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = Lang.t("মুছে ফেলুন"),
                            tint = cs.error
                        )
                    }
                }
            }

            // Quick Actions Row
            item(key = "detail_actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (entry.hasOfflineArchive) {
                        FilledTonalButton(
                            onClick = { onOpenOffline(entry.offlineFilePath) },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("vault_detail_read_offline")
                        ) {
                            Icon(painterResource(R.drawable.ic_reader), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(Lang.t("অফলাইনে পড়ুন"), maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = { onOpenOnline(entry.url) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("vault_detail_open_online")
                    ) {
                        Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(Lang.t("খুলুন"), maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onAskAi,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("vault_detail_ask_ai")
                    ) {
                        Icon(painterResource(R.drawable.ic_ai_assistant), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(Lang.t("এআই প্রশ্ন"), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onExportMarkdown,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("vault_detail_export_md")
                    ) {
                        Text("Markdown", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onExportPdf,
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("vault_detail_export_pdf")
                    ) {
                        Text("PDF", maxLines = 1)
                    }
                }
            }

            // Folder, Tags & Personal Note Card
            item(key = "detail_org_note") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = Lang.t("ফোল্ডার, ট্যাগ ও নোট"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedTextField(
                            value = folderText,
                            onValueChange = { folderText = it },
                            label = { Text(Lang.t("ফোল্ডার")) },
                            placeholder = { Text(Lang.t("যেমন: গবেষণা, কাজ, পড়া")) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vault_folder_input")
                        )
                        if (existingFolders.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                existingFolders.take(8).forEach { f ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (folderText.equals(f, true)) cs.primaryContainer else cs.surfaceContainerHigh,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { folderText = f }
                                    ) {
                                        Text(
                                            text = f,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = tagsText,
                            onValueChange = { tagsText = it },
                            label = { Text(Lang.t("ট্যাগ (কমা দিয়ে)")) },
                            placeholder = { Text("ai, android, reading") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vault_tags_input")
                        )
                        OutlinedTextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            label = { Text(Lang.t("ব্যক্তিগত নোট")) },
                            placeholder = { Text(Lang.t("আপনার চিন্তা বা সারসংক্ষেপ লিখুন...")) },
                            minLines = 2,
                            maxLines = 6,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vault_note_input")
                        )
                        Button(
                            onClick = {
                                onSaveOrganization(
                                    folderText,
                                    KnowledgeVaultEngine.parseTagsInput(tagsText),
                                    noteText
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("vault_save_note_button")
                        ) {
                            Icon(painterResource(R.drawable.ic_save), contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(Lang.t("সেভ করুন"), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Highlights Section
            item(key = "detail_highlights_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${Lang.t("হাইলাইট")} (${entry.highlights.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    FilledTonalButton(
                        onClick = { showAddHighlight = true },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("vault_add_highlight_button")
                    ) {
                        Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(Lang.t("হাইলাইট যোগ"))
                    }
                }
            }

            if (entry.highlights.isEmpty()) {
                item(key = "detail_highlights_empty") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = Lang.t("এখনো কোনো হাইলাইট নেই। পেজ থেকে লেখা সিলেক্ট করে বা উপরে বাটন চেপে যোগ করুন।"),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            } else {
                items(entry.highlights, key = { "hl_${it.id}" }) { hl ->
                    VaultHighlightCard(
                        highlight = hl,
                        onDelete = { onDeleteHighlight(hl.id) }
                    )
                }
            }

            // Saved Content Excerpt Preview
            if (entry.extractedText.isNotBlank()) {
                item(key = "detail_excerpt") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = Lang.t("সংরক্ষিত লেখার প্রিভিউ"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = entry.extractedText.take(2_500),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 18,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddHighlight) {
        AddHighlightDialog(
            onConfirm = { quote, note, color ->
                onAddHighlight(quote, note, color)
                showAddHighlight = false
            },
            onDismiss = { showAddHighlight = false }
        )
    }
}

@Composable
private fun VaultHighlightCard(
    highlight: VaultHighlight,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val barColor = Color(highlight.color.pdfBorderArgb)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 0.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 10.dp, top = 2.dp)
                    .width(4.dp)
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(barColor)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = highlight.quote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurface
                )
                if (highlight.note.isNotBlank()) {
                    Text(
                        text = highlight.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = Lang.t("সরান"),
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun AddHighlightDialog(
    initialQuote: String = "",
    onConfirm: (quote: String, note: String, color: VaultHighlightColor) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var quote by remember(initialQuote) { mutableStateOf(initialQuote) }
    var note by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf(VaultHighlightColor.YELLOW) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.t("হাইলাইট যোগ"), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = quote,
                    onValueChange = { quote = it },
                    label = { Text(Lang.t("উদ্ধৃতি / নির্বাচিত লেখা")) },
                    minLines = 2,
                    maxLines = 5,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_highlight_quote_input")
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(Lang.t("নোট (ঐচ্ছিক)")) },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vault_highlight_note_input")
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VaultHighlightColor.entries.forEach { c ->
                        val active = c == selectedColor
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(c.argb))
                                .border(
                                    width = if (active) 2.5.dp else 1.dp,
                                    color = if (active) cs.primary else cs.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = c }
                        ) {
                            if (active) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = c.labelEn,
                                    tint = Color(0xFF111827),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(quote, note, selectedColor) },
                enabled = quote.trim().isNotEmpty(),
                modifier = Modifier.testTag("vault_highlight_confirm_button")
            ) {
                Text(Lang.t("সেভ করুন"))
            }
        }
    )
}

@Composable
fun VaultAiConsentDialog(
    selectedEntries: List<VaultEntry>,
    aiConfig: AiConfigState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val modelName = aiConfig.customModelId.ifBlank { aiConfig.customProvider.defaultModel }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                painter = painterResource(R.drawable.ic_shield),
                contentDescription = null,
                tint = cs.primary
            )
        },
        title = {
            Text(
                text = Lang.t("এআই-তে কনটেন্ট পাঠানোর অনুমতি"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${Lang.t("আপনার Knowledge Vault-এর তথ্য ডিফল্টভাবে শুধু এই ফোনেই থাকে। এগিয়ে গেলে নির্বাচিত পেজ, হাইলাইট ও নোট বিশ্লেষণের জন্য")} ${aiConfig.customProvider.label} ($modelName)-এ ${Lang.t("পাঠানো হবে।")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cs.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        selectedEntries.take(6).forEachIndexed { idx, e ->
                            Text(
                                text = "S${idx + 1}: ${e.title.ifBlank { e.domain }}",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (selectedEntries.size > 6) {
                            Text(
                                text = "+${selectedEntries.size - 6} more",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("vault_ai_consent_cancel")
            ) {
                Text(Lang.t("বাতিল"))
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("vault_ai_consent_allow")
            ) {
                Text(Lang.t("অনুমতি দিন"))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultAiAskSheet(
    selectedEntries: List<VaultEntry>,
    aiConfig: AiConfigState,
    messages: List<AiMessage>,
    isLoading: Boolean,
    onSendPrompt: (String) -> Unit,
    onCitationClick: (ResearchCitation) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var prompt by remember { mutableStateOf("") }
    val tokenInfo = remember(selectedEntries, prompt, aiConfig.customModelId, aiConfig.customProvider) {
        val budget = ResearchDeskEngine.maxSafeContextTokens(
            aiConfig.customModelId.ifBlank { aiConfig.customProvider.defaultModel },
            aiConfig.customProvider
        ).coerceAtMost(10_000)
        KnowledgeVaultEngine.buildAiVaultContext(selectedEntries, prompt, budget)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 620.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${Lang.t("ভল্ট এআই")} (${selectedEntries.size} ${Lang.t("সোর্স")})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${aiConfig.customProvider.label} · ~${ResearchDeskEngine.formatTokenCount(tokenInfo.totalTokens)}/${ResearchDeskEngine.formatTokenCount(tokenInfo.budgetTokens)} tok",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = Lang.t("বন্ধ করুন"))
                }
            }

            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (messages.isEmpty() && !isLoading) {
                    item {
                        val quick = listOf(
                            Lang.t("সব নোট ও হাইলাইট সারসংক্ষেপ করো।"),
                            Lang.t("নির্বাচিত সেভ করা পেজগুলোর তুলনামূলক টেবিল দাও।"),
                            Lang.t("মূল তথ্য ও করণীয় তালিকা বের করো।")
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = Lang.t("কুইক প্রশ্ন"),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                            quick.forEach { q ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = cs.surfaceContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onSendPrompt(q) }
                                ) {
                                    Text(
                                        text = q,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurface,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                items(messages, key = { it.id }) { msg ->
                    ResearchMessageBubble(
                        message = msg,
                        onCitationClick = onCitationClick
                    )
                }
                if (isLoading) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 6.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text(Lang.t("চিন্তা করছে…"), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    placeholder = { Text(Lang.t("সেভ করা পেজগুলো নিয়ে প্রশ্ন করুন..."), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = false,
                    maxLines = 3,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("vault_ai_prompt_input")
                )
                FilledTonalButton(
                    onClick = {
                        val txt = prompt.trim()
                        if (txt.isNotEmpty()) {
                            prompt = ""
                            onSendPrompt(txt)
                        }
                    },
                    enabled = prompt.trim().isNotEmpty() && !isLoading,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .defaultMinSize(minWidth = 64.dp)
                        .testTag("vault_ai_send_button")
                ) {
                    Text(Lang.t("জিজ্ঞাসা"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
