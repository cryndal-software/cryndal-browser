/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.browser

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import java.util.Locale
import kotlin.math.abs

private val avatarPalette = listOf(
    Color(0xFF2563EB),
    Color(0xFF0D9488),
    Color(0xFF7C3AED),
    Color(0xFFD97706),
    Color(0xFFE11D48),
    Color(0xFF059669),
    Color(0xFF4F46E5),
    Color(0xFF0284C7)
)

private fun avatarColorFor(seed: String): Color {
    if (seed.isEmpty()) return avatarPalette.first()
    return avatarPalette[abs(seed.hashCode()) % avatarPalette.size]
}

private fun monogramFor(user: String, host: String): String {
    val clean = user.trim().ifEmpty { host.trim() }
    if (clean.isEmpty()) return "?"
    val ch = clean.first()
    return ch.toString().uppercase(Locale.getDefault())
}

private fun displayOrigin(origin: String, host: String): String {
    val trimmed = origin.trim()
    if (trimmed.isEmpty()) return host
    return trimmed.removePrefix("https://").removePrefix("http://").trimEnd('/')
}

private fun maskedPassword(pass: String): String {
    val dots = pass.length.coerceIn(6, 12)
    return "•".repeat(dots)
}

@Composable
private fun AccountAvatar(
    user: String,
    host: String,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val bg = remember(user, host) { avatarColorFor(user.ifEmpty { host }) }
    val label = remember(user, host) { monogramFor(user, host) }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = if (size >= 36.dp) 15.sp else 12.sp,
            maxLines = 1
        )
    }
}

@Composable
fun AutofillPromptOverlay(
    prompt: AutofillPrompt?,
    onFillCredential: (origin: String, user: String, pass: String, mode: String) -> Unit,
    onCopyCredential: (value: String, isPassword: Boolean) -> Unit,
    onOpenPasswords: () -> Unit,
    onConsumeForceSheet: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var sheetOpen by remember(prompt?.origin) { mutableStateOf(false) }

    LaunchedEffect(prompt?.origin, prompt?.forceOpenSheet) {
        if (prompt != null && prompt.forceOpenSheet) {
            sheetOpen = true
            onConsumeForceSheet()
        } else if (prompt == null) {
            sheetOpen = false
        }
    }

    AnimatedVisibility(
        visible = prompt != null,
        enter = slideInVertically(
            initialOffsetY = { it / 2 },
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f)
        ) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
        modifier = modifier
    ) {
        prompt?.let { active ->
            val entries = remember(active) { active.resolvedEntries() }
            AutofillFloatingBar(
                prompt = active,
                entries = entries,
                onQuickFill = {
                    val first = entries.first()
                    onFillCredential(active.origin, first.user, first.pass, "both")
                },
                onOpenPicker = { sheetOpen = true },
                onDismiss = onDismiss
            )
        }
    }

    if (sheetOpen && prompt != null) {
        val entries = remember(prompt) { prompt.resolvedEntries() }
        AutofillPickerSheet(
            host = prompt.host,
            origin = prompt.origin,
            entries = entries,
            onFill = { cred, mode ->
                if (mode == "both") {
                    sheetOpen = false
                }
                onFillCredential(prompt.origin, cred.user, cred.pass, mode)
            },
            onCopy = onCopyCredential,
            onManage = {
                sheetOpen = false
                onDismiss()
                onOpenPasswords()
            },
            onDismiss = { sheetOpen = false }
        )
    }
}

