/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.formfill

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import com.cryndal.browser.security.FormFillProfile
import com.cryndal.browser.security.FormFillStore
import com.cryndal.browser.security.FormFillTrustDecision

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormFillScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme

    LaunchedEffect(Unit) {
        FormFillStore.init(context)
    }

    val profiles by FormFillStore.profiles.collectAsStateWithLifecycle()
    val encryptionReady = remember { FormFillStore.isEncryptionAvailable() }
    var editingProfile by remember { mutableStateOf<FormFillProfile?>(null) }
    var showCreate by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.surface),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("formfill_back_button")
                    ) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = Lang.t("ফিরে যান"))
                    }
                },
                title = {
                    Column {
                        Text(
                            text = Lang.t("ফর্মফিল প্রোফাইল"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = Lang.t("এনক্রিপ্টেড লোকাল স্টোরেজ · শুধু ট্যাপ করলে পূরণ"),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreate = true },
                containerColor = cs.primaryContainer,
                contentColor = cs.onPrimaryContainer,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("formfill_add_fab")
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = Lang.t("প্রোফাইল যোগ"))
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
                    .widthIn(max = 660.dp)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!encryptionReady) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = Lang.t("Android Keystore এনক্রিপশন পাওয়া যায়নি — নিরাপত্তার জন্য তথ্য সেভ করা যাবে না।"),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (profiles.isEmpty()) {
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
                                            painterResource(R.drawable.ic_person),
                                            contentDescription = null,
                                            tint = cs.onPrimaryContainer,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = Lang.t("কোনো ফর্মফিল প্রোফাইল নেই"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = Lang.t("নাম, ইমেইল, ফোন ও ঠিকানা এনক্রিপ্ট করে রাখুন। নিরাপদ HTTPS সাইটে এক ট্যাপে ফর্ম পূরণ করুন।"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = { showCreate = true },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text(Lang.t("প্রোফাইল তৈরি করুন"))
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
                        items(profiles, key = { it.id }) { p ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cs.surfaceContainer,
                                border = BorderStroke(
                                    1.dp,
                                    if (p.isDefault) cs.primary.copy(alpha = 0.5f) else cs.outlineVariant.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { editingProfile = p }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = p.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (p.isDefault) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = cs.primaryContainer
                                                ) {
                                                    Text(
                                                        text = Lang.t("ডিফল্ট"),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = cs.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        if (p.summaryLine.isNotBlank()) {
                                            Text(
                                                text = p.summaryLine,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        val addr = listOf(p.address, p.city, p.postalCode).filter { it.isNotBlank() }.joinToString(", ")
                                        if (addr.isNotBlank()) {
                                            Text(
                                                text = addr,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(onClick = { editingProfile = p }) {
                                        Icon(painterResource(R.drawable.ic_edit), contentDescription = Lang.t("সম্পাদনা"))
                                    }
                                    IconButton(onClick = {
                                        FormFillStore.delete(context, p.id)
                                        Toast.makeText(context, Lang.t("মুছে ফেলা হয়েছে"), Toast.LENGTH_SHORT).show()
                                    }) {
                                        Icon(
                                            painterResource(R.drawable.ic_delete),
                                            contentDescription = Lang.t("মুছে ফেলুন"),
                                            tint = cs.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate || editingProfile != null) {
        FormFillProfileDialog(
            initial = editingProfile ?: FormFillProfile(label = if (profiles.isEmpty()) "Personal" else "Work"),
            isNew = editingProfile == null,
            onSave = { prof ->
                val ok = FormFillStore.save(context, prof)
                if (ok) {
                    Toast.makeText(context, Lang.t("সেভ হয়েছে"), Toast.LENGTH_SHORT).show()
                    showCreate = false
                    editingProfile = null
                } else {
                    Toast.makeText(
                        context,
                        Lang.t("তথ্য এনক্রিপ্ট করে সেভ করা যায়নি।"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = {
                showCreate = false
                editingProfile = null
            }
        )
    }
}

@Composable
fun FormFillProfileDialog(
    initial: FormFillProfile,
    isNew: Boolean,
    onSave: (FormFillProfile) -> Unit,
    onDismiss: () -> Unit
) {
    var label by remember(initial.id) { mutableStateOf(initial.label) }
    var fullName by remember(initial.id) { mutableStateOf(initial.fullName) }
    var email by remember(initial.id) { mutableStateOf(initial.email) }
    var phone by remember(initial.id) { mutableStateOf(initial.phone) }
    var address by remember(initial.id) { mutableStateOf(initial.address) }
    var city by remember(initial.id) { mutableStateOf(initial.city) }
    var postalCode by remember(initial.id) { mutableStateOf(initial.postalCode) }
    var country by remember(initial.id) { mutableStateOf(initial.country) }
    var isDefault by remember(initial.id) { mutableStateOf(initial.isDefault) }

    val canSave = listOf(fullName, email, phone, address, city, postalCode, country).any { it.isNotBlank() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isNew) Lang.t("নতুন প্রোফাইল") else Lang.t("প্রোফাইল সম্পাদনা"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(Lang.t("প্রোফাইলের নাম")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("formfill_label_input")
                )
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text(Lang.t("পুরো নাম")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("formfill_name_input")
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(Lang.t("ইমেইল")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("formfill_email_input")
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text(Lang.t("ফোন নম্বর")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("formfill_phone_input")
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(Lang.t("ঠিকানা")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("formfill_address_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text(Lang.t("শহর")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = postalCode,
                        onValueChange = { postalCode = it },
                        label = { Text(Lang.t("পোস্টাল কোড")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("formfill_postal_input")
                    )
                }
                OutlinedTextField(
                    value = country,
                    onValueChange = { country = it },
                    label = { Text(Lang.t("দেশ")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { isDefault = !isDefault }
                ) {
                    Checkbox(checked = isDefault, onCheckedChange = { isDefault = it })
                    Text(Lang.t("ডিফল্ট প্রোফাইল হিসেবে রাখুন"), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            label = label,
                            fullName = fullName,
                            email = email,
                            phone = phone,
                            address = address,
                            city = city,
                            postalCode = postalCode,
                            country = country,
                            isDefault = isDefault
                        )
                    )
                },
                enabled = canSave,
                modifier = Modifier.testTag("formfill_save_button")
            ) {
                Text(Lang.t("সেভ করুন"))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormFillPickerSheet(
    trustDecision: FormFillTrustDecision,
    profiles: List<FormFillProfile>,
    onFillProfile: (FormFillProfile) -> Unit,
    onManageProfiles: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = Lang.t("ফর্মফিল"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = Lang.t("ট্যাপ করলেই শুধু এই ফর্মে তথ্য বসবে"),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onManageProfiles()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(Lang.t("ম্যানেজ"))
                }
            }

            if (trustDecision is FormFillTrustDecision.Blocked) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_shield),
                            contentDescription = null,
                            tint = cs.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = Lang.t(trustDecision.reasonKey),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onErrorContainer
                        )
                    }
                }
            } else if (profiles.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = Lang.t("এখনো কোনো ফর্মফিল প্রোফাইল নেই।"),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onManageProfiles()
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(Lang.t("প্রোফাইল তৈরি করুন"))
                        }
                    }
                }
            } else {
                profiles.forEach { profile ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .testTag("formfill_pick_${profile.id}")
                            .clickable {
                                onDismiss()
                                onFillProfile(profile)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_person),
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = profile.summaryLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = Lang.t("পূরণ"),
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
