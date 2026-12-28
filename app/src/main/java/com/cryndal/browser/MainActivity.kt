/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.WebChromeClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.core.RefreshRate
import com.cryndal.browser.media.Notify
import com.cryndal.browser.media.Pot
import com.cryndal.browser.security.Creds
import com.cryndal.browser.ui.AdBlockRoute
import com.cryndal.browser.ui.BrowserRoute
import com.cryndal.browser.ui.ExtensionsRoute
import com.cryndal.browser.ui.PasswordsRoute
import com.cryndal.browser.ui.ProfileRoute
import com.cryndal.browser.ui.SettingsRoute
import com.cryndal.browser.ui.SiteNotificationsRoute
import com.cryndal.browser.ui.WatchRoute
import com.cryndal.browser.ui.adblock.AdBlockScreen
import com.cryndal.browser.ui.browser.BrowserScreen
import com.cryndal.browser.ui.browser.BrowserViewModel
import com.cryndal.browser.ui.browser.PendingDownloadPerm
import com.cryndal.browser.ui.extensions.ExtensionsScreen
import com.cryndal.browser.ui.notifications.SiteNotificationsScreen
import com.cryndal.browser.ui.passwords.PasswordsScreen
import com.cryndal.browser.ui.player.PlayerActivity
import com.cryndal.browser.ui.profile.ProfileScreen
import com.cryndal.browser.ui.settings.SettingsScreen
import com.cryndal.browser.ui.theme.CryndalTheme
import com.cryndal.browser.ui.theme.resolveCryndalColors
import com.cryndal.browser.ui.watch.WatchScreen
import com.cryndal.browser.watch.WatchUrlGuard

class MainActivity : ComponentActivity() {

    private val viewModel: BrowserViewModel by viewModels()

    @OptIn(UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        val safeState = try {
            savedInstanceState?.apply { keySet() }
        } catch (_: Throwable) {
            null
        }
        super.onCreate(safeState)
        runSafe("RefreshRate.apply") { RefreshRate.apply(this) }
        runSafe("Pot.setHostActivity") { Pot.setHostActivity(this) }
        runSafe("handleIncomingIntent") { handleIncomingIntent(intent, isLaunch = true) }

        try {
            setContent {
                StartupContent()
            }
        } catch (t: Throwable) {
            CrashReporter.record(this, "MainActivity.setContent", t)
            try {
                setContentView(android.widget.TextView(this).apply {
                    text = getString(R.string.startup_crash_fallback)
                    textSize = 16f
                    setPadding(48, 96, 48, 48)
                })
            } catch (_: Throwable) {
            }
        }
    }

