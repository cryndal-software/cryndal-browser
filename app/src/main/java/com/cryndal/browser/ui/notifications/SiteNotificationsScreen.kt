/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.notifications

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.media.Notify
import com.cryndal.browser.ui.browser.BrowserViewModel
import java.util.Locale

private data class SiteNotifEntry(
    val origin: String,
    val host: String,
    val status: String
)

private fun loadSiteNotifEntries(context: Context): List<SiteNotifEntry> {
    val prefs = PrefsStore.prefs(context)
    val prefix = BrowserViewModel.PREF_WEB_NOTIF_PREFIX
    return prefs.all.entries
        .mapNotNull { (k, v) ->
            if (!k.startsWith(prefix)) return@mapNotNull null
            val status = v as? String ?: return@mapNotNull null
            if (status != "granted" && status != "denied") return@mapNotNull null
            val origin = k.removePrefix(prefix).trim()
            if (origin.isEmpty()) return@mapNotNull null
            val host = try {
                Uri.parse(origin).host?.takeIf { it.isNotBlank() } ?: origin
            } catch (_: Exception) {
                origin
            }
            SiteNotifEntry(origin = origin, host = host, status = status)
        }
        .sortedBy { it.host.lowercase(Locale.US) }
}

private fun normalizeOriginInput(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
        trimmed
    } else {
        "https://$trimmed"
    }
    return try {
        val uri = Uri.parse(withScheme)
        val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() && it.contains('.') || it == "localhost" }
            ?: return null
        val port = uri.port
        if (port > 0 && !((scheme == "http" && port == 80) || (scheme == "https" && port == 443))) {
            "$scheme://$host:$port"
        } else {
            "$scheme://$host"
        }
    } catch (_: Exception) {
        null
    }
}