@Composable
private fun AutofillFloatingBar(
    prompt: AutofillPrompt,
    entries: List<AutofillCredential>,
    onQuickFill: () -> Unit,
    onOpenPicker: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val count = entries.size
    val isMulti = count > 1
    val primary = entries.first()
    val siteLabel = displayOrigin(prompt.origin, prompt.host)

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerHigh,
        contentColor = cs.onSurface,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("autofill_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenPicker)
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isMulti) {
                Box(modifier = Modifier.width(46.dp).height(34.dp), contentAlignment = Alignment.CenterStart) {
                    AccountAvatar(
                        user = entries[1].user,
                        host = entries[1].host,
                        size = 28.dp,
                        modifier = Modifier.offset(x = 14.dp)
                    )
                    Surface(
                        shape = CircleShape,
                        color = cs.surfaceContainerHigh,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AccountAvatar(
                                user = primary.user,
                                host = primary.host,
                                size = 28.dp
                            )
                        }
                    }
                }
            } else {
                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_key),
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isMulti) {
                            "$count ${Lang.t("অ্যাকাউন্ট")}"
                        } else {
                            primary.user.ifEmpty { Lang.t("ইউজারনেম নেই") }
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isMulti) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = cs.primaryContainer
                        ) {
                            Text(
                                text = "+${count - 1}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = if (isMulti) {
                        "${primary.user.ifEmpty { siteLabel }} • $siteLabel"
                    } else {
                        siteLabel
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isMulti) {
                Button(
                    onClick = onOpenPicker,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("autofill_choose_button")
                ) {
                    Text(Lang.t("অ্যাকাউন্ট বাছুন"), maxLines = 1)
                }
            } else {
                Button(
                    onClick = onQuickFill,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("autofill_use_button")
                ) {
                    Text(Lang.t("বসান"), maxLines = 1)
                }
                IconButton(
                    onClick = onOpenPicker,
                    modifier = Modifier.testTag("autofill_expand_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_keyboard_arrow_up),
                        contentDescription = Lang.t("আরও অপশন"),
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("autofill_dismiss_button")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.cd_close),
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutofillPickerSheet(
    host: String,
    origin: String,
    entries: List<AutofillCredential>,
    onFill: (AutofillCredential, String) -> Unit,
    onCopy: (String, Boolean) -> Unit,
    onManage: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val revealedMap = remember { mutableStateMapOf<String, Boolean>() }
    val siteLabel = displayOrigin(origin, host)

    val filtered = remember(entries, query) {
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) entries
        else entries.filter {
            it.user.lowercase(Locale.getDefault()).contains(q) ||
                it.host.lowercase(Locale.getDefault()).contains(q)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("autofill_picker_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_key),
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = Lang.t("সংরক্ষিত পাসওয়ার্ড"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = cs.secondaryContainer
                        ) {
                            Text(
                                text = "${entries.size}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cs.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (origin.startsWith("https://", ignoreCase = true)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lock),
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Text(
                            text = siteLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                TextButton(
                    onClick = onManage,
                    modifier = Modifier.testTag("autofill_manage_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(Lang.t("পাসওয়ার্ড ম্যানেজ"), maxLines = 1)
                }
            }

            // Search bar when >= 4 accounts
            if (entries.size >= 4) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(Lang.t("অ্যাকাউন্ট খুঁজুন…")) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_search),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = stringResource(R.string.cd_close),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("autofill_search_input")
                )
            }

            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = Lang.t("কোনো অ্যাকাউন্ট মিলেনি"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .blockSheetDismissOnScroll(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = filtered,
                        key = { item -> item.id.ifEmpty { "${item.origin}|${item.host}|${item.user}" } }
                    ) { cred ->
                        val isRevealed = revealedMap[cred.id] == true
                        AutofillCredentialCard(
                            cred = cred,
                            isRevealed = isRevealed,
                            onToggleReveal = { revealedMap[cred.id] = !isRevealed },
                            onFillBoth = { onFill(cred, "both") },
                            onFillUser = { onFill(cred, "user") },
                            onCopyUser = { onCopy(cred.user, false) },
                            onCopyPass = { onCopy(cred.pass, true) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AutofillCredentialCard(
    cred: AutofillCredential,
    isRevealed: Boolean,
    onToggleReveal: () -> Unit,
    onFillBoth: () -> Unit,
    onFillUser: () -> Unit,
    onCopyUser: () -> Unit,
    onCopyPass: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val displayUser = cred.user.ifEmpty { Lang.t("ইউজারনেম নেই") }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("autofill_account_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Primary tap row: autofills both fields immediately
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onFillBoth)
                    .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AccountAvatar(user = cred.user, host = cred.host, size = 40.dp)

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = displayUser,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isRevealed) cred.pass else maskedPassword(cred.pass),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = if (isRevealed) FontFamily.Monospace else FontFamily.Default
                        ),
                        color = if (isRevealed) cs.primary else cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onToggleReveal,
                    modifier = Modifier.testTag("autofill_reveal_button")
                ) {
                    Icon(
                        painter = painterResource(
                            if (isRevealed) R.drawable.ic_visibility_off else R.drawable.ic_visibility
                        ),
                        contentDescription = Lang.t(
                            if (isRevealed) "পাসওয়ার্ড লুকান" else "পাসওয়ার্ড দেখান"
                        ),
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                FilledTonalButton(
                    onClick = onFillBoth,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = cs.primaryContainer,
                        contentColor = cs.onPrimaryContainer
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("autofill_fill_card_button")
                ) {
                    Text(Lang.t("বসান"), maxLines = 1)
                }
            }

            HorizontalDivider(
                color = cs.outlineVariant.copy(alpha = 0.4f),
                modifier = Modifier.padding(horizontal = 14.dp)
            )

            // Secondary quick actions row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (cred.user.isNotEmpty()) {
                    QuickActionPill(
                        iconRes = R.drawable.ic_person,
                        label = Lang.t("ইউজারনেম বসান"),
                        onClick = onFillUser,
                        modifier = Modifier.weight(1f).testTag("autofill_fill_user_button")
                    )
                    QuickActionPill(
                        iconRes = R.drawable.ic_content_copy,
                        label = Lang.t("ইউজারনেম কপি"),
                        onClick = onCopyUser,
                        modifier = Modifier.weight(1f).testTag("autofill_copy_user_button")
                    )
                }
                QuickActionPill(
                    iconRes = R.drawable.ic_key,
                    label = Lang.t("পাসওয়ার্ড কপি"),
                    onClick = onCopyPass,
                    modifier = Modifier.weight(1f).testTag("autofill_copy_pass_button")
                )
            }
        }
    }
}

@Composable
private fun QuickActionPill(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
