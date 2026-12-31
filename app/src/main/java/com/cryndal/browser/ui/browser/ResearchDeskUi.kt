/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryndal.browser.R
import com.cryndal.browser.ai.AiAssistantMode
import com.cryndal.browser.ai.AiMessage
import com.cryndal.browser.ai.ResearchBudgetPreset
import com.cryndal.browser.ai.ResearchCitation
import com.cryndal.browser.ai.ResearchContentBlock
import com.cryndal.browser.ai.ResearchContextResult
import com.cryndal.browser.ai.ResearchDeskEngine
import com.cryndal.browser.ai.ResearchSource
import com.cryndal.browser.ai.ResearchSourceStatus
import com.cryndal.browser.ai.ResearchTaskType
import com.cryndal.browser.ai.ResearchTabCandidate
import com.cryndal.browser.core.Lang

@Composable
fun AiModeSwitcher(
    mode: AiAssistantMode,
    sourceCount: Int,
    onSelectMode: (AiAssistantMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surfaceContainerHigh,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ModeSegment(
                label = Lang.t("সিঙ্গেল চ্যাট"),
                iconRes = R.drawable.ic_ai_assistant,
                selected = mode == AiAssistantMode.CHAT,
                badge = null,
                onClick = { onSelectMode(AiAssistantMode.CHAT) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_mode_chat")
            )
            ModeSegment(
                label = Lang.t("রিসার্চ ডেস্ক"),
                iconRes = R.drawable.ic_layers,
                selected = mode == AiAssistantMode.RESEARCH_DESK,
                badge = if (sourceCount > 0) sourceCount.toString() else null,
                onClick = { onSelectMode(AiAssistantMode.RESEARCH_DESK) },
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_mode_research")
            )
        }
    }
}

