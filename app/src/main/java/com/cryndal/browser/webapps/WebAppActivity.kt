/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.webapps

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.cryndal.browser.MainActivity
import com.cryndal.browser.R
import com.cryndal.browser.core.AdBlock
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.core.ProxyManager
import com.cryndal.browser.security.Creds
import com.cryndal.browser.security.CryndalShield
import com.cryndal.browser.security.ShieldVerdict
import com.cryndal.browser.security.WebSecurity
import com.cryndal.browser.ui.browser.CryndalShieldWarningDialog
import com.cryndal.browser.ui.theme.CryndalTheme
import com.cryndal.browser.ui.theme.ThemeMode
import java.io.ByteArrayInputStream
import java.util.Locale

/**
 * Dedicated standalone document Activity so each saved Web App opens in its own
 * independent Android window / Recents card while preserving normal browser cookies,
 * AdBlock, Proxy, Cryndal Shield, and HTTPS/SSL protections.
 */
class WebAppActivity : ComponentActivity() {

    private var webView: WebView? = null
    private var appState by mutableStateOf<SavedWebApp?>(null)
    private var currentUrl by mutableStateOf("")
    private var pageTitle by mutableStateOf("")
    private var isLoading by mutableStateOf(false)
    private var loadProgress by mutableFloatStateOf(0f)
    private var pendingShield by mutableStateOf<ShieldVerdict?>(null)
    private var pendingSsl by mutableStateOf<Pair<String, SslErrorHandler>?>(null)

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val prefs = PrefsStore.prefs(this)
        Lang.init(this, prefs)
        ProxyManager.init(this)
        ProxyManager.applyToWebView(this)
        CryndalShield.init(this)
        WebAppStore.init(this)

        val app = resolveWebAppFromIntent(intent)
        if (app == null || !WebSecurity.isSafeHttpUrl(app.startUrl)) {
            finish()
            return
        }
        appState = app
        currentUrl = app.startUrl
        pageTitle = app.name
        applyTaskDescription(app)

        val themeMode = prefs.getString("theme", ThemeMode.SYSTEM) ?: ThemeMode.SYSTEM
        val materialYou = prefs.getBoolean("materialyou", true)

        setContent {
            val activeApp = appState ?: return@setContent
            CryndalTheme(
                themeMode = themeMode,
                materialYou = materialYou
            ) {
                val cs = MaterialTheme.colorScheme
                val brandColor = parseBrandColor(activeApp.themeColorHex) ?: cs.surfaceContainerLowest
                val onBrand = if (brandColor.luminance() > 0.45f) Color(0xFF0F172A) else Color.White
                val hostLabel = Creds.hostOf(currentUrl.ifBlank { activeApp.startUrl }) ?: activeApp.startUrl

                BackHandler {
                    val wv = webView
                    when {
                        pendingShield != null -> pendingShield = null
                        pendingSsl != null -> {
                            pendingSsl?.second?.cancel()
                            pendingSsl = null
                        }
                        wv != null && wv.canGoBack() -> wv.goBack()
                        else -> finish()
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    Surface(
                        color = brandColor,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .height(48.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        val wv = webView
                                        if (wv != null && wv.canGoBack()) wv.goBack() else finish()
                                    },
                                    modifier = Modifier.testTag("webapp_window_back_button")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_arrow_back),
                                        contentDescription = Lang.t("ফিরে যান"),
                                        tint = onBrand,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 4.dp)
                                ) {
                                    Text(
                                        text = activeApp.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = onBrand,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = hostLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = onBrand.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { webView?.reload() },
                                    modifier = Modifier.testTag("webapp_window_refresh_button")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_refresh),
                                        contentDescription = Lang.t("রিলোড"),
                                        tint = onBrand,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { openInMainBrowser(currentUrl.ifBlank { activeApp.startUrl }) },
                                    modifier = Modifier.testTag("webapp_window_open_browser_button")
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_open_in_new),
                                        contentDescription = Lang.t("ব্রাউজারে খুলুন"),
                                        tint = onBrand,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = onBrand.copy(alpha = 0.16f),
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                            androidx.compose.animation.AnimatedVisibility(
                                visible = isLoading,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier.align(Alignment.BottomCenter)
                            ) {
                                LinearProgressIndicator(
                                    progress = { loadProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.dp),
                                    color = if (onBrand == Color.White) Color.White else cs.primary,
                                    trackColor = onBrand.copy(alpha = 0.18f)
                                )
                            }
                        }
                    }

                    AndroidView(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                settings.javaScriptEnabled = prefs.getBoolean("js", true)
                                settings.domStorageEnabled = true
                                settings.databaseEnabled = true
                                settings.loadsImagesAutomatically = prefs.getBoolean("images", true)
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.setSupportZoom(true)
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.mediaPlaybackRequiresUserGesture = true
                                settings.setSupportMultipleWindows(false)

                                val wv = this
                                CookieManager.getInstance().apply {
                                    setAcceptCookie(true)
                                    setAcceptThirdPartyCookies(wv, true)
                                }

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        loadProgress = newProgress / 100f
                                        isLoading = newProgress in 1..99
                                    }

