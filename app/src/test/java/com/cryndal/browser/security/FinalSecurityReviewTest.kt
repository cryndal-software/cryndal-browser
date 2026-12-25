/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import com.cryndal.browser.media.Downloader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FinalSecurityReviewTest {

    @Test
    fun backupRestore_rejectsTraversalAndUnsafePaths() {
        val rejected = listOf(
            null,
            "",
            "   ",
            ".",
            "..",
            "../evil",
            "../../etc/passwd",
            "a/../../b",
            "/abs/path",
            "\\abs\\path",
            "a\\b",
            "./Cookies",
            "a/./b",
            "a//b",
            "Cookies\u0000.txt"
        )
        for (path in rejected) {
            assertFalse("Expected path to be rejected: $path", Backup.isSafeRelativeRestorePath(path))
        }

        val accepted = listOf(
            "Cookies",
            "Default/Network/Cookies",
            "Local Storage/leveldb/CURRENT",
            "Web Data"
        )
        for (path in accepted) {
            assertTrue("Expected path to be accepted: $path", Backup.isSafeRelativeRestorePath(path))
        }
    }

    @Test
    fun backupRules_excludeWebViewAndDatabasesInAllSections() {
        val required = setOf("root:app_webview", "database:.")

        val backupRules = parseDomainPathExcludes(
            resolveProjectFile("src/main/res/xml/backup_rules.xml"),
            "full-backup-content"
        )
        assertTrue(
            "backup_rules.xml missing excludes: ${required - backupRules}",
            backupRules.containsAll(required)
        )

        val extractionFile = resolveProjectFile("src/main/res/xml/data_extraction_rules.xml")
        val cloudExcludes = parseDomainPathExcludes(extractionFile, "cloud-backup")
        val transferExcludes = parseDomainPathExcludes(extractionFile, "device-transfer")
        assertTrue(
            "cloud-backup missing excludes: ${required - cloudExcludes}",
            cloudExcludes.containsAll(required)
        )
        assertTrue(
            "device-transfer missing excludes: ${required - transferExcludes}",
            transferExcludes.containsAll(required)
        )
    }

    @Test
    fun downloader_sanitizeFileNameBlocksTraversalAndPreservesExtension() {
        val cases = listOf(
            null to "download",
            "" to "download",
            ".." to "_",
            "..." to "_.",
            "../../evil.apk" to "____evil.apk",
            "/etc/passwd" to "_etc_passwd",
            "a\\b\\c.txt" to "a_b_c.txt",
            ".hidden\r\nname" to "hiddenname",
            "bad\u0000name.pdf" to "badname.pdf"
        )
        for ((input, expected) in cases) {
            val cleaned = Downloader.sanitizeFileName(input)
            assertFalse("Unexpected '..' in $cleaned", cleaned.contains(".."))
            assertFalse("Unexpected '/' in $cleaned", cleaned.contains("/"))
            assertFalse("Unexpected '\\' in $cleaned", cleaned.contains("\\"))
            assertFalse("Unexpected NUL in $cleaned", cleaned.contains("\u0000"))
            assertFalse("Unexpected CR in $cleaned", cleaned.contains("\r"))
            assertFalse("Unexpected LF in $cleaned", cleaned.contains("\n"))
            assertFalse("Unexpected leading dot in $cleaned", cleaned.startsWith("."))
            assertEquals("Mismatch for input=$input", expected, cleaned)
        }

        val longName = "a".repeat(120) + ".pdf"
        val truncated = Downloader.sanitizeFileName(longName)
        assertTrue(truncated.endsWith(".pdf"))
        assertTrue(truncated.length <= 90)

        val fromHeader = Downloader.fileName(
            url = "https://example.com/safe.bin",
            cd = "attachment; filename=\"../../escape/payload.sh\"",
            mime = "application/octet-stream"
        )
        assertFalse(fromHeader.contains(".."))
        assertFalse(fromHeader.contains("/"))
        assertFalse(fromHeader.contains("\\"))
    }

    @Test
    fun pinnedHttpClient_executeFollowingPublicRedirects_blocksPrivateAndNonHttp() {
        val blockedUrls = listOf(
            "http://127.0.0.1:8080/script.user.js",
            "http://169.254.169.254/latest/meta-data/",
            "http://10.0.0.1/internal.user.js",
            "file:///etc/passwd",
            "javascript:alert(1)"
        )
        for (url in blockedUrls) {
            var threw = false
            try {
                PinnedHttpClient.executeFollowingPublicRedirects(
                    method = "GET",
                    urlStr = url,
                    maxResponseBytes = 1024
                )
            } catch (_: SecurityException) {
                threw = true
            }
            assertTrue("Expected SecurityException for $url", threw)
        }
    }

    @Test
    fun staticChecks_userscriptsMediaPlayerAndIncognitoIsolation() {
        val vmSrc = resolveProjectFile("src/main/java/com/cryndal/browser/ui/browser/BrowserViewModel.kt").readText()
        assertTrue(vmSrc.contains("PinnedHttpClient.executeFollowingPublicRedirects("))
        assertTrue(vmSrc.contains("data class PendingBlobDownload("))
        assertTrue(vmSrc.contains("pending.suggestedName"))
        assertTrue(vmSrc.contains("pending.isIncognito"))
        assertTrue(vmSrc.contains("private fun cookieForTab("))
        assertTrue(vmSrc.contains("isIncognito = isIncog"))

        val extScreenSrc = resolveProjectFile("src/main/java/com/cryndal/browser/ui/extensions/ExtensionsScreen.kt").readText()
        assertTrue(extScreenSrc.contains("PinnedHttpClient.executeFollowingPublicRedirects("))
        assertFalse(extScreenSrc.contains("import java.net.HttpURLConnection"))

        val mainSrc = resolveProjectFile("src/main/java/com/cryndal/browser/MainActivity.kt").readText()
        assertTrue(mainSrc.contains("putExtra(\"isIncognito\", req.isIncognito)"))

        val playerSrc = resolveProjectFile("src/main/java/com/cryndal/browser/ui/player/PlayerActivity.kt").readText()
        assertTrue(playerSrc.contains("setAllowCrossProtocolRedirects(false)"))
        assertTrue(playerSrc.contains("if (!isIncognito && url.startsWith(\"http\"))"))

        val dialogsSrc = resolveProjectFile("src/main/java/com/cryndal/browser/ui/browser/BrowserDialogs.kt").readText()
        assertTrue(dialogsSrc.contains("instanceFollowRedirects = false"))
        assertTrue(dialogsSrc.contains("if (!isIncognito && sameOrigin)"))

        val screenSrc = resolveProjectFile("src/main/java/com/cryndal/browser/ui/browser/BrowserScreen.kt").readText()
        assertTrue(screenSrc.contains("isIncognito = activeTab?.isIncognito == true"))
    }

    private fun resolveProjectFile(relative: String): File {
        val f1 = File(relative)
        if (f1.exists()) return f1
        return File("app/$relative")
    }

    private fun parseDomainPathExcludes(file: File, sectionTag: String): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val sections = doc.getElementsByTagName(sectionTag)
        val out = mutableSetOf<String>()
        for (i in 0 until sections.length) {
            val section = sections.item(i)
            val children = section.childNodes
            for (j in 0 until children.length) {
                val node = children.item(j)
                if (node.nodeName == "exclude") {
                    val attrs = node.attributes
                    val domain = attrs?.getNamedItem("domain")?.nodeValue
                    val path = attrs?.getNamedItem("path")?.nodeValue
                    if (domain != null && path != null) {
                        out.add("$domain:$path")
                    }
                }
            }
        }
        return out
    }
}
