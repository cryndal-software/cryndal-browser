/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.IDN
import java.nio.charset.StandardCharsets
import java.util.Locale

enum class ShieldRiskLevel(val severity: Int) {
    NONE(0),
    CAUTION(1),
    HIGH(2)
}

enum class ShieldRiskCode {
    KNOWN_PHISHING_DOMAIN,
    USER_BLOCKED_DOMAIN,
    UNICODE_HOMOGRAPH,
    PUNYCODE_IMPERSONATION,
    MIXED_SCRIPT_DOMAIN,
    BRAND_IMPERSONATION,
    SUSPICIOUS_URL_USERINFO,
    SUSPICIOUS_HOST_PATTERN,
    RAW_IP_CREDENTIAL_PAGE
}

data class ShieldVerdict(
    val url: String,
    val host: String,
    val unicodeHost: String,
    val level: ShieldRiskLevel,
    val reasons: List<ShieldRiskCode>,
    val matchedBrand: String? = null
) {
    val shouldWarn: Boolean get() = level != ShieldRiskLevel.NONE
    val isHighRisk: Boolean get() = level == ShieldRiskLevel.HIGH
}

/**
 * Local-only scam, phishing, and homograph protection engine.
 * Never sends browsing history or URLs to third parties.
 * HTTPS is treated only as transport encryption — never as proof that a site is safe.
 */
object CryndalShield {

    private const val FILE_NAME = "cryndal_shield_rules.json"
    private const val MAX_CUSTOM_HOSTS = 500

    private val lock = Any()

    @Volatile
    private var loaded = false

    // Persisted local user blocklist / trusted exceptions
    private val userBlockedHosts = LinkedHashSet<String>()
    private val userAllowedHosts = LinkedHashSet<String>()

    // Ephemeral session-only bypasses (never persisted for incognito or temporary continues)
    private val sessionAllowedHosts = LinkedHashSet<String>()
    private val sessionAllowedIncognitoHosts = LinkedHashSet<String>()

    // Compact local seed list of known phishing/scam patterns & test domains (zero network cost)
    private val KNOWN_PHISHING_DOMAINS = setOf(
        "testsafebrowsing.appspot.com",
        "paypal-security-verify.com",
        "paypal-account-update.xyz",
        "login-microsoftonline-verify.com",
        "apple-id-locked-verify.com",
        "secure-google-verify.top",
        "facebook-security-check.vip",
        "binance-airdrop-claim.xyz",
        "coinbase-wallet-restore.top",
        "metamask-wallet-sync.xyz",
        "bkash-bonus-claim.xyz",
        "nagad-reward-verify.top"
    )

    private val HIGH_RISK_TLDS = setOf(
        "zip", "mov", "xyz", "top", "click", "link", "rest", "gq", "tk", "ml", "cf", "ga",
        "work", "buzz", "monster", "icu", "shop", "vip", "loan", "win", "cam", "support"
    )

    private val URGENCY_KEYWORDS = setOf(
        "login", "signin", "sign-in", "verify", "verification", "secure", "security",
        "update", "account", "unlock", "suspended", "wallet", "airdrop", "claim",
        "recover", "restore", "password", "billing", "invoice", "auth", "banking"
    )

    /**
     * Brand token mapped to its legitimate registrable domains (exact or subdomain).
     */
    private val PROTECTED_BRANDS: Map<String, Set<String>> = mapOf(
        "google" to setOf("google.com", "google.co.uk", "google.com.bd", "googleapis.com", "googleusercontent.com", "withgoogle.com", "youtube.com"),
        "paypal" to setOf("paypal.com", "paypalobjects.com"),
        "facebook" to setOf("facebook.com", "fb.com", "fbcdn.net", "messenger.com"),
        "instagram" to setOf("instagram.com", "cdninstagram.com"),
        "apple" to setOf("apple.com", "icloud.com", "mzstatic.com"),
        "microsoft" to setOf("microsoft.com", "live.com", "outlook.com", "office.com", "microsoftonline.com", "windows.net"),
        "amazon" to setOf("amazon.com", "amazon.co.uk", "amazon.in", "amazonaws.com"),
        "github" to setOf("github.com", "githubusercontent.com", "github.io"),
        "netflix" to setOf("netflix.com", "nflxvideo.net"),
        "binance" to setOf("binance.com", "bnbstatic.com"),
        "coinbase" to setOf("coinbase.com"),
        "metamask" to setOf("metamask.io"),
        "chase" to setOf("chase.com"),
        "whatsapp" to setOf("whatsapp.com", "whatsapp.net"),
        "telegram" to setOf("telegram.org", "t.me"),
        "bkash" to setOf("bkash.com"),
        "nagad" to setOf("nagad.com.bd")
    )

