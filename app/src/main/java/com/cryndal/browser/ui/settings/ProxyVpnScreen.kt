/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cryndal.browser.R
import com.cryndal.browser.core.Lang
import com.cryndal.browser.core.OrbotProtocol
import com.cryndal.browser.core.ProxyApplyState
import com.cryndal.browser.core.ProxyManager
import com.cryndal.browser.core.ProxyMode
import com.cryndal.browser.core.ProxyScheme
import com.cryndal.browser.core.ProxySettings
import com.cryndal.browser.core.ProxyTestResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxyVpnScreen(
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val savedConfig by ProxyManager.configFlow.collectAsStateWithLifecycle()
    val applyState by ProxyManager.applyStateFlow.collectAsStateWithLifecycle()
    val proxySupported = remember { ProxyManager.isProxyOverrideSupported() }

    var mode by remember { mutableStateOf(savedConfig.mode) }
    var orbotProtocol by remember { mutableStateOf(savedConfig.orbotProtocol) }
    var scheme by remember { mutableStateOf(savedConfig.scheme) }
    var host by remember { mutableStateOf(savedConfig.host) }
    var portText by remember { mutableStateOf(savedConfig.port.toString()) }
    var username by remember { mutableStateOf(savedConfig.username) }
    var password by remember { mutableStateOf(savedConfig.password) }
    var showPassword by remember { mutableStateOf(false) }
    var bypassList by remember { mutableStateOf(savedConfig.bypassList) }
    var bypassLocal by remember { mutableStateOf(savedConfig.bypassLocal) }
    var applyToDownloads by remember { mutableStateOf(savedConfig.applyToDownloads) }

    var orbotInstalled by remember { mutableStateOf(false) }
    var orbotListening by remember { mutableStateOf(false) }
    var checkingOrbot by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<ProxyTestResult?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }

    fun refreshOrbotStatus(targetPort: Int = orbotProtocol.port) {
        scope.launch {
            checkingOrbot = true
            val (installed, open) = withContext(Dispatchers.IO) {
                ProxyManager.isOrbotInstalled(context) to ProxyManager.isLocalPortOpen(
                    port = targetPort
                )
            }
            orbotInstalled = installed
            orbotListening = open
            checkingOrbot = false
        }
    }

    LaunchedEffect(Unit) {
        ProxyManager.init(context)
        val loaded = ProxyManager.current()
        mode = loaded.mode
        orbotProtocol = loaded.orbotProtocol
        scheme = loaded.scheme
        host = loaded.host
        portText = loaded.port.toString()
        username = loaded.username
        password = loaded.password
        bypassList = loaded.bypassList
        bypassLocal = loaded.bypassLocal
        applyToDownloads = loaded.applyToDownloads
        refreshOrbotStatus(loaded.orbotProtocol.port)
    }

    DisposableEffect(lifecycleOwner, orbotProtocol) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshOrbotStatus(orbotProtocol.port)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun buildCandidate(): ProxySettings? {
        return when (mode) {
            ProxyMode.OFF -> ProxySettings(
                mode = ProxyMode.OFF,
                orbotProtocol = orbotProtocol,
                scheme = scheme,
                host = ProxyManager.sanitizeHost(host),
                port = ProxyManager.parsePort(portText) ?: scheme.defaultPort,
                username = username.trim(),
                password = password,
                bypassList = bypassList.trim(),
                bypassLocal = bypassLocal,
                applyToDownloads = applyToDownloads
            )
            ProxyMode.ORBOT -> ProxySettings(
                mode = ProxyMode.ORBOT,
                orbotProtocol = orbotProtocol,
                scheme = scheme,
                host = ProxyManager.sanitizeHost(host),
                port = ProxyManager.parsePort(portText) ?: scheme.defaultPort,
                username = username.trim(),
                password = password,
                bypassList = bypassList.trim(),
                bypassLocal = bypassLocal,
                applyToDownloads = applyToDownloads
            )
            ProxyMode.CUSTOM -> {
                val cleanHost = ProxyManager.sanitizeHost(host)
                val parsedPort = ProxyManager.parsePort(portText)
                if (!ProxyManager.isValidHost(cleanHost) || parsedPort == null) {
                    formError = Lang.t("সঠিক প্রক্সি হোস্ট ও পোর্ট দিন")
                    return null
                }
                formError = null
                ProxySettings(
                    mode = ProxyMode.CUSTOM,
                    orbotProtocol = orbotProtocol,
                    scheme = scheme,
                    host = cleanHost,
                    port = parsedPort,
                    username = username.trim(),
                    password = password,
                    bypassList = bypassList.trim(),
                    bypassLocal = bypassLocal,
                    applyToDownloads = applyToDownloads
                )
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = Lang.t("প্রক্সি ও VPN"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("proxy_back_button")
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = cs.surface,
                    scrolledContainerColor = cs.surfaceContainer
                )
            )
        },
        containerColor = cs.surface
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
                    .widthIn(max = 600.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Active status hero card
                item(key = "status_hero") {
                    val isActive = savedConfig.mode != ProxyMode.OFF && applyState is ProxyApplyState.Applied
                    val heroContainer = when {
                        applyState is ProxyApplyState.Error || applyState is ProxyApplyState.Unsupported ->
                            cs.errorContainer.copy(alpha = 0.65f)
                        isActive -> cs.primaryContainer.copy(alpha = 0.65f)
                        else -> cs.surfaceContainerLow
                    }
                    val heroIconBg = when {
                        applyState is ProxyApplyState.Error || applyState is ProxyApplyState.Unsupported ->
                            cs.errorContainer
                        isActive -> cs.primary
                        else -> cs.surfaceContainerHighest
                    }
                    val heroIconTint = when {
                        applyState is ProxyApplyState.Error || applyState is ProxyApplyState.Unsupported ->
                            cs.onErrorContainer
                        isActive -> cs.onPrimary
                        else -> cs.onSurfaceVariant
                    }
                    val statusText = when (val st = applyState) {
                        is ProxyApplyState.Applied -> st.label
                        is ProxyApplyState.Unsupported -> st.reason
                        is ProxyApplyState.Error -> st.reason
                        ProxyApplyState.Disabled -> Lang.t("সরাসরি সংযোগ (বন্ধ)")
                    }
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = heroContainer,
                        border = BorderStroke(
                            1.dp,
                            if (isActive) cs.primary.copy(alpha = 0.35f) else cs.outlineVariant.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(heroIconBg, RoundedCornerShape(15.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (savedConfig.mode == ProxyMode.ORBOT) R.drawable.ic_shield else R.drawable.ic_lock
                                    ),
                                    contentDescription = null,
                                    tint = heroIconTint,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (savedConfig.mode) {
                                        ProxyMode.OFF -> Lang.t("সরাসরি সংযোগ (বন্ধ)")
                                        ProxyMode.ORBOT -> Lang.t("Orbot (Tor নেটওয়ার্ক)")
                                        ProxyMode.CUSTOM -> Lang.t("কাস্টম প্রক্সি")
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = cs.onSurface
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (!proxySupported) {
                    item(key = "unsupported_warn") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cs.errorContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_info),
                                    contentDescription = null,
                                    tint = cs.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = Lang.t("এই ডিভাইসের WebView প্রক্সি ওভাররাইড সাপোর্ট করে না"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onErrorContainer
                                )
                            }
                        }
                    }
                }

                // Mode selection cards
                item(key = "mode_selector") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ProxyModeCard(
                            selected = mode == ProxyMode.OFF,
                            iconRes = R.drawable.ic_public,
                            title = Lang.t("সরাসরি সংযোগ (বন্ধ)"),
                            subtitle = Lang.t("কোনো প্রক্সি ছাড়াই সাধারণভাবে ব্রাউজ করুন"),
                            testTag = "proxy_mode_off",
                            onClick = {
                                mode = ProxyMode.OFF
                                formError = null
                                testResult = null
                            }
                        )
                        ProxyModeCard(
                            selected = mode == ProxyMode.ORBOT,
                            iconRes = R.drawable.ic_shield,
                            title = Lang.t("Orbot (Tor নেটওয়ার্ক)"),
                            subtitle = Lang.t("ফ্রি প্রাইভেসি রাউটিং — Orbot অ্যাপের মাধ্যমে"),
                            testTag = "proxy_mode_orbot",
                            onClick = {
                                mode = ProxyMode.ORBOT
                                formError = null
                                testResult = null
                                refreshOrbotStatus(orbotProtocol.port)
                            }
                        )
                        ProxyModeCard(
                            selected = mode == ProxyMode.CUSTOM,
                            iconRes = R.drawable.ic_network_log,
                            title = Lang.t("কাস্টম প্রক্সি"),
                            subtitle = Lang.t("নিজের HTTP, HTTPS বা SOCKS5 প্রক্সি সার্ভার ব্যবহার করুন"),
                            testTag = "proxy_mode_custom",
                            onClick = {
                                mode = ProxyMode.CUSTOM
                                testResult = null
                            }
                        )
                    }
                }

                // Orbot configuration panel
                item(key = "orbot_panel") {
                    AnimatedVisibility(
                        visible = mode == ProxyMode.ORBOT,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = Lang.t("প্রক্সি প্রোটোকল"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = cs.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OrbotProtocol.entries.forEach { proto ->
                                        FilterChip(
                                            selected = orbotProtocol == proto,
                                            onClick = {
                                                orbotProtocol = proto
                                                testResult = null
                                                refreshOrbotStatus(proto.port)
                                            },
                                            label = { Text(proto.label) },
                                            modifier = Modifier.testTag("orbot_proto_${proto.id}")
                                        )
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (orbotListening) {
                                        cs.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        cs.surfaceContainerHighest.copy(alpha = 0.6f)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .background(
                                                    if (orbotListening) cs.primary else cs.outline,
                                                    CircleShape
                                                )
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = if (orbotInstalled) {
                                                    Lang.t("Orbot ইনস্টল আছে")
                                                } else {
                                                    Lang.t("Orbot ইনস্টল নেই")
                                                },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = if (orbotListening) {
                                                    Lang.t("Orbot চালু আছে (পোর্ট খোলা)")
                                                } else {
                                                    Lang.t("Orbot চালু করুন এবং Connect চাপুন")
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = cs.onSurfaceVariant
                                            )
                                        }
                                        if (checkingOrbot) {
                                            CircularProgressIndicator(
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            if (orbotInstalled) {
                                                if (!ProxyManager.launchOrbot(context)) {
                                                    ProxyManager.openOrbotWebsite(context)
                                                }
                                            } else {
                                                ProxyManager.openOrbotWebsite(context)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("orbot_open_button")
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_open_in_new),
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (orbotInstalled) Lang.t("Orbot খুলুন") else Lang.t("Orbot ডাউনলোড করুন"),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { refreshOrbotStatus(orbotProtocol.port) },
                                        modifier = Modifier.testTag("orbot_check_button")
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_refresh),
                                            contentDescription = Lang.t("স্ট্যাটাস চেক করুন"),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Custom proxy configuration panel
                item(key = "custom_panel") {
                    AnimatedVisibility(
                        visible = mode == ProxyMode.CUSTOM,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = Lang.t("প্রক্সি প্রোটোকল"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = cs.primary,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ProxyScheme.entries.forEach { s ->
                                        FilterChip(
                                            selected = scheme == s,
                                            onClick = {
                                                val prevDefault = scheme.defaultPort.toString()
                                                scheme = s
                                                if (portText.isBlank() || portText == prevDefault) {
                                                    portText = s.defaultPort.toString()
                                                }
                                                testResult = null
                                            },
                                            label = { Text(s.label) },
                                            modifier = Modifier.testTag("proxy_scheme_${s.id}")
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedTextField(
                                        value = host,
                                        onValueChange = {
                                            host = it
                                            formError = null
                                        },
                                        label = { Text(Lang.t("হোস্ট / IP ঠিকানা")) },
                                        placeholder = { Text("proxy.example.com") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("proxy_host_input")
                                    )
                                    OutlinedTextField(
                                        value = portText,
                                        onValueChange = { next ->
                                            portText = next.filter { it in '0'..'9' }.take(5)
                                            formError = null
                                        },
                                        label = { Text(Lang.t("পোর্ট")) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier
                                            .width(104.dp)
                                            .testTag("proxy_port_input")
                                    )
                                }

                                OutlinedTextField(
                                    value = username,
                                    onValueChange = { username = it },
                                    label = { Text(Lang.t("ইউজারনেম (ঐচ্ছিক)")) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("proxy_user_input")
                                )

                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text(Lang.t("পাসওয়ার্ড (ঐচ্ছিক)")) },
                                    singleLine = true,
                                    visualTransformation = if (showPassword) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    trailingIcon = {
                                        IconButton(onClick = { showPassword = !showPassword }) {
                                            Icon(
                                                painter = painterResource(
                                                    if (showPassword) R.drawable.ic_visibility_off else R.drawable.ic_visibility
                                                ),
                                                contentDescription = null
                                            )
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("proxy_pass_input")
                                )

                                if (scheme == ProxyScheme.SOCKS5 && (username.isNotBlank() || password.isNotBlank())) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = cs.tertiaryContainer.copy(alpha = 0.6f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = Lang.t("Android WebView সরাসরি SOCKS5 ইউজারনেম/পাসওয়ার্ড সাপোর্ট করে না। অথেনটিকেশনের জন্য HTTP/HTTPS প্রক্সি ব্যবহার করুন।"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onTertiaryContainer,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                } else if (password.isNotEmpty()) {
                                    Text(
                                        text = Lang.t("পাসওয়ার্ড Android Keystore দিয়ে এনক্রিপ্টেড থাকে (API 23+)।"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }

                                if (formError != null) {
                                    Text(
                                        text = formError.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.error
                                    )
                                }
                            }
                        }
                    }
                }

                // Routing options (shown for Orbot and Custom)
                item(key = "routing_options") {
                    AnimatedVisibility(
                        visible = mode != ProxyMode.OFF,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = cs.surfaceContainerLow,
                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                OutlinedTextField(
                                    value = bypassList,
                                    onValueChange = { bypassList = it },
                                    label = { Text(Lang.t("বাইপাস তালিকা (কমা দিয়ে)")) },
                                    singleLine = false,
                                    maxLines = 3,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("proxy_bypass_input")
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = Lang.t("লোকাল ঠিকানা বাইপাস করুন"),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = Lang.t("রাউটার ও লোকালহোস্ট সরাসরি খুলবে"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = bypassLocal,
                                        onCheckedChange = { bypassLocal = it },
                                        modifier = Modifier.testTag("proxy_bypass_local_switch")
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = Lang.t("ডাউনলোডেও প্রক্সি ব্যবহার করুন"),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = Lang.t("বিল্ট-ইন ডাউনলোডারও একই প্রক্সি দিয়ে চলবে"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = applyToDownloads,
                                        onCheckedChange = { applyToDownloads = it },
                                        modifier = Modifier.testTag("proxy_downloads_switch")
                                    )
                                }
                            }
                        }
                    }
                }

                // Test result banner
                testResult?.let { res ->
                    item(key = "test_result") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (res.ok) {
                                cs.primaryContainer.copy(alpha = 0.65f)
                            } else {
                                cs.errorContainer.copy(alpha = 0.65f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (res.ok) R.drawable.ic_check else R.drawable.ic_info
                                    ),
                                    contentDescription = null,
                                    tint = if (res.ok) cs.onPrimaryContainer else cs.onErrorContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = res.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (res.ok) cs.onPrimaryContainer else cs.onErrorContainer
                                )
                            }
                        }
                    }
                }

                // Action buttons
                item(key = "actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (mode != ProxyMode.OFF) {
                            OutlinedButton(
                                enabled = !testing,
                                onClick = {
                                    val candidate = buildCandidate() ?: return@OutlinedButton
                                    val tHost = candidate.effectiveHost()
                                    val tPort = candidate.effectivePort()
                                    scope.launch {
                                        testing = true
                                        testResult = null
                                        val res = withContext(Dispatchers.IO) {
                                            ProxyManager.testConnection(tHost, tPort)
                                        }
                                        testResult = res
                                        testing = false
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("proxy_test_button")
                            ) {
                                if (testing) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(Lang.t("পরীক্ষা হচ্ছে…"), maxLines = 1)
                                } else {
                                    Text(
                                        text = Lang.t("সংযোগ পরীক্ষা করুন"),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Button(
                            onClick = {
                                val candidate = buildCandidate() ?: return@Button
                                val st = ProxyManager.saveAndApply(context, candidate)
                                onSettingsChanged()
                                val msg = when (st) {
                                    ProxyApplyState.Disabled -> Lang.t("প্রক্সি বন্ধ করা হয়েছে")
                                    is ProxyApplyState.Applied -> Lang.t("প্রক্সি সেটিংস সংরক্ষিত ও চালু হয়েছে")
                                    is ProxyApplyState.Unsupported -> st.reason
                                    is ProxyApplyState.Error -> st.reason
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("proxy_save_button")
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = Lang.t("সেভ ও চালু করুন"),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Honest privacy & scope note
                item(key = "info_note") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.surfaceContainerLowest,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_privacy_tip),
                                contentDescription = null,
                                tint = cs.primary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = Lang.t("এই প্রক্সি শুধু ব্রাউজার ট্রাফিক রাউট করে এবং কোনো সার্ভার খরচ নেই। পুরো ফোনের জন্য VPN চাইলে Orbot বা বিশ্বস্ত VPN অ্যাপ ব্যবহার করুন।"),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }

                // OpenVPN / VPNGate & Trusted Free VPN Providers card
                item(key = "free_vpn_providers") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = cs.surfaceContainerLow,
                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_public),
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = Lang.t("ফ্রি VPN ও OpenVPN প্রোভাইডার"),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = cs.onSurface
                                    )
                                    Text(
                                        text = Lang.t(".ovpn / VPNGate সার্ভার OpenVPN Connect অ্যাপে চালু করুন; ব্রাউজারে SOCKS5/HTTP প্রক্সি সরাসরি চলে। নামের ওপর চাপ দিলে অফিসিয়াল ওয়েবসাইট খুলবে।"),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }

                            HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.4f))

                            ProxyManager.TRUSTED_FREE_VPN_PROVIDERS.forEachIndexed { idx, provider ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            try {
                                                onOpenUrl(provider.url)
                                            } catch (_: Exception) {
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 10.dp)
                                        .testTag("free_vpn_provider_${provider.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = provider.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = cs.primary
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = cs.primaryContainer.copy(alpha = 0.65f)
                                            ) {
                                                Text(
                                                    text = provider.badge,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = cs.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = Lang.t(provider.summaryKey),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        painter = painterResource(R.drawable.ic_open_in_new),
                                        contentDescription = provider.name,
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (idx < ProxyManager.TRUSTED_FREE_VPN_PROVIDERS.lastIndex) {
                                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.28f))
                                }
                            }
                        }
                    }
                }

                item(key = "bottom_space") {
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun ProxyModeCard(
    selected: Boolean,
    iconRes: Int,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) cs.primaryContainer.copy(alpha = 0.45f) else cs.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        if (selected) cs.primary else cs.surfaceContainerHighest,
                        RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = if (selected) cs.onPrimary else cs.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = cs.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            RadioButton(
                selected = selected,
                onClick = onClick
            )
        }
    }
}
