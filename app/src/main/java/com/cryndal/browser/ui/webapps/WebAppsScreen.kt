/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.webapps

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import com.cryndal.browser.webapps.SavedWebApp
import com.cryndal.browser.webapps.WebAppManifestExtractor
import com.cryndal.browser.webapps.WebAppManifestInfo
import com.cryndal.browser.webapps.WebAppStore

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebAppsScreen(
    onLaunchWebApp: (SavedWebApp) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme

    LaunchedEffect(Unit) {
        WebAppStore.init(context)
    }

    val apps by WebAppStore.apps.collectAsStateWithLifecycle()
    var editingApp by remember { mutableStateOf<SavedWebApp?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.surface),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("webapps_back_button")
                    ) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = Lang.t("ফিরে যান"))
                    }
                },
                title = {
                    Column {
                        Text(
                            text = Lang.t("ওয়েব অ্যাপস"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${apps.size} ${Lang.t("সেভ করা")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            )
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
                    .padding(horizontal = 16.dp)
            ) {
                if (apps.isEmpty()) {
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
                                Icon(
                                    painterResource(R.drawable.ic_add_to_home),
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = Lang.t("কোনো ওয়েব অ্যাপ সংরক্ষিত নেই"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = Lang.t("যেকোনো ওয়েবসাইট থেকে মেনু → হোম স্ক্রিনে যোগ করুন ব্যবহার করে ওয়েব অ্যাপ ইনস্টল করুন।"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(apps, key = { it.id }) { app ->
                            val iconBmp = remember(app.name, app.themeColorHex) {
                                WebAppManifestExtractor.buildMonogramIcon(app.name, app.themeColorHex, 128)
                            }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = cs.surfaceContainer,
                                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onLaunchWebApp(app) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Image(
                                        bitmap = iconBmp.asImageBitmap(),
                                        contentDescription = app.name,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(app.scopeOrigin)
                                                append(" · ")
                                                append(if (app.standalone) Lang.t("স্ট্যান্ডঅ্যালোন") else Lang.t("ব্রাউজার ট্যাব"))
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = {
                                        val pinned = WebAppManifestExtractor.pinShortcutToHome(context, app)
                                        Toast.makeText(
                                            context,
                                            if (pinned) Lang.t("হোমে যোগ হয়েছে") else Lang.t("লঞ্চারে শর্টকাট পিন সমর্থিত নয়"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }) {
                                        Icon(
                                            painterResource(R.drawable.ic_add_to_home),
                                            contentDescription = Lang.t("হোমে পিন করুন"),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(onClick = { editingApp = app }) {
                                        Icon(
                                            painterResource(R.drawable.ic_edit),
                                            contentDescription = Lang.t("সম্পাদনা"),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(onClick = {
                                        WebAppStore.delete(context, app.id)
                                        Toast.makeText(context, Lang.t("মুছে ফেলা হয়েছে"), Toast.LENGTH_SHORT).show()
                                    }) {
                                        Icon(
                                            painterResource(R.drawable.ic_delete),
                                            contentDescription = Lang.t("মুছে ফেলুন"),
                                            tint = cs.error,
                                            modifier = Modifier.size(20.dp)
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

    editingApp?.let { app ->
        InstallWebAppDialog(
            initialName = app.name,
            url = app.startUrl,
            manifestInfo = WebAppManifestInfo(
                name = app.name,
                startUrl = app.startUrl,
                themeColor = app.themeColorHex,
                display = if (app.standalone) "standalone" else "browser",
                hasManifest = app.hasManifest
            ),
            favicon = null,
            isEditing = true,
            initialIconStyle = app.iconStyle,
            initialStandalone = app.standalone,
            onConfirm = { name, style, hex, standalone, _ ->
                WebAppStore.saveOrUpdate(
                    context,
                    app.copy(
                        name = name,
                        iconStyle = style,
                        themeColorHex = hex,
                        standalone = standalone
                    )
                )
                editingApp = null
                Toast.makeText(context, Lang.t("সেভ হয়েছে"), Toast.LENGTH_SHORT).show()
            },
            onDismiss = { editingApp = null }
        )
    }
}

@Composable
fun InstallWebAppDialog(
    initialName: String,
    url: String,
    manifestInfo: WebAppManifestInfo?,
    favicon: Bitmap?,
    isEditing: Boolean = false,
    initialIconStyle: String = SavedWebApp.ICON_MONOGRAM,
    initialStandalone: Boolean = true,
    onConfirm: (name: String, iconStyle: String, colorHex: String, standalone: Boolean, pinToLauncher: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var name by remember(initialName) { mutableStateOf(initialName.take(36)) }
    var iconStyle by remember(initialIconStyle) {
        mutableStateOf(
            if (initialIconStyle == SavedWebApp.ICON_FAVICON && favicon == null) SavedWebApp.ICON_MONOGRAM else initialIconStyle
        )
    }
    var colorHex by remember(manifestInfo?.themeColor) {
        mutableStateOf(
            WebAppManifestExtractor.normalizeHexColor(manifestInfo?.themeColor).ifEmpty { WebAppStore.PALETTE_HEX.first() }
        )
    }
    var standalone by remember(initialStandalone) { mutableStateOf(initialStandalone) }
    var pinToLauncher by remember { mutableStateOf(!isEditing) }

    val previewBmp = remember(name, colorHex, iconStyle, favicon) {
        when (iconStyle) {
            SavedWebApp.ICON_FAVICON -> favicon ?: WebAppManifestExtractor.buildMonogramIcon(name, colorHex, 128)
            else -> WebAppManifestExtractor.buildMonogramIcon(name, colorHex, 128)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEditing) Lang.t("ওয়েব অ্যাপ সম্পাদনা") else Lang.t("ওয়েব অ্যাপ ইনস্টল করুন"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (iconStyle == SavedWebApp.ICON_DEFAULT) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(cs.primaryContainer)
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_public),
                                contentDescription = null,
                                tint = cs.onPrimaryContainer
                            )
                        }
                    } else {
                        Image(
                            bitmap = previewBmp.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = url,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (manifestInfo?.hasManifest == true) {
                            Text(
                                text = Lang.t("PWA ম্যানিফেস্ট পাওয়া গেছে"),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(36) },
                    label = { Text(Lang.t("অ্যাপের নাম")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("webapp_name_input")
                )

                Text(Lang.t("আইকন স্টাইল"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = iconStyle == SavedWebApp.ICON_MONOGRAM,
                        onClick = { iconStyle = SavedWebApp.ICON_MONOGRAM },
                        label = { Text(Lang.t("অক্ষর")) },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                    if (favicon != null) {
                        FilterChip(
                            selected = iconStyle == SavedWebApp.ICON_FAVICON,
                            onClick = { iconStyle = SavedWebApp.ICON_FAVICON },
                            label = { Text(Lang.t("সাইট আইকন")) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                    FilterChip(
                        selected = iconStyle == SavedWebApp.ICON_DEFAULT,
                        onClick = { iconStyle = SavedWebApp.ICON_DEFAULT },
                        label = { Text("Cryndal") },
                        modifier = Modifier.minimumInteractiveComponentSize()
                    )
                }

                if (iconStyle == SavedWebApp.ICON_MONOGRAM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WebAppStore.PALETTE_HEX.forEach { hex ->
                            val parsedColor = remember(hex) {
                                Color(android.graphics.Color.parseColor(hex))
                            }
                            val active = colorHex.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(parsedColor)
                                    .border(
                                        width = if (active) 2.5.dp else 1.dp,
                                        color = if (active) cs.onSurface else cs.outlineVariant,
                                        shape = CircleShape
                                    )
                                    .clickable { colorHex = hex }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(Lang.t("স্ট্যান্ডঅ্যালোন ভিউ"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            Lang.t("URL বার ছাড়া অ্যাপের মতো খুলবে"),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                    Switch(checked = standalone, onCheckedChange = { standalone = it })
                }

                if (!isEditing) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(Lang.t("হোম স্ক্রিনে শর্টকাট পিন করুন"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = pinToLauncher, onCheckedChange = { pinToLauncher = it })
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name.trim(), iconStyle, colorHex, standalone, pinToLauncher) },
                enabled = name.trim().isNotEmpty(),
                modifier = Modifier.testTag("webapp_confirm_button")
            ) {
                Text(if (isEditing) Lang.t("সেভ করুন") else Lang.t("ইনস্টল"))
            }
        }
    )
}
