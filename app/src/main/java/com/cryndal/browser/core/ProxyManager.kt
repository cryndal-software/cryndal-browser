/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.core

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.annotation.RequiresApi
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Locale
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class ProxyMode(val id: String) {
    OFF("off"),
    ORBOT("orbot"),
    CUSTOM("custom");

    companion object {
        fun fromId(raw: String?): ProxyMode {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: OFF
        }
    }
}

enum class ProxyScheme(val id: String, val label: String, val defaultPort: Int) {
    HTTP("http", "HTTP", 8080),
    HTTPS("https", "HTTPS", 443),
    SOCKS5("socks5", "SOCKS5", 1080);

    companion object {
        fun fromId(raw: String?): ProxyScheme {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: HTTP
        }
    }
}

enum class OrbotProtocol(val id: String, val label: String, val port: Int, val scheme: ProxyScheme) {
    SOCKS5("socks5", "SOCKS5 (9050)", 9050, ProxyScheme.SOCKS5),
    HTTP("http", "HTTP (8118)", 8118, ProxyScheme.HTTP);

    companion object {
        fun fromId(raw: String?): OrbotProtocol {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: SOCKS5
        }
    }
}

data class ProxySettings(
    val mode: ProxyMode = ProxyMode.OFF,
    val orbotProtocol: OrbotProtocol = OrbotProtocol.SOCKS5,
    val scheme: ProxyScheme = ProxyScheme.HTTP,
    val host: String = "",
    val port: Int = 8080,
    val username: String = "",
    val password: String = "",
    val bypassList: String = DEFAULT_BYPASS,
    val bypassLocal: Boolean = true,
    val applyToDownloads: Boolean = true,
    val lastActiveMode: ProxyMode = ProxyMode.OFF
) {
    fun effectiveScheme(): ProxyScheme = when (mode) {
        ProxyMode.ORBOT -> orbotProtocol.scheme
        ProxyMode.CUSTOM -> scheme
        ProxyMode.OFF -> ProxyScheme.HTTP
    }

    fun effectiveHost(): String = when (mode) {
        ProxyMode.ORBOT -> ProxyManager.ORBOT_HOST
        ProxyMode.CUSTOM -> host.trim()
        ProxyMode.OFF -> ""
    }

    fun effectivePort(): Int = when (mode) {
        ProxyMode.ORBOT -> orbotProtocol.port
        ProxyMode.CUSTOM -> port
        ProxyMode.OFF -> 0
    }

    fun isActiveAndValid(): Boolean = when (mode) {
        ProxyMode.OFF -> false
        ProxyMode.ORBOT -> true
        ProxyMode.CUSTOM -> ProxyManager.isValidHost(host) && port in 1..65535
    }

    fun proxyRuleString(): String? {
        if (!isActiveAndValid()) return null
        val h = effectiveHost()
        val formattedHost = if (':' in h && !h.startsWith("[")) "[$h]" else h
        return "${effectiveScheme().id}://$formattedHost:${effectivePort()}"
    }

    fun endpointLabel(): String = when (mode) {
        ProxyMode.OFF -> ""
        ProxyMode.ORBOT -> "${orbotProtocol.scheme.label} · ${ProxyManager.ORBOT_HOST}:${orbotProtocol.port}"
        ProxyMode.CUSTOM -> {
            if (isActiveAndValid()) "${scheme.label} · ${host.trim()}:$port" else ""
        }
    }

    fun parsedBypassRules(): List<String> {
        return ProxyManager.parseBypassRules(bypassList)
    }

    companion object {
        const val DEFAULT_BYPASS = "localhost, 127.0.0.1, ::1, 192.168.*, 10.*"
    }
}

sealed class ProxyApplyState {
    data object Disabled : ProxyApplyState()
    data class Applied(val label: String) : ProxyApplyState()
    data class Unsupported(val reason: String) : ProxyApplyState()
    data class Error(val reason: String) : ProxyApplyState()
}

data class ProxyTestResult(
    val ok: Boolean,
    val latencyMs: Long = 0L,
    val message: String
)

