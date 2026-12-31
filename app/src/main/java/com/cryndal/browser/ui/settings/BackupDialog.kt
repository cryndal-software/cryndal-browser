/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.settings

import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import com.cryndal.browser.security.BackupOptions

@Composable
fun BackupCreateDialog(
    options: BackupOptions,
    onOptionsChange: (BackupOptions) -> Unit,
    passphrase: String,
    onPassphraseChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val allSelected = options.allSelected()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.t("ব্যাকআপ সেটিংস ও বিষয়")) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.primaryContainer.copy(alpha = 0.42f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = Lang.t("AES-256-GCM এনক্রিপ্টেড সম্পূর্ণ ব্যাকআপ"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = Lang.t("পরামর্শ: শক্তিশালী পাসফ্রেজ দিন, পাসফ্রেজ মনে রাখুন এবং এই ব্যাকআপ ফাইলটি কখনো কারো সাথে শেয়ার করবেন না—এতে আপনার লগইন সেশন ও পাসওয়ার্ড রয়েছে।"),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = cs.error
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = Lang.t("কী কী ব্যাকআপ নেবেন বাছুন"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.primary
                    )
                    TextButton(
                        onClick = {
                            val next = !allSelected
                            onOptionsChange(
                                BackupOptions(
                                    settings = next,
                                    profile = next,
                                    passwords = next,
                                    formFill = next,
                                    bookmarksAndSites = next,
                                    history = next,
                                    tabsAndAi = next,
                                    siteLogins = next
                                )
                            )
                        },
                        modifier = Modifier.testTag("backup_select_all_toggle")
                    ) {
                        Text(if (allSelected) Lang.t("সব বাদ দিন") else Lang.t("সব বাছুন"))
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        BackupOptionRow(
                            iconRes = R.drawable.ic_settings,
                            title = Lang.t("সেটিংস ও পছন্দ"),
                            subtitle = Lang.t("থিম, সার্চ ইঞ্জিন, অ্যাড-ব্লকার ও ব্রাউজার সেটিংস"),
                            checked = options.settings,
                            tag = "backup_opt_settings",
                            onToggle = { onOptionsChange(options.copy(settings = it)) }
                        )
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))
                        BackupOptionRow(
                            iconRes = R.drawable.ic_person,
                            title = Lang.t("প্রোফাইল ও ছবি"),
                            subtitle = Lang.t("আপনার নাম ও প্রোফাইল ছবি"),
                            checked = options.profile,
                            tag = "backup_opt_profile",
                            onToggle = { onOptionsChange(options.copy(profile = it)) }
                        )
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))
                        BackupOptionRow(
                            iconRes = R.drawable.ic_key,
                            title = Lang.t("সংরক্ষিত পাসওয়ার্ড"),
                            subtitle = Lang.t("সব সাইটের ইউজারনেম ও পাসওয়ার্ড"),
                            checked = options.passwords,
                            tag = "backup_opt_passwords",
                            onToggle = { onOptionsChange(options.copy(passwords = it)) }
                        )
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))
                        BackupOptionRow(
                            iconRes = R.drawable.ic_person,
                            title = Lang.t("ফর্মফিল প্রোফাইল"),
                            subtitle = Lang.t("নাম, ইমেইল, ফোন ও ঠিকানার এনক্রিপ্টেড প্রোফাইল"),
                            checked = options.formFill,
                            tag = "backup_opt_formfill",
                            onToggle = { onOptionsChange(options.copy(formFill = it)) }
                        )
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))
                        BackupOptionRow(
                            iconRes = R.drawable.ic_star_border,
                            title = Lang.t("বুকমার্ক ও স্পিড ডায়াল"),
                            subtitle = Lang.t("প্রিয় সাইট ও সেভ করা বুকমার্ক"),
                            checked = options.bookmarksAndSites,
                            tag = "backup_opt_bookmarks",
                            onToggle = { onOptionsChange(options.copy(bookmarksAndSites = it)) }
                        )
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))
                        BackupOptionRow(
                            iconRes = R.drawable.ic_history,
                            title = Lang.t("ব্রাউজিং ইতিহাস"),
                            subtitle = Lang.t("আগে দেখা ওয়েবসাইটের তালিকা"),
                            checked = options.history,
                            tag = "backup_opt_history",
                            onToggle = { onOptionsChange(options.copy(history = it)) }
                        )
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))
                        BackupOptionRow(
                            iconRes = R.drawable.ic_tab,
                            title = Lang.t("খোলা ট্যাব ও এআই চ্যাট"),
                            subtitle = Lang.t("বর্তমান ট্যাব, অফলাইন পেজ ও এআই চ্যাট"),
                            checked = options.tabsAndAi,
                            tag = "backup_opt_tabs",
                            onToggle = { onOptionsChange(options.copy(tabsAndAi = it)) }
                        )
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))
                        BackupOptionRow(
                            iconRes = R.drawable.ic_cookie,
                            title = Lang.t("ওয়েবসাইট লগইন সেশন"),
                            subtitle = Lang.t("কুকি ও সেশন—নতুন ফোনে আবার লগইন লাগবে না"),
                            checked = options.siteLogins,
                            tag = "backup_opt_logins",
                            onToggle = { onOptionsChange(options.copy(siteLogins = it)) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = passphrase,
                    onValueChange = onPassphraseChange,
                    label = { Text(Lang.t("পাসফ্রেজ (কমপক্ষে ৬ অক্ষর)")) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("backup_passphrase_input")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (!options.hasAny()) {
                        Toast.makeText(context, Lang.t("কমপক্ষে একটি অপশন বাছুন"), Toast.LENGTH_SHORT).show()
                        return@TextButton
                    }
                    if (passphrase.length < 6) {
                        Toast.makeText(
                            context,
                            Lang.t("কমপক্ষে ৬ অক্ষরের শক্তিশালী পাসফ্রেজ লিখুন"),
                            Toast.LENGTH_SHORT
                        ).show()
                        return@TextButton
                    }
                    onConfirm()
                },
                modifier = Modifier.testTag("backup_confirm_button")
            ) {
                Text(Lang.t("ব্যাকআপ নিন"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        }
    )
}

@Composable
private fun BackupOptionRow(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onToggle: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onToggle(!checked) }
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (checked) cs.primary else cs.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = cs.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant
            )
        }
        Checkbox(
            checked = checked,
            onCheckedChange = onToggle
        )
    }
}
