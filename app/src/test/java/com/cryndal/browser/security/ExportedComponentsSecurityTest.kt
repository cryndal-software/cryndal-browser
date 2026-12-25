/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.security

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.cryndal.browser.MainActivity
import com.cryndal.browser.core.ApkProvider
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.media.DownloadInbox
import com.cryndal.browser.media.Notify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExportedComponentsSecurityTest {

    private lateinit var app: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        PrefsStore.clearDownloads(context)
        context.getSharedPreferences("cryndal_internal", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @After
    fun tearDown() {
        PrefsStore.clearDownloads(context)
        context.getSharedPreferences("cryndal_internal", Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun `manifest restricts DownloadInbox with signature permission and keeps internal components non-exported`() {
        val manifestFile = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.isFile }
        assertNotNull("AndroidManifest.xml must be readable", manifestFile)

        val dbf = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        val doc = dbf.newDocumentBuilder().parse(manifestFile)
        val androidNs = "http://schemas.android.com/apk/res/android"

        fun findByName(tag: String, name: String): Element? {
            val nodes = doc.getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                if (el.getAttributeNS(androidNs, "name") == name) return el
            }
            return null
        }

        val perm = findByName("permission", DownloadInbox.PERMISSION_POST_DOWNLOAD)
        assertNotNull("POST_DOWNLOAD permission must be declared", perm)
        assertEquals("signature", perm!!.getAttributeNS(androidNs, "protectionLevel"))

        val receiver = findByName("receiver", ".media.DownloadInbox")
        assertNotNull("DownloadInbox receiver must be declared", receiver)
        assertEquals("true", receiver!!.getAttributeNS(androidNs, "exported"))
        assertEquals(
            DownloadInbox.PERMISSION_POST_DOWNLOAD,
            receiver.getAttributeNS(androidNs, "permission")
        )

        val player = findByName("activity", ".ui.player.PlayerActivity")
        assertNotNull(player)
        assertEquals("false", player!!.getAttributeNS(androidNs, "exported"))

        val provider = findByName("provider", ".core.ApkProvider")
        assertNotNull(provider)
        assertEquals("false", provider!!.getAttributeNS(androidNs, "exported"))

        val service = findByName("service", ".media.DownloadService")
        assertNotNull(service)
        assertEquals("false", service!!.getAttributeNS(androidNs, "exported"))

        val webNotifService = findByName("service", ".media.WebNotificationService")
        assertNotNull(webNotifService)
        assertEquals("false", webNotifService!!.getAttributeNS(androidNs, "exported"))
    }

    @Test
    fun `DownloadInbox rejects wrong or missing action`() {
        val receiver = DownloadInbox()
        receiver.onReceive(
            context,
            Intent("com.evil.OTHER_ACTION").apply {
                putExtra("uri", "content://media/external/video/media/1")
                putExtra("name", "video.mp4")
                putExtra("mime", "video/mp4")
                putExtra("size", 1024L)
            }
        )
        receiver.onReceive(
            context,
            Intent().apply {
                putExtra("uri", "content://media/external/video/media/2")
            }
        )
        assertTrue(PrefsStore.loadDownloads(context).isEmpty())
    }

    @Test
    fun `DownloadInbox rejects disallowed schemes, malformed authorities, and self ApkProvider`() {
        val receiver = DownloadInbox()
        val badUris = listOf(
            "",
            "   ",
            "http://example.com/file.mp4",
            "https://example.com/file.mp4",
            "javascript:alert(1)",
            "intent://example.com/#Intent;end",
            "data:text/html,<script>alert(1)</script>",
            "blob:https://example.com/1234",
            "content://",
            "content://user@media/external/video/media/1",
            "content://bad host/file.mp4",
            "content://evil\\host/file.mp4",
            "content://${ApkProvider.AUTHORITY}/secret.apk",
            "content://media/external/video/media/1\r\nInjected",
            "content://media/external/" + "a".repeat(2100)
        )

        for (uri in badUris) {
            receiver.onReceive(
                context,
                Intent(DownloadInbox.ACTION_DOWNLOAD_DONE).apply {
                    putExtra("uri", uri)
                    putExtra("name", "test.mp4")
                    putExtra("mime", "video/mp4")
                    putExtra("size", 100L)
                }
            )
        }
        val leaked = PrefsStore.loadDownloads(context).map { it.uri }
        assertTrue("Unexpected accepted URIs: $leaked", leaked.isEmpty())
    }

    @Test
    fun `DownloadInbox rejects file traversal and private app storage paths`() {
        val receiver = DownloadInbox()
        val pkg = context.packageName
        val badFileUris = listOf(
            "file:///data/data/$pkg/shared_prefs/cryndal_vault.xml",
            "file:///data/user/0/$pkg/files/secret.bin",
            "file:///data/user/10/$pkg/cache/tmp.bin",
            "file://${context.filesDir.absolutePath}/secret.dat",
            "file://${context.cacheDir.absolutePath}/tmp.dat",
            "file://${context.applicationInfo.dataDir}/databases/app.db",
            "file:///storage/emulated/0/Download/../../../data/data/$pkg/shared_prefs/cryndal_vault.xml",
            "file:///storage/emulated/0/Download/%2e%2e/secret",
            "file:///storage/emulated/0/Download/foo%2f..%2fbar",
            "file:///storage/emulated/0/Download/bad\u0000.mp4"
        )

        for (uri in badFileUris) {
            receiver.onReceive(
                context,
                Intent(DownloadInbox.ACTION_DOWNLOAD_DONE).apply {
                    putExtra("uri", uri)
                    putExtra("name", "test.mp4")
                    putExtra("mime", "video/mp4")
                    putExtra("size", 100L)
                }
            )
        }
        assertTrue(PrefsStore.loadDownloads(context).isEmpty())
    }

    @Test
    fun `DownloadInbox rejects negative or oversized file lengths`() {
        val receiver = DownloadInbox()
        val invalidSizes = listOf(-1L, -1000L, Long.MIN_VALUE, 101L * 1024L * 1024L * 1024L)
        for (size in invalidSizes) {
            receiver.onReceive(
                context,
                Intent(DownloadInbox.ACTION_DOWNLOAD_DONE).apply {
                    putExtra("uri", "content://media/external/video/media/99")
                    putExtra("name", "video.mp4")
                    putExtra("mime", "video/mp4")
                    putExtra("size", size)
                }
            )
        }
        assertTrue(PrefsStore.loadDownloads(context).isEmpty())
    }

    @Test
    fun `DownloadInbox accepts valid content and external file URIs and sanitizes metadata`() {
        val receiver = DownloadInbox()
        receiver.onReceive(
            context,
            Intent(DownloadInbox.ACTION_DOWNLOAD_DONE).apply {
                putExtra("uri", "content://media/external/video/media/42")
                putExtra("name", "../../evil/my\r\nclip.mp4")
                putExtra("mime", "not a valid mime; type")
                putExtra("size", 2048L)
            }
        )
        receiver.onReceive(
            context,
            Intent(DownloadInbox.ACTION_DOWNLOAD_DONE).apply {
                putExtra("uri", "file:///storage/emulated/0/Download/sample.mp4")
                putExtra("name", "..")
                putExtra("mime", "")
                putExtra("size", 4096L)
            }
        )

        val records = PrefsStore.loadDownloads(context)
        assertEquals(2, records.size)

        val fileRecord = records[0]
        assertEquals("file:///storage/emulated/0/Download/sample.mp4", fileRecord.uri)
        assertEquals("video.mp4", fileRecord.name)
        assertEquals("video/mp4", fileRecord.mime)
        assertEquals(4096L, fileRecord.size)

        val contentRecord = records[1]
        assertEquals("content://media/external/video/media/42", contentRecord.uri)
        assertEquals("myclip.mp4", contentRecord.name)
        assertEquals("application/octet-stream", contentRecord.mime)
        assertEquals(2048L, contentRecord.size)
    }

    @Test
    fun `Notify web notification intent requires matching internal token`() {
        Shadows.shadowOf(app).grantPermissions("android.permission.POST_NOTIFICATIONS")
        val posted = Notify.postWebNotification(
            context = context,
            jsId = "id-1",
            originHost = "example.com",
            pageUrl = "https://example.com/inbox",
            title = "Hello",
            body = "World",
            tag = "tag-1"
        )
        assertTrue(posted)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = Shadows.shadowOf(nm).allNotifications.firstOrNull()
        assertNotNull(notification)
        val validIntent = Shadows.shadowOf(notification!!.contentIntent).savedIntent
        assertTrue(Notify.isValidWebNotificationIntent(context, validIntent))

        val missingToken = Intent(Notify.ACTION_OPEN_WEB_NOTIFICATION).apply {
            putExtra(Notify.EXTRA_WEB_NOTIF_URL, "https://example.com/hijack")
        }
        assertFalse(Notify.isValidWebNotificationIntent(context, missingToken))

        val forgedToken = Intent(Notify.ACTION_OPEN_WEB_NOTIFICATION).apply {
            putExtra(Notify.EXTRA_WEB_NOTIF_URL, "https://example.com/hijack")
            putExtra(Notify.EXTRA_WEB_NOTIF_TOKEN, "a".repeat(64))
        }
        assertFalse(Notify.isValidWebNotificationIntent(context, forgedToken))

        val wrongAction = Intent(Intent.ACTION_VIEW).apply {
            putExtra(
                Notify.EXTRA_WEB_NOTIF_TOKEN,
                validIntent.getStringExtra(Notify.EXTRA_WEB_NOTIF_TOKEN)
            )
        }
        assertFalse(Notify.isValidWebNotificationIntent(context, wrongAction))
    }

    @Test
    fun `MainActivity isSafeHttpUrl accepts valid http(s) URLs and rejects unsafe or oversized ones`() {
        assertTrue(MainActivity.isSafeHttpUrl("https://example.com/path?a=1#frag"))
        assertTrue(MainActivity.isSafeHttpUrl("http://example.com:8080/test"))
        assertTrue(MainActivity.isSafeHttpUrl("HTTPS://EXAMPLE.COM/"))

        assertFalse(MainActivity.isSafeHttpUrl(null))
        assertFalse(MainActivity.isSafeHttpUrl(""))
        assertFalse(MainActivity.isSafeHttpUrl("javascript:alert(1)"))
        assertFalse(MainActivity.isSafeHttpUrl("file:///etc/passwd"))
        assertFalse(MainActivity.isSafeHttpUrl("content://media/external/video/media/1"))
        assertFalse(MainActivity.isSafeHttpUrl("https://example.com\\@evil.com/"))
        assertFalse(MainActivity.isSafeHttpUrl("https://example.com/\nfoo"))
        assertFalse(MainActivity.isSafeHttpUrl("https://example.com/" + "a".repeat(4100)))
    }
}
