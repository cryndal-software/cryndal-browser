/*
 * Copyright © 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.ui

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.media.Downloader
import com.cryndal.browser.ui.browser.BrowserViewModel
import com.cryndal.browser.ui.browser.MenuActionId
import com.cryndal.browser.ui.browser.MenuConfigItem
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadMenuSpeedDialTest {

    private fun resolveProjectFile(relative: String): File {
        val candidates = listOf(
            File(relative),
            File("app", relative),
            File("../app", relative)
        )
        return candidates.first { it.exists() }
    }

    @Test
    fun cryndalWatch_isOnPage1ByDefault_andMigratedFromV2() {
        val firstPageDefault = MenuActionId.entries.take(10)
        assertTrue(
            "CRYNDAL_WATCH should be inside the first 10 menu items (Page 1)",
            MenuActionId.CRYNDAL_WATCH in firstPageDefault
        )

        // Simulate an existing v2 menu layout where CRYNDAL_WATCH was appended on Page 3
        val legacyV2 = MenuActionId.entries
            .filter { it != MenuActionId.CRYNDAL_WATCH }
            .map { MenuConfigItem(it, true) } +
            MenuConfigItem(MenuActionId.CRYNDAL_WATCH, true)

        val migrated = BrowserViewModel.promoteMenuItemsToV3(legacyV2)
        assertTrue(
            "Migrated v2 -> v3 menu must place CRYNDAL_WATCH on Page 1",
            MenuActionId.CRYNDAL_WATCH in migrated.take(10).map { it.id }
        )

        // Verify ViewModel loads migrated menu_config_v2 onto Page 1
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PrefsStore.prefs(app)
        val arr = JSONArray()
        legacyV2.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id.name)
                put("v", it.visible)
            })
        }
        prefs.edit()
            .remove("menu_config_v3")
            .putString("menu_config_v2", arr.toString())
            .apply()

        val vm = BrowserViewModel(app)
        val page1 = vm.menuItems.value.filter { it.visible }.take(10).map { it.id }
        assertTrue("Loaded menu Page 1 should include CRYNDAL_WATCH", MenuActionId.CRYNDAL_WATCH in page1)
    }

    @Test
    fun askDownload_stagesConfirmationPopupWithoutStartingImmediately() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = BrowserViewModel(app)
        val activeBefore = Downloader.activeCount()

        vm.askDownload(
            url = "https://cdn.example.com/files/archive.zip?token=123",
            ua = "TestUA",
            cd = "attachment; filename=\"release-v2.zip\"",
            mime = "application/zip",
            length = 2_500_000L
        )

        val prompt = vm.pendingDownloadPrompt.value
        assertNotNull("askDownload must present confirmation popup first", prompt)
        assertEquals("release-v2.zip", prompt!!.suggestedFileName)
        assertEquals("cdn.example.com", prompt.host)
        assertEquals(2_500_000L, prompt.length)
        assertEquals("application/zip", prompt.mime)
        assertEquals("Download must not start before clicking Download", activeBefore, Downloader.activeCount())

        vm.dismissPendingDownloadPrompt()
        assertNull(vm.pendingDownloadPrompt.value)
    }

    @Test
    fun dataUrlPrompt_estimatesDecodedByteSize_andSanitizesNames() {
        val payload = "data:text/plain;base64,SGVsbG8gd29ybGQh" // "Hello world!" = 12 bytes
        val prompt = BrowserViewModel.buildPendingDownloadPrompt(
            url = payload,
            ua = null,
            cd = null,
            mime = "text/plain",
            length = 0L,
            isIncognito = false
        )
        assertEquals(12L, prompt.length)
        assertNotNull(prompt.dataUrlPayload)
        val sanitized = Downloader.sanitizeFileName("../dir/report.pdf")
        assertTrue(!sanitized.contains("/") && !sanitized.contains("\\") && !sanitized.contains(".."))
        assertTrue(sanitized.endsWith("report.pdf"))
    }

    @Test
    fun homeHtml_upgradesSpeedDialStructure_whilePreservingBridgeHooks() {
        val html = resolveProjectFile("src/main/assets/home.html").readText()
        assertTrue(html.contains(".fav-wrap"))
        assertTrue(html.contains(".mono"))
        assertTrue(html.contains("tilesCount"))
        assertTrue(html.contains("window.BBHome.add"))
        assertTrue(html.contains("window.BBHome.edit"))
        assertTrue(html.contains("window.BBHome.remove"))
        assertTrue(html.contains("window.BBHome.order"))
    }

    @Test
    fun downloader_normalizesCharsetMime_andParsesRfc5987FilenameStar() {
        assertEquals("text/plain", Downloader.normalizeMimeForMediaStore("text/plain; charset=utf-8"))
        assertEquals("application/octet-stream", Downloader.normalizeMimeForMediaStore("invalid mime"))
        assertEquals("application/octet-stream", Downloader.normalizeMimeForMediaStore(null))

        val resolved = Downloader.fileName(
            url = "https://raw.githubusercontent.com/user/repo/main/App.kt",
            cd = "attachment; filename*=UTF-8''App%20Main.kt",
            mime = "text/plain; charset=utf-8"
        )
        assertEquals("App Main.kt", resolved)
    }

    @Test
    fun historyLimitIs500_andSearchSuggestionsShowVisitedUrls() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val prefs = PrefsStore.prefs(app)
        val arr = JSONArray()
        for (i in 0 until 500) {
            arr.put(JSONObject().apply {
                put("t", "Page $i")
                put("u", "https://github.com/org/repo-$i/blob/main/File$i.kt")
            })
        }
        prefs.edit().putString("history", arr.toString()).commit()

        val vm = BrowserViewModel(app)
        assertEquals(500, BrowserViewModel.MAX_HISTORY_ITEMS)
        assertEquals(500, vm.history.value.size)

        vm.onAddressFocusChanged(true)
        vm.onAddressChanged("")
        assertTrue(
            "Empty focused search bar should show recent visited URLs",
            vm.suggestions.value.any { it.kind == "history" && it.subtitle == "github.com/org/repo-0/blob/main/File0.kt" }
        )

        vm.onAddressChanged("repo-499 file499")
        val matched = vm.suggestions.value.firstOrNull { it.kind == "history" }
        assertNotNull("Tokenized query should find older visited URL among 500 history entries", matched)
        assertEquals("github.com/org/repo-499/blob/main/File499.kt", matched!!.subtitle)
    }

    @Test
    fun downloader_normalizesGitHubCodeUrls_andPreservesCodeFileFormats() {
        assertEquals(
            "https://raw.githubusercontent.com/user/repo/main/src/MainActivity.kt",
            Downloader.normalizeGitHubRawUrl("https://github.com/user/repo/blob/main/src/MainActivity.kt")
        )
        assertEquals(
            "https://raw.githubusercontent.com/user/repo/main/script.py",
            Downloader.normalizeGitHubRawUrl("https://github.com/user/repo/blob/main/script.py?raw=true#L10-L20")
        )
        assertEquals(
            "https://raw.githubusercontent.com/user/repo/main/Makefile",
            Downloader.normalizeGitHubRawUrl("https://github.com/user/repo/raw/main/Makefile")
        )
        assertEquals(
            "https://raw.githubusercontent.com/user/repo/main/my%20file.ts?token=abc",
            Downloader.normalizeGitHubRawUrl("https://github.com/user/repo/blob/main/my%20file.ts?token=abc&plain=1")
        )
        assertEquals(
            "https://github.com/user/repo/releases/download/v1.0/app.apk",
            Downloader.normalizeGitHubRawUrl("https://github.com/user/repo/releases/download/v1.0/app.apk")
        )

        // Prevent Android MediaStore from appending .txt to code files served as text/plain
        assertEquals(
            "application/octet-stream",
            Downloader.resolveMediaStoreMime("MainActivity.kt", "text/plain; charset=utf-8")
        )
        assertEquals(
            "application/octet-stream",
            Downloader.resolveMediaStoreMime("script.py", "text/plain; charset=utf-8")
        )
        assertEquals(
            "application/octet-stream",
            Downloader.resolveMediaStoreMime("Makefile", "text/plain; charset=utf-8")
        )
        assertEquals(
            "application/octet-stream",
            Downloader.resolveMediaStoreMime("index.ts", "text/html")
        )
        assertEquals("text/plain", Downloader.resolveMediaStoreMime("notes.txt", "text/plain; charset=utf-8"))
        assertEquals("image/png", Downloader.resolveMediaStoreMime("photo.png", "image/png"))

        // Extensionless code filenames stay intact
        assertEquals(
            "Makefile",
            Downloader.fileName("https://github.com/user/repo/blob/main/Makefile", null, "text/plain")
        )
        assertEquals(
            "App.kt",
            Downloader.fileName("https://github.com/user/repo/blob/main/App.kt", null, "text/plain; charset=utf-8")
        )

        // Build download prompt from a GitHub blob URL should target raw file with exact name
        val prompt = BrowserViewModel.buildPendingDownloadPrompt(
            url = "https://github.com/user/repo/blob/main/src/Helper.rs#L1",
            ua = null,
            cd = null,
            mime = "text/plain; charset=utf-8",
            length = 0L,
            isIncognito = false
        )
        assertEquals("https://raw.githubusercontent.com/user/repo/main/src/Helper.rs", prompt.url)
        assertEquals("Helper.rs", prompt.suggestedFileName)
        assertEquals("raw.githubusercontent.com", prompt.host)
    }

    @Test
    fun downloader_parsesContentRangeHeadersForExactResume() {
        assertEquals(1024L, Downloader.parseContentRangeStart("bytes 1024-4095/8192"))
        assertEquals(8192L, Downloader.parseContentRangeTotal("bytes 1024-4095/8192"))
        assertEquals(null, Downloader.parseContentRangeStart("bytes */8192"))
        assertEquals(8192L, Downloader.parseContentRangeTotal("bytes */8192"))
        assertEquals(0L, Downloader.parseContentRangeStart("bytes 0-99/*"))
        assertEquals(null, Downloader.parseContentRangeTotal("bytes 0-99/*"))
        assertEquals(null, Downloader.parseContentRangeStart("invalid"))
        assertEquals(null, Downloader.parseContentRangeTotal("invalid"))
    }
}