    @OptIn(UnstableApi::class)
    @androidx.compose.runtime.Composable
    private fun StartupContent() {
        run {
            val themeMode by viewModel.themeMode.collectAsState()
            val materialYou by viewModel.materialYou.collectAsState()
            val langCode by Lang.langFlow.collectAsState()
            val (_, isDark) = resolveCryndalColors(themeMode, materialYou)

            var pendingPermDownload by remember { mutableStateOf<PendingDownloadPerm?>(null) }

            val fileChooserLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { res ->
                val uris = WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data)
                viewModel.deliverFileChooserResult(uris)
            }

            val permLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { _ ->
                val pending = pendingPermDownload
                pendingPermDownload = null
                if (pending != null) {
                    val storageOk = Build.VERSION.SDK_INT >= 29 ||
                        ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        ) == PackageManager.PERMISSION_GRANTED
                    if (storageOk) {
                        viewModel.proceedDownload(
                            pending.url,
                            pending.ua,
                            pending.cd,
                            pending.mime,
                            pending.length,
                            pending.customFileName,
                            pending.dataUrlPayload
                        )
                    } else {
                        Toast.makeText(
                            this,
                            Lang.t("সেভ করার অনুমতি দিন, তারপর নামান"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }

            LaunchedEffect(Unit) {
                viewModel.onStartupUpdateCheck()
            }

            LaunchedEffect(Unit) {
                viewModel.toastEvents.collect { msg ->
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }

            val playerLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.StartActivityForResult()
            ) { res ->
                if (res.resultCode == PlayerActivity.RESULT_FALLBACK_WEB) {
                    val pageUrl = res.data?.getStringExtra("pageUrl")
                    viewModel.markInlinePlaybackFallback(pageUrl)
                }
            }

            LaunchedEffect(Unit) {
                viewModel.playerEvents.collect { req ->
                    val i = Intent(this@MainActivity, PlayerActivity::class.java).apply {
                        putExtra("url", req.url)
                        if (req.audioUrl.isNotEmpty()) putExtra("audioUrl", req.audioUrl)
                        putExtra("title", req.title)
                        putExtra("cookie", req.cookie)
                        putExtra("referer", req.referer)
                        putExtra("origin", req.origin)
                        putExtra("pageUrl", req.pageUrl)
                        putExtra("agent", req.agent)
                        putExtra("isIncognito", req.isIncognito)
                        if (req.qualitiesJson.isNotEmpty()) putExtra("qualitiesJson", req.qualitiesJson)
                        if (req.url.startsWith("content://") || req.url.startsWith("file://")) {
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    }
                    try {
                        playerLauncher.launch(i)
                    } catch (_: Exception) {
                    }
                }
            }

            LaunchedEffect(Unit) {
                viewModel.apkInstallEvents.collect { uri ->
                    viewModel.buildApkInstallIntent(uri)?.let { installIntent ->
                        try {
                            startActivity(installIntent)
                        } catch (_: Exception) {
                        }
                    }
                }
            }

            LaunchedEffect(Unit) {
                viewModel.fileChooserEvents.collect { chooserIntent ->
                    try {
                        fileChooserLauncher.launch(chooserIntent)
                    } catch (_: Exception) {
                        viewModel.deliverFileChooserResult(null)
                    }
                }
            }

            LaunchedEffect(Unit) {
                viewModel.permissionEvents.collect { pending ->
                    pendingPermDownload = pending
                    val req = buildList {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        if (Build.VERSION.SDK_INT < 29 &&
                            ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.WRITE_EXTERNAL_STORAGE
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        }
                    }
                    if (req.isNotEmpty()) {
                        permLauncher.launch(req.toTypedArray())
                    } else {
                        pendingPermDownload = null
                        viewModel.proceedDownload(
                            pending.url,
                            pending.ua,
                            pending.cd,
                            pending.mime,
                            pending.length,
                            pending.customFileName,
                            pending.dataUrlPayload
                        )
                    }
                }
            }

            CryndalTheme(themeMode = themeMode, materialYou = materialYou) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (Lang.isRtl(langCode)) {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    }
                ) {
                    val navController = rememberNavController()
                    val pendingWatchFocus by viewModel.pendingWatchMonitorFocus.collectAsState()
                    LaunchedEffect(pendingWatchFocus) {
                        val focusId = pendingWatchFocus
                        if (!focusId.isNullOrBlank()) {
                            viewModel.consumePendingWatchMonitorFocus()
                            navController.navigate(WatchRoute(focusMonitorId = focusId)) {
                                launchSingleTop = true
                            }
                        }
                    }
                    val pendingBannerRoute by viewModel.pendingBannerRoute.collectAsState()
                    LaunchedEffect(pendingBannerRoute) {
                        val target = pendingBannerRoute
                        if (!target.isNullOrBlank()) {
                            viewModel.consumePendingBannerRoute()
                            val dest: Any? = when (target) {
                                "settings", "theme" -> SettingsRoute
                                "extensions" -> ExtensionsRoute
                                "notifications" -> SiteNotificationsRoute
                                "watch" -> WatchRoute()
                                "adblock" -> AdBlockRoute
                                "profile" -> ProfileRoute
                                "passwords" -> PasswordsRoute
                                else -> null
                            }
                            if (dest != null) {
                                navController.navigate(dest) { launchSingleTop = true }
                            }
                        }
                    }
                    NavHost(
                        navController = navController,
                        startDestination = BrowserRoute,
                        enterTransition = {
                            slideInHorizontally(tween(160)) { it / 6 } + fadeIn(tween(140))
                        },
                        exitTransition = { fadeOut(tween(120)) },
                        popEnterTransition = { fadeIn(tween(140)) },
                        popExitTransition = {
                            slideOutHorizontally(tween(150)) { it / 6 } + fadeOut(tween(130))
                        }
                    ) {
                        composable<BrowserRoute> {
                            BrowserScreen(
                                viewModel = viewModel,
                                isDarkTheme = isDark,
                                onOpenSettings = { navController.navigate(SettingsRoute) },
                                onOpenProfile = { navController.navigate(ProfileRoute) },
                                onOpenPasswords = { navController.navigate(PasswordsRoute) },
                                onOpenExtensions = { navController.navigate(ExtensionsRoute) },
                                onOpenAdBlock = { navController.navigate(AdBlockRoute) },
                                onOpenWatch = { focusId -> navController.navigate(WatchRoute(focusId)) }
                            )
                        }

                        composable<SettingsRoute> {
                            SettingsScreen(
                                onBack = { navController.popBackStack() },
                                onOpenPasswords = { navController.navigate(PasswordsRoute) },
                                onSettingsChanged = { viewModel.onSettingsUpdated() },
                                onPrepareBackup = { viewModel.prepareForBackup() },
                                onBackupRestored = { viewModel.markRestoredForRestart() },
                                onOpenExtensions = { navController.navigate(ExtensionsRoute) },
                                onOpenAdBlock = { navController.navigate(AdBlockRoute) },
                                onOpenWatch = { navController.navigate(WatchRoute()) },
                                onOpenSiteNotifications = { navController.navigate(SiteNotificationsRoute) }
                            )
                        }

                        composable<ProfileRoute> {
                            ProfileScreen(
                                onBack = { navController.popBackStack() },
                                onOpenPasswords = { navController.navigate(PasswordsRoute) },
                                onProfileUpdated = { viewModel.onSettingsUpdated() },
                                onPrepareBackup = { viewModel.prepareForBackup() },
                                onBackupRestored = { viewModel.markRestoredForRestart() }
                            )
                        }

                        composable<PasswordsRoute> {
                            PasswordsScreen(
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<ExtensionsRoute> {
                            ExtensionsScreen(
                                onBack = { navController.popBackStack() },
                                onOpenUrlInBrowser = { url -> viewModel.openTab(url, incognito = false) },
                                onExtensionsChanged = { viewModel.refreshExtensionsState() }
                            )
                        }

                        composable<AdBlockRoute> {
                            AdBlockScreen(
                                onBack = { navController.popBackStack() },
                                onSettingsChanged = { viewModel.onSettingsUpdated() }
                            )
                        }

                        composable<SiteNotificationsRoute> {
                            SiteNotificationsScreen(
                                onBack = { navController.popBackStack() },
                                onSettingsChanged = { viewModel.onSettingsUpdated() },
                                onOpenUrlInBrowser = { url -> viewModel.openTab(url, incognito = false) }
                            )
                        }

                        composable<WatchRoute> { backStackEntry ->
                            val route = backStackEntry.toRoute<WatchRoute>()
                            val tabs by viewModel.tabs.collectAsState()
                            val activeTabId by viewModel.activeTabId.collectAsState()
                            val activeTab = tabs.firstOrNull { it.id == activeTabId }
                            val prefillUrl = if (activeTab != null && !activeTab.isIncognito) {
                                WatchUrlGuard.sanitizeUrl(activeTab.url).orEmpty()
                            } else {
                                ""
                            }
                            val prefillTitle = if (prefillUrl.isNotEmpty()) activeTab?.title.orEmpty() else ""
                            WatchScreen(
                                focusMonitorId = route.focusMonitorId,
                                initialPageTitle = prefillTitle,
                                initialPageUrl = prefillUrl,
                                onBack = { navController.popBackStack() },
                                onOpenUrlInBrowser = { url ->
                                    navController.popBackStack()
                                    viewModel.openTab(url, incognito = false)
                                },
                                onPickSectionOnCurrentPage = if (prefillUrl.isNotEmpty()) {
                                    {
                                        navController.popBackStack(BrowserRoute, inclusive = false)
                                        viewModel.startWatchSectionPicker()
                                    }
                                } else null
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        runSafe("onNewIntent") { handleIncomingIntent(intent, isLaunch = false) }
    }

    override fun onResume() {
        super.onResume()
        runSafe("onResume.RefreshRate") { RefreshRate.apply(this) }
        runSafe("onResume.resumeWebViews") { viewModel.resumeWebViews() }
        runSafe("onResume.refreshDefaultBrowserStatus") { viewModel.refreshDefaultBrowserStatus() }
    }

    override fun onPause() {
        runSafe("onPause.saveSession") { viewModel.saveSession(sync = true) }
        runSafe("onPause.pauseWebViews") { viewModel.pauseWebViews() }
        super.onPause()
    }

    override fun onDestroy() {
        runSafe("onDestroy.Pot") { Pot.setHostActivity(null) }
        super.onDestroy()
    }

    private inline fun runSafe(tag: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            CrashReporter.record(this, "MainActivity.$tag", t)
        }
    }

    private fun handleIncomingIntent(intent: Intent?, isLaunch: Boolean) {
        if (intent == null) return
        if (intent.action == Notify.ACTION_OPEN_WATCH_ALERT) {
            if (!Notify.isValidWatchNotificationIntent(this, intent)) return
            val watchId = intent.getStringExtra(Notify.EXTRA_WATCH_ID)?.trim().orEmpty()
            if (watchId.isNotEmpty()) {
                viewModel.requestOpenWatchMonitor(watchId)
            }
            return
        }
        if (intent.action == Notify.ACTION_OPEN_WEB_NOTIFICATION) {
            if (!Notify.isValidWebNotificationIntent(this, intent)) return
            val notifUrl = intent.getStringExtra(Notify.EXTRA_WEB_NOTIF_URL)?.trim().orEmpty()
            if (isSafeHttpUrl(notifUrl)) {
                viewModel.openFromNotification(notifUrl)
            }
            return
        }
        if (intent.action != Intent.ACTION_VIEW) return
        val data: Uri = intent.data ?: return
        val scheme = data.scheme?.lowercase(java.util.Locale.ROOT)
        if (scheme != "http" && scheme != "https") return
        val url = data.toString()
        if (!isSafeHttpUrl(url)) return
        val prefs = PrefsStore.prefs(this)
        if (!isLaunch && !prefs.getBoolean("newtab", true)) {
            viewModel.go(url)
        } else {
            viewModel.openTab(url, incognito = false)
        }
    }

    companion object {
        private const val MAX_INCOMING_URL_LENGTH = 4096

        internal fun isSafeHttpUrl(url: String?): Boolean {
            if (url.isNullOrBlank() || url.length > MAX_INCOMING_URL_LENGTH) return false
            return Creds.originOf(url) != null
        }
    }
}
