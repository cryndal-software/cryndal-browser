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
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cryndal.browser.BuildConfig
import com.cryndal.browser.R
import com.cryndal.browser.core.AdBlock
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.Langs
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.core.QrHelper
import com.cryndal.browser.media.Downloader
import com.cryndal.browser.media.MediaCandidate
import com.cryndal.browser.media.MediaFinder
import com.cryndal.browser.media.Updater
import com.cryndal.browser.security.Creds
import com.cryndal.browser.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SslWarningDialog(
    warning: PendingSslWarning,
    onBack: () -> Unit,
    onProceed: () -> Unit = {}
) {
    AlertDialog(
        onDismissRequest = onBack,
        title = { Text(Lang.t("সতর্কতা — সাইটের নিরাপত্তা শংসাপত্র ঠিক নেই")) },
        text = {
            Text(
                "${warning.url}\n\n${Lang.t("রাউটার বা নিজস্ব লোকাল নেটওয়ার্ক হলে চালিয়ে যেতে পারেন। অন্যথায় ফিরে যাওয়া নিরাপদ।")}",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(onClick = onBack, modifier = Modifier.testTag("ssl_back_button")) {
                Text(Lang.t("ফিরে যান (নিরাপদ)"))
            }
        },
        dismissButton = {
            TextButton(onClick = onProceed, modifier = Modifier.testTag("ssl_proceed_button")) {
                Text(Lang.t("অনিরাপদভাবে এগিয়ে যান"))
            }
        }
    )
}

@Composable
fun HttpWarningDialog(
    warning: PendingHttpWarning,
    onContinue: (rememberHost: Boolean) -> Unit,
    onCancel: () -> Unit
) {
    var rememberHost by remember(warning.host) { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onCancel,
        icon = {
            Icon(
                painter = painterResource(R.drawable.ic_info),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = Lang.t("অনিরাপদ HTTP সংযোগ"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = warning.host.ifBlank { warning.url },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = Lang.t(
                        if (warning.isFallback) {
                            "এই সাইটে HTTPS কাজ করছে না। সাধারণ HTTP দিয়ে খুলতে চাইলে চালিয়ে যান (এনক্রিপ্টেড নয়)।"
                        } else {
                            "এই সাইটটি HTTPS ছাড়া সাধারণ HTTP ব্যবহার করছে। নেটওয়ার্কে থাকা অন্য কেউ আপনার তথ্য দেখতে পারে। চালিয়ে যেতে চান?"
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { rememberHost = !rememberHost }
                ) {
                    Checkbox(
                        checked = rememberHost,
                        onCheckedChange = { rememberHost = it },
                        modifier = Modifier.testTag("http_warning_remember")
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = Lang.t("এই সাইটের জন্য আর সতর্ক করবেন না"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onContinue(rememberHost) },
                modifier = Modifier.testTag("http_warning_continue_button")
            ) {
                Text(Lang.t("এগিয়ে যান"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("http_warning_cancel_button")
            ) {
                Text(Lang.t("ফিরে যান"))
            }
        }
    )
}

@Composable
fun CryndalShieldWarningDialog(
    verdict: com.cryndal.browser.security.ShieldVerdict,
    onGoBack: () -> Unit,
    onContinue: (rememberHost: Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var rememberHost by remember(verdict.host) { mutableStateOf(false) }
    val isHigh = verdict.level == com.cryndal.browser.security.ShieldRiskLevel.HIGH

    AlertDialog(
        onDismissRequest = onGoBack,
        icon = {
            Icon(
                painter = painterResource(R.drawable.ic_shield),
                contentDescription = null,
                tint = if (isHigh) cs.error else cs.tertiary
            )
        },
        title = {
            Text(
                text = if (isHigh) {
                    Lang.t("Cryndal Shield — ঝুঁকিপূর্ণ সাইট")
                } else {
                    Lang.t("Cryndal Shield — সতর্কতা")
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = verdict.unicodeHost.ifBlank { verdict.host },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isHigh) cs.error else cs.onSurface
                )
                if (verdict.host != verdict.unicodeHost && verdict.host.isNotBlank()) {
                    Text(
                        text = "Punycode: ${verdict.host}",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant
                    )
                }
                verdict.reasons.forEach { reason ->
                    Text(
                        text = "• ${com.cryndal.browser.security.CryndalShield.formatRiskReason(reason, verdict.matchedBrand)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                }
                Text(
                    text = Lang.t("HTTPS থাকা মানেই কোনো সাইট সম্পূর্ণ নিরাপদ নয়। যাচাই না করে পাসওয়ার্ড বা ব্যক্তিগত তথ্য দেবেন না।"),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { rememberHost = !rememberHost }
                ) {
                    Checkbox(
                        checked = rememberHost,
                        onCheckedChange = { rememberHost = it },
                        modifier = Modifier.testTag("shield_warning_remember")
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = Lang.t("এই সাইটের জন্য আর সতর্ক করবেন না"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        dismissButton = {
            Button(
                onClick = onGoBack,
                modifier = Modifier.testTag("shield_warning_back_button")
            ) {
                Text(Lang.t("ফিরে যান"))
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onContinue(rememberHost) },
                modifier = Modifier.testTag("shield_warning_continue_button")
            ) {
                Text(Lang.t("ঝুঁকি জেনে এগিয়ে যান"), color = cs.error)
            }
        }
    )
}

@Composable
fun HttpAuthDialog(
    prompt: HttpAuthPrompt,
    onSubmit: (String, String, Boolean) -> Unit,
    onCancel: () -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var rememberCreds by remember { mutableStateOf(true) }
    var passwordVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onCancel,
        icon = {
            Icon(
                painter = painterResource(R.drawable.ic_lock),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = Lang.t("লগইন প্রয়োজন (Authentication)"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "${prompt.host}${if (prompt.realm.isNotEmpty()) " • ${prompt.realm}" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(Lang.t("ইউজারনেম (Username)")) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("http_auth_username")
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(Lang.t("পাসওয়ার্ড (Password)")) },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                painter = painterResource(if (passwordVisible) R.drawable.ic_visibility else R.drawable.ic_visibility_off),
                                contentDescription = if (passwordVisible) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("http_auth_password")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { rememberCreds = !rememberCreds }
                ) {
                    Checkbox(
                        checked = rememberCreds,
                        onCheckedChange = { rememberCreds = it },
                        modifier = Modifier.testTag("http_auth_remember")
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = Lang.t("পাসওয়ার্ড মনে রাখুন"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(username, password, rememberCreds) },
                modifier = Modifier.testTag("http_auth_submit_button")
            ) {
                Text(Lang.t("লগইন করুন"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("http_auth_cancel_button")
            ) {
                Text(Lang.t("বাতিল"))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkContextSheet(
    data: LinkSheetData,
    onOpenNewTab: (String, Boolean) -> Unit,
    onDownload: (String) -> Unit,
    onShare: (String) -> Unit,
    onDismiss: () -> Unit,
    onPreviewLink: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = data.link,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
            )
            if (onPreviewLink != null && (data.link.startsWith("http://") || data.link.startsWith("https://"))) {
                SheetAction(Lang.t("লিংক প্রিভিউ")) {
                    onDismiss()
                    onPreviewLink(data.link)
                }
            }
            SheetAction(Lang.t("নতুন ট্যাবে খুলুন")) {
                onDismiss()
                onOpenNewTab(data.link, false)
            }
            SheetAction(Lang.t("ব্যক্তিগত ট্যাবে খুলুন")) {
                onDismiss()
                onOpenNewTab(data.link, true)
            }
            SheetAction(Lang.t("ডাউনলোড করুন")) {
                onDismiss()
                onDownload(data.link)
            }
            SheetAction(Lang.t("লিংক কপি করুন")) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText("url", data.link))
                Toast.makeText(context, Lang.t("কপি হয়েছে"), Toast.LENGTH_SHORT).show()
                onDismiss()
            }
            SheetAction(Lang.t("লিংক শেয়ার")) {
                onDismiss()
                onShare(data.link)
            }
        }
    }
}

@Composable
private fun SheetAction(label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )
    }
}

private enum class MediaPickerSection { VIDEO, PHOTO, AUDIO, FILE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaPickerSheet(
    pageUrl: String,
    items: List<MediaCandidate>,
    onDownload: (MediaCandidate) -> Unit,
    onPlay: (MediaCandidate) -> Unit,
    onRescan: () -> Unit,
    onDismiss: () -> Unit,
    isIncognito: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pageHost = remember(pageUrl) {
        try { Uri.parse(pageUrl).host.orEmpty() } catch (_: Exception) { "" }
    }

    val videos = remember(items) {
        items.filter {
            val k = MediaFinder.normalizeKind(it.kind, it.url)
            k == "video" || k == "stream"
        }
    }
    val photos = remember(items) {
        items.filter { MediaFinder.normalizeKind(it.kind, it.url) == "photo" }
    }
    val audios = remember(items) {
        items.filter { MediaFinder.normalizeKind(it.kind, it.url) == "audio" }
    }
    val files = remember(items) {
        items.filter { MediaFinder.normalizeKind(it.kind, it.url) == "file" }
    }

    var selectedSection by remember(pageUrl) {
        mutableStateOf(
            when {
                videos.isNotEmpty() -> MediaPickerSection.VIDEO
                photos.isNotEmpty() -> MediaPickerSection.PHOTO
                audios.isNotEmpty() -> MediaPickerSection.AUDIO
                files.isNotEmpty() -> MediaPickerSection.FILE
                else -> MediaPickerSection.VIDEO
            }
        )
    }
    var userPickedSection by remember(pageUrl) { mutableStateOf(false) }
    var queuedUrls by remember(pageUrl) { mutableStateOf(setOf<String>()) }
    var viewerIndex by remember(pageUrl) { mutableStateOf<Int?>(null) }
    var activeAudioUrl by remember(pageUrl) { mutableStateOf<String?>(null) }
    var activeAudioIndex by remember(pageUrl) { mutableStateOf<Int?>(null) }
    var isAudioPlaying by remember(pageUrl) { mutableStateOf(false) }
    var audioToggleSignal by remember(pageUrl) { mutableIntStateOf(0) }

    LaunchedEffect(items) {
        if (!userPickedSection) {
            val currentEmpty = when (selectedSection) {
                MediaPickerSection.VIDEO -> videos.isEmpty()
                MediaPickerSection.PHOTO -> photos.isEmpty()
                MediaPickerSection.AUDIO -> audios.isEmpty()
                MediaPickerSection.FILE -> files.isEmpty()
            }
            if (currentEmpty) {
                selectedSection = when {
                    videos.isNotEmpty() -> MediaPickerSection.VIDEO
                    photos.isNotEmpty() -> MediaPickerSection.PHOTO
                    audios.isNotEmpty() -> MediaPickerSection.AUDIO
                    files.isNotEmpty() -> MediaPickerSection.FILE
                    else -> selectedSection
                }
            }
        }
    }

    LaunchedEffect(photos) {
        viewerIndex?.let { idx ->
            viewerIndex = if (photos.isEmpty()) null else idx.coerceIn(0, photos.lastIndex)
        }
    }

    LaunchedEffect(audios) {
        val prevIdx = activeAudioIndex
        if (prevIdx != null) {
            val matchedByUrl = activeAudioUrl?.let { targetUrl ->
                audios.indexOfFirst { it.url == targetUrl }.takeIf { it >= 0 }
            }
            if (matchedByUrl != null) {
                activeAudioIndex = matchedByUrl
            } else if (audios.isEmpty()) {
                activeAudioIndex = null
                activeAudioUrl = null
                isAudioPlaying = false
            } else {
                val clamped = prevIdx.coerceIn(0, audios.lastIndex)
                activeAudioIndex = clamped
                activeAudioUrl = audios[clamped].url
            }
        }
    }

    fun selectAudioIndex(idx: Int) {
        val safe = idx.coerceIn(0, audios.lastIndex.coerceAtLeast(0))
        activeAudioIndex = safe
        activeAudioUrl = audios.getOrNull(safe)?.url
    }

    fun triggerDownload(item: MediaCandidate) {
        queuedUrls = queuedUrls + item.url
        onDownload(item)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_download),
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = Lang.t("ওয়েবসাইট মিডিয়া"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (pageHost.isNotEmpty()) {
                        Text(
                            text = pageHost,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = onRescan,
                    modifier = Modifier.testTag("media_rescan_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh),
                        contentDescription = Lang.t("পুনরায় খুঁজুন"),
                        tint = cs.primary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("media_close_button")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = Lang.t("বন্ধ করুন")
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // Dedicated Video / Photo / Audio section switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MediaSectionTabPill(
                    selected = selectedSection == MediaPickerSection.VIDEO,
                    iconRes = R.drawable.ic_play_circle,
                    label = Lang.t("ভিডিও"),
                    count = videos.size,
                    tag = "media_tab_video",
                    onClick = {
                        userPickedSection = true
                        selectedSection = MediaPickerSection.VIDEO
                    }
                )
                MediaSectionTabPill(
                    selected = selectedSection == MediaPickerSection.PHOTO,
                    iconRes = R.drawable.ic_image,
                    label = Lang.t("ছবি"),
                    count = photos.size,
                    tag = "media_tab_photo",
                    onClick = {
                        userPickedSection = true
                        selectedSection = MediaPickerSection.PHOTO
                    }
                )
                MediaSectionTabPill(
                    selected = selectedSection == MediaPickerSection.AUDIO,
                    iconRes = R.drawable.ic_audiotrack,
                    label = Lang.t("অডিও"),
                    count = audios.size,
                    tag = "media_tab_audio",
                    onClick = {
                        userPickedSection = true
                        selectedSection = MediaPickerSection.AUDIO
                    }
                )
                if (files.isNotEmpty()) {
                    MediaSectionTabPill(
                        selected = selectedSection == MediaPickerSection.FILE,
                        iconRes = R.drawable.ic_attach_file,
                        label = Lang.t("ফাইল"),
                        count = files.size,
                        tag = "media_tab_file",
                        onClick = {
                            userPickedSection = true
                            selectedSection = MediaPickerSection.FILE
                        }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            when (selectedSection) {
                MediaPickerSection.VIDEO -> {
                    if (videos.isEmpty()) {
                        MediaSectionEmptyState(
                            iconRes = R.drawable.ic_play_circle,
                            title = Lang.t("কোনো ভিডিও পাওয়া যায়নি"),
                            subtitle = Lang.t("পেজ স্ক্রল করুন বা মিডিয়া চালু করে রিফ্রেশ চাপুন।"),
                            onRescan = onRescan
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 380.dp)
                                .blockSheetDismissOnScroll(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(videos, key = { it.url }) { m ->
                                MediaAudioVideoCard(
                                    item = m,
                                    kind = MediaFinder.normalizeKind(m.kind, m.url),
                                    isQueued = m.url in queuedUrls,
                                    canPlay = true,
                                    onPlay = { onPlay(m) },
                                    onDownload = { triggerDownload(m) }
                                )
                            }
                        }
                    }
                }

                MediaPickerSection.PHOTO -> {
                    if (photos.isEmpty()) {
                        MediaSectionEmptyState(
                            iconRes = R.drawable.ic_image,
                            title = Lang.t("কোনো ছবি পাওয়া যায়নি"),
                            subtitle = Lang.t("পেজ স্ক্রল করুন বা মিডিয়া চালু করে রিফ্রেশ চাপুন।"),
                            onRescan = onRescan
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 200.dp, max = 400.dp)
                                .blockSheetDismissOnScroll(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            gridItemsIndexed(photos, key = { idx, item -> "${item.url}_$idx" }) { idx, m ->
                                MediaPhotoCard(
                                    item = m,
                                    referer = pageUrl,
                                    isQueued = m.url in queuedUrls,
                                    isIncognito = isIncognito,
                                    onView = { viewerIndex = idx },
                                    onDownload = { triggerDownload(m) }
                                )
                            }
                        }
                    }
                }

                MediaPickerSection.AUDIO -> {
                    if (audios.isEmpty()) {
                        MediaSectionEmptyState(
                            iconRes = R.drawable.ic_audiotrack,
                            title = Lang.t("কোনো অডিও পাওয়া যায়নি"),
                            subtitle = Lang.t("পেজ স্ক্রল করুন বা মিডিয়া চালু করে রিফ্রেশ চাপুন।"),
                            onRescan = onRescan
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 320.dp)
                                .blockSheetDismissOnScroll(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(audios, key = { idx, item -> "${item.url}_$idx" }) { idx, m ->
                                val isSelected = activeAudioIndex == idx
                                MediaAudioVideoCard(
                                    item = m,
                                    kind = "audio",
                                    isQueued = m.url in queuedUrls,
                                    canPlay = true,
                                    isActiveTrack = isSelected,
                                    isPlayingNow = isSelected && isAudioPlaying,
                                    onRowClick = {
                                        if (isSelected) {
                                            audioToggleSignal++
                                        } else {
                                            selectAudioIndex(idx)
                                        }
                                    },
                                    onPlay = {
                                        if (isSelected) {
                                            audioToggleSignal++
                                        } else {
                                            selectAudioIndex(idx)
                                        }
                                    },
                                    onDownload = { triggerDownload(m) }
                                )
                            }
                        }
                    }
                }

                MediaPickerSection.FILE -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 380.dp)
                            .blockSheetDismissOnScroll(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(files, key = { it.url }) { m ->
                            MediaAudioVideoCard(
                                item = m,
                                kind = "file",
                                isQueued = m.url in queuedUrls,
                                canPlay = false,
                                onPlay = {},
                                onDownload = { triggerDownload(m) }
                            )
                        }
                    }
                }
            }

            val currentAudioIdx = activeAudioIndex
            if (currentAudioIdx != null && audios.isNotEmpty()) {
                val safeIdx = currentAudioIdx.coerceIn(0, audios.lastIndex)
                val currentAudio = audios[safeIdx]
                Spacer(Modifier.height(10.dp))
                MediaInlineAudioPlayer(
                    audios = audios,
                    activeIndex = safeIdx,
                    togglePlayPauseSignal = audioToggleSignal,
                    pageUrl = pageUrl,
                    isIncognito = isIncognito,
                    isQueued = currentAudio.url in queuedUrls,
                    onSelectIndex = { nextIdx -> selectAudioIndex(nextIdx) },
                    onPlayingStateChange = { playing -> isAudioPlaying = playing },
                    onOpenFullPlayer = { audio ->
                        activeAudioIndex = null
                        activeAudioUrl = null
                        onPlay(audio)
                    },
                    onDownload = { audio -> triggerDownload(audio) },
                    onClose = {
                        activeAudioIndex = null
                        activeAudioUrl = null
                        isAudioPlaying = false
                    }
                )
            }
        }
    }

    viewerIndex?.let { startIdx ->
        if (photos.isNotEmpty()) {
            MediaImageViewerDialog(
                photos = photos,
                initialIndex = startIdx,
                pageUrl = pageUrl,
                queuedUrls = queuedUrls,
                isIncognito = isIncognito,
                onDownload = { photo -> triggerDownload(photo) },
                onDismiss = { viewerIndex = null }
            )
        }
    }
}

@Composable
private fun MediaSectionTabPill(
    selected: Boolean,
    @DrawableRes iconRes: Int,
    label: String,
    count: Int,
    tag: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) cs.primaryContainer else cs.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) cs.primary.copy(alpha = 0.55f) else cs.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .testTag(tag)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) cs.onPrimaryContainer else cs.onSurface
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (selected) cs.primary else cs.surfaceContainerHigh
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun MediaAudioVideoCard(
    item: MediaCandidate,
    kind: String,
    isQueued: Boolean,
    canPlay: Boolean,
    isActiveTrack: Boolean = false,
    isPlayingNow: Boolean = false,
    onRowClick: (() -> Unit)? = null,
    onPlay: () -> Unit,
    onDownload: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val label = MediaFinder.titleFor(kind, item.label)
    val host = remember(item.url) {
        try { Uri.parse(item.url).host.orEmpty() } catch (_: Exception) { "" }
    }
    val badge = remember(item.url, kind) { MediaFinder.badgeFor(item.url, kind) }
    val sub = remember(host, item.sizeText) {
        buildString {
            if (host.isNotEmpty()) append(host)
            if (item.sizeText.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append(item.sizeText)
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (isActiveTrack) cs.primaryContainer.copy(alpha = 0.42f) else cs.surfaceContainer,
        border = BorderStroke(
            width = if (isActiveTrack) 1.5.dp else 1.dp,
            color = if (isActiveTrack) cs.primary.copy(alpha = 0.7f) else cs.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onRowClick ?: onDownload)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = when (kind) {
                    "audio" -> if (isActiveTrack) cs.primary else cs.tertiaryContainer
                    "file" -> cs.secondaryContainer
                    else -> cs.primaryContainer
                },
                modifier = Modifier.size(width = 48.dp, height = 40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = when (kind) {
                            "audio" -> if (isActiveTrack) cs.onPrimary else cs.onTertiaryContainer
                            "file" -> cs.onSecondaryContainer
                            else -> cs.onPrimaryContainer
                        },
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (sub.isNotEmpty()) {
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (canPlay) {
                IconButton(onClick = onPlay) {
                    Icon(
                        painter = painterResource(if (isPlayingNow) R.drawable.ic_pause else R.drawable.ic_play_arrow),
                        contentDescription = Lang.t(if (isPlayingNow) "বিরতি" else "প্লে"),
                        tint = cs.primary
                    )
                }
            }
            IconButton(
                onClick = onDownload,
                modifier = Modifier.testTag("media_item_download")
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isQueued) cs.secondaryContainer else cs.primaryContainer,
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(if (isQueued) R.drawable.ic_check else R.drawable.ic_download),
                            contentDescription = Lang.t("ডাউনলোড"),
                            tint = if (isQueued) cs.onSecondaryContainer else cs.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaPhotoCard(
    item: MediaCandidate,
    referer: String,
    isQueued: Boolean,
    isIncognito: Boolean = false,
    onView: () -> Unit,
    onDownload: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val label = MediaFinder.titleFor("photo", item.label)
    val badge = remember(item.url) { MediaFinder.badgeFor(item.url, "photo") }
    val thumb by produceState<Bitmap?>(
        initialValue = if (isIncognito) null else MediaImageCache.thumbCache.get(item.url),
        key1 = item.url,
        key2 = isIncognito
    ) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                loadMediaImageBitmap(item.url, referer, isIncognito, maxDim = 360)?.also { bmp ->
                    if (!isIncognito) MediaImageCache.thumbCache.put(item.url, bmp)
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onView)
            .testTag("media_photo_card")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .background(cs.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumb
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_image),
                        contentDescription = null,
                        tint = cs.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(30.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_fullscreen),
                            contentDescription = Lang.t("ছবি দেখুন"),
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDownload,
                    modifier = Modifier.testTag("media_photo_download")
                ) {
                    Icon(
                        painter = painterResource(if (isQueued) R.drawable.ic_check else R.drawable.ic_download),
                        contentDescription = Lang.t("ডাউনলোড"),
                        tint = if (isQueued) cs.secondary else cs.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

internal fun loadMediaImageBitmap(
    url: String,
    referer: String,
    isIncognito: Boolean = false,
    maxDim: Int = 360
): Bitmap? {
    var cn: HttpURLConnection? = null
    return try {
        var currentUrl = url
        val initialOrigin = Creds.originOf(url)
        var bytes: ByteArray? = null
        for (hop in 0..5) {
            val parsed = URL(currentUrl)
            val proto = parsed.protocol.lowercase(Locale.US)
            if (proto != "http" && proto != "https") return null
            val sameOrigin = initialOrigin != null && Creds.originOf(currentUrl) == initialOrigin
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 7000
                readTimeout = 10000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
                )
                if (!isIncognito && sameOrigin) {
                    val cookie = try { CookieManager.getInstance().getCookie(currentUrl) } catch (_: Exception) { null }
                    if (!cookie.isNullOrEmpty()) setRequestProperty("Cookie", cookie)
                }
                if (hop == 0 && referer.isNotEmpty()) setRequestProperty("Referer", referer)
                setRequestProperty("Accept", "image/*,*/*;q=0.8")
            }
            cn = conn
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                cn = null
                if (loc.isNullOrBlank()) return null
                val nextParsed = URL(parsed, loc)
                val nextProto = nextParsed.protocol.lowercase(Locale.US)
                if (nextProto != "http" && nextProto != "https") return null
                if (proto == "https" && nextProto == "http") return null
                currentUrl = nextParsed.toString()
                continue
            }
            if (code !in 200..299) return null
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            val maxBytes = 12 * 1024 * 1024
            var total = 0
            conn.inputStream.use { stream ->
                while (total <= maxBytes) {
                    val n = stream.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) return null
                    out.write(buf, 0, n)
                }
            }
            bytes = out.toByteArray()
            break
        }
        val data = bytes ?: return null
        if (data.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        var sample = 1
        val largest = maxOf(bounds.outWidth, bounds.outHeight)
        while (largest / sample > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(data, 0, data.size, opts)
    } catch (_: Exception) {
        null
    } finally {
        try { cn?.disconnect() } catch (_: Exception) {}
    }
}

@Composable
private fun MediaSectionEmptyState(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    onRescan: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainer,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = cs.primaryContainer.copy(alpha = 0.6f),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            FilledTonalButton(onClick = onRescan) {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(Lang.t("পুনরায় খুঁজুন"))
            }
        }
    }
}

@Composable
fun MediaPickerDialog(
    title: String,
    items: List<MediaCandidate>,
    onSelect: (MediaCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items) { m ->
                    val label = MediaFinder.titleFor(m.kind, m.label).take(46)
                    val host = try { Uri.parse(m.url).host.orEmpty() } catch (_: Exception) { "" }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(m) }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            val sub = buildString {
                                if (host.isNotEmpty()) append(host)
                                if (m.sizeText.isNotEmpty()) {
                                    if (isNotEmpty()) append(" · ")
                                    append(m.sizeText)
                                }
                            }
                            if (sub.isNotEmpty()) {
                                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        }
    )
}

@Composable
fun TubePickerDialog(
    data: TubePickerData,
    tubeInstalled: Boolean,
    installPhase: TubeInstallPhase,
    onHelperApp: () -> Unit,
    onRetryInstall: () -> Unit,
    onInstallApk: (String) -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val isBusy = installPhase is TubeInstallPhase.Fetching ||
        installPhase is TubeInstallPhase.Downloading

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        icon = {
            Icon(
                painter = painterResource(R.drawable.ic_download),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(Lang.t("ক্রিন্ডাল টিউব")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (installPhase) {
                    TubeInstallPhase.Idle -> {
                        Text(
                            text = Lang.t("ইউটিউব ভিডিও ডাউনলোড করতে ক্রিন্ডাল টিউব অ্যাপ লাগবে। ইনস্টল করার পর ডাউনলোড বাটনে চাপলেই পপআপ চালু হবে।"),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (data.fileName.isNotBlank()) {
                            Text(
                                text = data.fileName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    TubeInstallPhase.Fetching -> {
                        Text(
                            text = Lang.t("সর্বশেষ সংস্করণ খোঁজা হচ্ছে…"),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tube_install_progress")
                        )
                    }

                    is TubeInstallPhase.Downloading -> {
                        val hasTotal = installPhase.totalBytes > 0L
                        val fraction = if (hasTotal) {
                            (installPhase.downloadedBytes.toFloat() / installPhase.totalBytes.toFloat())
                                .coerceIn(0f, 1f)
                        } else 0f
                        val percent = (fraction * 100f).toInt()
                        val versionLabel = if (installPhase.version.isNotBlank()) {
                            "Cryndal Tube v${installPhase.version}"
                        } else {
                            Lang.t("ক্রিন্ডাল টিউব")
                        }
                        Text(
                            text = "${Lang.t("ডাউনলোড হচ্ছে…")} ($versionLabel)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        if (hasTotal) {
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tube_install_progress")
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("tube_install_progress")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (hasTotal) {
                                    "${formatMegabytes(installPhase.downloadedBytes)} / ${formatMegabytes(installPhase.totalBytes)}"
                                } else {
                                    formatMegabytes(installPhase.downloadedBytes)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (hasTotal) {
                                Text(
                                    text = "$percent%",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    is TubeInstallPhase.ReadyToInstall -> {
                        Text(
                            text = Lang.t("ডাউনলোড সম্পন্ন, ইনস্টল করার জন্য প্রস্তুত"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        if (installPhase.version.isNotBlank()) {
                            Text(
                                text = "Cryndal Tube v${installPhase.version}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    is TubeInstallPhase.Error -> {
                        Text(
                            text = installPhase.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (installPhase) {
                TubeInstallPhase.Idle -> {
                    TextButton(
                        onClick = onHelperApp,
                        modifier = Modifier.testTag("tube_helper_button")
                    ) {
                        Text(if (tubeInstalled) Lang.t("Tube অ্যাপে খোলো") else Lang.t("ক্রিন্ডাল টিউব ইনস্টল"))
                    }
                }

                TubeInstallPhase.Fetching, is TubeInstallPhase.Downloading -> {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("tube_cancel_download_button")
                    ) {
                        Text(Lang.t("বাতিল"))
                    }
                }

                is TubeInstallPhase.ReadyToInstall -> {
                    TextButton(
                        onClick = { onInstallApk(installPhase.apkUri) },
                        modifier = Modifier.testTag("tube_install_apk_button")
                    ) {
                        Text(Lang.t("ইনস্টল"))
                    }
                }

                is TubeInstallPhase.Error -> {
                    TextButton(
                        onClick = onRetryInstall,
                        modifier = Modifier.testTag("tube_retry_button")
                    ) {
                        Text(Lang.t("আবার চেষ্টা করুন"))
                    }
                }
            }
        },
        dismissButton = {
            if (!isBusy) {
                Row {
                    if (installPhase is TubeInstallPhase.Idle || installPhase is TubeInstallPhase.Error) {
                        TextButton(onClick = onShare, modifier = Modifier.testTag("tube_share_button")) {
                            Text(Lang.t("লিংক শেয়ার"))
                        }
                    }
                    TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
                }
            }
        }
    )
}

private fun formatMegabytes(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f MB", mb)
}

@Composable
fun DownloadConfirmDialog(
    prompt: PendingDownloadPrompt,
    onConfirm: (fileName: String) -> Unit,
    onDismiss: () -> Unit,
    onPlay: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var fileName by remember(prompt) { mutableStateOf(prompt.suggestedFileName) }
    var isStarting by remember(prompt) { mutableStateOf(false) }
    val launchProgress = remember(prompt) { Animatable(0f) }
    val entered = remember(prompt) { Animatable(0f) }

    LaunchedEffect(prompt) {
        entered.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    val idleFloat = rememberInfiniteTransition(label = "dl_badge_float")
    val arrowFloat by idleFloat.animateFloat(
        initialValue = -1.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dl_arrow_bob"
    )

    val mimeLower = prompt.mime?.lowercase(Locale.US).orEmpty()
    val nameLower = fileName.lowercase(Locale.US)
    val isApk = "android.package-archive" in mimeLower || nameLower.endsWith(".apk")
    val isPlayableMedia = remember(mimeLower, nameLower) {
        mimeLower.startsWith("video/") || mimeLower.startsWith("audio/") ||
            listOf(".mp4", ".mkv", ".webm", ".m3u8", ".mpd", ".mov", ".3gp", ".mp3", ".m4a", ".aac", ".ogg", ".opus", ".wav", ".flac")
                .any { nameLower.endsWith(it) }
    }
    val extLabel = remember(fileName, mimeLower) {
        val dot = fileName.lastIndexOf('.')
        val ext = if (dot in 1 until fileName.length - 1) {
            fileName.substring(dot + 1).uppercase(Locale.US).take(6)
        } else ""
        when {
            isApk -> "Android APK"
            mimeLower.startsWith("video/") -> if (ext.isNotEmpty()) "Video · $ext" else "Video"
            mimeLower.startsWith("audio/") -> if (ext.isNotEmpty()) "Audio · $ext" else "Audio"
            mimeLower.startsWith("image/") -> if (ext.isNotEmpty()) "Image · $ext" else "Image"
            "pdf" in mimeLower || nameLower.endsWith(".pdf") -> "PDF"
            "zip" in mimeLower || nameLower.endsWith(".zip") || nameLower.endsWith(".rar") || nameLower.endsWith(".7z") ->
                if (ext.isNotEmpty()) "Archive · $ext" else "Archive"
            ext.isNotEmpty() -> "$ext File"
            mimeLower.isNotEmpty() -> mimeLower.substringAfter('/').uppercase(Locale.US).take(12)
            else -> "File"
        }
    }
    @DrawableRes val typeIconRes = remember(mimeLower, nameLower) {
        when {
            mimeLower.startsWith("video/") || nameLower.endsWith(".mp4") || nameLower.endsWith(".mkv") || nameLower.endsWith(".webm") ->
                R.drawable.ic_play_circle
            mimeLower.startsWith("audio/") || nameLower.endsWith(".mp3") || nameLower.endsWith(".m4a") ->
                R.drawable.ic_audiotrack
            mimeLower.startsWith("image/") || nameLower.endsWith(".png") || nameLower.endsWith(".jpg") || nameLower.endsWith(".jpeg") || nameLower.endsWith(".webp") ->
                R.drawable.ic_image
            else -> R.drawable.ic_download
        }
    }
    val sizeDisplay = remember(prompt.length) {
        if (prompt.length > 0L) Downloader.sizeText(prompt.length) else Lang.t("অজানা সাইজ")
    }
    val showCheckmark = launchProgress.value >= 0.62f

    Dialog(
        onDismissRequest = { if (!isStarting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = cs.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .widthIn(max = 460.dp)
                .graphicsLayer {
                    val s = 0.92f + 0.08f * entered.value
                    scaleX = s
                    scaleY = s
                    alpha = entered.value.coerceIn(0f, 1f)
                }
                .testTag("download_confirm_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier.size(52.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (showCheckmark) cs.primary else cs.primaryContainer,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (showCheckmark) {
                                    val checkScale by animateFloatAsState(
                                        targetValue = 1f,
                                        animationSpec = spring(
                                            dampingRatio = 0.55f,
                                            stiffness = Spring.StiffnessMedium
                                        ),
                                        label = "dl_check_pop"
                                    )
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = null,
                                        tint = cs.onPrimary,
                                        modifier = Modifier
                                            .size(24.dp)
                                            .graphicsLayer {
                                                scaleX = checkScale
                                                scaleY = checkScale
                                            }
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(typeIconRes),
                                        contentDescription = null,
                                        tint = cs.onPrimaryContainer,
                                        modifier = Modifier
                                            .size(23.dp)
                                            .offset {
                                                val yDp = if (isStarting) {
                                                    launchProgress.value * 8f
                                                } else {
                                                    arrowFloat
                                                }
                                                IntOffset(0, yDp.dp.roundToPx())
                                            }
                                    )
                                }
                            }
                        }
                        if (isStarting && !showCheckmark) {
                            CircularProgressIndicator(
                                progress = { (launchProgress.value / 0.62f).coerceIn(0f, 1f) },
                                strokeWidth = 2.5.dp,
                                color = cs.primary,
                                trackColor = cs.primary.copy(alpha = 0.16f),
                                modifier = Modifier.size(52.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isStarting) Lang.t("শুরু হচ্ছে…") else Lang.t("ডাউনলোড নিশ্চিত করুন"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = cs.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = prompt.host.ifBlank { Lang.t("লোকাল ডাটা") },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (prompt.isIncognito) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = cs.tertiaryContainer
                                ) {
                                    Text(
                                        text = Lang.t("ব্যক্তিগত ট্যাব"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onTertiaryContainer,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    enabled = !isStarting,
                    singleLine = true,
                    label = { Text(Lang.t("ফাইলের নাম")) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("download_confirm_filename_input")
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.surfaceContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = Lang.t("ফাইলের সাইজ"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                                Text(
                                    text = sizeDisplay,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("download_confirm_size_text")
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = Lang.t("ফাইলের ধরন"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                                Text(
                                    text = extLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("download_confirm_type_text")
                                )
                            }
                        }

                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = Lang.t("উৎস"),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                            Text(
                                text = prompt.url,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = cs.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("download_confirm_url_text")
                            )
                        }
                    }
                }

                if (isApk) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.errorContainer.copy(alpha = 0.72f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_shield),
                                contentDescription = null,
                                tint = cs.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = Lang.t("অ্যাপ ফাইল (APK) — কেবল বিশ্বস্ত উৎস থেকেই ডাউনলোড ও ইনস্টল করুন।"),
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onErrorContainer
                            )
                        }
                    }
                }

                if (isPlayableMedia && onPlay != null) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = { if (!isStarting) onPlay() },
                                enabled = !isStarting,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("download_confirm_play_button")
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_play_arrow),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = Lang.t("প্লে"),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }
                            Button(
                                onClick = {
                                    if (isStarting) return@Button
                                    isStarting = true
                                    scope.launch {
                                        launchProgress.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
                                        )
                                        delay(120L)
                                        onConfirm(fileName.trim().ifEmpty { prompt.suggestedFileName })
                                    }
                                },
                                enabled = !isStarting && fileName.isNotBlank(),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1.25f)
                                    .heightIn(min = 48.dp)
                                    .testTag("download_confirm_start_button")
                            ) {
                                AnimatedContent(
                                    targetState = isStarting,
                                    transitionSpec = {
                                        (fadeIn(tween(150)) + scaleIn(initialScale = 0.9f))
                                            .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.9f))
                                    },
                                    label = "dl_btn_state_media"
                                ) { starting ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(
                                                if (starting && showCheckmark) R.drawable.ic_check else R.drawable.ic_download
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = if (starting) Lang.t("শুরু হচ্ছে…") else Lang.t("ডাউনলোড করুন"),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        TextButton(
                            onClick = onDismiss,
                            enabled = !isStarting,
                            modifier = Modifier
                                .align(Alignment.End)
                                .heightIn(min = 48.dp)
                                .testTag("download_confirm_cancel_button")
                        ) {
                            Text(Lang.t("বাতিল"))
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            enabled = !isStarting,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("download_confirm_cancel_button")
                        ) {
                            Text(Lang.t("বাতিল"))
                        }
                        Button(
                            onClick = {
                                if (isStarting) return@Button
                                isStarting = true
                                scope.launch {
                                    launchProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
                                    )
                                    delay(120L)
                                    onConfirm(fileName.trim().ifEmpty { prompt.suggestedFileName })
                                }
                            },
                            enabled = !isStarting && fileName.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("download_confirm_start_button")
                        ) {
                            AnimatedContent(
                                targetState = isStarting,
                                transitionSpec = {
                                    (fadeIn(tween(150)) + scaleIn(initialScale = 0.9f))
                                        .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.9f))
                                },
                                label = "dl_btn_state"
                            ) { starting ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            if (starting && showCheckmark) R.drawable.ic_check else R.drawable.ic_download
                                        ),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (starting) Lang.t("শুরু হচ্ছে…") else Lang.t("ডাউনলোড করুন"),
                                        fontWeight = FontWeight.Bold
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

@Composable
fun DownloadStartedAnimBanner(
    banner: DownloadStartAnimBanner,
    onOpenDownloads: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val pulse = rememberInfiniteTransition(label = "dl_start_banner")
    val bounceY by pulse.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dl_banner_bounce"
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.primaryContainer,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.3f)),
        modifier = modifier
            .widthIn(max = 540.dp)
            .testTag("download_started_anim_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = cs.primary,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_download),
                        contentDescription = null,
                        tint = cs.onPrimary,
                        modifier = Modifier
                            .size(19.dp)
                            .offset { IntOffset(0, bounceY.dp.roundToPx()) }
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (banner.sizeText.isNotEmpty()) {
                        "${Lang.t("ডাউনলোড শুরু হয়েছে")} · ${banner.sizeText}"
                    } else {
                        Lang.t("ডাউনলোড শুরু হয়েছে")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = cs.primary
                )
                Text(
                    text = banner.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onOpenDownloads,
                modifier = Modifier.testTag("download_started_view_button")
            ) {
                Text(Lang.t("দেখুন"), fontWeight = FontWeight.Bold, color = cs.primary)
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("download_started_close_button")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = Lang.t("বন্ধ করুন"),
                    tint = cs.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun DownloadManagerPickerDialog(
    data: DownloadPickerData,
    onChoose: (pkg: String?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.t("কিসে নামাবেন?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dl_internal_choice")
                        .clickable { onChoose(null) }
                ) {
                    Text(
                        text = Lang.t("এই ব্রাউজারেই"),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
                data.apps.forEach { app ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onChoose(app.pkg) }
                    ) {
                        Text(
                            text = app.label,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        }
    )
}

@Composable
fun SavePasswordDialog(
    prompt: AutofillPrompt,
    onSave: (editedUser: String) -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var userText by remember(prompt) { mutableStateOf(prompt.user) }
    var showPassword by remember(prompt) { mutableStateOf(false) }
    val originLabel = prompt.origin.ifEmpty { prompt.host }
        .removePrefix("https://")
        .removePrefix("http://")
        .trimEnd('/')
    val isHttps = prompt.origin.startsWith("https://", ignoreCase = true)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Surface(
                shape = CircleShape,
                color = if (prompt.isUpdate) cs.tertiaryContainer else cs.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_key),
                        contentDescription = null,
                        tint = if (prompt.isUpdate) cs.onTertiaryContainer else cs.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = if (prompt.isUpdate) Lang.t("পাসওয়ার্ড আপডেট করবেন?") else Lang.t("পাসওয়ার্ড সেভ করবেন?"),
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isHttps) {
                            Icon(
                                painter = painterResource(R.drawable.ic_lock),
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = originLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = cs.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedTextField(
                    value = userText,
                    onValueChange = { userText = it },
                    label = { Text(Lang.t("ইউজারনেম")) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_person),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_cred_user_input")
                )

                OutlinedTextField(
                    value = prompt.pass,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(Lang.t("লগইন পাসওয়ার্ড")) },
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_key),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { showPassword = !showPassword },
                            modifier = Modifier.testTag("save_cred_toggle_pass")
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (showPassword) R.drawable.ic_visibility_off else R.drawable.ic_visibility
                                ),
                                contentDescription = Lang.t(
                                    if (showPassword) "পাসওয়ার্ড লুকান" else "পাসওয়ার্ড দেখান"
                                ),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    visualTransformation = if (showPassword) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_cred_pass_field")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(userText.trim()) },
                modifier = Modifier.testTag("save_cred_confirm")
            ) {
                Text(if (prompt.isUpdate) Lang.t("আপডেট করুন") else Lang.t("সেভ করুন"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("save_cred_dismiss")) {
                Text(Lang.t("এখন না"))
            }
        }
    )
}

@Composable
fun SiteEditorDialog(
    isAdd: Boolean,
    initial: SavedSite?,
    onSave: (oldUrl: String?, name: String, url: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var url by remember(initial) { mutableStateOf(initial?.url.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isAdd) Lang.t("+ নতুন সাইট যোগ করুন") else Lang.t("সাইট")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(Lang.t("সাইটের নাম")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(Lang.t("সাইটের ঠিকানা")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (url.trim().isNotEmpty()) {
                        onSave(initial?.url, name, url)
                    }
                },
                modifier = Modifier.testTag("site_editor_save")
            ) {
                Text(Lang.t("সেভ করুন"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        }
    )
}

@Composable
fun TranslateOptionsDialog(
    onTranslateNow: () -> Unit,
    onOriginal: () -> Unit,
    onPickLanguage: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { PrefsStore.prefs(context) }
    var auto by remember { mutableStateOf(prefs.getBoolean("autotranslate", false)) }
    val curCode = prefs.getString("translang", Lang.defaultTranslateCode()) ?: Lang.defaultTranslateCode()
    val curName = Langs.name(curCode, Lang.isEn())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.t("অনুবাদ")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SheetAction("${Lang.t("এখন অনুবাদ করুন")} ($curName)") {
                    onDismiss()
                    onTranslateNow()
                }
                SheetAction(Lang.t("আসল পেজ দেখুন")) {
                    onDismiss()
                    onOriginal()
                }
                SheetAction("${Lang.t("অনুবাদের ভাষা")} · $curName") {
                    onDismiss()
                    onPickLanguage()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(Lang.t("আপনাআপনি অনুবাদ"), style = MaterialTheme.typography.bodyLarge)
                    Switch(
                        checked = auto,
                        onCheckedChange = {
                            auto = it
                            prefs.edit().putBoolean("autotranslate", it).apply()
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বন্ধ")) }
        }
    )
}

@Composable
fun TranslateLanguagePickerDialog(
    onPicked: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { PrefsStore.prefs(context) }
    val cur = prefs.getString("translang", Lang.defaultTranslateCode()) ?: Lang.defaultTranslateCode()
    var search by remember { mutableStateOf("") }
    val all = remember { Langs.all }
    val filtered = remember(search) {
        val q = search.trim().lowercase(Locale.US)
        if (q.isEmpty()) all else all.filter {
            it.enName.lowercase(Locale.US).contains(q) ||
                it.bnName.lowercase(Locale.US).contains(q) ||
                it.code.lowercase(Locale.US).contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.t("অনুবাদের ভাষা")) },
        text = {
            Column {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(Lang.t("ভাষা খুঁজুন")) },
                    leadingIcon = {
                        Icon(painter = painterResource(R.drawable.ic_search), contentDescription = null)
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.height(300.dp)) {
                    items(filtered, key = { it.code }) { lang ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    prefs.edit().putString("translang", lang.code).apply()
                                    onPicked(lang.code)
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = cur == lang.code, onClick = null)
                            Text(
                                text = lang.display(Lang.isEn()),
                                modifier = Modifier.padding(start = 10.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        }
    )
}

@Composable
fun UpdateAvailableDialog(
    data: UpdatePromptData,
    onDownload: (UpdatePromptData) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val curVer = remember { Updater.currentVersion(context) }
    val notes = remember(data.notes) { data.notes.trim().take(1200) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(Lang.t("নতুন সংস্করণ পাওয়া গেছে"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "v$curVer → v${data.version}",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = Lang.t("ক্রিন্ডাল ব্রাউজারের নতুন সংস্করণ v%s ডাউনলোড ও ইনস্টলের জন্য প্রস্তুত।")
                        .replace("%s", data.version),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (notes.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainer,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 170.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                text = notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onDownload(data) },
                modifier = Modifier.testTag("update_download_button")
            ) {
                Text(Lang.t("ডাউনলোড করুন"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("update_later_button")) {
                Text(Lang.t("পরে"))
            }
        }
    )
}

@Composable
fun NetworkCheckDialog(
    text: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.t("নেটওয়ার্ক পরীক্ষা")) },
        text = { Text(text, style = MaterialTheme.typography.bodySmall) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("ঠিক আছে")) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SiteSecuritySheet(
    url: String,
    isIncognito: Boolean,
    blockedAdsOnTab: Int,
    blockedPopupsOnTab: Int = 0,
    blockedRedirectsOnTab: Int = 0,
    sessionBlockedAds: Int,
    adBlockEnabled: Boolean,
    siteAllowlisted: Boolean = false,
    redirectsAllowedOnSite: Boolean = false,
    jsEnabled: Boolean,
    imagesEnabled: Boolean,
    desktopMode: Boolean,
    notificationsAllowed: Boolean = false,
    onToggleAdBlock: () -> Unit,
    onToggleSiteAllowlist: () -> Unit = {},
    onToggleSiteRedirects: () -> Unit = {},
    onOpenAdBlockSettings: () -> Unit = {},
    onToggleJs: () -> Unit,
    onToggleImages: () -> Unit,
    onToggleDesktop: () -> Unit,
    onToggleNotifications: () -> Unit = {},
    onOpenReader: () -> Unit,
    onOpenSource: () -> Unit,
    onSaveOffline: () -> Unit,
    onClearSiteCookies: () -> Unit,
    onDismiss: () -> Unit,
    onOpenFormFill: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isReal = url.startsWith("http://") || url.startsWith("https://")
    val isHttps = url.startsWith("https://")
    val host = remember(url) {
        if (!isReal) Lang.t("হোম পেজ")
        else try { Uri.parse(url).host.orEmpty().ifEmpty { url } } catch (_: Exception) { url }
    }
    val statusTitle = when {
        isIncognito -> Lang.t("ব্যক্তিগত ট্যাব — ইতিহাস বা কুকি রাখা হবে না")
        isHttps -> Lang.t("সংযোগ এনক্রিপ্ট করা আছে (HTTPS)")
        url.startsWith("http://") -> Lang.t("এই সাইটে HTTPS নেই")
        else -> Lang.t("হোম পেজ")
    }
    val statusIcon = when {
        isIncognito -> R.drawable.ic_privacy_tip
        isHttps -> R.drawable.ic_lock
        else -> R.drawable.ic_public
    }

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
                .blockSheetDismissOnScroll()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Security status header
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isHttps) cs.primaryContainer.copy(alpha = 0.55f) else cs.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (isHttps) cs.primary else cs.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(statusIcon),
                            contentDescription = null,
                            tint = if (isHttps) cs.onPrimary else cs.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = host,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = statusTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                        if (isHttps) {
                            Text(
                                text = Lang.t("HTTPS সংযোগ এনক্রিপ্ট করে, কিন্তু এটি সাইটটি সম্পূর্ণ নিরাপদ হওয়ার নিশ্চয়তা দেয় না।"),
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (isReal) {
                val shieldVerdict = remember(url) { com.cryndal.browser.security.CryndalShield.inspectUrl(url) }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (shieldVerdict.shouldWarn) cs.errorContainer.copy(alpha = 0.7f) else cs.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_shield),
                            contentDescription = null,
                            tint = if (shieldVerdict.shouldWarn) cs.error else cs.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (shieldVerdict.shouldWarn) {
                                shieldVerdict.reasons.firstOrNull()?.let {
                                    com.cryndal.browser.security.CryndalShield.formatRiskReason(it, shieldVerdict.matchedBrand)
                                } ?: Lang.t("Cryndal Shield ঝুঁকি শনাক্ত করেছে")
                            } else {
                                Lang.t("Cryndal Shield: কোনো পরিচিত ঝুঁকি পাওয়া যায়নি")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (shieldVerdict.shouldWarn) cs.onErrorContainer else cs.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (onOpenFormFill != null) {
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onOpenFormFill()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("site_security_formfill_button")
                    ) {
                        Icon(painterResource(R.drawable.ic_person), contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(Lang.t("ফর্মফিল দিয়ে তথ্য পূরণ"))
                    }
                }
            }

            // Shield statistics pill
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_shield),
                        contentDescription = null,
                        tint = cs.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = Lang.t("বিজ্ঞাপন ও ট্র্যাকার ব্লক হয়েছে"),
                            style = MaterialTheme.typography.labelLarge
                        )
                        val adStats by AdBlock.statsFlow.collectAsState()
                        val breakdown = if (blockedPopupsOnTab > 0 || blockedRedirectsOnTab > 0) {
                            " · " + Lang.t("পপআপ") + ": " + blockedPopupsOnTab + " · " + Lang.t("রিডাইরেক্ট") + ": " + blockedRedirectsOnTab
                        } else ""
                        Text(
                            text = Lang.t("এই পেজে: %1\$s · সেশনে: %2\$s · %3\$s নিয়ম সক্রিয়")
                                .replace("%1\$s", blockedAdsOnTab.toString())
                                .replace("%2\$s", sessionBlockedAds.toString())
                                .replace("%3\$s", adStats.totalRules.toString()) + breakdown,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }

            // Live page shields toggles
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = cs.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    ShieldToggleRow(
                        iconRes = R.drawable.ic_shield,
                        label = Lang.t("বিজ্ঞাপন ব্লক"),
                        checked = adBlockEnabled,
                        tag = "shield_adblock_switch",
                        onToggle = onToggleAdBlock
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                    ShieldToggleRow(
                        iconRes = R.drawable.ic_javascript,
                        label = Lang.t("জাভাস্ক্রিপ্ট"),
                        checked = jsEnabled,
                        tag = "shield_js_switch",
                        onToggle = onToggleJs
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                    ShieldToggleRow(
                        iconRes = R.drawable.ic_image,
                        label = Lang.t("ছবি লোড"),
                        checked = imagesEnabled,
                        tag = "shield_images_switch",
                        onToggle = onToggleImages
                    )
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                    ShieldToggleRow(
                        iconRes = R.drawable.ic_desktop,
                        label = Lang.t("ডেস্কটপ সাইট"),
                        checked = desktopMode,
                        tag = "shield_desktop_switch",
                        onToggle = onToggleDesktop
                    )
                    if (isReal) {
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                        ShieldToggleRow(
                            iconRes = R.drawable.ic_shield,
                            label = Lang.t("এই সাইটে বিজ্ঞাপন ব্লক বন্ধ"),
                            checked = siteAllowlisted,
                            tag = "shield_site_allowlist_switch",
                            onToggle = onToggleSiteAllowlist
                        )
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                        ShieldToggleRow(
                            iconRes = R.drawable.ic_public,
                            label = Lang.t("এই সাইটে রিডাইরেক্ট চালু"),
                            checked = redirectsAllowedOnSite,
                            tag = "shield_site_redirect_switch",
                            onToggle = onToggleSiteRedirects
                        )
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                        ShieldToggleRow(
                            iconRes = R.drawable.ic_notifications,
                            label = Lang.t("নোটিফিকেশন"),
                            checked = notificationsAllowed,
                            tag = "shield_notifications_switch",
                            onToggle = onToggleNotifications
                        )
                    }
                }
            }

            if (isReal) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AssistChip(
                        onClick = { onDismiss(); onOpenAdBlockSettings() },
                        label = { Text(Lang.t("ব্লক সেটিংস")) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_shield), contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("shield_open_adblock_settings")
                    )
                    AssistChip(
                        onClick = { onDismiss(); onOpenReader() },
                        label = { Text(Lang.t("রিডার মোড")) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_reader), contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { onDismiss(); onOpenSource() },
                        label = { Text(Lang.t("পেজের সোর্স কোড")) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_code), contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { onDismiss(); onSaveOffline() },
                        label = { Text(Lang.t("অফলাইনে সেভ করুন")) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_save), contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { onDismiss(); onClearSiteCookies() },
                        label = { Text(Lang.t("এই সাইটের কুকি মুছুন")) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_cookie), contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("url", url))
                            Toast.makeText(context, Lang.t("কপি হয়েছে"), Toast.LENGTH_SHORT).show()
                            onDismiss()
                        },
                        label = { Text(Lang.t("লিংক কপি করুন")) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_content_copy), contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ShieldToggleRow(
    @DrawableRes iconRes: Int,
    label: String,
    checked: Boolean,
    tag: String,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
fun PageSourceDialog(
    url: String,
    source: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(Lang.t("পেজের সোর্স কোড"))
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = cs.surfaceContainerLowest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            ) {
                Box(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = source,
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = cs.onSurface
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বন্ধ")) }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("html", source))
                    Toast.makeText(context, Lang.t("কপি হয়েছে"), Toast.LENGTH_SHORT).show()
                }
            ) {
                Text(Lang.t("কপি"))
            }
        }
    )
}

@Composable
fun AboutDialog(
    onCheckUpdates: () -> Unit,
    onNetworkCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    fun openExternal(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_art),
                    contentDescription = "Cryndal Browser",
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Cryndal Browser",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "by Cryndal Software · v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = Lang.t("ম্যাটেরিয়াল ইউ থিম, অ্যাড-ব্লকিং, স্বয়ংক্রিয় অনুবাদ, এনক্রিপ্টেড ভল্ট এবং ব্যাকগ্রাউন্ড ইউটিউব ও মিডিয়া ডাউনলোডারসহ দ্রুত ও আধুনিক ওপেন-সোর্স ব্রাউজার।"),
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Copyright © 2026 Cryndal Software",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = Lang.t("Mozilla Public License 2.0 (MPL-2.0)-এর অধীনে উন্মুক্ত। Android System WebView এবং Media3 ExoPlayer দ্বারা চালিত।"),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                AboutLinkRow(
                    iconRes = R.drawable.ic_public,
                    title = Lang.t("মূল ওয়েবসাইট"),
                    subtitle = "cryndal.xyz",
                    onClick = { openExternal("https://cryndal.xyz") }
                )
                AboutLinkRow(
                    iconRes = R.drawable.ic_info,
                    title = Lang.t("প্রতিষ্ঠান"),
                    subtitle = "github.com/cryndal-software",
                    onClick = { openExternal("https://github.com/cryndal-software") }
                )
                AboutLinkRow(
                    iconRes = R.drawable.ic_code,
                    title = Lang.t("সোর্স কোড"),
                    subtitle = "github.com/cryndal-software/cryndal-browser",
                    onClick = { openExternal("https://github.com/cryndal-software/cryndal-browser") }
                )
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
                if (!BuildConfig.FDROID) {
                    AboutLinkRow(
                        iconRes = R.drawable.ic_refresh,
                        title = Lang.t("আপডেট চেক"),
                        subtitle = "GitHub Releases · v${BuildConfig.VERSION_NAME}",
                        onClick = { onDismiss(); onCheckUpdates() }
                    )
                }
                AboutLinkRow(
                    iconRes = R.drawable.ic_shield,
                    title = Lang.t("নেটওয়ার্ক পরীক্ষা"),
                    subtitle = "WebView & connectivity status",
                    onClick = { onDismiss(); onNetworkCheck() }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("ঠিক আছে")) }
        }
    )
}

@Composable
private fun AboutLinkRow(
    @DrawableRes iconRes: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = cs.primaryContainer.copy(alpha = 0.5f),
            modifier = Modifier.size(34.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
fun QrScannerDialog(
    onResult: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var textInput by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf("") }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap == null) return@rememberLauncherForActivityResult
        val decoded = QrHelper.decodeBitmap(bitmap)
        if (!decoded.isNullOrBlank()) {
            textInput = decoded
            statusText = "QR code detected"
        } else {
            statusText = "No QR code found in photo. Try a clearer angle or choose an image."
        }
    }

    val pickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val decoded = QrHelper.decodeUri(context, uri)
        if (!decoded.isNullOrBlank()) {
            textInput = decoded
            statusText = "QR code detected"
        } else {
            statusText = "No QR code found in selected image."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_qr_scanner),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text("Scan QR code")
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Scan a QR code with your camera, decode a QR image from your gallery, or paste a link.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { cameraLauncher.launch(null) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qr_camera_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_camera),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Camera", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            pickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("qr_gallery_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_image),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Gallery", maxLines = 1)
                    }
                }
                if (statusText.isNotEmpty()) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (statusText.startsWith("QR")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    label = { Text("QR URL or text") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_result_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onResult(textInput.trim()) },
                enabled = textInput.trim().isNotEmpty(),
                modifier = Modifier.testTag("qr_open_button")
            ) {
                Text(Lang.t("ওপেন"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        }
    )
}

@Composable
fun AddToHomeChoiceDialog(
    onPinToLauncher: () -> Unit,
    onAddToCryndalGrid: () -> Unit,
    onDismiss: () -> Unit,
    onInstallWebApp: (() -> Unit)? = null,
    onManageWebApps: (() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.t("হোম স্ক্রিনে যোগ করুন")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onInstallWebApp != null) {
                    SheetAction(Lang.t("ওয়েব অ্যাপ হিসেবে ইনস্টল করুন")) {
                        onDismiss()
                        onInstallWebApp()
                    }
                }
                SheetAction(Lang.t("ফোনের হোম স্ক্রিনে শর্টকাট পিন করুন")) {
                    onPinToLauncher()
                }
                SheetAction(Lang.t("Cryndal স্পিড ডায়ালে যোগ করুন")) {
                    onDismiss()
                    onAddToCryndalGrid()
                }
                if (onManageWebApps != null) {
                    SheetAction(Lang.t("সেভ করা ওয়েব অ্যাপ ম্যানেজ করুন")) {
                        onDismiss()
                        onManageWebApps()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        }
    )
}

@Composable
fun UserAgentDialog(
    currentPreset: UserAgentPreset,
    customUa: String,
    onSelect: (UserAgentPreset, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember(currentPreset) { mutableStateOf(currentPreset) }
    var customText by remember(customUa) { mutableStateOf(customUa) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("User-agent") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                UserAgentPreset.entries.forEach { preset ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selected = preset }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected == preset, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(preset.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (selected == UserAgentPreset.CUSTOM) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { customText = it },
                        label = { Text("Custom User-Agent string") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_ua_input")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSelect(selected, if (selected == UserAgentPreset.CUSTOM) customText else null) },
                modifier = Modifier.testTag("ua_apply_button")
            ) {
                Text(Lang.t("ঠিক আছে"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        }
    )
}

@Composable
fun OrientationDialog(
    current: OrientationMode,
    onSelect: (OrientationMode) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Orientation") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OrientationMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(mode) }
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = current == mode, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বন্ধ")) }
        }
    )
}

@Composable
fun TextSizeDialog(
    currentZoom: Int,
    onChangeZoom: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var localZoom by remember(currentZoom) { mutableIntStateOf(currentZoom.coerceIn(50, 200)) }
    val cs = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Lang.t("লেখার আকার")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "$localZoom%",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = cs.primary
                )
                Slider(
                    value = localZoom.toFloat(),
                    onValueChange = {
                        val snapped = ((it / 5f).roundToInt() * 5).coerceIn(50, 200)
                        localZoom = snapped
                        onChangeZoom(snapped)
                    },
                    valueRange = 50f..200f,
                    steps = 29
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(85, 100, 125, 150).forEach { preset ->
                        AssistChip(
                            onClick = {
                                localZoom = preset
                                onChangeZoom(preset)
                            },
                            label = { Text("$preset%") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("সম্পন্ন")) }
        }
    )
}

@Composable
fun ClearDataDialog(
    onClear: (history: Boolean, cookies: Boolean, bookmarks: Boolean, savedPages: Boolean, adRules: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var clearHistory by remember { mutableStateOf(true) }
    var clearCookies by remember { mutableStateOf(true) }
    var clearBookmarks by remember { mutableStateOf(false) }
    var clearSavedPages by remember { mutableStateOf(false) }
    var clearAdRules by remember { mutableStateOf(false) }

    val anySelected = clearHistory || clearCookies || clearBookmarks || clearSavedPages || clearAdRules

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear data") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ClearCheckRow("Browsing history", clearHistory) { clearHistory = it }
                ClearCheckRow("Cookies & site cache", clearCookies) { clearCookies = it }
                ClearCheckRow("Bookmarks", clearBookmarks) { clearBookmarks = it }
                ClearCheckRow("Saved offline pages", clearSavedPages) { clearSavedPages = it }
                ClearCheckRow("Custom ad filter rules", clearAdRules) { clearAdRules = it }
            }
        },
        confirmButton = {
            Button(
                onClick = { onClear(clearHistory, clearCookies, clearBookmarks, clearSavedPages, clearAdRules) },
                enabled = anySelected,
                modifier = Modifier.testTag("clear_data_confirm")
            ) {
                Text("Clear")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
        }
    )
}

@Composable
private fun ClearCheckRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun CustomizeMenuDialog(
    items: List<MenuConfigItem>,
    onSave: (List<MenuConfigItem>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    var editable by remember(items) { mutableStateOf(items) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customize menu") },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(editable, key = { _, item -> item.id.name }) { idx, item ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.id.defaultTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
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
                                enabled = idx > 0
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_keyboard_arrow_up),
                                    contentDescription = "Move up",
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
                                enabled = idx < editable.lastIndex
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_keyboard_arrow_down),
                                    contentDescription = "Move down",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Switch(
                                checked = item.visible,
                                onCheckedChange = { checked ->
                                    if (!checked && editable.count { it.visible } <= 1) return@Switch
                                    editable = editable.mapIndexed { i, cur ->
                                        if (i == idx) cur.copy(visible = checked) else cur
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
                    onSave(editable)
                    onDismiss()
                },
                modifier = Modifier.testTag("customize_menu_save")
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
                    }
                ) {
                    Text(Lang.t("ফিরিয়ে আনো"))
                }
                TextButton(onClick = onDismiss) { Text(Lang.t("বাতিল")) }
            }
        }
    )
}

@Composable
fun PageQrDialog(
    url: String,
    onShare: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val qrBitmap = remember(url) { QrHelper.encodeBitmap(url, 512) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_qr_scanner),
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(Lang.t("পেজের QR কোড"), fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (qrBitmap != null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color.White,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.size(216.dp)
                    ) {
                        Box(
                            modifier = Modifier.padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = Lang.t("পেজের QR কোড"),
                                modifier = Modifier.size(188.dp)
                            )
                        }
                    }
                }
                Text(
                    text = url,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("url", url))
                        Toast.makeText(context, Lang.t("কপি হয়েছে"), Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text(Lang.t("কপি"))
                }
                Button(onClick = { onDismiss(); onShare(url) }) {
                    Text(Lang.t("শেয়ার"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("বন্ধ")) }
        }
    )
}

@Composable
fun PageStatsDialog(
    stats: PageStatsData,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val host = remember(stats.url) {
        try { Uri.parse(stats.url).host.orEmpty().ifBlank { stats.url } } catch (_: Exception) { stats.url }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = Lang.t("পেজ তথ্য ও পরিসংখ্যান"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = stats.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (stats.isHttps) "HTTPS · $host" else "HTTP · $host",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (stats.isHttps) cs.primary else cs.error
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatBox(
                        label = Lang.t("শব্দ"),
                        value = stats.words.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StatBox(
                        label = Lang.t("পড়ার সময়"),
                        value = "${stats.readMinutes} min",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatBox(
                        label = Lang.t("Links"),
                        value = stats.links.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StatBox(
                        label = Lang.t("Images"),
                        value = stats.images.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    StatBox(
                        label = Lang.t("স্ক্রিপ্ট"),
                        value = stats.scripts.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(Lang.t("ঠিক আছে")) }
        }
    )
}

@Composable
private fun StatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.primaryContainer.copy(alpha = 0.4f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = cs.primary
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

@Composable
fun PageScreenshotDialog(
    title: String,
    bitmap: Bitmap,
    onSaveToGallery: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_image),
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = Lang.t("ওয়েবপেজ স্ক্রিনশট"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (title.isNotBlank()) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        text = {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainer,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp)
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = Lang.t("ওয়েবপেজ স্ক্রিনশট"),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(
                    onClick = onShare,
                    modifier = Modifier.testTag("screenshot_share_button")
                ) {
                    Text(Lang.t("শেয়ার"))
                }
                Button(
                    onClick = {
                        onSaveToGallery()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("screenshot_save_button")
                ) {
                    Text(Lang.t("গ্যালারিতে সেভ"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(Lang.t("বন্ধ"))
            }
        }
    )
}

@Composable
fun JsWebDialog(
    prompt: JsDialogPrompt,
    onConfirm: (String?) -> Unit,
    onCancel: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var inputValue by remember(prompt) { mutableStateOf(prompt.defaultValue) }
    val hostLabel = remember(prompt.url) {
        try {
            Uri.parse(prompt.url).host?.takeIf { it.isNotBlank() } ?: prompt.url
        } catch (_: Exception) {
            prompt.url
        }
    }

    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Column {
                Text(
                    text = when (prompt.kind) {
                        JsDialogKind.BEFORE_UNLOAD -> Lang.t("পেজ ছাড়তে চান?")
                        JsDialogKind.PROMPT -> Lang.t("তথ্য দিন")
                        JsDialogKind.CONFIRM -> Lang.t("নিশ্চিত করুন")
                        JsDialogKind.ALERT -> Lang.t("বার্তা")
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (hostLabel.isNotBlank()) {
                    Text(
                        text = hostLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (prompt.message.isNotBlank()) {
                    Text(
                        text = prompt.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant
                    )
                }
                if (prompt.kind == JsDialogKind.PROMPT) {
                    OutlinedTextField(
                        value = inputValue,
                        onValueChange = { inputValue = it },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("js_prompt_input")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(if (prompt.kind == JsDialogKind.PROMPT) inputValue else null) },
                modifier = Modifier.testTag("js_dialog_confirm")
            ) {
                Text(
                    text = if (prompt.kind == JsDialogKind.BEFORE_UNLOAD) Lang.t("ছেড়ে যান")
                    else Lang.t("ঠিক আছে")
                )
            }
        },
        dismissButton = if (prompt.kind != JsDialogKind.ALERT) {
            {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.testTag("js_dialog_cancel")
                ) {
                    Text(Lang.t("বাতিল"))
                }
            }
        } else null
    )
}

@Composable
fun SitePermissionDialog(
    prompt: SitePermissionPrompt,
    onAllow: () -> Unit,
    onDeny: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val originHost = remember(prompt.origin) {
        try {
            Uri.parse(prompt.origin).host?.takeIf { it.isNotBlank() } ?: prompt.origin
        } catch (_: Exception) {
            prompt.origin
        }
    }
    val resourceLabels = remember(prompt.resources) {
        prompt.resources.map { res ->
            when (res) {
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Lang.t("মাইক্রোফোন")
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Lang.t("ক্যামেরা")
                PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> Lang.t("সুরক্ষিত মিডিয়া প্লেব্যাক")
                PermissionRequest.RESOURCE_MIDI_SYSEX -> "MIDI"
                else -> res
            }
        }.distinct()
    }

    AlertDialog(
        onDismissRequest = onDeny,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield),
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = Lang.t("সাইটের অনুমতি"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = originHost.ifBlank { Lang.t("এই সাইট") },
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${Lang.t("অনুরোধ করা হয়েছে")}: ${resourceLabels.joinToString(", ")}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAllow,
                modifier = Modifier.testTag("site_perm_allow")
            ) {
                Text(Lang.t("অনুমতি দিন"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDeny,
                modifier = Modifier.testTag("site_perm_deny")
            ) {
                Text(Lang.t("বাতিল"))
            }
        }
    )
}

@Composable
fun WebNotificationPermissionDialog(
    prompt: WebNotificationPermissionPrompt,
    onAllow: () -> Unit,
    onBlock: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onBlock,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_notifications),
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = Lang.t("ওয়েবসাইট নোটিফিকেশন"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = prompt.host.ifBlank { prompt.origin },
                    style = MaterialTheme.typography.labelLarge,
                    color = cs.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = Lang.t("এই সাইটটি আপনাকে নোটিফিকেশন পাঠাতে চায়"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onAllow,
                modifier = Modifier.testTag("web_notif_allow")
            ) {
                Text(Lang.t("অনুমতি দিন"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onBlock,
                modifier = Modifier.testTag("web_notif_block")
            ) {
                Text(Lang.t("ব্লক করুন"))
            }
        }
    )
}

@Composable
fun DefaultBrowserPromptDialog(
    onSetDefault: () -> Unit,
    onLater: () -> Unit,
    onNeverAskAgain: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onLater,
        icon = {
            Surface(
                shape = CircleShape,
                color = cs.primaryContainer,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_public),
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = Lang.t("ডিফল্ট ব্রাউজার সেট করুন"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = Lang.t("লিংক, সার্চ আর ওয়েবপেজ সরাসরি Cryndal ব্রাউজারে খুলতে এটিকে ডিফল্ট ব্রাউজার হিসেবে সেট করুন।"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant
                )
                TextButton(
                    onClick = onNeverAskAgain,
                    modifier = Modifier.testTag("default_browser_never_button")
                ) {
                    Text(
                        text = Lang.t("আর দেখাবেন না"),
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onSetDefault,
                modifier = Modifier.testTag("default_browser_confirm_button")
            ) {
                Text(Lang.t("সেট করুন"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onLater,
                modifier = Modifier.testTag("default_browser_later_button")
            ) {
                Text(Lang.t("পরে"))
            }
        }
    )
}