                                    override fun onReceivedTitle(view: WebView?, title: String?) {
                                        if (!title.isNullOrBlank()) {
                                            pageTitle = title
                                        }
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        val reqUri = request?.url ?: return null
                                        if (!request.isForMainFrame &&
                                            prefs.getBoolean("adblock", true) &&
                                            AdBlock.isBlocked(reqUri.host)
                                        ) {
                                            return WebResourceResponse(
                                                "text/plain",
                                                "utf-8",
                                                ByteArrayInputStream(ByteArray(0))
                                            )
                                        }
                                        return null
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val uri = request?.url ?: return true
                                        val target = uri.toString()
                                        if (!WebSecurity.isSafeHttpUrl(target)) {
                                            return true
                                        }
                                        if (CryndalShield.isEnabled(ctx)) {
                                            val verdict = CryndalShield.inspectRedirect(currentUrl, target, ctx)
                                            if (verdict.shouldWarn && !CryndalShield.isBypassed(verdict.host, false)) {
                                                pendingShield = verdict
                                                return true
                                            }
                                        }
                                        return false
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        if (!url.isNullOrBlank()) currentUrl = url
                                        isLoading = true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        if (!url.isNullOrBlank()) currentUrl = url
                                        isLoading = false
                                    }

                                    override fun onReceivedSslError(
                                        view: WebView?,
                                        handler: SslErrorHandler?,
                                        error: SslError?
                                    ) {
                                        if (handler == null) return
                                        val badUrl = error?.url ?: currentUrl
                                        pendingSsl = badUrl to handler
                                    }
                                }

                                webView = this
                                loadUrl(activeApp.startUrl)
                            }
                        }
                    )
                }

                pendingShield?.let { verdict ->
                    CryndalShieldWarningDialog(
                        verdict = verdict,
                        onGoBack = { pendingShield = null },
                        onContinue = { rememberHost ->
                            CryndalShield.allowHost(this@WebAppActivity, verdict.host, isIncognito = false, remember = rememberHost)
                            pendingShield = null
                            webView?.loadUrl(verdict.url)
                        }
                    )
                }

                pendingSsl?.let { (badUrl, handler) ->
                    AlertDialog(
                        onDismissRequest = {
                            handler.cancel()
                            pendingSsl = null
                        },
                        title = { Text(Lang.t("সার্টিফিকেট সমস্যা")) },
                        text = {
                            Text(
                                "${Lang.t("এই সাইটের নিরাপত্তা সার্টিফিকেট ঠিক নেই। তবুও খুললে তথ্য ঝুঁকিতে থাকতে পারে।")}\n\n${Creds.hostOf(badUrl) ?: badUrl}"
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    handler.cancel()
                                    pendingSsl = null
                                }
                            ) {
                                Text(Lang.t("ফিরে যান (নিরাপদ)"))
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = {
                                    handler.proceed()
                                    pendingSsl = null
                                }
                            ) {
                                Text(Lang.t("তবুও খুলুন"), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val app = resolveWebAppFromIntent(intent) ?: return
        appState = app
        applyTaskDescription(app)
        if (WebSecurity.isSafeHttpUrl(app.startUrl)) {
            currentUrl = app.startUrl
            webView?.loadUrl(app.startUrl)
        }
    }

    override fun onDestroy() {
        try {
            webView?.stopLoading()
            webView?.destroy()
        } catch (_: Exception) {
        }
        webView = null
        super.onDestroy()
    }

    private fun resolveWebAppFromIntent(intent: Intent?): SavedWebApp? {
        if (intent == null) return null
        val byExtra = intent.getStringExtra(WebAppManifestExtractor.EXTRA_WEB_APP_ID)
        if (!byExtra.isNullOrBlank()) {
            return WebAppStore.get(this, byExtra)
        }
        val uri = intent.data ?: return null
        if (uri.scheme.equals("cryndal-webapp", ignoreCase = true) && uri.host.equals("app", ignoreCase = true)) {
            val id = uri.lastPathSegment?.trim()
            if (!id.isNullOrBlank()) return WebAppStore.get(this, id)
        }
        return null
    }

    private fun applyTaskDescription(app: SavedWebApp) {
        val label = app.name.trim().ifBlank { Creds.hostOf(app.startUrl) ?: "Web App" }
        val icon = WebAppManifestExtractor.buildMonogramIcon(label, app.themeColorHex, 192)
        val colorInt = parseBrandColor(app.themeColorHex)?.toArgb() ?: 0xFF1D4ED8.toInt()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                setTaskDescription(
                    ActivityManager.TaskDescription.Builder()
                        .setLabel(label)
                        .setPrimaryColor(colorInt)
                        .build()
                )
            } else {
                @Suppress("DEPRECATION")
                setTaskDescription(ActivityManager.TaskDescription(label, icon, colorInt))
            }
        } catch (_: Exception) {
        }
    }

    private fun parseBrandColor(hex: String): Color? {
        val normalized = WebAppManifestExtractor.normalizeHexColor(hex)
        if (normalized.isBlank()) return null
        return try {
            Color(android.graphics.Color.parseColor(normalized))
        } catch (_: Exception) {
            null
        }
    }

    private fun openInMainBrowser(url: String) {
        if (!WebSecurity.isSafeHttpUrl(url)) return
        val i = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(url)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(i)
    }
}