    // Confusable Unicode characters mapped to Latin ASCII skeleton for lookalike detection
    private val CONFUSABLES: Map<Char, Char> = mapOf(
        // Cyrillic
        'а' to 'a', 'А' to 'a',
        'в' to 'b', 'В' to 'b',
        'с' to 'c', 'С' to 'c',
        'ԁ' to 'd',
        'е' to 'e', 'Е' to 'e',
        'ё' to 'e',
        'ɡ' to 'g',
        'һ' to 'h', 'Һ' to 'h', 'Н' to 'h',
        'і' to 'i', 'І' to 'i', 'ї' to 'i',
        'ј' to 'j', 'Ј' to 'j',
        'к' to 'k', 'К' to 'k',
        'м' to 'm', 'М' to 'm',
        'о' to 'o', 'О' to 'o',
        'р' to 'p', 'Р' to 'p',
        'ԛ' to 'q',
        'г' to 'r',
        'ѕ' to 's', 'Ѕ' to 's',
        'т' to 't', 'Т' to 't',
        'у' to 'y', 'У' to 'y',
        'ѵ' to 'v',
        'х' to 'x', 'Х' to 'x',
        'ԝ' to 'w',
        // Greek
        'α' to 'a', 'Α' to 'a',
        'β' to 'b', 'Β' to 'b',
        'ε' to 'e', 'Ε' to 'e',
        'η' to 'n',
        'ι' to 'i', 'Ι' to 'i',
        'κ' to 'k', 'Κ' to 'k',
        'μ' to 'u', 'Μ' to 'm',
        'ν' to 'v',
        'ο' to 'o', 'Ο' to 'o',
        'ρ' to 'p', 'Ρ' to 'p',
        'ς' to 'c',
        'τ' to 't', 'Τ' to 't',
        'υ' to 'u',
        'χ' to 'x', 'Χ' to 'x',
        // Common Latin digits/lookalikes used in typosquatting
        '0' to 'o',
        '1' to 'l',
        'ı' to 'i',
        'ł' to 'l'
    )

    private val IPV4_REGEX = Regex("^\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}$")

    fun init(context: Context) {
        synchronized(lock) {
            if (!loaded) {
                loadFromDiskLocked(context)
                loaded = true
            }
        }
    }

    fun isEnabled(context: Context): Boolean {
        return try {
            com.cryndal.browser.core.PrefsStore.prefs(context).getBoolean("cryndal_shield", true)
        } catch (_: Exception) {
            true
        }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        try {
            com.cryndal.browser.core.PrefsStore.prefs(context).edit()
                .putBoolean("cryndal_shield", enabled)
                .apply()
        } catch (_: Exception) {
        }
    }

    fun isBypassed(host: String, isIncognito: Boolean): Boolean {
        val clean = normalizeHost(host) ?: return false
        synchronized(lock) {
            return if (isIncognito) {
                clean in sessionAllowedIncognitoHosts
            } else {
                clean in sessionAllowedHosts || clean in userAllowedHosts
            }
        }
    }

    fun allowHost(context: Context, host: String, isIncognito: Boolean, remember: Boolean) {
        val clean = normalizeHost(host) ?: return
        synchronized(lock) {
            init(context)
            if (isIncognito) {
                sessionAllowedIncognitoHosts.add(clean)
            } else {
                sessionAllowedHosts.add(clean)
                if (remember) {
                    userBlockedHosts.remove(clean)
                    addCapped(userAllowedHosts, clean)
                    persistLocked(context)
                }
            }
        }
    }

