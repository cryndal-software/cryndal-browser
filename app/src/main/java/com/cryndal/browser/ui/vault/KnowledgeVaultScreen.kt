/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.vault

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cryndal.browser.R
import com.cryndal.browser.ai.AiConfigState
import com.cryndal.browser.ai.AiMessage
import com.cryndal.browser.ai.AiRepository
import com.cryndal.browser.ai.CryndalAiRepository
import com.cryndal.browser.ai.ResearchCitation
import com.cryndal.browser.ai.ResearchDeskEngine
import com.cryndal.browser.ai.ResearchTaskType
import com.cryndal.browser.core.Lang
import com.cryndal.browser.media.Downloader
import com.cryndal.browser.ui.browser.PageRecord
import com.cryndal.browser.ui.browser.SavedOfflinePage
import com.cryndal.browser.vault.KnowledgeVaultEngine
import com.cryndal.browser.vault.KnowledgeVaultExporter
import com.cryndal.browser.vault.KnowledgeVaultStore
import com.cryndal.browser.vault.VaultEntry
import com.cryndal.browser.vault.VaultFilter
import com.cryndal.browser.vault.VaultMatchReason
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnowledgeVaultScreen(
    bookmarks: List<PageRecord>,
    offlinePages: List<SavedOfflinePage>,
    aiConfig: AiConfigState,
    currentPageTitle: String,
    currentPageUrl: String,
    isCurrentPageIncognito: Boolean,
    onSaveCurrentPage: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenOfflineFile: (String) -> Unit,
    onBack: () -> Unit,
    aiRepository: AiRepository = remember { CryndalAiRepository() }
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        KnowledgeVaultStore.init(context)
    }

    val allEntries by KnowledgeVaultStore.entries.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var selectedTag by remember { mutableStateOf<String?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var offlineOnly by remember { mutableStateOf(false) }

    var selectedEntryIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var detailEntryId by remember { mutableStateOf<String?>(null) }
    var showExportMenu by remember { mutableStateOf(false) }

    // Consent-gated AI state (local by default, never sent without explicit consent)
    var showAiConsentDialog by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var aiTargetEntries by remember { mutableStateOf<List<VaultEntry>>(emptyList()) }
    var aiMessages by remember { mutableStateOf<List<AiMessage>>(emptyList()) }
    var aiLoading by remember { mutableStateOf(false) }

    BackHandler(enabled = selectedEntryIds.isNotEmpty()) {
        selectedEntryIds = emptySet()
    }

    val folders = remember(allEntries) { KnowledgeVaultEngine.allFolders(allEntries) }
    val tags = remember(allEntries) { KnowledgeVaultEngine.allTags(allEntries) }
    val results = remember(allEntries, searchQuery, selectedFolder, selectedTag, favoritesOnly, offlineOnly) {
        KnowledgeVaultEngine.search(
            allEntries,
            VaultFilter(
                query = searchQuery,
                folder = selectedFolder,
                tag = selectedTag,
                favoritesOnly = favoritesOnly,
                offlineOnly = offlineOnly
            )
        )
    }

    val activeDetailEntry = remember(allEntries, detailEntryId) {
        detailEntryId?.let { id -> allEntries.firstOrNull { it.id == id } }
    }
    val hasRealCurrentPage = remember(currentPageUrl) {
        KnowledgeVaultEngine.sanitizeUrl(currentPageUrl) != null
    }
    val selectionCount = selectedEntryIds.size
    val selectedEntriesForAction = remember(allEntries, selectedEntryIds, results) {
        if (selectedEntryIds.isNotEmpty()) {
            allEntries.filter { it.id in selectedEntryIds }
        } else {
            results.map { it.entry }
        }
    }

    fun launchAiWithConsent(entries: List<VaultEntry>) {
        if (entries.isEmpty()) return
        aiTargetEntries = entries.take(KnowledgeVaultEngine.MAX_AI_SELECTED_ENTRIES)
        showAiConsentDialog = true
    }

    fun runExport(isPdf: Boolean, target: List<VaultEntry>, title: String) {
        if (target.isEmpty()) {
            Toast.makeText(context, Lang.t("এক্সপোর্ট করার মতো কোনো সেভ করা পেজ নেই"), Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            val res = if (isPdf) {
                KnowledgeVaultExporter.exportPdf(context, target, title)
            } else {
                KnowledgeVaultExporter.exportMarkdown(context, target, title)
            }
            if (res != null) {
                Toast.makeText(context, "${Lang.t("এক্সপোর্ট হয়েছে")}: ${res.fileName}", Toast.LENGTH_SHORT).show()
                KnowledgeVaultExporter.shareExport(context, res)
            } else {
                Toast.makeText(context, Lang.t("এক্সপোর্ট করা যায়নি"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.surface),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("vault_back_button")
                    ) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = Lang.t("ফিরে যান"))
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (selectionCount > 0) {
                                "$selectionCount ${Lang.t("নির্বাচিত")}"
                            } else {
                                Lang.t("নলেজ ভল্ট")
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${allEntries.size} ${Lang.t("সেভ করা · লোকাল স্টোরেজ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    if (selectionCount > 0) {
                        IconButton(
                            onClick = { launchAiWithConsent(selectedEntriesForAction) },
                            modifier = Modifier.testTag("vault_selection_ask_ai")
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_ai_assistant),
                                contentDescription = Lang.t("এআই প্রশ্ন"),
                                tint = cs.primary
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showExportMenu = true },
                            modifier = Modifier.testTag("vault_export_menu_button")
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_share),
                                contentDescription = Lang.t("এক্সপোর্ট")
                            )
                        }
                        DropdownMenu(
                            expanded = showExportMenu,
                            onDismissRequest = { showExportMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(Lang.t("Markdown এক্সপোর্ট (.md)")) },
                                onClick = {
                                    showExportMenu = false
                                    runExport(false, selectedEntriesForAction, "Cryndal Knowledge Vault")
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(Lang.t("PDF এক্সপোর্ট (.pdf)")) },
                                onClick = {
                                    showExportMenu = false
                                    runExport(true, selectedEntriesForAction, "Cryndal Knowledge Vault")
                                }
                            )
                            if (selectionCount > 0) {
                                DropdownMenuItem(
                                    text = { Text(Lang.t("নির্বাচন বাতিল")) },
                                    onClick = {
                                        showExportMenu = false
                                        selectedEntryIds = emptySet()
                                    }
                                )
                            }
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (hasRealCurrentPage && !isCurrentPageIncognito) {
                FloatingActionButton(
                    onClick = onSaveCurrentPage,
                    containerColor = cs.primaryContainer,
                    contentColor = cs.onPrimaryContainer,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .testTag("vault_save_current_fab")
                ) {
                    Icon(painterResource(R.drawable.ic_bookmark_add), contentDescription = Lang.t("বর্তমান পেজ সেভ"))
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            // Search Bar across pages, highlights & notes
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(Lang.t("পেজ, হাইলাইট বা নোট খুঁজুন...")) },
                leadingIcon = {
                    Icon(painterResource(R.drawable.ic_search), contentDescription = null, modifier = Modifier.size(18.dp))
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = Lang.t("মুছুন"), modifier = Modifier.size(16.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_search_input")
            )

            // Quick Filter Chips (All, Favorites, Offline, Folders)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedFolder == null && !favoritesOnly && !offlineOnly,
                    onClick = {
                        selectedFolder = null
                        favoritesOnly = false
                        offlineOnly = false
                    },
                    label = { Text(Lang.t("সব")) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
                FilterChip(
                    selected = favoritesOnly,
                    onClick = { favoritesOnly = !favoritesOnly },
                    label = { Text(Lang.t("পছন্দ")) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
                FilterChip(
                    selected = offlineOnly,
                    onClick = { offlineOnly = !offlineOnly },
                    label = { Text(Lang.t("অফলাইন")) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
                folders.forEach { folder ->
                    FilterChip(
                        selected = selectedFolder.equals(folder, ignoreCase = true),
                        onClick = {
                            selectedFolder = if (selectedFolder.equals(folder, ignoreCase = true)) null else folder
                        },
                        label = { Text(folder) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }
            }

            if (tags.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    tags.forEach { tag ->
                        val active = selectedTag == tag
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) cs.primaryContainer else cs.surfaceContainerHigh,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { selectedTag = if (active) null else tag }
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Local privacy + quick import strip
            val importableCount = remember(bookmarks, offlinePages, allEntries) {
                val existingUrls = allEntries.map { it.url.lowercase() }.toSet()
                val bm = bookmarks.count { KnowledgeVaultEngine.sanitizeUrl(it.url)?.lowercase() !in existingUrls }
                val op = offlinePages.count { KnowledgeVaultEngine.sanitizeUrl(it.url)?.lowercase() !in existingUrls }
                bm + op
            }
            if (importableCount > 0) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(painterResource(R.drawable.ic_layers), contentDescription = null, tint = cs.onSecondaryContainer, modifier = Modifier.size(18.dp))
                        Text(
                            text = "${Lang.t("বুকমার্ক ও অফলাইন পেজ ইম্পোর্ট")} ($importableCount)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalButton(
                            onClick = {
                                offlinePages.forEach { op ->
                                    KnowledgeVaultStore.saveOrUpdatePage(
                                        context = context,
                                        title = op.title,
                                        url = op.url,
                                        folder = "Offline",
                                        offlineFileName = op.fileName,
                                        offlineFilePath = op.filePath,
                                        offlineSizeBytes = op.sizeBytes
                                    )
                                }
                                bookmarks.forEach { bm ->
                                    KnowledgeVaultStore.saveOrUpdatePage(
                                        context = context,
                                        title = bm.title,
                                        url = bm.url,
                                        folder = "Bookmarks"
                                    )
                                }
                                Toast.makeText(context, Lang.t("ভল্টে যোগ করা হয়েছে"), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("vault_import_existing_button")
                        ) {
                            Text(Lang.t("ইম্পোর্ট"))
                        }
                    }
                }
            }

            // Main Vault Entry List
            if (results.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = cs.primaryContainer,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_bookmark_border),
                                        contentDescription = null,
                                        tint = cs.onPrimaryContainer,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Text(
                                text = Lang.t("নলেজ ভল্ট খালি"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = Lang.t("পেজ অফলাইনে সেভ করুন, হাইলাইট ও নোট রাখুন, ফোল্ডার ও ট্যাগে সাজান। সব তথ্য আপনার ফোনেই নিরাপদ থাকে।"),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                            if (hasRealCurrentPage && !isCurrentPageIncognito) {
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = onSaveCurrentPage,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text(Lang.t("বর্তমান পেজ সেভ"))
                                }
                            } else if (isCurrentPageIncognito) {
                                Text(
                                    text = Lang.t("প্রাইভেট ট্যাব স্বয়ংক্রিয়ভাবে ভল্টে সেভ করা হয় না।"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.tertiary
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = 84.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(results, key = { it.entry.id }) { res ->
                        val entry = res.entry
                        val checked = entry.id in selectedEntryIds
                        VaultEntryCard(
                            entry = entry,
                            matchReasons = res.matchReasons,
                            isSelected = checked,
                            onToggleSelect = {
                                selectedEntryIds = if (checked) {
                                    selectedEntryIds - entry.id
                                } else {
                                    selectedEntryIds + entry.id
                                }
                            },
                            onOpenDetail = { detailEntryId = entry.id },
                            onReadOffline = { onOpenOfflineFile(entry.offlineFilePath) },
                            onOpenOnline = { onOpenUrl(entry.url) }
                        )
                    }
                }
            }
            }
        }
    }

    // Detail Modal Sheet
    activeDetailEntry?.let { entry ->
        VaultEntryDetailSheet(
            entry = entry,
            existingFolders = folders,
            onSaveOrganization = { f, t, n ->
                KnowledgeVaultStore.updateOrganizationAndNote(context, entry.id, f, t, n)
                Toast.makeText(context, Lang.t("সেভ হয়েছে"), Toast.LENGTH_SHORT).show()
            },
            onAddHighlight = { q, n, c ->
                KnowledgeVaultStore.addHighlight(context, entry.id, q, n, c)
            },
            onDeleteHighlight = { hlId ->
                KnowledgeVaultStore.deleteHighlight(context, entry.id, hlId)
            },
            onOpenOnline = { url ->
                detailEntryId = null
                onOpenUrl(url)
            },
            onOpenOffline = { path ->
                detailEntryId = null
                onOpenOfflineFile(path)
            },
            onExportMarkdown = {
                runExport(false, listOf(entry), entry.title.ifBlank { "vault_note" })
            },
            onExportPdf = {
                runExport(true, listOf(entry), entry.title.ifBlank { "vault_note" })
            },
            onAskAi = {
                launchAiWithConsent(listOf(entry))
            },
            onToggleFavorite = {
                KnowledgeVaultStore.toggleFavorite(context, entry.id)
            },
            onDeleteEntry = {
                KnowledgeVaultStore.delete(context, entry.id)
                selectedEntryIds = selectedEntryIds - entry.id
                detailEntryId = null
            },
            onDismiss = { detailEntryId = null }
        )
    }

    // Explicit Consent Dialog before sending ANY Vault data to external AI
    if (showAiConsentDialog) {
        VaultAiConsentDialog(
            selectedEntries = aiTargetEntries,
            aiConfig = aiConfig,
            onConfirm = {
                showAiConsentDialog = false
                aiMessages = emptyList()
                showAiSheet = true
            },
            onDismiss = { showAiConsentDialog = false }
        )
    }

    if (showAiSheet) {
        VaultAiAskSheet(
            selectedEntries = aiTargetEntries,
            aiConfig = aiConfig,
            messages = aiMessages,
            isLoading = aiLoading,
            onSendPrompt = { q ->
                if (aiLoading) return@VaultAiAskSheet
                if (aiConfig.customProvider.requiresApiKey && aiConfig.customApiKey.isBlank()) {
                    aiMessages = aiMessages + AiMessage(
                        isUser = true,
                        text = q,
                        isResearchMode = true
                    ) + AiMessage(
                        isUser = false,
                        text = Lang.t("API কী দিয়ে মডেল চালাতে উপরে আপনার Provider ও API Key দিন।"),
                        isError = true,
                        isResearchMode = true
                    )
                    return@VaultAiAskSheet
                }
                val budget = ResearchDeskEngine.maxSafeContextTokens(
                    aiConfig.customModelId.ifBlank { aiConfig.customProvider.defaultModel },
                    aiConfig.customProvider
                ).coerceAtMost(10_000)
                val ctx = KnowledgeVaultEngine.buildAiVaultContext(aiTargetEntries, q, budget)
                val availableCites = ctx.preparedSources
                    .filter { it.relevantExcerpt.isNotBlank() && ResearchDeskEngine.sanitizeCitationUrl(it.source.url) != null }
                    .map { prep ->
                        ResearchCitation(
                            id = prep.source.label,
                            title = prep.source.title,
                            url = prep.source.url,
                            domain = prep.source.domain
                        )
                    }
                val prior = aiMessages
                aiMessages = aiMessages + AiMessage(isUser = true, text = q, isResearchMode = true)
                aiLoading = true
                scope.launch {
                    try {
                        val reply = aiRepository.askResearchDesk(
                            config = aiConfig,
                            researchContext = ctx,
                            history = prior,
                            prompt = q,
                            taskType = ResearchTaskType.CUSTOM
                        )
                        val cited = ResearchDeskEngine.extractCitedSources(reply.text, availableCites)
                            .ifEmpty { availableCites }
                        aiMessages = aiMessages + AiMessage(
                            isUser = false,
                            text = reply.text,
                            modelLabel = reply.modelLabel,
                            thinkingText = reply.thinkingText,
                            citations = cited,
                            isResearchMode = true
                        )
                    } catch (e: Exception) {
                        aiMessages = aiMessages + AiMessage(
                            isUser = false,
                            text = e.localizedMessage ?: Lang.t("এআই উত্তর পাওয়া যায়নি"),
                            isError = true,
                            isResearchMode = true
                        )
                    } finally {
                        aiLoading = false
                    }
                }
            },
            onCitationClick = { cite ->
                val safe = KnowledgeVaultEngine.sanitizeUrl(cite.url) ?: return@VaultAiAskSheet
                showAiSheet = false
                onOpenUrl(safe)
            },
            onDismiss = { showAiSheet = false }
        )
    }
}

@Composable
private fun VaultEntryCard(
    entry: VaultEntry,
    matchReasons: Set<VaultMatchReason>,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onOpenDetail: () -> Unit,
    onReadOffline: () -> Unit,
    onOpenOnline: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isSelected) cs.secondaryContainer.copy(alpha = 0.72f) else cs.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (isSelected) cs.primary.copy(alpha = 0.55f) else cs.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .testTag("vault_entry_card_${entry.id}")
            .clickable(onClick = onOpenDetail)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier.testTag("vault_entry_check_${entry.id}")
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = entry.title.ifBlank { entry.domain },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (entry.isFavorite) {
                            Icon(
                                painter = painterResource(R.drawable.ic_star),
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            append(entry.domain)
                            if (entry.folder.isNotBlank()) append(" · ${entry.folder}")
                            if (entry.hasOfflineArchive && entry.offlineSizeBytes > 0L) {
                                append(" · ${Downloader.sizeText(entry.offlineSizeBytes)}")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (entry.hasOfflineArchive) {
                    IconButton(onClick = onReadOffline) {
                        Icon(
                            painter = painterResource(R.drawable.ic_reader),
                            contentDescription = Lang.t("অফলাইনে পড়ুন"),
                            tint = cs.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    IconButton(onClick = onOpenOnline) {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_in_new),
                            contentDescription = Lang.t("খুলুন"),
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (entry.personalNote.isNotBlank()) {
                Text(
                    text = entry.personalNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 48.dp, end = 8.dp)
                )
            }

            val badges = buildList {
                if (entry.hasOfflineArchive) add(Lang.t("অফলাইন"))
                if (entry.highlights.isNotEmpty()) add("${entry.highlights.size} ${Lang.t("হাইলাইট")}")
                entry.tags.take(3).forEach { add("#$it") }
                if (VaultMatchReason.OFFLINE_TEXT in matchReasons) add(Lang.t("অফলাইন টেক্সট ম্যাচ"))
                if (VaultMatchReason.HIGHLIGHT in matchReasons) add(Lang.t("হাইলাইট ম্যাচ"))
            }
            if (badges.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .padding(start = 48.dp, end = 8.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    badges.forEach { badge ->
                        Box(
                            modifier = Modifier
                                .background(cs.surfaceContainerHigh, RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