data class QuickVpnToggleResult(
    val configured: Boolean,
    val enabled: Boolean,
    val endpoint: String,
    val state: ProxyApplyState
)

data class FreeVpnProvider(
    val id: String,
    val name: String,
    val badge: String,
    val summaryKey: String,
    val url: String
)

object ProxyManager {
    internal const val PREFS_NAME = "cryndal_proxy"
    const val ORBOT_PACKAGE = "org.torproject.android"
    const val ORBOT_OFFICIAL_URL = "https://orbot.app"
    const val ORBOT_HOST = "127.0.0.1"

    val TRUSTED_FREE_VPN_PROVIDERS: List<FreeVpnProvider> = listOf(
        FreeVpnProvider(
            id = "vpngate",
            name = "VPNGate (OpenVPN)",
            badge = "OpenVPN · Free",
            summaryKey = "বিশ্ববিদ্যালয় পরিচালিত ফ্রি পাবলিক OpenVPN সার্ভার তালিকা",
            url = "https://www.vpngate.net/en/"
        ),
        FreeVpnProvider(
            id = "openvpn",
            name = "OpenVPN Connect",
            badge = "Official App",
            summaryKey = "VPNGate বা যেকোনো .ovpn ফাইল চালু করার অফিসিয়াল ক্লায়েন্ট",
            url = "https://openvpn.net/client/"
        ),
        FreeVpnProvider(
            id = "protonvpn",
            name = "Proton VPN Free",
            badge = "No Logs · Free",
            summaryKey = "আনলিমিটেড ডেটা ও ওপেন-সোর্স বিশ্বস্ত ফ্রি VPN",
            url = "https://protonvpn.com/free-vpn"
        ),
        FreeVpnProvider(
            id = "riseup",
            name = "RiseupVPN",
            badge = "Open Source",
            summaryKey = "অ্যাকাউন্ট ছাড়াই ওপেন-সোর্স ও বিজ্ঞাপন-মুক্ত ফ্রি VPN",
            url = "https://riseup.net/en/vpn"
        ),
        FreeVpnProvider(
            id = "psiphon",
            name = "Psiphon",
            badge = "Free · Proxy",
            summaryKey = "সেন্সরশিপ বাইপাস ও লোকাল প্রক্সি সাপোর্টসহ ফ্রি VPN",
            url = "https://psiphon.ca/"
        ),
        FreeVpnProvider(
            id = "windscribe",
            name = "Windscribe Free",
            badge = "Free Tier",
            summaryKey = "মাসিক ফ্রি ডেটা ও একাধিক দেশের সার্ভার সুবিধা",
            url = "https://windscribe.com/"
        ),
        FreeVpnProvider(
            id = "orbot",
            name = "Orbot (Tor)",
            badge = "Built-in Preset",
            summaryKey = "Tor নেটওয়ার্কে সরাসরি SOCKS5/HTTP লোকাল প্রক্সি সংযোগ",
            url = "https://orbot.app/"
        )
    )

    private const val KEY_MODE = "mode"
    private const val KEY_LAST_ACTIVE_MODE = "last_active_mode"
    private const val KEY_ORBOT_PROTO = "orbot_proto"
    private const val KEY_SCHEME = "scheme"
    private const val KEY_HOST = "host"
    private const val KEY_PORT = "port"
    private const val KEY_USER = "user"
    private const val KEY_PASS_ENC = "pass_enc"
    private const val KEY_BYPASS = "bypass"
    private const val KEY_BYPASS_LOCAL = "bypass_local"
    private const val KEY_DOWNLOADS = "apply_downloads"

    private const val KEYSTORE = "AndroidKeyStore"
    private const val KS_ALIAS = "cryndal_proxy_key"
    private const val BLOB_PREFIX = "gcm1:"
    private const val GCM_TAG_BITS = 128
    private const val IV_BYTES = 12

    private val initialized = AtomicBoolean(false)
    private val directExecutor = Executor { command -> command.run() }

