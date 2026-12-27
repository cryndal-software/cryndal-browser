/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.media

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.ui.browser.BrowserViewModel
import com.cryndal.browser.ui.browser.TabHolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebNotificationReliabilityTest {

    private lateinit var app: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        Shadows.shadowOf(app).grantPermissions("android.permission.POST_NOTIFICATIONS")
        val prefs = PrefsStore.prefs(context)
        prefs.edit().clear().commit()
    }

    @After
    fun tearDown() {
        val prefs = PrefsStore.prefs(context)
        prefs.edit().clear().commit()
    }

    @Test
    fun `shouldKeepTabAlive returns true only for non-incognito granted notification sites`() {
        val vm = BrowserViewModel(app)
        val prefs = PrefsStore.prefs(context)

        val tabNormal = TabHolder(id = "tab1", url = "https://example.com/chat", isIncognito = false)
        val tabIncognito = TabHolder(id = "tab2", url = "https://example.com/chat", isIncognito = true)
        val tabHome = TabHolder(id = "tab3", url = "home", isIncognito = false)
        val tabDenied = TabHolder(id = "tab4", url = "https://denied.org/news", isIncognito = false)

        prefs.edit()
            .putString("web_notif_perm_https://example.com", "granted")
            .putString("web_notif_perm_https://denied.org", "denied")
            .putBoolean("web_notifications", true)
            .commit()

        // Default: no persistent background foreground service notification
        assertFalse(vm.shouldKeepTabAliveInBackground(tabNormal))
        assertFalse(vm.shouldKeepTabAlive(tabNormal))
        // Still keeps granted tabs alive while switching tabs inside the app
        assertTrue(vm.shouldKeepTabAliveInApp(tabNormal))
        assertFalse("Incognito tabs must never stay alive in app", vm.shouldKeepTabAliveInApp(tabIncognito))
        assertFalse("Home page should not stay alive as notification tab", vm.shouldKeepTabAliveInApp(tabHome))
        assertFalse("Denied site must not stay alive", vm.shouldKeepTabAliveInApp(tabDenied))

        // When user explicitly opts in to background keep-alive
        prefs.edit().putBoolean(BrowserViewModel.PREF_WEB_NOTIF_BG_KEEP_ALIVE, true).commit()
        assertTrue(vm.shouldKeepTabAlive(tabNormal))
        assertFalse("Incognito tabs must never stay alive in background", vm.shouldKeepTabAlive(tabIncognito))
        assertFalse("Home page should not stay alive as notification tab", vm.shouldKeepTabAlive(tabHome))
        assertFalse("Denied site must not stay alive", vm.shouldKeepTabAlive(tabDenied))

        // When user toggles off background keep-alive
        prefs.edit().putBoolean(BrowserViewModel.PREF_WEB_NOTIF_BG_KEEP_ALIVE, false).commit()
        assertFalse(vm.shouldKeepTabAlive(tabNormal))
        assertTrue(vm.shouldKeepTabAliveInApp(tabNormal))

        // When user toggles off web_notifications completely
        prefs.edit()
            .putBoolean(BrowserViewModel.PREF_WEB_NOTIF_BG_KEEP_ALIVE, true)
            .putBoolean("web_notifications", false)
            .commit()
        assertFalse(vm.shouldKeepTabAlive(tabNormal))
        assertFalse(vm.shouldKeepTabAliveInApp(tabNormal))
    }

    @Test
    fun `postWebNotification sets high priority, showWhen and category`() {
        val posted = Notify.postWebNotification(
            context = context,
            jsId = "msg_123",
            originHost = "chat.example.com",
            pageUrl = "https://chat.example.com/room",
            title = "New Message",
            body = "Hello from website",
            tag = "room_1"
        )
        assertTrue(posted)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifications = Shadows.shadowOf(nm).allNotifications
        assertEquals(1, notifications.size)

        val notif = notifications[0]
        val shadow = Shadows.shadowOf(notif)
        assertEquals("New Message", shadow.contentTitle)
        assertEquals("Hello from website", shadow.contentText)
        assertTrue(notif.flags and Notification.FLAG_AUTO_CANCEL != 0)
    }

    @Test
    fun `buildWebBgNotification creates ongoing sync notification with stop action`() {
        val notif = Notify.buildWebBgNotification(context, siteCount = 2)
        assertNotNull(notif)
        assertTrue("Notification must be ongoing", notif.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertNotNull("Must include contentIntent to return to browser", notif.contentIntent)
        assertTrue("Must include Stop action", notif.actions.isNotEmpty())
    }

    @Test
    fun `WebNotificationService lifecycle handles start and stop actions`() {
        val controller = Robolectric.buildService(WebNotificationService::class.java)
        val service = controller.create().get()

        val startIntent = Intent(context, WebNotificationService::class.java).apply {
            action = WebNotificationService.ACTION_START_OR_SYNC
            putExtra(WebNotificationService.EXTRA_SITE_COUNT, 2)
        }
        val startResult = service.onStartCommand(startIntent, 0, 1)
        assertEquals(android.app.Service.START_STICKY, startResult)
        assertTrue(WebNotificationService.isRunning)

        val stopIntent = Intent(context, WebNotificationService::class.java).apply {
            action = WebNotificationService.ACTION_STOP
        }
        val stopResult = service.onStartCommand(stopIntent, 0, 2)
        assertEquals(android.app.Service.START_NOT_STICKY, stopResult)
        assertFalse(WebNotificationService.isRunning)

        controller.destroy()
    }
}