private fun openSystemNotificationSettings(context: Context, openWebChannel: Boolean) {
    val intent = if (Build.VERSION.SDK_INT >= 26) {
        if (openWebChannel) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, Notify.WEB_CHANNEL)
            }
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        try {
            val fallback = if (Build.VERSION.SDK_INT >= 26) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
            }
            context.startActivity(fallback)
        } catch (_: Exception) {
            Toast.makeText(context, Lang.t("সেটিংস খোলা যায়নি"), Toast.LENGTH_SHORT).show()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SiteNotificationsScreen(
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit,
    onOpenUrlInBrowser: (String) -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val prefs = remember { PrefsStore.prefs(context) }
    val lifecycleOwner = LocalLifecycleOwner.current

    var refreshTick by remember { mutableIntStateOf(0) }
    var webNotificationsEnabled by remember {
        mutableStateOf(prefs.getBoolean(BrowserViewModel.PREF_WEB_NOTIF_ENABLED, true))
    }
    var bgKeepAlive by remember {
        mutableStateOf(prefs.getBoolean(BrowserViewModel.PREF_WEB_NOTIF_BG_KEEP_ALIVE, false))
    }
    var hasRuntimePerm by remember { mutableStateOf(Notify.hasRuntimePermission(context)) }
    var systemAllowed by remember { mutableStateOf(Notify.allowed(context)) }
    var channelAllowed by remember { mutableStateOf(Notify.isWebChannelEnabled(context)) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val entries = remember(refreshTick) { loadSiteNotifEntries(context) }
    val filteredEntries = remember(entries, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) entries
        else entries.filter {
            it.host.lowercase(Locale.US).contains(q) || it.origin.lowercase(Locale.US).contains(q)
        }
    }
    val allowedSites = remember(filteredEntries) { filteredEntries.filter { it.status == "granted" } }
    val blockedSites = remember(filteredEntries) { filteredEntries.filter { it.status == "denied" } }

    fun refreshSystemStatus() {
        hasRuntimePerm = Notify.hasRuntimePermission(context)
        systemAllowed = Notify.allowed(context)
        channelAllowed = Notify.isWebChannelEnabled(context)
        refreshTick++
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSystemStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        refreshSystemStatus()
        if (granted) {
            webNotificationsEnabled = true
            prefs.edit().putBoolean(BrowserViewModel.PREF_WEB_NOTIF_ENABLED, true).apply()
            onSettingsChanged()
        } else {
            Toast.makeText(context, Lang.t("নোটিফিকেশনের অনুমতি দেওয়া হয়নি"), Toast.LENGTH_SHORT).show()
        }
    }

    fun setSitePermission(origin: String, status: String?) {
        val ed = prefs.edit()
        val key = "${BrowserViewModel.PREF_WEB_NOTIF_PREFIX}$origin"
        if (status == null) {
            ed.remove(key)
        } else {
            ed.putString(key, status)
        }
        ed.apply()
        refreshTick++
        onSettingsChanged()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = Lang.t("ওয়েবসাইট নোটিফিকেশন"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("site_notif_back_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showAddDialog = true },
                        modifier = Modifier.testTag("site_notif_add_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add),
                            contentDescription = Lang.t("সাইট যোগ করুন")
                        )
                    }
                    if (entries.isNotEmpty()) {
                        IconButton(
                            onClick = { showResetConfirm = true },
                            modifier = Modifier.testTag("site_notif_reset_all_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = Lang.t("সব রিসেট করুন")
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = cs.background,
                    scrolledContainerColor = cs.surfaceContainer
                )
            )
        },
        containerColor = cs.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // System Permission Status Card
                item(key = "system_status") {
                    val isOk = systemAllowed && channelAllowed
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isOk) cs.secondaryContainer.copy(alpha = 0.55f) else cs.errorContainer.copy(alpha = 0.65f),
                        border = BorderStroke(
                            1.dp,
                            if (isOk) cs.secondary.copy(alpha = 0.25f) else cs.error.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (isOk) cs.secondary else cs.error,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(
                                                if (isOk) R.drawable.ic_notifications else R.drawable.ic_block
                                            ),
                                            contentDescription = null,
                                            tint = if (isOk) cs.onSecondary else cs.onError,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = when {
                                            isOk -> Lang.t("সিস্টেম নোটিফিকেশন চালু আছে")
                                            !hasRuntimePerm -> Lang.t("নোটিফিকেশন অনুমতি প্রয়োজন")
                                            !systemAllowed -> Lang.t("ফোন সেটিংসে নোটিফিকেশন বন্ধ আছে")
                                            else -> Lang.t("ওয়েবসাইট চ্যানেল মিউট বা বন্ধ আছে")
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isOk) cs.onSecondaryContainer else cs.onErrorContainer
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (isOk) {
                                            Lang.t("কোনো স্থায়ী নোটিফিকেশন ছাড়াই অ্যাপের ভেতরে সাইট নোটিফিকেশন কাজ করবে।")
                                        } else {
                                            Lang.t("ওয়েবসাইটের নোটিফিকেশন দেখাতে Android নোটিফিকেশন চালু করুন।")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = (if (isOk) cs.onSecondaryContainer else cs.onErrorContainer).copy(alpha = 0.85f)
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (!hasRuntimePerm && Build.VERSION.SDK_INT >= 33) {
                                    Button(
                                        onClick = { permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("site_notif_grant_os_perm_button")
                                    ) {
                                        Text(Lang.t("অনুমতি দিন"), maxLines = 1)
                                    }
                                } else {
                                    FilledTonalButton(
                                        onClick = {
                                            openSystemNotificationSettings(
                                                context,
                                                openWebChannel = systemAllowed && Build.VERSION.SDK_INT >= 26
                                            )
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("site_notif_open_system_settings_button")
                                    ) {
                                        Text(Lang.t("Android সেটিংস"), maxLines = 1)
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (!Notify.allowed(context) && Build.VERSION.SDK_INT >= 33) {
                                            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            return@OutlinedButton
                                        }
                                        val sent = Notify.postWebNotification(
                                            context = context,
                                            jsId = "test_${System.currentTimeMillis()}",
                                            originHost = "cryndal.browser",
                                            pageUrl = "",
                                            title = Lang.t("টেস্ট নোটিফিকেশন"),
                                            body = Lang.t("ওয়েবসাইট নোটিফিকেশন সঠিকভাবে কাজ করছে!"),
                                            tag = "cryndal_test_notif"
                                        )
                                        Toast.makeText(
                                            context,
                                            if (sent) Lang.t("টেস্ট নোটিফিকেশন পাঠানো হয়েছে")
                                            else Lang.t("নোটিফিকেশন পাঠানো যায়নি — Android সেটিংস দেখুন"),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    },
                                    modifier = Modifier.testTag("site_notif_send_test_button")
                                ) {
                                    Text(Lang.t("টেস্ট পাঠান"), maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Default Behavior (Chrome-style)
                item(key = "default_behavior") {
                    SectionLabel(Lang.t("ডিফল্ট আচরণ"))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            BehaviorOptionRow(
                                title = Lang.t("সাইটগুলোকে নোটিফিকেশন পাঠানোর অনুমতি জিজ্ঞাসা করতে দিন"),
                                subtitle = Lang.t("Chrome-এর মতো প্রতিটি সাইটের জন্য আলাদাভাবে অনুমতি চাইবে"),
                                selected = webNotificationsEnabled,
                                tag = "site_notif_behavior_allow_radio",
                                onClick = {
                                    if (!hasRuntimePerm && Build.VERSION.SDK_INT >= 33) {
                                        permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        webNotificationsEnabled = true
                                        prefs.edit().putBoolean(BrowserViewModel.PREF_WEB_NOTIF_ENABLED, true).apply()
                                        onSettingsChanged()
                                    }
                                }
                            )
                            HorizontalDivider(
                                color = cs.outlineVariant.copy(alpha = 0.65f),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            BehaviorOptionRow(
                                title = Lang.t("সাইটগুলোকে নোটিফিকেশন পাঠাতে দেবেন না"),
                                subtitle = Lang.t("কোনো ওয়েবসাইট নোটিফিকেশন পাঠাতে বা অনুমতি চাইতে পারবে না"),
                                selected = !webNotificationsEnabled,
                                tag = "site_notif_behavior_block_radio",
                                onClick = {
                                    webNotificationsEnabled = false
                                    prefs.edit().putBoolean(BrowserViewModel.PREF_WEB_NOTIF_ENABLED, false).apply()
                                    onSettingsChanged()
                                }
                            )
                        }
                    }
                }

                // Background Keep-Alive (Optional, OFF by default)
                item(key = "bg_keep_alive") {
                    SectionLabel(Lang.t("ব্যাকগ্রাউন্ড আচরণ"))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(1.dp, cs.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val next = !bgKeepAlive
                                        bgKeepAlive = next
                                        prefs.edit().putBoolean(BrowserViewModel.PREF_WEB_NOTIF_BG_KEEP_ALIVE, next).apply()
                                        onSettingsChanged()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                                    .testTag("site_notif_bg_keepalive_switch"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = Lang.t("অন্য অ্যাপে গেলেও নোটিফিকেশন ট্যাব সচল রাখুন"),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Medium,
                                        color = cs.onSurface
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = Lang.t("ঐচ্ছিক — চালু রাখলে Android-এর নিয়মে নোটিফিকেশন প্যানেলে একটি স্থায়ী আইকন দেখাবে। বন্ধ রাখলে কোনো স্থায়ী নোটিফিকেশন থাকবে না।"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Switch(
                                    checked = bgKeepAlive && webNotificationsEnabled,
                                    enabled = webNotificationsEnabled,
                                    onCheckedChange = { enabled ->
                                        bgKeepAlive = enabled
                                        prefs.edit().putBoolean(BrowserViewModel.PREF_WEB_NOTIF_BG_KEEP_ALIVE, enabled).apply()
                                        onSettingsChanged()
                                    }
                                )
                            }
                            HorizontalDivider(
                                color = cs.outlineVariant.copy(alpha = 0.55f),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_info),
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = Lang.t("অ্যাপের ভেতরে অন্য ট্যাবে থাকলেও অনুমোদিত সাইট থেকে নোটিফিকেশন আসবে। অ্যাপ পুরো বন্ধ থাকা অবস্থায় Chrome-এর মতো পুশ নোটিফিকেশন Google FCM ছাড়া Android WebView-এ সমর্থিত নয়।"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Search filter when there are multiple saved sites
                if (entries.size >= 4) {
                    item(key = "search_sites") {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_search),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_close),
                                            contentDescription = stringResource(R.string.cd_close)
                                        )
                                    }
                                }
                            } else null,
                            placeholder = { Text(Lang.t("সাইট খুঁজুন…")) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("site_notif_search_input")
                        )
                    }
                }

                // Allowed Sites Section
                item(key = "allowed_header") {
                    SectionLabelWithCount(
                        title = Lang.t("অনুমোদিত"),
                        count = allowedSites.size
                    )
                }

                if (allowedSites.isEmpty()) {
                    item(key = "allowed_empty") {
                        EmptySitesCard(
                            text = if (searchQuery.isNotBlank()) {
                                Lang.t("কোনো অনুমোদিত সাইট মিলেনি")
                            } else {
                                Lang.t("এখনো কোনো সাইটকে অনুমতি দেওয়া হয়নি")
                            }
                        )
                    }
                } else {
                    items(allowedSites, key = { "allow_${it.origin}" }) { entry ->
                        SitePermRowCard(
                            entry = entry,
                            isAllowed = true,
                            onToggle = { setSitePermission(entry.origin, "denied") },
                            onReset = { setSitePermission(entry.origin, null) },
                            onOpen = {
                                onBack()
                                onOpenUrlInBrowser(entry.origin)
                            }
                        )
                    }
                }

                // Blocked Sites Section
                item(key = "blocked_header") {
                    Spacer(Modifier.height(4.dp))
                    SectionLabelWithCount(
                        title = Lang.t("ব্লক করা"),
                        count = blockedSites.size
                    )
                }

                if (blockedSites.isEmpty()) {
                    item(key = "blocked_empty") {
                        EmptySitesCard(
                            text = if (searchQuery.isNotBlank()) {
                                Lang.t("কোনো ব্লক করা সাইট মিলেনি")
                            } else {
                                Lang.t("কোনো সাইট ব্লক করা হয়নি")
                            }
                        )
                    }
                } else {
                    items(blockedSites, key = { "block_${it.origin}" }) { entry ->
                        SitePermRowCard(
                            entry = entry,
                            isAllowed = false,
                            onToggle = { setSitePermission(entry.origin, "granted") },
                            onReset = { setSitePermission(entry.origin, null) },
                            onOpen = {
                                onBack()
                                onOpenUrlInBrowser(entry.origin)
                            }
                        )
                    }
                }

                item(key = "bottom_space") {
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (showAddDialog) {
        var input by remember { mutableStateOf("") }
        var allowChoice by remember { mutableStateOf(true) }
        var invalidError by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(Lang.t("সাইট যোগ করুন"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = {
                            input = it
                            invalidError = false
                        },
                        singleLine = true,
                        label = { Text(Lang.t("ওয়েবসাইটের ঠিকানা")) },
                        placeholder = { Text("https://example.com") },
                        isError = invalidError,
                        supportingText = if (invalidError) {
                            { Text(Lang.t("সঠিক ওয়েবসাইটের ঠিকানা লিখুন")) }
                        } else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("site_notif_add_url_input")
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { allowChoice = true }
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(selected = allowChoice, onClick = { allowChoice = true })
                        Spacer(Modifier.width(6.dp))
                        Text(Lang.t("অনুমতি দিন"))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { allowChoice = false }
                            .padding(vertical = 4.dp)
                    ) {
                        RadioButton(selected = !allowChoice, onClick = { allowChoice = false })
                        Spacer(Modifier.width(6.dp))
                        Text(Lang.t("ব্লক করুন"))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val origin = normalizeOriginInput(input)
                        if (origin == null) {
                            invalidError = true
                            return@Button
                        }
                        setSitePermission(origin, if (allowChoice) "granted" else "denied")
                        showAddDialog = false
                    },
                    modifier = Modifier.testTag("site_notif_add_confirm_button")
                ) {
                    Text(Lang.t("সংরক্ষণ করুন"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(Lang.t("বাতিল"))
                }
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(Lang.t("সব রিসেট করুন"), fontWeight = FontWeight.Bold) },
            text = { Text(Lang.t("সব ওয়েবসাইটের নোটিফিকেশন অনুমতি মুছে ফেলা হবে। সাইটগুলো আবার অনুমতি চাইবে।")) },
            confirmButton = {
                Button(
                    onClick = {
                        val ed = prefs.edit()
                        val prefix = BrowserViewModel.PREF_WEB_NOTIF_PREFIX
                        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { ed.remove(it) }
                        ed.apply()
                        showResetConfirm = false
                        refreshTick++
                        onSettingsChanged()
                    },
                    modifier = Modifier.testTag("site_notif_reset_confirm_button")
                ) {
                    Text(Lang.t("রিসেট"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(Lang.t("বাতিল"))
                }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
    )
}

@Composable
private fun SectionLabelWithCount(title: String, count: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun BehaviorOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(6.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptySitesCard(text: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )
    }
}

@Composable
private fun SitePermRowCard(
    entry: SiteNotifEntry,
    isAllowed: Boolean,
    onToggle: () -> Unit,
    onReset: () -> Unit,
    onOpen: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { menuExpanded = true }
            .testTag("site_notif_item_${entry.host}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = if (isAllowed) cs.primaryContainer else cs.errorContainer,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(
                            if (isAllowed) R.drawable.ic_notifications else R.drawable.ic_block
                        ),
                        contentDescription = null,
                        tint = if (isAllowed) cs.primary else cs.error,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.host,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.origin,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("site_notif_more_${entry.host}")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = Lang.t("আরও অপশন")
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(if (isAllowed) Lang.t("ব্লক করুন") else Lang.t("অনুমতি দিন"))
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(
                                    if (isAllowed) R.drawable.ic_block else R.drawable.ic_notifications
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggle()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(Lang.t("খুলুন")) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_open_in_new),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onOpen()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(Lang.t("রিসেট করুন (আবার জিজ্ঞাসা করবে)")) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onReset()
                        }
                    )
                }
            }
        }
    }
}
