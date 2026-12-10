/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.profile

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.security.Backup
import com.cryndal.browser.security.Creds
import java.io.FileOutputStream
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onOpenPasswords: () -> Unit,
    onProfileUpdated: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { PrefsStore.prefs(context) }
    var name by remember {
        mutableStateOf(
            prefs.getString("profile.name", "").orEmpty()
                .ifEmpty { prefs.getString("profile_name", "").orEmpty() }
        )
    }
    var credCount by remember { mutableIntStateOf(Creds.count(context)) }
    val avatarFile = remember { Backup.avatarFile(context) }
    var avatarBitmap by remember {
        mutableStateOf(
            Backup.existingAvatarFile(context)?.let { BitmapFactory.decodeFile(it.absolutePath) }
        )
    }

    var pendingPassphraseMode by remember { mutableStateOf<String?>(null) } // "save" or "restore"
    var pendingBackupUri by remember { mutableStateOf<Uri?>(null) }
    var backupPass by remember { mutableStateOf("") }

    val pickMedia = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            @Suppress("DEPRECATION")
            val raw = if (Build.VERSION.SDK_INT >= 28) {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }
            if (raw != null) {
                val side = min(raw.width, raw.height)
                val x = (raw.width - side) / 2
                val y = (raw.height - side) / 2
                val cropped = Bitmap.createBitmap(raw, x, y, side, side)
                val scaled = if (side > 512) Bitmap.createScaledBitmap(cropped, 512, 512, true) else cropped
                FileOutputStream(avatarFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                avatarBitmap = scaled
                onProfileUpdated()
            }
        } catch (_: Exception) {
            Toast.makeText(context, Lang.t("ফাইলটি পড়া যায়নি"), Toast.LENGTH_SHORT).show()
        }
    }

    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            pendingBackupUri = uri
            backupPass = ""
            pendingPassphraseMode = "save"
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingBackupUri = uri
            backupPass = ""
            pendingPassphraseMode = "restore"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(Lang.t("প্রোফাইল")) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("profile_back_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(112.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable {
                            pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        .testTag("profile_avatar_box"),
                    contentAlignment = Alignment.Center
                ) {
                    val bm = avatarBitmap
                    if (bm != null) {
                        Image(
                            bitmap = bm.asImageBitmap(),
                            contentDescription = stringResource(R.string.cd_avatar),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (name.trim().isNotEmpty()) {
                        Text(
                            text = name.trim().take(1).uppercase(),
                            fontSize = 40.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_person),
                            contentDescription = stringResource(R.string.cd_avatar),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(52.dp)
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.testTag("profile_change_photo_button")
                    ) {
                        Icon(painterResource(R.drawable.ic_camera), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(Lang.t("ছবি বদলান"))
                    }
                    if (avatarBitmap != null) {
                        OutlinedButton(
                            onClick = {
                                if (avatarFile.exists()) avatarFile.delete()
                                Backup.existingAvatarFile(context)?.delete()
                                avatarBitmap = null
                                onProfileUpdated()
                            },
                            modifier = Modifier.testTag("profile_remove_photo_button")
                        ) {
                            Icon(painterResource(R.drawable.ic_delete), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(Lang.t("ছবি সরান"))
                        }
                    }
                }

                Spacer(Modifier.height(22.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(Lang.t("আপনার নাম")) },
                    placeholder = { Text(Lang.t("অতিথি")) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_name_input")
                )

                Spacer(Modifier.height(8.dp))

                Text(
                    text = Lang.t("শুধু এই ফোনে সংরক্ষিত"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(18.dp))

                Button(
                    onClick = {
                        prefs.edit().putString("profile.name", name.trim()).remove("profile_name").apply()
                        onProfileUpdated()
                        Toast.makeText(context, Lang.t("সেভ হয়েছে"), Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("profile_save_button")
                ) {
                    Text(Lang.t("সেভ করুন"))
                }

                Spacer(Modifier.height(24.dp))

                // Passwords & Security Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenPasswords() }
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .testTag("profile_passwords_item"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_key),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = Lang.t("সংরক্ষিত পাসওয়ার্ড"),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$credCount ${Lang.t("সংরক্ষিত")} · ${Lang.t("ফোনের লক দিয়ে যাচাই করুন")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Backup & Restore Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    prefs.edit().putString("profile.name", name.trim()).remove("profile_name").apply()
                                    createBackupLauncher.launch("cryndal-backup.cryndal")
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("profile_backup_item"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_backup),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = Lang.t("সব কিছু ব্যাকআপ নিন"),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = Lang.t("প্রোফাইল নাম, ছবি, পাসওয়ার্ড, বুকমার্ক ও ইতিহাস"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(start = 70.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openBackupLauncher.launch(arrayOf("*/*")) }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("profile_restore_item"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_restore),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = Lang.t("ব্যাকআপ ফিরিয়ে আনুন"),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = Lang.t("প্রোফাইল ও ব্রাউজারের সব তথ্য ফিরিয়ে আনুন"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    val mode = pendingPassphraseMode
    val uri = pendingBackupUri
    if (mode != null && uri != null) {
        AlertDialog(
            onDismissRequest = { pendingPassphraseMode = null },
            title = { Text(if (mode == "save") Lang.t("সব কিছু ব্যাকআপ নিন") else Lang.t("ব্যাকআপ ফিরিয়ে আনুন")) },
            text = {
                Column {
                    Text(
                        text = Lang.t("ব্যাকআপ ফাইলে প্রোফাইল নাম ও ছবি, সেটিংস, বুকমার্ক, ইতিহাস আর পাসওয়ার্ড সব থাকে, পাসফ্রেজ দিয়ে এনক্রিপ্ট করা।"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = backupPass,
                        onValueChange = { backupPass = it },
                        label = { Text(Lang.t("পাসফ্রেজ (কমপক্ষে ৪ অক্ষর)")) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (backupPass.length < 4) {
                            Toast.makeText(context, Lang.t("কমপক্ষে ৪ অক্ষর লিখুন"), Toast.LENGTH_SHORT).show()
                            return@TextButton
                        }
                        if (mode == "save") {
                            val ok = try {
                                context.contentResolver.openOutputStream(uri)?.use { out ->
                                    Backup.save(context, out, backupPass)
                                    true
                                } ?: false
                            } catch (_: Exception) {
                                false
                            }
                            Toast.makeText(
                                context,
                                if (ok) Lang.t("ব্যাকআপ সেভ হয়েছে") else Lang.t("ব্যাকআপ করা যায়নি"),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            val counts = try {
                                context.contentResolver.openInputStream(uri)?.use { input ->
                                    Backup.restore(context, input, backupPass)
                                }
                            } catch (_: Exception) {
                                null
                            }
                            if (counts != null) {
                                name = prefs.getString("profile.name", "").orEmpty()
                                    .ifEmpty { prefs.getString("profile_name", "").orEmpty() }
                                avatarBitmap = Backup.existingAvatarFile(context)?.let {
                                    BitmapFactory.decodeFile(it.absolutePath)
                                }
                                credCount = Creds.count(context)
                                onProfileUpdated()
                                val credsN = counts.getOrElse(0) { 0 }
                                val bmsN = counts.getOrElse(1) { 0 }
                                Toast.makeText(
                                    context,
                                    "${Lang.t("ব্যাকআপ ফিরিয়ে আনা হয়েছে")} ($credsN creds, $bmsN bookmarks)",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                Toast.makeText(context, Lang.t("পাসফ্রেজ ভুল বা ফাইলটি পড়া যায়নি"), Toast.LENGTH_SHORT).show()
                            }
                        }
                        pendingPassphraseMode = null
                    }
                ) {
                    Text(if (mode == "save") Lang.t("ব্যাকআপ নিন") else Lang.t("ফিরিয়ে আনুন"))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPassphraseMode = null }) { Text(Lang.t("বাতিল")) }
            }
        )
    }
}
