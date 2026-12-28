/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.browser

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang

@Composable
fun CustomizeBottomBarDialog(
    items: List<BottomBarAction>,
    onSave: (List<BottomBarAction>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var editable by remember(items) { mutableStateOf(BottomBarConfig.normalize(items)) }
    var searchQuery by remember { mutableStateOf("") }

    val selectedIds = remember(editable) { editable.map { it.id }.toSet() }
    val canAddMore = editable.size < BottomBarConfig.MAX_BUTTONS
    val canRemove = editable.size > BottomBarConfig.MIN_BUTTONS

    val availableToAdd = remember(selectedIds, searchQuery) {
        val q = searchQuery.trim()
        BottomBarConfig.allAvailableActions.filter { action ->
            if (action.id in selectedIds) return@filter false
            if (q.isEmpty()) return@filter true
            val label = BottomBarConfig.labelOf(action)
            val fallback = when (action) {
                is BottomBarAction.MenuItem -> action.action.defaultTitle
                else -> action.id
            }
            label.contains(q, ignoreCase = true) || fallback.contains(q, ignoreCase = true)
        }
    }

    val coreAvailable = remember(availableToAdd) {
        availableToAdd.filterNot { it is BottomBarAction.MenuItem }
    }
    val menuAvailable = remember(availableToAdd) {
        availableToAdd.filterIsInstance<BottomBarAction.MenuItem>()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = Lang.t("বটম বার কাস্টমাইজ করুন"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${editable.size} / ${BottomBarConfig.MAX_BUTTONS} · ${Lang.t("সর্বনিম্ন ২, সর্বোচ্চ ৮টি বাটন")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Live preview strip
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerLow,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        editable.forEach { action ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (action == BottomBarAction.Tabs) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.6.dp, cs.onSurface),
                                        color = cs.surfaceContainerLow,
                                        modifier = Modifier.size(19.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "3",
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = cs.onSurface
                                            )
                                        }
                                    }
                                } else {
                                    Icon(
                                        painter = painterResource(BottomBarConfig.iconResOf(action)),
                                        contentDescription = BottomBarConfig.labelOf(action),
                                        tint = if (action == BottomBarAction.Home) cs.primary else cs.onSurface,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item(key = "header_active") {
                        Text(
                            text = Lang.t("সক্রিয় বাটন"),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = cs.primary,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }

                    itemsIndexed(editable, key = { _, action -> "active_${action.id}" }) { idx, action ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cs.surfaceContainer,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .background(cs.primaryContainer.copy(alpha = 0.65f), RoundedCornerShape(9.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        painter = painterResource(BottomBarConfig.iconResOf(action)),
                                        contentDescription = null,
                                        tint = cs.onPrimaryContainer,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${idx + 1}. ${BottomBarConfig.labelOf(action)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        if (idx > 0) {
                                            val next = editable.toMutableList()
                                            val tmp = next[idx - 1]
                                            next[idx - 1] = next[idx]
                                            next[idx] = tmp
                                            editable = next
                                        }
                                    },
                                    enabled = idx > 0,
                                    modifier = Modifier.testTag("bottom_bar_up_${action.id}")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_keyboard_arrow_up),
                                        contentDescription = Lang.t("উপরে নিন"),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (idx < editable.lastIndex) {
                                            val next = editable.toMutableList()
                                            val tmp = next[idx + 1]
                                            next[idx + 1] = next[idx]
                                            next[idx] = tmp
                                            editable = next
                                        }
                                    },
                                    enabled = idx < editable.lastIndex,
                                    modifier = Modifier.testTag("bottom_bar_down_${action.id}")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                                        contentDescription = Lang.t("নিচে নিন"),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (canRemove) {
                                            editable = editable.filterIndexed { i, _ -> i != idx }
                                        }
                                    },
                                    enabled = canRemove,
                                    modifier = Modifier.testTag("bottom_bar_remove_${action.id}")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_close),
                                        contentDescription = Lang.t("সরান"),
                                        tint = if (canRemove) cs.error else cs.onSurface.copy(alpha = 0.28f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    item(key = "divider_add") {
                        Column(modifier = Modifier.padding(top = 8.dp)) {
                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = Lang.t("আরও বাটন যোগ করুন"),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = cs.primary
                            )
                            if (!canAddMore) {
                                Text(
                                    text = Lang.t("সর্বোচ্চ ৮টি বাটন যোগ করা গেছে — নতুন যোগ করতে একটি সরান"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.error,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text(
                                        text = Lang.t("বাটন খুঁজুন..."),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bottom_bar_search_input"),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }

                    if (coreAvailable.isNotEmpty()) {
                        item(key = "header_core") {
                            Text(
                                text = Lang.t("নেভিগেশন"),
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(coreAvailable, key = { "add_${it.id}" }) { action ->
                            AvailableBottomBarActionRow(
                                action = action,
                                enabled = canAddMore,
                                onAdd = {
                                    if (canAddMore && action.id !in selectedIds) {
                                        editable = editable + action
                                    }
                                }
                            )
                        }
                    }

                    if (menuAvailable.isNotEmpty()) {
                        item(key = "header_menu") {
                            Text(
                                text = Lang.t("মেনুর অপশন"),
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        items(menuAvailable, key = { "add_${it.id}" }) { action ->
                            AvailableBottomBarActionRow(
                                action = action,
                                enabled = canAddMore,
                                onAdd = {
                                    if (canAddMore && action.id !in selectedIds) {
                                        editable = editable + action
                                    }
                                }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(BottomBarConfig.normalize(editable))
                    onDismiss()
                },
                modifier = Modifier.testTag("bottom_bar_save")
            ) {
                Text(Lang.t("সেভ করুন"))
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = {
                        onReset()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("bottom_bar_reset")
                ) {
                    Text(Lang.t("ফিরিয়ে আনো"))
                }
                TextButton(onClick = onDismiss) {
                    Text(Lang.t("বাতিল"))
                }
            }
        }
    )
}

@Composable
private fun AvailableBottomBarActionRow(
    action: BottomBarAction,
    enabled: Boolean,
    onAdd: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(BottomBarConfig.iconResOf(action)),
                contentDescription = null,
                tint = if (enabled) cs.onSurfaceVariant else cs.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(19.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = BottomBarConfig.labelOf(action),
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) cs.onSurface else cs.onSurface.copy(alpha = 0.45f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onAdd,
                enabled = enabled,
                modifier = Modifier.testTag("bottom_bar_add_${action.id}")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = Lang.t("যোগ করুন"),
                    tint = if (enabled) cs.primary else cs.onSurface.copy(alpha = 0.28f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