    fun blockHost(context: Context, host: String) {
        val clean = normalizeHost(host) ?: return
        synchronized(lock) {
            init(context)
            userAllowedHosts.remove(clean)
            sessionAllowedHosts.remove(clean)
            addCapped(userBlockedHosts, clean)
            persistLocked(context)
        }
    }

    fun removeBlockedHost(context: Context, host: String) {
        val clean = normalizeHost(host) ?: return
        synchronized(lock) {
            init(context)
            if (userBlockedHosts.remove(clean)) persistLocked(context)
        }
    }

    fun clearSessionBypasses(incognitoOnly: Boolean = false) {
        synchronized(lock) {
            sessionAllowedIncognitoHosts.clear()
            if (!incognitoOnly) sessionAllowedHosts.clear()
        }
    }

    fun customBlockedHosts(context: Context): List<String> = synchronized(lock) {
        init(context)
        userBlockedHosts.toList()
    }

    fun exportBackupJson(context: Context): JSONObject = synchronized(lock) {
        init(context)
        JSONObject()
            .put("blocked", JSONArray(userBlockedHosts.toList()))
            .put("allowed", JSONArray(userAllowedHosts.toList()))
    }

    fun restoreBackupJson(context: Context, obj: JSONObject?) {
        if (obj == null) return
        synchronized(lock) {
            init(context)
            obj.optJSONArray("blocked")?.let { arr ->
                for (i in 0 until arr.length()) {
                    normalizeHost(arr.optString(i, ""))?.let { addCapped(userBlockedHosts, it) }
                }
            }
            obj.optJSONArray("allowed")?.let { arr ->
                for (i in 0 until arr.length()) {
                    normalizeHost(arr.optString(i, ""))?.let { addCapped(userAllowedHosts, it) }
                }
            }
            persistLocked(context)
        }
    }