    private val _configFlow = MutableStateFlow(ProxySettings())
    val configFlow: StateFlow<ProxySettings> = _configFlow.asStateFlow()

    private val _applyStateFlow = MutableStateFlow<ProxyApplyState>(ProxyApplyState.Disabled)
    val applyStateFlow: StateFlow<ProxyApplyState> = _applyStateFlow.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun init(context: Context, forceReload: Boolean = false) {
        if (!forceReload && initialized.get()) return
        val loaded = load(context)
        _configFlow.value = loaded
        initialized.set(true)
    }

    fun current(): ProxySettings = _configFlow.value

    fun load(context: Context): ProxySettings {
        return try {
            val p = prefs(context)
            val mode = ProxyMode.fromId(p.getString(KEY_MODE, ProxyMode.OFF.id))
            val orbotProto = OrbotProtocol.fromId(p.getString(KEY_ORBOT_PROTO, OrbotProtocol.SOCKS5.id))
            val scheme = ProxyScheme.fromId(p.getString(KEY_SCHEME, ProxyScheme.HTTP.id))
            val host = p.getString(KEY_HOST, "").orEmpty().trim()
            val port = p.getInt(KEY_PORT, scheme.defaultPort).let { if (it in 1..65535) it else scheme.defaultPort }
            val user = p.getString(KEY_USER, "").orEmpty()
            val encPass = p.getString(KEY_PASS_ENC, "").orEmpty()
            val pass = if (encPass.isNotEmpty()) decryptSecret(encPass).orEmpty() else ""
            val bypass = p.getString(KEY_BYPASS, ProxySettings.DEFAULT_BYPASS) ?: ProxySettings.DEFAULT_BYPASS
            val bypassLocal = p.getBoolean(KEY_BYPASS_LOCAL, true)
            val applyDownloads = p.getBoolean(KEY_DOWNLOADS, true)
            val lastActiveMode = ProxyMode.fromId(p.getString(KEY_LAST_ACTIVE_MODE, ProxyMode.OFF.id))
            ProxySettings(
                mode = mode,
                orbotProtocol = orbotProto,
                scheme = scheme,
                host = host,
                port = port,
                username = user,
                password = pass,
                bypassList = bypass,
                bypassLocal = bypassLocal,
                applyToDownloads = applyDownloads,
                lastActiveMode = if (mode != ProxyMode.OFF) mode else lastActiveMode
            )
        } catch (_: Exception) {
            ProxySettings()
        }
    }

    fun saveAndApply(context: Context, settings: ProxySettings): ProxyApplyState {
        val cleanHost = sanitizeHost(settings.host)
        val normalizedBase = settings.copy(
            host = cleanHost,
            username = settings.username.trim(),
            bypassList = settings.bypassList.trim()
        )
        val existingLast = _configFlow.value.lastActiveMode
        val rememberedMode = when {
            normalizedBase.mode != ProxyMode.OFF && normalizedBase.isActiveAndValid() -> normalizedBase.mode
            normalizedBase.lastActiveMode != ProxyMode.OFF -> normalizedBase.lastActiveMode
            existingLast != ProxyMode.OFF -> existingLast
            else -> ProxyMode.OFF
        }
        val sanitized = normalizedBase.copy(lastActiveMode = rememberedMode)
        val p = prefs(context)
        val editor = p.edit()
            .putString(KEY_MODE, sanitized.mode.id)
            .putString(KEY_LAST_ACTIVE_MODE, sanitized.lastActiveMode.id)
            .putString(KEY_ORBOT_PROTO, sanitized.orbotProtocol.id)
            .putString(KEY_SCHEME, sanitized.scheme.id)
            .putString(KEY_HOST, sanitized.host)
            .putInt(KEY_PORT, sanitized.port.coerceIn(1, 65535))
            .putString(KEY_USER, sanitized.username)
            .putString(KEY_BYPASS, sanitized.bypassList)
            .putBoolean(KEY_BYPASS_LOCAL, sanitized.bypassLocal)
            .putBoolean(KEY_DOWNLOADS, sanitized.applyToDownloads)

        if (sanitized.password.isEmpty()) {
            editor.remove(KEY_PASS_ENC)
        } else {
            val sealed = encryptSecret(sanitized.password)
            if (sealed != null) {
                editor.putString(KEY_PASS_ENC, sealed)
            } else {
                // Do not persist plaintext passwords if Keystore AES-GCM is unavailable (API 21-22).
                editor.remove(KEY_PASS_ENC)
            }
        }
        editor.apply()
        _configFlow.value = sanitized
        initialized.set(true)
        return applyToWebView(context)
    }