@Composable
private fun ModeSegment(
    label: String,
    iconRes: Int,
    selected: Boolean,
    badge: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(11.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!badge.isNullOrBlank()) {
                Spacer(Modifier.width(6.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .background(
                            color = if (selected) cs.primary else cs.secondaryContainer,
                            shape = CircleShape
                        )
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) cs.onPrimary else cs.onSecondaryContainer,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
fun ResearchDeskHeaderCard(
    sources: List<ResearchSource>,
    contextResult: ResearchContextResult,
    budgetPreset: ResearchBudgetPreset,
    modelSafeMaxTokens: Int,
    onOpenPicker: () -> Unit,
    onRemoveSource: (String) -> Unit,
    onRefreshSources: () -> Unit,
    onChangeBudgetPreset: (ResearchBudgetPreset) -> Unit,
    onOpenTabForSource: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    var showBudgetMenu by remember { mutableStateOf(false) }

    val statusColor = when {
        contextResult.isOverBudget -> cs.error
        contextResult.isNearLimit -> cs.tertiary
        else -> cs.primary
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Top bar: title + add sources + refresh
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = cs.primaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_layers),
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = Lang.t("ক্রিনডাল রিসার্চ ডেস্ক"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (sources.isEmpty()) {
                            Lang.t("তুলনা করতে একাধিক ট্যাব যোগ করুন")
                        } else {
                            "${sources.size}/${ResearchDeskEngine.MAX_SELECTED_SOURCES} ${Lang.t("সোর্স")} · ${Lang.t("কেবল ডেটা হিসেবে বিশ্লেষিত")}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (sources.isNotEmpty()) {
                    IconButton(
                        onClick = onRefreshSources,
                        modifier = Modifier.testTag("research_refresh_sources_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = Lang.t("সোর্স রিফ্রেশ"),
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                FilledTonalButton(
                    onClick = onOpenPicker,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("research_add_sources_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (sources.isEmpty()) Lang.t("সোর্স যোগ") else Lang.t("ম্যানেজ"),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            // Selected sources chip strip
            if (sources.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    sources.forEach { src ->
                        val prepared = contextResult.preparedSources.firstOrNull { it.source.tabId == src.tabId }
                        ResearchSourceChip(
                            source = src,
                            wasTruncated = prepared?.wasTruncated == true,
                            onRemove = { onRemoveSource(src.tabId) },
                            onTapBody = {
                                if (src.status == ResearchSourceStatus.NOT_LOADED) {
                                    onOpenTabForSource(src.tabId)
                                }
                            }
                        )
                    }
                }

                // Token / Context Budget meter
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_shield),
                                contentDescription = null,
                                tint = statusColor,
                                modifier = Modifier.size(13.dp)
                            )
                            val pct = (contextResult.usageFraction * 100f).toInt().coerceIn(0, 999)
                            val usedText = ResearchDeskEngine.formatTokenCount(contextResult.totalTokens)
                            val maxText = ResearchDeskEngine.formatTokenCount(contextResult.budgetTokens)
                            val truncNote = if (contextResult.truncatedCount > 0) {
                                " · ${contextResult.truncatedCount} ${Lang.t("ছাঁটা")}"
                            } else ""
                            Text(
                                text = "~$usedText / $maxText tok ($pct%)$truncNote",
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = cs.surfaceContainerHigh,
                                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("research_budget_chip")
                                    .clickable { showBudgetMenu = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = if (Lang.isEn()) budgetPreset.labelEn else budgetPreset.labelBn,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = cs.onSurface
                                    )
                                    Icon(
                                        painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                                        contentDescription = Lang.t("কনটেক্সট লিমিট"),
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = showBudgetMenu,
                                onDismissRequest = { showBudgetMenu = false }
                            ) {
                                ResearchBudgetPreset.entries.forEach { preset ->
                                    val effective = minOf(preset.targetTokens, modelSafeMaxTokens)
                                    val lbl = if (Lang.isEn()) preset.labelEn else preset.labelBn
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "$lbl (${ResearchDeskEngine.formatTokenCount(effective)} tok)",
                                                    fontWeight = if (budgetPreset == preset) FontWeight.Bold else FontWeight.Normal,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (budgetPreset == preset) {
                                                    Icon(
                                                        painter = painterResource(R.drawable.ic_check),
                                                        contentDescription = null,
                                                        tint = cs.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        },
                                        onClick = {
                                            showBudgetMenu = false
                                            onChangeBudgetPreset(preset)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    LinearProgressIndicator(
                        progress = { contextResult.usageFraction.coerceIn(0f, 1f) },
                        color = statusColor,
                        trackColor = cs.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                    )
                }
            }
        }
    }
}

@Composable
private fun ResearchSourceChip(
    source: ResearchSource,
    wasTruncated: Boolean,
    onRemove: () -> Unit,
    onTapBody: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isWarning = source.status == ResearchSourceStatus.NOT_LOADED ||
        source.status == ResearchSourceStatus.EMPTY ||
        source.status == ResearchSourceStatus.ERROR

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = when {
            source.isIncognito -> cs.tertiaryContainer.copy(alpha = 0.65f)
            isWarning -> cs.errorContainer.copy(alpha = 0.55f)
            else -> cs.surfaceContainerHigh
        },
        border = BorderStroke(
            1.dp,
            when {
                source.isIncognito -> cs.tertiary.copy(alpha = 0.5f)
                isWarning -> cs.error.copy(alpha = 0.45f)
                else -> cs.outlineVariant.copy(alpha = 0.55f)
            }
        ),
        modifier = Modifier.testTag("research_source_chip_${source.tabId}")
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 48.dp)
                .clickable(enabled = source.status == ResearchSourceStatus.NOT_LOADED, onClick = onTapBody)
                .padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .background(cs.primary, RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            ) {
                Text(
                    text = source.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.onPrimary,
                    fontSize = 10.sp
                )
            }
            if (source.isIncognito) {
                Icon(
                    painter = painterResource(R.drawable.ic_incognito),
                    contentDescription = Lang.t("প্রাইভেট ট্যাব"),
                    tint = cs.tertiary,
                    modifier = Modifier.size(13.dp)
                )
            }
            Column(modifier = Modifier.widthIn(max = 135.dp)) {
                Text(
                    text = source.domain.ifBlank { source.title.ifBlank { source.label } },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = when (source.status) {
                    ResearchSourceStatus.EXTRACTING -> Lang.t("পড়ছে…")
                    ResearchSourceStatus.NOT_LOADED -> Lang.t("ট্যাব খুলে লোড করুন")
                    ResearchSourceStatus.EMPTY -> Lang.t("কোনো লেখা নেই")
                    ResearchSourceStatus.ERROR -> Lang.t("ত্রুটি")
                    ResearchSourceStatus.READY -> {
                        val tok = ResearchDeskEngine.formatTokenCount(source.estimatedTokens)
                        if (wasTruncated) "~$tok · ${Lang.t("ছাঁটা")}" else "~$tok tok"
                    }
                }
                Text(
                    text = sub,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isWarning) cs.error else cs.onSurfaceVariant,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
            if (source.status == ResearchSourceStatus.EXTRACTING) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 10.dp)
                        .size(14.dp),
                    strokeWidth = 2.dp
                )
            } else {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.testTag("research_source_remove_${source.tabId}")
                ) {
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
}

@Composable
fun ResearchQuickActionsRow(
    enabled: Boolean,
    onRunTask: (ResearchTaskType, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val actions = remember {
        listOf(
            Triple(
                ResearchTaskType.COMPARE_ALL,
                Lang.t("সব তুলনা করুন"),
                Lang.t("নির্বাচিত সব ওয়েবসাইটের তথ্য তুলনা করে একটি স্ট্রাকচার্ড টেবিল ও সারসংক্ষেপ দাও।")
            ),
            Triple(
                ResearchTaskType.TABLE,
                Lang.t("তুলনামূলক টেবিল"),
                Lang.t("সবগুলো সোর্সের মূল বৈশিষ্ট্য, মূল্য বা তথ্য নিয়ে একটি স্পষ্ট তুলনামূলক টেবিল তৈরি করো।")
            ),
            Triple(
                ResearchTaskType.DIFFERENCES,
                Lang.t("পার্থক্য খুঁজুন"),
                Lang.t("কোন কোন বিষয়ে সোর্সগুলো একমত এবং কোথায় পার্থক্য বা বিরোধ আছে তা [S1], [S2] উদ্ধৃতিসহ দেখাও।")
            ),
            Triple(
                ResearchTaskType.PROS_CONS,
                Lang.t("ভালো ও মন্দ"),
                Lang.t("নির্বাচিত সোর্সগুলোর তথ্য অনুযায়ী প্রতিটির সুবিধা ও সীমাবদ্ধতা তুলনা করো।")
            ),
            Triple(
                ResearchTaskType.SUMMARY,
                Lang.t("সমন্বিত সারসংক্ষেপ"),
                Lang.t("সবগুলো সোর্স মিলিয়ে মূল বিষয়গুলো সংক্ষেপে ও উদ্ধৃতিসহ তুলে ধরো।")
            ),
            Triple(
                ResearchTaskType.FACT_CHECK,
                Lang.t("তথ্য যাচাই"),
                Lang.t("প্রতিটি সোর্সের মূল দাবি, সংখ্যা ও তারিখ বের করে অন্য সোর্সগুলোর সাথে মিলিয়ে যাচাই করো।")
            )
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        actions.forEach { (taskType, label, prompt) ->
            FilledTonalButton(
                onClick = { onRunTask(taskType, prompt) },
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("research_quick_${taskType.id}")
            ) {
                Text(label, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

@Composable
fun ResearchEmptyState(
    hasOpenRealTabs: Boolean,
    onOpenPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = cs.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_layers),
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Text(
                text = Lang.t("একাধিক ওয়েবসাইট একসাথে গবেষণা করুন"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface
            )
            Text(
                text = if (hasOpenRealTabs) {
                    Lang.t("একাধিক খোলা ট্যাব বেছে নিন—টেবিল, পার্থক্য, সারসংক্ষেপ এবং ক্লিকেবল সোর্স উদ্ধৃতি পাবেন।")
                } else {
                    Lang.t("গবেষণা শুরু করতে আগে এক বা একাধিক ওয়েবসাইট আলাদা ট্যাবে খুলুন।")
                },
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
            Spacer(Modifier.height(2.dp))
            if (hasOpenRealTabs) {
                Button(
                    onClick = onOpenPicker,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("research_empty_add_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(Lang.t("ট্যাব বেছে নিন"), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ResearchMessageBubble(
    message: AiMessage,
    onCitationClick: (ResearchCitation) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var showThinking by remember(message.id) { mutableStateOf(false) }

    val citationsById = remember(message.citations) {
        message.citations.associateBy { it.id.uppercase() }
    }
    val blocks = remember(message.text, message.isUser, message.isError) {
        if (!message.isUser && !message.isError) {
            ResearchDeskEngine.parseMarkdownBlocks(message.text)
        } else {
            emptyList()
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = when {
                message.isError -> cs.errorContainer
                message.isUser -> cs.primaryContainer
                else -> cs.surfaceContainerHigh
            },
            modifier = if (message.isUser) {
                Modifier.widthIn(max = 320.dp)
            } else {
                Modifier.fillMaxWidth()
            }
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!message.isUser && !message.isError) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_layers),
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = message.modelLabel.ifBlank { Lang.t("রিসার্চ ডেস্ক") },
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (message.citations.isNotEmpty()) {
                            Text(
                                text = "${message.citations.size} ${Lang.t("সোর্স")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }

                if (!message.isUser && message.thinkingText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = cs.surface.copy(alpha = 0.65f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showThinking = !showThinking }
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_psychology),
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = Lang.t("চিন্তা প্রক্রিয়া"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    painter = painterResource(
                                        if (showThinking) R.drawable.ic_keyboard_arrow_up
                                        else R.drawable.ic_keyboard_arrow_down
                                    ),
                                    contentDescription = null,
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (showThinking) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = message.thinkingText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (message.isUser || message.isError || blocks.isEmpty()) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            message.isError -> cs.onErrorContainer
                            message.isUser -> cs.onPrimaryContainer
                            else -> cs.onSurface
                        }
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        blocks.forEach { block ->
                            when (block) {
                                is ResearchContentBlock.Heading -> {
                                    Text(
                                        text = block.text.replace("**", ""),
                                        style = if (block.level <= 2) {
                                            MaterialTheme.typography.titleSmall
                                        } else {
                                            MaterialTheme.typography.labelLarge
                                        },
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSurface
                                    )
                                }
                                is ResearchContentBlock.Paragraph -> {
                                    CitationAwareTextLine(
                                        text = block.text,
                                        citationsById = citationsById,
                                        onCitationClick = onCitationClick
                                    )
                                }
                                is ResearchContentBlock.BulletList -> {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        block.items.forEach { item ->
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                Text(
                                                    text = "•",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = cs.primary
                                                )
                                                CitationAwareTextLine(
                                                    text = item,
                                                    citationsById = citationsById,
                                                    onCitationClick = onCitationClick,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                                is ResearchContentBlock.ComparisonTable -> {
                                    ResearchComparisonTableCard(
                                        headers = block.headers,
                                        rows = block.rows,
                                        citationsById = citationsById,
                                        onCitationClick = onCitationClick
                                    )
                                }
                                is ResearchContentBlock.CodeBlock -> {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = cs.surfaceContainerLowest,
                                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = block.code,
                                            fontFamily = FontFamily.Monospace,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurface,
                                            modifier = Modifier
                                                .horizontalScroll(rememberScrollState())
                                                .padding(10.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Clickable Sources Footer
                if (!message.isUser && !message.isError && message.citations.isNotEmpty()) {
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                    Text(
                        text = Lang.t("ব্যবহৃত সোর্স"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        message.citations.forEach { cite ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = cs.surface,
                                border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .testTag("research_citation_${cite.id}")
                                    .clickable { onCitationClick(cite) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .background(cs.primary, RoundedCornerShape(5.dp))
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = cite.id,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = cs.onPrimary
                                        )
                                    }
                                    if (cite.isIncognito) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_incognito),
                                            contentDescription = Lang.t("প্রাইভেট ট্যাব"),
                                            tint = cs.tertiary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                    Text(
                                        text = cite.domain.ifBlank { cite.title.take(24) },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = cs.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 150.dp)
                                    )
                                    Icon(
                                        painter = painterResource(R.drawable.ic_open_in_new),
                                        contentDescription = Lang.t("খুলুন"),
                                        tint = cs.primary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Copy reply action
                if (!message.isUser && !message.isError && message.text.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("research_reply", message.text))
                                Toast.makeText(context, Lang.t("কপি হয়েছে"), Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_content_copy),
                                contentDescription = Lang.t("কপি"),
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CitationAwareTextLine(
    text: String,
    citationsById: Map<String, ResearchCitation>,
    onCitationClick: (ResearchCitation) -> Unit,
    modifier: Modifier = Modifier,
    isBold: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val cleanText = remember(text) { text.replace("**", "") }
    val segments = remember(cleanText, citationsById) {
        ResearchDeskEngine.splitInlineCitations(cleanText, citationsById.keys)
    }

    if (segments.none { it is ResearchDeskEngine.InlineSegment.Citation }) {
        Text(
            text = cleanText,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
            color = cs.onSurface,
            modifier = modifier
        )
    } else {
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            segments.forEach { seg ->
                when (seg) {
                    is ResearchDeskEngine.InlineSegment.Text -> {
                        if (seg.value.isNotBlank()) {
                            Text(
                                text = seg.value.trim(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isBold) FontWeight.Bold else FontWeight.Normal,
                                color = cs.onSurface
                            )
                        }
                    }
                    is ResearchDeskEngine.InlineSegment.Citation -> {
                        val cite = citationsById[seg.id]
                        if (cite != null) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(cs.primaryContainer)
                                    .border(0.8.dp, cs.primary.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                                    .clickable { onCitationClick(cite) }
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = seg.id,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onPrimaryContainer,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResearchComparisonTableCard(
    headers: List<String>,
    rows: List<List<String>>,
    citationsById: Map<String, ResearchCitation>,
    onCitationClick: (ResearchCitation) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val colWidth = 128.dp

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cs.surface,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            // Header row
            Row(
                modifier = Modifier
                    .background(cs.primaryContainer.copy(alpha = 0.72f))
                    .padding(vertical = 8.dp, horizontal = 6.dp)
            ) {
                headers.forEach { h ->
                    Box(
                        modifier = Modifier
                            .width(colWidth)
                            .padding(horizontal = 6.dp)
                    ) {
                        CitationAwareTextLine(
                            text = h,
                            citationsById = citationsById,
                            onCitationClick = onCitationClick,
                            isBold = true
                        )
                    }
                }
            }
            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
            // Data rows
            rows.forEachIndexed { rowIdx, row ->
                val bg = if (rowIdx % 2 == 1) cs.surfaceContainerLow else cs.surface
                Row(
                    modifier = Modifier
                        .background(bg)
                        .padding(vertical = 7.dp, horizontal = 6.dp)
                ) {
                    row.forEachIndexed { cellIdx, cell ->
                        Box(
                            modifier = Modifier
                                .width(colWidth)
                                .padding(horizontal = 6.dp)
                        ) {
                            CitationAwareTextLine(
                                text = cell,
                                citationsById = citationsById,
                                onCitationClick = onCitationClick,
                                isBold = cellIdx == 0
                            )
                        }
                    }
                }
                if (rowIdx < rows.lastIndex) {
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
                }
            }
        }
    }
}

@Composable
fun ResearchSourcePickerDialog(
    candidates: List<ResearchTabCandidate>,
    selectedTabIds: Set<String>,
    consentedPrivateIds: Set<String>,
    providerLabel: String,
    onToggleTab: (ResearchTabCandidate) -> Unit,
    onConsentPrivateTab: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var pendingPrivateTab by remember { mutableStateOf<ResearchTabCandidate?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = Lang.t("রিসার্চ সোর্স নির্বাচন করুন"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${selectedTabIds.size}/${ResearchDeskEngine.MAX_SELECTED_SOURCES} ${Lang.t("নির্বাচিত · প্রাইভেট ট্যাবে আলাদা অনুমতি লাগবে")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        },
        text = {
            if (candidates.isEmpty()) {
                Text(
                    text = Lang.t("কোনো ওয়েবসাইট ট্যাব খোলা নেই। তুলনা করতে একাধিক ওয়েবসাইট আলাদা ট্যাবে খুলুন।"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(candidates, key = { it.id }) { tab ->
                        val isSelected = tab.id in selectedTabIds
                        val isPrivate = tab.isIncognito
                        val hasConsent = !isPrivate || tab.id in consentedPrivateIds
                        val canSelect = isSelected || selectedTabIds.size < ResearchDeskEngine.MAX_SELECTED_SOURCES

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = when {
                                isSelected -> cs.secondaryContainer
                                isPrivate -> cs.tertiaryContainer.copy(alpha = 0.35f)
                                else -> cs.surfaceContainerHigh
                            },
                            border = BorderStroke(
                                1.dp,
                                when {
                                    isSelected -> cs.primary.copy(alpha = 0.55f)
                                    isPrivate -> cs.tertiary.copy(alpha = 0.45f)
                                    else -> cs.outlineVariant.copy(alpha = 0.45f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .testTag("research_source_picker_item_${tab.id}")
                                .clickable(enabled = canSelect) {
                                    if (!isSelected && isPrivate && !hasConsent) {
                                        pendingPrivateTab = tab
                                    } else {
                                        onToggleTab(tab)
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    enabled = canSelect,
                                    onCheckedChange = {
                                        if (!isSelected && isPrivate && !hasConsent) {
                                            pendingPrivateTab = tab
                                        } else {
                                            onToggleTab(tab)
                                        }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (isPrivate) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_incognito),
                                                contentDescription = Lang.t("প্রাইভেট ট্যাব"),
                                                tint = cs.tertiary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        } else {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_public),
                                                contentDescription = null,
                                                tint = cs.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Text(
                                            text = tab.title.ifBlank { tab.domain.ifBlank { tab.url } },
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = tab.domain.ifBlank { tab.url },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isPrivate) {
                                            Text(
                                                text = if (hasConsent) Lang.t("অনুমতি প্রাপ্ত") else Lang.t("প্রাইভেট"),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = cs.tertiary,
                                                fontSize = 10.sp
                                            )
                                        }
                                        if (!tab.hasLiveWebView) {
                                            Text(
                                                text = Lang.t("লোড হয়নি"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.error,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("research_picker_done_button")
            ) {
                Text(Lang.t("সম্পন্ন"))
            }
        }
    )

    // Explicit Private Tab Consent Dialog
    pendingPrivateTab?.let { privateTab ->
        AlertDialog(
            onDismissRequest = { pendingPrivateTab = null },
            icon = {
                Icon(
                    painter = painterResource(R.drawable.ic_incognito),
                    contentDescription = null,
                    tint = cs.tertiary
                )
            },
            title = {
                Text(
                    text = Lang.t("প্রাইভেট ট্যাব যোগ করবেন?"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "${Lang.t("এই প্রাইভেট ট্যাবের লেখা বিশ্লেষণের জন্য আপনার এআই প্রোভাইডার")}" +
                        " ($providerLabel)-এ ${Lang.t("পাঠানো হবে। আপনি কি নিশ্চিতভাবে অনুমতি দিচ্ছেন?")}\n\n" +
                        (privateTab.title.ifBlank { privateTab.domain }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingPrivateTab = null },
                    modifier = Modifier.testTag("research_private_consent_cancel")
                ) {
                    Text(Lang.t("বাতিল"))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onConsentPrivateTab(privateTab.id)
                        pendingPrivateTab = null
                    },
                    modifier = Modifier.testTag("research_private_consent_allow")
                ) {
                    Text(Lang.t("অনুমতি দিন"))
                }
            }
        )
    }
}
