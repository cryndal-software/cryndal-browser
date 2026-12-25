/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.watch

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.cryndal.browser.R
import com.cryndal.browser.media.Notify
import com.cryndal.browser.ui.theme.JetBrainsMonoFamily
import com.cryndal.browser.watch.WatchAiSummarizer
import com.cryndal.browser.watch.WatchCheckOutcome
import com.cryndal.browser.watch.WatchDiffEngine
import com.cryndal.browser.watch.WatchDiffLineType
import com.cryndal.browser.watch.WatchEngine
import com.cryndal.browser.watch.WatchInterval
import com.cryndal.browser.watch.WatchMonitor
import com.cryndal.browser.watch.WatchScheduler
import com.cryndal.browser.watch.WatchStore
import com.cryndal.browser.watch.WatchUrlGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class WatchFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    CHANGED("Changed"),
    PAUSED("Paused")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatchScreen(
    focusMonitorId: String? = null,
    initialPageTitle: String = "",
    initialPageUrl: String = "",
    onBack: () -> Unit,
    onOpenUrlInBrowser: (String) -> Unit,
    onPickSectionOnCurrentPage: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        WatchStore.init(context)
        WatchScheduler.sync(context)
    }

    val monitors by WatchStore.monitors.collectAsState()
    var filter by remember { mutableStateOf(WatchFilter.ALL) }
    var checkingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isCheckingAll by remember { mutableStateOf(false) }

    var editingMonitor by remember { mutableStateOf<WatchMonitor?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var diffMonitor by remember { mutableStateOf<WatchMonitor?>(null) }
    var deleteCandidate by remember { mutableStateOf<WatchMonitor?>(null) }

    LaunchedEffect(focusMonitorId, monitors) {
        if (!focusMonitorId.isNullOrBlank()) {
            val target = monitors.firstOrNull { it.id == focusMonitorId }
            if (target != null && diffMonitor == null) {
                diffMonitor = target
                WatchStore.markRead(context, target.id)
                Notify.cancelWatchNotification(context, target.id)
            }
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(
                context,
                "Notification permission denied — changes will still appear in Watch Manager.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun requestNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val activeCount = monitors.count { it.enabled }
    val changedCount = monitors.count { it.hasUnreadChange || it.lastChangedAt > 0L }
    val filteredMonitors = remember(monitors, filter) {
        when (filter) {
            WatchFilter.ALL -> monitors
            WatchFilter.ACTIVE -> monitors.filter { it.enabled }
            WatchFilter.CHANGED -> monitors.filter { it.hasUnreadChange || it.lastChangedAt > 0L }
            WatchFilter.PAUSED -> monitors.filter { !it.enabled }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Cryndal Watch",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$activeCount active · ${monitors.size} total",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("watch_back_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                actions = {
                    if (monitors.any { it.enabled }) {
                        IconButton(
                            onClick = {
                                if (isCheckingAll) return@IconButton
                                isCheckingAll = true
                                scope.launch {
                                    val outcomes = withContext(Dispatchers.IO) {
                                        WatchEngine.runDueMonitors(context, isManual = true)
                                    }
                                    isCheckingAll = false
                                    val changed = outcomes.count { it.changed }
                                    val msg = if (changed > 0) {
                                        "$changed website(s) changed"
                                    } else {
                                        "Checked ${outcomes.size} active monitor(s)"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("watch_check_all_button")
                        ) {
                            if (isCheckingAll) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_refresh),
                                    contentDescription = stringResource(R.string.cd_check_watch)
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = cs.surface
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = cs.primary,
                contentColor = cs.onPrimary,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("watch_add_button")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = "Add watch monitor"
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(cs.background),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Hero Status & Privacy Banner
                item(key = "watch_hero") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            cs.primaryContainer.copy(alpha = 0.72f),
                                            cs.secondaryContainer.copy(alpha = 0.55f)
                                        )
                                    )
                                )
                                .padding(16.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = cs.primary.copy(alpha = 0.14f)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_watch),
                                            contentDescription = null,
                                            tint = cs.primary,
                                            modifier = Modifier
                                                .padding(8.dp)
                                                .size(22.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Battery-Efficient Page Monitoring",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = cs.onSurface
                                        )
                                        Text(
                                            text = "WorkManager · Conditional HTTP (304) · Cookie-free · robots.txt compliant",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    StatPill(
                                        label = "Active",
                                        value = activeCount.toString(),
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatPill(
                                        label = "Changes",
                                        value = changedCount.toString(),
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatPill(
                                        label = "AI",
                                        value = if (WatchAiSummarizer.isConfigured(context)) "Ready" else "Optional",
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                if (onPickSectionOnCurrentPage != null && WatchUrlGuard.sanitizeUrl(initialPageUrl) != null) {
                                    OutlinedButton(
                                        onClick = {
                                            onBack()
                                            onPickSectionOnCurrentPage()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("watch_pick_section_button")
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_ad_mark),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Pick a specific section on current page")
                                    }
                                }
                            }
                        }
                    }
                }

                // Filter Chips
                item(key = "watch_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WatchFilter.entries.forEach { f ->
                            FilterChip(
                                selected = filter == f,
                                onClick = { filter = f },
                                label = { Text(f.label) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("watch_filter_${f.name.lowercase(Locale.US)}")
                            )
                        }
                    }
                }

                if (filteredMonitors.isEmpty()) {
                    item(key = "watch_empty") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_watch),
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = if (monitors.isEmpty()) {
                                        "No websites watched yet"
                                    } else {
                                        "No monitors match \"${filter.label}\""
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Track whole pages or tap a specific section (price, release tag, stock status) and get notified only when meaningful changes happen.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = { showCreateDialog = true },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("watch_empty_add_button")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_add),
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text("Add website monitor")
                                }
                            }
                        }
                    }
                } else {
                    items(filteredMonitors, key = { it.id }) { monitor ->
                        WatchMonitorCard(
                            monitor = monitor,
                            isChecking = monitor.id in checkingIds,
                            onToggleEnabled = { enabled ->
                                if (enabled && monitor.notifyOnChange) {
                                    requestNotificationsIfNeeded()
                                }
                                WatchStore.setEnabled(context, monitor.id, enabled)
                                WatchScheduler.sync(context)
                            },
                            onCheckNow = {
                                if (monitor.id in checkingIds) return@WatchMonitorCard
                                checkingIds = checkingIds + monitor.id
                                scope.launch {
                                    val outcome = withContext(Dispatchers.IO) {
                                        WatchEngine.checkMonitor(context, monitor.id, isManual = true)
                                    }
                                    checkingIds = checkingIds - monitor.id
                                    val msg = when (outcome.status) {
                                        WatchCheckOutcome.OutcomeStatus.CHANGED -> "Change detected: ${outcome.message}"
                                        WatchCheckOutcome.OutcomeStatus.INITIALIZED -> "Baseline snapshot captured"
                                        WatchCheckOutcome.OutcomeStatus.NOT_MODIFIED,
                                        WatchCheckOutcome.OutcomeStatus.UNCHANGED -> "No meaningful changes"
                                        WatchCheckOutcome.OutcomeStatus.BLOCKED_RESTRICTED -> outcome.message
                                        WatchCheckOutcome.OutcomeStatus.SKIPPED_COOLDOWN -> "Please wait before re-checking this host"
                                        WatchCheckOutcome.OutcomeStatus.SKIPPED_NETWORK_POLICY -> outcome.message
                                        WatchCheckOutcome.OutcomeStatus.ERROR -> outcome.message
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onViewDiff = {
                                WatchStore.markRead(context, monitor.id)
                                Notify.cancelWatchNotification(context, monitor.id)
                                diffMonitor = monitor
                            },
                            onEdit = { editingMonitor = monitor },
                            onDelete = { deleteCandidate = monitor },
                            onOpenPage = {
                                WatchStore.markRead(context, monitor.id)
                                Notify.cancelWatchNotification(context, monitor.id)
                                onOpenUrlInBrowser(monitor.url)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        WatchEditorDialog(
            initial = null,
            prefillTitle = initialPageTitle,
            prefillUrl = WatchUrlGuard.sanitizeUrl(initialPageUrl).orEmpty(),
            onDismiss = { showCreateDialog = false },
            onSave = { title, url, selector, interval, notify, unmetered, robots, ignoreNums, aiEnabled ->
                if (notify) requestNotificationsIfNeeded()
                val created = WatchStore.createMonitor(
                    context = context,
                    title = title,
                    url = url,
                    cssSelector = selector,
                    intervalMinutes = interval.minutes,
                    aiSummaryEnabled = aiEnabled,
                    notifyOnChange = notify,
                    requireUnmetered = unmetered,
                    ignoreNumbersNoise = ignoreNums,
                    respectRobotsTxt = robots
                )
                if (created != null) {
                    WatchScheduler.sync(context)
                    showCreateDialog = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            WatchEngine.checkMonitor(context, created.id, isManual = true)
                        }
                    }
                } else {
                    Toast.makeText(context, "Enter a valid public https:// or http:// URL", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    editingMonitor?.let { target ->
        WatchEditorDialog(
            initial = target,
            prefillTitle = target.title,
            prefillUrl = target.url,
            onDismiss = { editingMonitor = null },
            onSave = { title, url, selector, interval, notify, unmetered, robots, ignoreNums, aiEnabled ->
                if (notify) requestNotificationsIfNeeded()
                val selectorChanged = WatchUrlGuard.sanitizeSelector(selector) != target.cssSelector ||
                    WatchUrlGuard.sanitizeUrl(url) != target.url
                val updated = target.copy(
                    title = title,
                    url = url,
                    cssSelector = selector,
                    intervalMinutes = interval.minutes,
                    notifyOnChange = notify,
                    requireUnmetered = unmetered,
                    respectRobotsTxt = robots,
                    ignoreNumbersNoise = ignoreNums,
                    aiSummaryEnabled = aiEnabled,
                    lastSnapshotText = if (selectorChanged) "" else target.lastSnapshotText,
                    lastSnapshotHash = if (selectorChanged) "" else target.lastSnapshotHash,
                    etag = if (selectorChanged) "" else target.etag,
                    lastModified = if (selectorChanged) "" else target.lastModified,
                    lastError = if (selectorChanged) "" else target.lastError
                )
                if (WatchStore.upsert(context, updated)) {
                    WatchScheduler.sync(context)
                    editingMonitor = null
                } else {
                    Toast.makeText(context, "Enter a valid public https:// or http:// URL", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    diffMonitor?.let { current ->
        val fresh = monitors.firstOrNull { it.id == current.id } ?: current
        WatchDiffDialog(
            monitor = fresh,
            onOpenPage = {
                diffMonitor = null
                onOpenUrlInBrowser(fresh.url)
            },
            onRequestAiSummary = { eventIndex ->
                scope.launch {
                    val ev = fresh.history.getOrNull(eventIndex)
                    val before = ev?.beforeText ?: fresh.previousSnapshotText
                    val after = ev?.afterText ?: fresh.lastSnapshotText
                    if (before.isBlank() || after.isBlank()) return@launch
                    val diff = WatchDiffEngine.diff(before, after, fresh.ignoreNumbersNoise)
                    val res = withContext(Dispatchers.IO) {
                        WatchAiSummarizer.summarizeChange(context, fresh.title, diff, before, after)
                    }
                    res.onSuccess { summary ->
                        val nextHist = fresh.history.mapIndexed { idx, item ->
                            if (idx == eventIndex) item.copy(aiSummary = summary) else item
                        }
                        val nextMonitor = fresh.copy(
                            latestAiSummary = if (eventIndex == 0) summary else fresh.latestAiSummary,
                            history = nextHist
                        )
                        WatchStore.upsert(context, nextMonitor)
                    }.onFailure { err ->
                        Toast.makeText(context, err.message ?: "AI summary failed", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = { diffMonitor = null }
        )
    }

    deleteCandidate?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete watch monitor?") },
            text = {
                Text("Remove \"${target.title}\" and all saved snapshots/diffs?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        WatchStore.delete(context, target.id)
                        Notify.cancelWatchNotification(context, target.id)
                        WatchScheduler.sync(context)
                        deleteCandidate = null
                    }
                ) {
                    Text("Delete", color = cs.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun StatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surface.copy(alpha = 0.78f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = cs.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WatchMonitorCard(
    monitor: WatchMonitor,
    isChecking: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
    onViewDiff: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenPage: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val interval = WatchInterval.fromMinutes(monitor.intervalMinutes)
    val borderColor = when {
        monitor.hasUnreadChange -> cs.primary
        monitor.lastError.isNotEmpty() -> cs.error.copy(alpha = 0.65f)
        else -> cs.outlineVariant.copy(alpha = 0.55f)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(if (monitor.hasUnreadChange) 1.5.dp else 1.dp, borderColor),
        tonalElevation = if (monitor.hasUnreadChange) 3.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("watch_card_${monitor.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenPage() }
                ) {
                    Text(
                        text = monitor.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = monitor.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = monitor.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("watch_toggle_${monitor.id}")
                )
            }

            // Badges row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BadgeChip(
                    text = if (monitor.isFullPage) "Full page" else "Section: ${monitor.cssSelector}",
                    bg = cs.surfaceContainerHigh,
                    fg = cs.onSurface
                )
                BadgeChip(
                    text = interval.label,
                    bg = cs.surfaceContainerHigh,
                    fg = cs.onSurfaceVariant
                )
                if (monitor.hasUnreadChange) {
                    BadgeChip(
                        text = "Changed",
                        bg = cs.primaryContainer,
                        fg = cs.onPrimaryContainer
                    )
                } else if (!monitor.enabled) {
                    BadgeChip(
                        text = "Paused",
                        bg = cs.surfaceVariant,
                        fg = cs.onSurfaceVariant
                    )
                }
                if (monitor.aiSummaryEnabled) {
                    BadgeChip(
                        text = "AI Summary",
                        bg = cs.tertiaryContainer,
                        fg = cs.onTertiaryContainer
                    )
                }
            }

            // AI summary or diff snippet or error
            if (monitor.lastError.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.errorContainer.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = monitor.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            } else if (monitor.latestAiSummary.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = cs.tertiaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = monitor.latestAiSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onTertiaryContainer,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            } else if (monitor.latestDiffSummary.isNotBlank()) {
                Text(
                    text = "Latest change: ${monitor.latestDiffSummary} · ${formatRelativeTime(monitor.lastChangedAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.primary,
                    fontWeight = FontWeight.Medium
                )
            } else if (monitor.lastSnapshotText.isNotBlank()) {
                Text(
                    text = monitor.lastSnapshotText.replace('\n', ' '),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (monitor.lastCheckedAt > 0L) {
                        "Checked ${formatRelativeTime(monitor.lastCheckedAt)}"
                    } else {
                        "Not checked yet"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )

                if (monitor.history.isNotEmpty() || monitor.previousSnapshotText.isNotBlank() || monitor.lastSnapshotText.isNotBlank()) {
                    FilledTonalButton(
                        onClick = onViewDiff,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("watch_diff_${monitor.id}")
                    ) {
                        Text(
                            text = if (monitor.history.isNotEmpty() || monitor.previousSnapshotText.isNotBlank()) "View diff" else "Snapshot",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                IconButton(
                    onClick = onCheckNow,
                    enabled = !isChecking,
                    modifier = Modifier.testTag("watch_check_${monitor.id}")
                ) {
                    if (isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = stringResource(R.string.cd_check_watch),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("watch_edit_${monitor.id}")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = stringResource(R.string.cd_edit_watch),
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("watch_delete_${monitor.id}")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.cd_delete_watch),
                        tint = cs.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BadgeChip(
    text: String,
    bg: Color,
    fg: Color
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .widthIn(max = 220.dp)
                .padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun WatchEditorDialog(
    initial: WatchMonitor?,
    prefillTitle: String,
    prefillUrl: String,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        url: String,
        selector: String,
        interval: WatchInterval,
        notify: Boolean,
        unmetered: Boolean,
        robots: Boolean,
        ignoreNums: Boolean,
        aiEnabled: Boolean
    ) -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var title by remember { mutableStateOf(initial?.title ?: prefillTitle) }
    var url by remember { mutableStateOf(initial?.url ?: prefillUrl) }
    var selector by remember { mutableStateOf(initial?.cssSelector ?: "") }
    var interval by remember {
        mutableStateOf(WatchInterval.fromMinutes(initial?.intervalMinutes ?: WatchInterval.HOUR_1.minutes))
    }
    var notify by remember { mutableStateOf(initial?.notifyOnChange ?: true) }
    var unmetered by remember { mutableStateOf(initial?.requireUnmetered ?: false) }
    var robots by remember { mutableStateOf(initial?.respectRobotsTxt ?: true) }
    var ignoreNums by remember { mutableStateOf(initial?.ignoreNumbersNoise ?: false) }
    var aiEnabled by remember { mutableStateOf(initial?.aiSummaryEnabled ?: false) }
    val aiConfigured = remember { WatchAiSummarizer.isConfigured(context) }
    val aiProvider = remember { WatchAiSummarizer.providerLabel(context) }

    val urlValid = WatchUrlGuard.sanitizeUrl(url) != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initial == null) "Add Website Monitor" else "Edit Watch Monitor")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Label") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("watch_editor_title")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Website URL (https://)") },
                    singleLine = true,
                    isError = url.isNotBlank() && !urlValid,
                    supportingText = if (url.isNotBlank() && !urlValid) {
                        { Text("Only public http:// or https:// websites are allowed") }
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("watch_editor_url")
                )
                OutlinedTextField(
                    value = selector,
                    onValueChange = { selector = it },
                    label = { Text("CSS selector (blank = full page)") },
                    placeholder = { Text("#price, .release-tag, main > article") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("watch_editor_selector")
                )

                Text(
                    text = "Check interval",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WatchInterval.entries.forEach { iv ->
                        FilterChip(
                            selected = interval == iv,
                            onClick = { interval = iv },
                            label = { Text(iv.shortLabel) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                EditorSwitchRow("Notify on meaningful changes", notify) { notify = it }
                EditorSwitchRow("Wi-Fi / unmetered network only", unmetered) { unmetered = it }
                EditorSwitchRow("Respect site robots.txt rules", robots) { robots = it }
                EditorSwitchRow("Ignore changing numbers / counters", ignoreNums) { ignoreNums = it }
                EditorSwitchRow(
                    label = if (aiConfigured) {
                        "AI change summary ($aiProvider)"
                    } else {
                        "AI change summary (configure in Cryndal AI)"
                    },
                    checked = aiEnabled
                ) { aiEnabled = it }

                Text(
                    text = "Checks run anonymously via WorkManager without browser cookies or credentials.",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = WatchUrlGuard.sanitizeUrl(url) ?: url
                    onSave(title, clean, selector, interval, notify, unmetered, robots, ignoreNums, aiEnabled)
                },
                enabled = urlValid,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("watch_editor_save")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun EditorSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WatchDiffDialog(
    monitor: WatchMonitor,
    onOpenPage: () -> Unit,
    onRequestAiSummary: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var selectedEventIndex by remember(monitor.id) { mutableIntStateOf(0) }
    var selectedTab by remember { mutableIntStateOf(0) }

    val activeEvent = monitor.history.getOrNull(selectedEventIndex)
    val beforeText = activeEvent?.beforeText ?: monitor.previousSnapshotText
    val afterText = activeEvent?.afterText ?: monitor.lastSnapshotText
    val aiSummary = activeEvent?.aiSummary?.ifBlank { null }
        ?: if (selectedEventIndex == 0) monitor.latestAiSummary else ""

    val diffResult = remember(beforeText, afterText, monitor.ignoreNumbersNoise) {
        if (beforeText.isNotEmpty()) {
            WatchDiffEngine.diff(beforeText, afterText, monitor.ignoreNumbersNoise)
        } else {
            null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 720.dp)
                .heightIn(max = 680.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = monitor.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = activeEvent?.diffSummary?.ifBlank { null }
                                ?: monitor.latestDiffSummary.ifBlank { "Captured snapshot" },
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.primary
                        )
                    }
                    IconButton(onClick = onOpenPage) {
                        Icon(
                            painter = painterResource(R.drawable.ic_open_in_new),
                            contentDescription = "Open website"
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.cd_close)
                        )
                    }
                }

                if (monitor.history.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        monitor.history.forEachIndexed { idx, ev ->
                            FilterChip(
                                selected = selectedEventIndex == idx,
                                onClick = { selectedEventIndex = idx },
                                label = { Text(formatShortDate(ev.detectedAt)) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }

                if (aiSummary.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.tertiaryContainer.copy(alpha = 0.72f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "AI Change Summary",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.onTertiaryContainer
                            )
                            Text(
                                text = aiSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onTertiaryContainer
                            )
                        }
                    }
                } else if (diffResult != null && WatchAiSummarizer.isConfigured(context)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        FilledTonalButton(
                            onClick = { onRequestAiSummary(selectedEventIndex) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ai_assistant),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Summarize diff with AI")
                        }
                    }
                }

                if (diffResult != null) {
                    SecondaryTabRow(selectedTabIndex = selectedTab) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Diff") }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Before / After") }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .padding(16.dp)
                ) {
                    val scrollState = rememberScrollState()
                    if (diffResult == null) {
                        Text(
                            text = afterText.ifBlank { "No snapshot captured yet. Tap Check Now to fetch baseline." },
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 12.sp,
                            color = cs.onSurface,
                            modifier = Modifier.verticalScroll(scrollState)
                        )
                    } else if (selectedTab == 0) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            diffResult.lines.forEach { line ->
                                val (bg, fg, prefix) = when (line.type) {
                                    WatchDiffLineType.ADDED -> Triple(
                                        cs.secondaryContainer.copy(alpha = 0.65f),
                                        cs.onSecondaryContainer,
                                        "+ "
                                    )
                                    WatchDiffLineType.REMOVED -> Triple(
                                        cs.errorContainer.copy(alpha = 0.7f),
                                        cs.onErrorContainer,
                                        "- "
                                    )
                                    WatchDiffLineType.UNCHANGED -> Triple(
                                        Color.Transparent,
                                        cs.onSurfaceVariant,
                                        "  "
                                    )
                                }
                                Text(
                                    text = "$prefix${line.text}",
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    color = fg,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(bg)
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "BEFORE",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.error
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cs.errorContainer.copy(alpha = 0.35f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = beforeText.ifBlank { "(empty)" },
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    color = cs.onSurface,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            Text(
                                text = "AFTER",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = cs.secondary
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = cs.secondaryContainer.copy(alpha = 0.35f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = afterText.ifBlank { "(empty)" },
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp,
                                    color = cs.onSurface,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatRelativeTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "never"
    val diff = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val mins = diff / 60_000L
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "${mins}m ago"
        mins < 1440 -> "${mins / 60}h ago"
        else -> "${mins / 1440}d ago"
    }
}

private fun formatShortDate(timestampMs: Long): String {
    return try {
        SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(timestampMs))
    } catch (_: Exception) {
        ""
    }
}