    fun isActive(settings: ProxySettings = _configFlow.value): Boolean {
        return settings.mode != ProxyMode.OFF && settings.isActiveAndValid()
    }

    fun isServerConfigured(settings: ProxySettings = _configFlow.value): Boolean {
        return preferredToggleMode(settings) != null || isActive(settings)
    }

    internal fun preferredToggleMode(settings: ProxySettings = _configFlow.value): ProxyMode? {
        val hasValidCustom = isValidHost(settings.host) && settings.port in 1..65535
        return when {
            settings.lastActiveMode == ProxyMode.CUSTOM && hasValidCustom -> ProxyMode.CUSTOM
            settings.lastActiveMode == ProxyMode.ORBOT -> ProxyMode.ORBOT
            hasValidCustom -> ProxyMode.CUSTOM
            else -> null
        }
    }

    fun toggleQuickVpn(context: Context): QuickVpnToggleResult {
        init(context)
        val cfg = _configFlow.value
        if (isActive(cfg)) {
            val state = saveAndApply(
                context,
                cfg.copy(mode = ProxyMode.OFF, lastActiveMode = cfg.mode)
            )
            return QuickVpnToggleResult(
                configured = true,
                enabled = false,
                endpoint = "",
                state = state
            )
        }
        val targetMode = preferredToggleMode(cfg)
            ?: return QuickVpnToggleResult(
                configured = false,
                enabled = false,
                endpoint = "",
                state = ProxyApplyState.Disabled
            )
        val next = cfg.copy(mode = targetMode, lastActiveMode = targetMode)
        val state = saveAndApply(context, next)
        return QuickVpnToggleResult(
            configured = true,
            enabled = state is ProxyApplyState.Applied,
            endpoint = next.endpointLabel(),
            state = state
        )
    }