    /**
     * Evaluates a URL purely locally without touching the network.
     * Note: returning ShieldRiskLevel.NONE means no known risk signal was detected —
     * it does NOT guarantee a website is completely safe.
     */
    fun inspectUrl(url: String?, context: Context? = null): ShieldVerdict {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) {
            return ShieldVerdict(raw, "", "", ShieldRiskLevel.NONE, emptyList())
        }
        val parsed = try {
            java.net.URI(raw)
        } catch (_: Exception) {
            try {
                Uri.parse(raw).let { u ->
                    return inspectParts(raw, u.scheme, u.host, u.userInfo, u.path, u.query, context)
                }
            } catch (_: Exception) {
                return ShieldVerdict(raw, "", "", ShieldRiskLevel.NONE, emptyList())
            }
        }
        return inspectParts(
            rawUrl = raw,
            scheme = parsed.scheme,
            rawHost = parsed.host,
            userInfo = parsed.rawUserInfo,
            path = parsed.rawPath,
            query = parsed.rawQuery,
            context = context
        )
    }

    private fun inspectParts(
        rawUrl: String,
        scheme: String?,
        rawHost: String?,
        userInfo: String?,
        path: String?,
        query: String?,
        context: Context?
    ): ShieldVerdict {
        val s = scheme?.lowercase(Locale.ROOT).orEmpty()
        if (s != "http" && s != "https") {
            return ShieldVerdict(rawUrl, "", "", ShieldRiskLevel.NONE, emptyList())
        }
        val authorityHost = extractAuthorityHost(rawUrl, rawHost)
        val asciiHost = try {
            IDN.toASCII(authorityHost, IDN.ALLOW_UNASSIGNED).lowercase(Locale.ROOT).trimEnd('.')
        } catch (_: Exception) {
            authorityHost.lowercase(Locale.ROOT).trimEnd('.')
        }
        val unicodeHost = try {
            IDN.toUnicode(asciiHost, IDN.ALLOW_UNASSIGNED).lowercase(Locale.ROOT).trimEnd('.')
        } catch (_: Exception) {
            asciiHost
        }

        if (asciiHost.isEmpty()) {
            return ShieldVerdict(rawUrl, "", "", ShieldRiskLevel.NONE, emptyList())
        }

        val reasons = LinkedHashSet<ShieldRiskCode>()
        var level = ShieldRiskLevel.NONE
        var matchedBrand: String? = null

        fun raise(to: ShieldRiskLevel, code: ShieldRiskCode) {
            reasons.add(code)
            if (to.severity > level.severity) level = to
        }

        // 1. User-blocked domain (always highest priority)
        val isUserBlocked = synchronized(lock) {
            if (context != null && !loaded) {
                loadFromDiskLocked(context)
                loaded = true
            }
            userBlockedHosts.any { asciiHost == it || asciiHost.endsWith(".$it") }
        }
        if (isUserBlocked) {
            raise(ShieldRiskLevel.HIGH, ShieldRiskCode.USER_BLOCKED_DOMAIN)
        }

        // 2. Known phishing / malicious domain list
        if (KNOWN_PHISHING_DOMAINS.any { asciiHost == it || asciiHost.endsWith(".$it") }) {
            raise(ShieldRiskLevel.HIGH, ShieldRiskCode.KNOWN_PHISHING_DOMAIN)
        }

        // 3. Suspicious userinfo trickery (e.g., https://google.com@evil.example/login)
        val effectiveUserInfo = userInfo?.takeIf { it.isNotBlank() } ?: extractAuthorityUserInfo(rawUrl)
        if (!effectiveUserInfo.isNullOrBlank()) {
            val lowerInfo = effectiveUserInfo.lowercase(Locale.ROOT)
            val mentionsBrand = PROTECTED_BRANDS.keys.any { lowerInfo.contains(it) }
            val hasDot = '.' in lowerInfo
            if (mentionsBrand || hasDot) {
                raise(ShieldRiskLevel.HIGH, ShieldRiskCode.SUSPICIOUS_URL_USERINFO)
            } else {
                raise(ShieldRiskLevel.CAUTION, ShieldRiskCode.SUSPICIOUS_URL_USERINFO)
            }
        }

        // 4. Unicode / Punycode lookalike & mixed-script domain checks
        val hasPunycode = asciiHost.split('.').any { it.startsWith("xn--") }
        val hasNonAscii = unicodeHost.any { it.code > 127 }
        val scripts = detectScripts(unicodeHost)
        val hasMixedScripts = scripts.size > 1 && ("LATIN" in scripts) && ("CYRILLIC" in scripts || "GREEK" in scripts)

        if (hasMixedScripts) {
            raise(ShieldRiskLevel.HIGH, ShieldRiskCode.MIXED_SCRIPT_DOMAIN)
        }

        val skeleton = toConfusableSkeleton(unicodeHost)
        if (hasPunycode || hasNonAscii) {
            val spoofed = findImpersonatedBrand(skeleton, asciiHost)
            if (spoofed != null) {
                matchedBrand = spoofed
                raise(
                    ShieldRiskLevel.HIGH,
                    if (hasPunycode) ShieldRiskCode.PUNYCODE_IMPERSONATION else ShieldRiskCode.UNICODE_HOMOGRAPH
                )
            } else if (hasPunycode && (hasMixedScripts || scripts.any { it == "CYRILLIC" || it == "GREEK" })) {
                raise(ShieldRiskLevel.CAUTION, ShieldRiskCode.UNICODE_HOMOGRAPH)
            }
        }

        // 5. Raw IP hosting brand/login URLs
        val lowerPathQuery = "${path.orEmpty()} ${query.orEmpty()}".lowercase(Locale.ROOT)
        val isRawIp = IPV4_REGEX.matches(asciiHost) || asciiHost.startsWith("[") || ':' in asciiHost
        if (isRawIp && !WebSecurity.isPrivateOrLoopbackLiteral(asciiHost.removePrefix("[").removeSuffix("]"))) {
            val looksCredential = URGENCY_KEYWORDS.any { lowerPathQuery.contains(it) } ||
                PROTECTED_BRANDS.keys.any { lowerPathQuery.contains(it) }
            if (looksCredential) {
                raise(ShieldRiskLevel.HIGH, ShieldRiskCode.RAW_IP_CREDENTIAL_PAGE)
            }
        }

        // 6. Brand impersonation on non-official domain (e.g., paypal.com.verify.xyz or g00gle-login.top)
        if (matchedBrand == null) {
            val brand = findImpersonatedBrand(asciiHost, asciiHost) ?: findImpersonatedBrand(skeleton, asciiHost)
            if (brand != null) {
                val labels = asciiHost.split('.')
                val tld = labels.lastOrNull().orEmpty()
                val hasUrgency = URGENCY_KEYWORDS.any { asciiHost.contains(it) || lowerPathQuery.contains(it) }
                val brandInSubdomain = labels.dropLast(2).any { it.contains(brand) }
                val typoBrand = !asciiHost.contains(brand) && skeleton.contains(brand)
                if (typoBrand || (brandInSubdomain && (hasUrgency || tld in HIGH_RISK_TLDS))) {
                    matchedBrand = brand
                    raise(ShieldRiskLevel.HIGH, ShieldRiskCode.BRAND_IMPERSONATION)
                } else if (hasUrgency || tld in HIGH_RISK_TLDS || labels.count { '-' in it } >= 2) {
                    matchedBrand = brand
                    raise(ShieldRiskLevel.CAUTION, ShieldRiskCode.BRAND_IMPERSONATION)
                }
            }
        }

        // 7. Suspicious host patterns (deep subdomains + high-risk TLD + urgency words)
        if (level == ShieldRiskLevel.NONE) {
            val labels = asciiHost.split('.').filter { it.isNotEmpty() }
            val tld = labels.lastOrNull().orEmpty()
            val hyphenCount = asciiHost.count { it == '-' }
            val urgencyHits = URGENCY_KEYWORDS.count { asciiHost.contains(it) }
            if ((labels.size >= 5 && urgencyHits >= 1) ||
                (tld in HIGH_RISK_TLDS && urgencyHits >= 2) ||
                (hyphenCount >= 3 && urgencyHits >= 1)
            ) {
                raise(ShieldRiskLevel.CAUTION, ShieldRiskCode.SUSPICIOUS_HOST_PATTERN)
            }
        }

        return ShieldVerdict(
            url = rawUrl,
            host = asciiHost,
            unicodeHost = unicodeHost,
            level = level,
            reasons = reasons.toList(),
            matchedBrand = matchedBrand
        )
    }

    /**
     * Checks a redirect chain (source -> destination) and returns a warning verdict
     * if the destination is flagged by Cryndal Shield.
     */
    fun inspectRedirect(fromUrl: String?, toUrl: String?, context: Context? = null): ShieldVerdict {
        val verdict = inspectUrl(toUrl, context)
        if (verdict.shouldWarn) return verdict
        return verdict
    }

    fun formatRiskReason(code: ShieldRiskCode, matchedBrand: String? = null): String {
        val brand = matchedBrand?.replaceFirstChar { it.uppercase(Locale.ROOT) }
        return when (code) {
            ShieldRiskCode.KNOWN_PHISHING_DOMAIN -> "Matches a locally flagged phishing or scam domain."
            ShieldRiskCode.USER_BLOCKED_DOMAIN -> "This domain is in your local Cryndal Shield blocklist."
            ShieldRiskCode.UNICODE_HOMOGRAPH -> if (brand != null) {
                "Uses lookalike Unicode characters to imitate $brand."
            } else {
                "Uses lookalike Unicode characters that can disguise the real domain."
            }
            ShieldRiskCode.PUNYCODE_IMPERSONATION -> if (brand != null) {
                "Encoded international domain (Punycode) imitates $brand."
            } else {
                "Encoded international domain (Punycode) may disguise the real site."
            }
            ShieldRiskCode.MIXED_SCRIPT_DOMAIN -> "Mixes Latin with Cyrillic or Greek characters to mimic a trusted site."
            ShieldRiskCode.BRAND_IMPERSONATION -> if (brand != null) {
                "Domain appears to impersonate $brand on an unofficial address."
            } else {
                "Domain pattern resembles brand impersonation."
            }
            ShieldRiskCode.SUSPICIOUS_URL_USERINFO -> "Contains '@' before the real domain to hide where the link actually goes."
            ShieldRiskCode.SUSPICIOUS_HOST_PATTERN -> "Unusual subdomain, hyphen, or urgency pattern often seen in scam links."
            ShieldRiskCode.RAW_IP_CREDENTIAL_PAGE -> "Uses a raw IP address with login or account keywords."
        }
    }

    private fun findImpersonatedBrand(candidateHost: String, realAsciiHost: String): String? {
        val cleanReal = realAsciiHost.lowercase(Locale.ROOT).trimEnd('.')
        val labels = candidateHost.lowercase(Locale.ROOT).split('.').filter { it.isNotEmpty() }
        if (labels.size < 2) return null
        val hostWithoutTld = labels.dropLast(1).joinToString(".")
        for ((brand, officialDomains) in PROTECTED_BRANDS) {
            val isOfficial = officialDomains.any { cleanReal == it || cleanReal.endsWith(".$it") }
            if (isOfficial) continue
            if (hostWithoutTld.contains(brand)) {
                return brand
            }
        }
        return null
    }

    private fun detectScripts(host: String): Set<String> {
        val scripts = LinkedHashSet<String>()
        for (ch in host) {
            if (ch == '.' || ch == '-' || ch.isDigit()) continue
            val code = ch.code
            when {
                code in 0x0041..0x007A -> scripts.add("LATIN")
                code in 0x0400..0x04FF -> scripts.add("CYRILLIC")
                code in 0x0370..0x03FF -> scripts.add("GREEK")
                code > 127 -> scripts.add(Character.UnicodeScript.of(code).name)
            }
        }
        return scripts
    }

    private fun toConfusableSkeleton(host: String): String = buildString(host.length) {
        for (ch in host) {
            append(CONFUSABLES[ch] ?: ch.lowercaseChar())
        }
    }

    private fun extractAuthorityHost(rawUrl: String, parsedHost: String?): String {
        if (!parsedHost.isNullOrBlank()) return parsedHost
        val afterScheme = rawUrl.substringAfter("://", "")
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val hostPort = authority.substringAfterLast('@')
        return if (hostPort.startsWith("[")) {
            hostPort.substringBefore(']') + "]"
        } else {
            hostPort.substringBefore(':')
        }
    }

    private fun extractAuthorityUserInfo(rawUrl: String): String? {
        val afterScheme = rawUrl.substringAfter("://", "")
        val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        return if ('@' in authority) authority.substringBeforeLast('@') else null
    }

    private fun normalizeHost(raw: String?): String? {
        val trimmed = raw?.trim()?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
        if (trimmed.isEmpty()) return null
        val noScheme = trimmed.substringAfter("://")
        val noPath = noScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val noAuth = noPath.substringAfterLast('@')
        val bare = if (noAuth.startsWith("[")) noAuth else noAuth.substringBefore(':')
        return bare.takeIf { it.isNotEmpty() && !it.any { c -> c.isWhitespace() } }
    }

    private fun addCapped(target: LinkedHashSet<String>, host: String) {
        if (target.size >= MAX_CUSTOM_HOSTS && host !in target) {
            val first = target.firstOrNull()
            if (first != null) target.remove(first)
        }
        target.add(host)
    }

    private fun loadFromDiskLocked(context: Context) {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists() || !file.isFile) return
        try {
            val obj = JSONObject(file.readText(StandardCharsets.UTF_8))
            userBlockedHosts.clear()
            userAllowedHosts.clear()
            obj.optJSONArray("blocked")?.let { arr ->
                for (i in 0 until arr.length()) {
                    normalizeHost(arr.optString(i, ""))?.let { addCapped(userBlockedHosts, it) }
                }
            }
            obj.optJSONArray("allowed")?.let { arr ->
                for (i in 0 until arr.length()) {
                    normalizeHost(arr.optString(i, ""))?.let { addCapped(userAllowedHosts, it) }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun persistLocked(context: Context) {
        val obj = JSONObject()
            .put("blocked", JSONArray(userBlockedHosts.toList()))
            .put("allowed", JSONArray(userAllowedHosts.toList()))
        val dir = context.applicationContext.filesDir
        val file = File(dir, FILE_NAME)
        val tmp = File(dir, "$FILE_NAME.tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(obj.toString().toByteArray(StandardCharsets.UTF_8))
            fos.fd.sync()
        }
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            file.writeText(obj.toString(), StandardCharsets.UTF_8)
            tmp.delete()
        }
    }
}