    fun isProxyOverrideSupported(): Boolean {
        return try {
            WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)
        } catch (_: Exception) {
            false
        }
    }

    fun applyToWebView(context: Context): ProxyApplyState {
        init(context)
        val cfg = _configFlow.value
        val state = if (!isProxyOverrideSupported()) {
            if (cfg.mode == ProxyMode.OFF) {
                ProxyApplyState.Disabled
            } else {
                ProxyApplyState.Unsupported(Lang.t("এই ডিভাইসের WebView প্রক্সি ওভাররাইড সাপোর্ট করে না"))
            }
        } else {
            try {
                val controller = ProxyController.getInstance()
                if (cfg.mode == ProxyMode.OFF) {
                    controller.clearProxyOverride(directExecutor) {}
                    ProxyApplyState.Disabled
                } else {
                    val rule = cfg.proxyRuleString()
                    if (rule == null) {
                        controller.clearProxyOverride(directExecutor) {}
                        ProxyApplyState.Error(Lang.t("সঠিক প্রক্সি হোস্ট ও পোর্ট দিন"))
                    } else {
                        val builder = ProxyConfig.Builder().addProxyRule(rule)
                        if (cfg.bypassLocal) {
                            builder.bypassSimpleHostnames()
                        }
                        cfg.parsedBypassRules().forEach { bypassRule ->
                            builder.addBypassRule(bypassRule)
                        }
                        controller.setProxyOverride(builder.build(), directExecutor) {}
                        ProxyApplyState.Applied(cfg.endpointLabel())
                    }
                }
            } catch (_: Exception) {
                ProxyApplyState.Error(Lang.t("প্রক্সি চালু করা যায়নি"))
            }
        }
        _applyStateFlow.value = state
        return state
    }

    fun summarySubtitle(settings: ProxySettings = _configFlow.value): String {
        return when (settings.mode) {
            ProxyMode.OFF -> Lang.t("বন্ধ আছে")
            ProxyMode.ORBOT -> "Orbot (Tor) · ${settings.endpointLabel()}"
            ProxyMode.CUSTOM -> {
                val ep = settings.endpointLabel()
                if (ep.isNotEmpty()) ep else Lang.t("সঠিক প্রক্সি হোস্ট ও পোর্ট দিন")
            }
        }
    }

    fun sanitizeHost(raw: String): String {
        var cleaned = raw.trim()
            .filter { it.code >= 0x21 && it.code != 0x7F }
        // Strip accidental scheme prefix if user pasted e.g. http://proxy.example.com
        val schemeIdx = cleaned.indexOf("://")
        if (schemeIdx >= 0) {
            cleaned = cleaned.substring(schemeIdx + 3)
        }
        // Strip path/query/fragment/userinfo
        if ('@' in cleaned) cleaned = cleaned.substringAfterLast('@')
        cleaned = cleaned.substringBefore('/').substringBefore('?').substringBefore('#')
        if (cleaned.startsWith("[") && cleaned.endsWith("]")) {
            cleaned = cleaned.substring(1, cleaned.length - 1)
        }
        return cleaned.trim()
    }

    fun isValidHost(raw: String?): Boolean {
        val h = raw?.trim().orEmpty()
        if (h.isEmpty() || h.length > 253) return false
        if (h.any { it.isWhitespace() || it.code < 0x21 || it.code == 0x7F }) return false
        if ("://" in h || '/' in h || '\\' in h || '@' in h || '?' in h || '#' in h) return false
        if (h.equals("localhost", ignoreCase = true)) return true
        // IPv6 literal
        if (':' in h) {
            return h.all { ch -> ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F' || ch == ':' || ch == '.' }
        }
        // IPv4 literal
        val ipv4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(h)
        if (ipv4 != null) {
            return ipv4.groupValues.drop(1).all { part ->
                part.toIntOrNull()?.let { it in 0..255 } == true
            }
        }
        // Domain / hostname
        val labels = h.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 || it.startsWith('-') || it.endsWith('-') }) return false
        return labels.all { label ->
            label.all { ch -> ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' }
        }
    }

    fun parsePort(raw: String?): Int? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || !trimmed.all { it in '0'..'9' }) return null
        val p = trimmed.toIntOrNull() ?: return null
        return if (p in 1..65535) p else null
    }

    fun parseBypassRules(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',', ';', '\n')
            .map { it.trim() }
            .filter { rule ->
                rule.isNotEmpty() &&
                    rule.length <= 128 &&
                    rule.none { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }
            }
            .distinct()
            .take(50)
    }

    internal fun shouldBypassUrl(url: String?, settings: ProxySettings): Boolean {
        if (url.isNullOrBlank()) return true
        val host = try {
            URI(url).host?.lowercase(Locale.US).orEmpty()
        } catch (_: Exception) {
            return false
        }
        if (host.isEmpty()) return true
        if (settings.bypassLocal && '.' !in host && ':' !in host) {
            return true
        }
        for (rule in settings.parsedBypassRules()) {
            val r = rule.lowercase(Locale.US)
            if (r == "<local>" && '.' !in host && ':' !in host) return true
            if (r == host) return true
            if (r.startsWith("*.") && host.endsWith(r.substring(1))) return true
            if (r.endsWith(".*") && host.startsWith(r.substring(0, r.length - 1))) return true
            if (r.startsWith(".") && host.endsWith(r)) return true
        }
        return false
    }

    fun toJavaProxy(targetUrl: String? = null): Proxy {
        val cfg = _configFlow.value
        if (!cfg.applyToDownloads || !cfg.isActiveAndValid()) return Proxy.NO_PROXY
        if (targetUrl != null && shouldBypassUrl(targetUrl, cfg)) return Proxy.NO_PROXY
        val type = when (cfg.effectiveScheme()) {
            ProxyScheme.SOCKS5 -> Proxy.Type.SOCKS
            ProxyScheme.HTTP, ProxyScheme.HTTPS -> Proxy.Type.HTTP
        }
        return try {
            Proxy(type, InetSocketAddress.createUnresolved(cfg.effectiveHost(), cfg.effectivePort()))
        } catch (_: Exception) {
            Proxy.NO_PROXY
        }
    }

    fun proxyAuthHeaderFor(targetUrl: String? = null): String? {
        val cfg = _configFlow.value
        if (cfg.mode != ProxyMode.CUSTOM || !cfg.applyToDownloads) return null
        if (cfg.scheme == ProxyScheme.SOCKS5) return null
        if (cfg.username.isEmpty()) return null
        if (targetUrl != null && shouldBypassUrl(targetUrl, cfg)) return null
        val creds = "${cfg.username}:${cfg.password}".toByteArray(StandardCharsets.UTF_8)
        return "Basic " + Base64.encodeToString(creds, Base64.NO_WRAP)
    }

    fun getProxyCredentialsIfMatches(host: String?): Pair<String, String>? {
        val cfg = _configFlow.value
        if (cfg.mode != ProxyMode.CUSTOM || cfg.scheme == ProxyScheme.SOCKS5) return null
        if (cfg.username.isEmpty() || host.isNullOrBlank()) return null
        val cleanRequestHost = host.trim().trim('[', ']')
        val cleanProxyHost = cfg.host.trim().trim('[', ']')
        if (!cleanRequestHost.equals(cleanProxyHost, ignoreCase = true)) return null
        return cfg.username to cfg.password
    }

    fun isOrbotInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(ORBOT_PACKAGE, 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun launchOrbot(context: Context): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(ORBOT_PACKAGE) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openOrbotWebsite(context: Context) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(ORBOT_OFFICIAL_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun testConnection(host: String, port: Int, timeoutMs: Int = 3500): ProxyTestResult {
        val cleanHost = sanitizeHost(host)
        if (!isValidHost(cleanHost) || port !in 1..65535) {
            return ProxyTestResult(
                ok = false,
                message = Lang.t("সঠিক প্রক্সি হোস্ট ও পোর্ট দিন")
            )
        }
        val start = System.currentTimeMillis()
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(cleanHost, port), timeoutMs)
            }
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            ProxyTestResult(
                ok = true,
                latencyMs = elapsed,
                message = "${Lang.t("প্রক্সি সার্ভারে সংযোগ পাওয়া গেছে")} (${elapsed}ms)"
            )
        } catch (_: Exception) {
            ProxyTestResult(
                ok = false,
                message = Lang.t("প্রক্সি সার্ভারে সংযোগ করা যায়নি")
            )
        }
    }

    fun isLocalPortOpen(host: String = ORBOT_HOST, port: Int, timeoutMs: Int = 500): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun encryptSecret(plain: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        return try {
            val key = getOrCreateKey() ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            val combined = ByteArray(iv.size + ct.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ct, 0, combined, iv.size, ct.size)
            BLOB_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    private fun decryptSecret(blob: String): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        if (!blob.startsWith(BLOB_PREFIX)) return null
        return try {
            val combined = Base64.decode(blob.removePrefix(BLOB_PREFIX), Base64.NO_WRAP)
            if (combined.size <= IV_BYTES) return null
            val key = getOrCreateKey() ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val spec = GCMParameterSpec(GCM_TAG_BITS, combined, 0, IV_BYTES)
            cipher.init(Cipher.DECRYPT_MODE, key, spec)
            val plainBytes = cipher.doFinal(combined, IV_BYTES, combined.size - IV_BYTES)
            String(plainBytes, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    @RequiresApi(Build.VERSION_CODES.M)
    private fun getOrCreateKey(): SecretKey? {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val existing = ks.getKey(KS_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KS_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }
}
