/*
 * Copyright (c) 2026 Cryndal Software
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package com.cryndal.browser.watch

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.util.Base64
import org.robolectric.Shadows
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.cryndal.browser.ai.AiAttachment
import com.cryndal.browser.ai.AiConfigState
import com.cryndal.browser.ai.AiMessage
import com.cryndal.browser.ai.AiRepository
import com.cryndal.browser.ai.AiResponse
import com.cryndal.browser.ai.CustomApiProvider
import com.cryndal.browser.ai.ModelFetchResult
import com.cryndal.browser.core.PrefsStore
import com.cryndal.browser.media.Notify
import com.cryndal.browser.security.AiKeyStore
import com.cryndal.browser.security.Backup
import com.cryndal.browser.security.BackupOptions
import com.cryndal.browser.security.Creds
import com.cryndal.browser.security.PinnedHttpClient
import com.cryndal.browser.security.VaultCipher
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CryndalWatchTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Creds.setCipherForTesting(SoftwareVaultCipher())
        AiKeyStore.setCipherForTesting(SoftwareAiCipher())
        WatchRobotsPolicy.clearCacheForTesting()
        clearState()
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @After
    fun tearDown() {
        clearState()
        WatchRobotsPolicy.clearCacheForTesting()
        Creds.setCipherForTesting(null)
        AiKeyStore.setCipherForTesting(null)
    }

    private fun clearState() {
        WatchStore.clearAll(context)
        PrefsStore.prefs(context).edit().clear().commit()
        context.getSharedPreferences(Creds.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(AiKeyStore.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("cryndal_watch_sched", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "cryndal_watch.json").delete()
    }

    @Test
    fun urlGuard_sanitizesPublicUrlsAndBlocksPrivateOrUnsafeSchemes() {
        assertEquals(
            "https://example.com/pricing?plan=pro",
            WatchUrlGuard.sanitizeUrl("  https://user:secret@EXAMPLE.COM/pricing?plan=pro#section  ")
        )
        assertNull(WatchUrlGuard.sanitizeUrl("http://127.0.0.1:8080/admin"))
        assertNull(WatchUrlGuard.sanitizeUrl("http://192.168.1.50/status"))
        assertNull(WatchUrlGuard.sanitizeUrl("http://localhost/health"))
        assertNull(WatchUrlGuard.sanitizeUrl("file:///etc/passwd"))
        assertNull(WatchUrlGuard.sanitizeUrl("javascript:alert(1)"))
    }

    @Test
    fun htmlExtractor_supportsSelectorsScriptsStrippingAndNoAiMeta() {
        val html = """
            <!doctype html>
            <html>
              <head>
                <title>Store Release Notes</title>
                <meta name="robots" content="index, noai">
                <style>.price { color: red; }</style>
                <script>var secret = "ignore_me";</script>
              </head>
              <body>
                <header>Site Nav</header>
                <main>
                  <div id="hero-card" class="card featured">
                    <h2>Version 2.4</h2>
                    <p class="price">$19.99</p>
                    <p class="note">Ships today &amp; free updates</p>
                  </div>
                </main>
              </body>
            </html>
        """.trimIndent()

        val full = WatchHtmlExtractor.extract(html, "")
        assertTrue(full.selectorMatched)
        assertEquals("Store Release Notes", full.title)
        assertTrue(full.disallowAiSummary)
        assertTrue(full.text.contains("Version 2.4"))
        assertFalse(full.text.contains("ignore_me"))
        assertFalse(full.text.contains("color: red"))

        val byId = WatchHtmlExtractor.extract(html, "#hero-card > p.price")
        assertTrue(byId.selectorMatched)
        assertEquals("$19.99", byId.text)

        val byNth = WatchHtmlExtractor.extract(html, "div.card > p:nth-of-type(2)")
        assertTrue(byNth.selectorMatched)
        assertEquals("Ships today & free updates", byNth.text)

        val missing = WatchHtmlExtractor.extract(html, "#nonexistent")
        assertFalse(missing.selectorMatched)
    }

    @Test
    fun diffEngine_ignoresNoiseAndComputesUnifiedBeforeAfterDiff() {
        val noRealChange = WatchDiffEngine.diff(
            beforeText = "Stock: In stock\nUpdated 2 mins ago\nPrice:   $49.00",
            afterText = "Stock: In stock\nUpdated 9 mins ago\nPrice: $49.00"
        )
        assertFalse(noRealChange.hasMeaningfulChange)

        val numbersMuted = WatchDiffEngine.diff(
            beforeText = "124 visitors online\nStatus: Healthy",
            afterText = "198 visitors online\nStatus: Healthy",
            ignoreNumbersNoise = true
        )
        assertFalse(numbersMuted.hasMeaningfulChange)

        val realChange = WatchDiffEngine.diff(
            beforeText = "Release v1.0\nStatus: Out of stock\nPrice: $49.00",
            afterText = "Release v1.0\nStatus: Available now\nPrice: $39.00"
        )
        assertTrue(realChange.hasMeaningfulChange)
        assertEquals(2, realChange.addedLines)
        assertEquals(2, realChange.removedLines)
        assertTrue(realChange.lines.any { it.type == WatchDiffLineType.REMOVED && it.text.contains("Out of stock") })
        assertTrue(realChange.lines.any { it.type == WatchDiffLineType.ADDED && it.text.contains("Available now") })
    }

    @Test
    fun robotsPolicy_respectsRulesCrawlDelayRetryAfterAndNoAiHeader() {
        val robots = """
            User-agent: *
            Disallow: /private/
            Allow: /private/public-status
            Crawl-delay: 120

            User-agent: CryndalWatch
            Disallow: /api/
            Allow: /api/changelog
            Crawl-delay: 45
        """.trimIndent()

        val blocked = WatchRobotsPolicy.evaluatePath("https://example.org/api/users") { robots }
        assertFalse(blocked.allowed)

        val allowedSpecific = WatchRobotsPolicy.evaluatePath("https://example.org/api/changelog") { robots }
        assertTrue(allowedSpecific.allowed)
        assertEquals(45L, allowedSpecific.crawlDelaySeconds)

        assertEquals(120_000L, WatchRobotsPolicy.parseRetryAfterMs("120", nowMs = 1_000_000L))
        assertTrue(WatchRobotsPolicy.hasNoAiHeader("noindex, noai"))
        assertFalse(WatchRobotsPolicy.hasNoAiHeader("index, follow"))
    }

    @Test
    fun watchStoreAndBackup_roundTripPreservesMonitors() {
        val created = WatchStore.createMonitor(
            context = context,
            title = "Release Watch",
            url = "https://example.com/releases",
            cssSelector = "#latest",
            intervalMinutes = 30,
            aiSummaryEnabled = true,
            notifyOnChange = true,
            requireUnmetered = true,
            ignoreNumbersNoise = true,
            respectRobotsTxt = true,
            initialSnapshotText = "v1.0.0"
        )
        assertNotNull(created)
        assertEquals(1, WatchStore.list(context).size)

        WatchStore.setEnabled(context, created!!.id, enabled = false)
        assertFalse(WatchStore.get(context, created.id)!!.enabled)
        WatchStore.setEnabled(context, created.id, enabled = true)

        val out = ByteArrayOutputStream()
        Backup.save(context, out, "WatchPass!2026", BackupOptions())

        WatchStore.clearAll(context)
        assertEquals(0, WatchStore.list(context).size)

        Backup.restore(context, ByteArrayInputStream(out.toByteArray()), "WatchPass!2026")
        val restored = WatchStore.reload(context)
        assertEquals(1, restored.size)
        assertEquals("Release Watch", restored[0].title)
        assertEquals("#latest", restored[0].cssSelector)
        assertEquals(30, restored[0].intervalMinutes)
        assertTrue(restored[0].requireUnmetered)
    }

    @Test
    fun engine_capturesBaselineHandles304DetectsChangeAndRespectsBackoffAndRobots() = runBlocking {
        val monitor = WatchStore.createMonitor(
            context = context,
            title = "Product Price",
            url = "https://shop.example.com/item",
            cssSelector = "#price-box",
            intervalMinutes = 15,
            notifyOnChange = true
        )!!

        val allowRobots: (String) -> RobotsDecision = { RobotsDecision(allowed = true) }

        // 1. Baseline capture
        val firstOutcome = WatchEngine.checkMonitor(
            context = context,
            monitorId = monitor.id,
            isManual = true,
            robotsEvaluator = allowRobots,
            fetcher = { _, headers ->
                assertFalse(headers.containsKey("Cookie"))
                assertFalse(headers.containsKey("Authorization"))
                PinnedHttpClient.Response(
                    status = 200,
                    statusText = "OK",
                    body = "<html><body><div id='price-box'>Price: $100</div></body></html>",
                    finalUrl = monitor.url,
                    etag = "\"v1\"",
                    lastModified = "Mon, 01 Jan 2026 00:00:00 GMT"
                )
            }
        )
        assertEquals(WatchCheckOutcome.OutcomeStatus.INITIALIZED, firstOutcome.status)
        val afterInit = WatchStore.get(context, monitor.id)!!
        assertEquals("Price: $100", afterInit.lastSnapshotText)
        assertEquals("\"v1\"", afterInit.etag)

        // 2. Conditional 304 Not Modified sends If-None-Match & preserves snapshot
        WatchRobotsPolicy.clearCacheForTesting()
        val notModOutcome = WatchEngine.checkMonitor(
            context = context,
            monitorId = monitor.id,
            isManual = true,
            robotsEvaluator = allowRobots,
            fetcher = { _, headers ->
                assertEquals("\"v1\"", headers["If-None-Match"])
                PinnedHttpClient.Response(
                    status = 304,
                    statusText = "Not Modified",
                    body = "",
                    finalUrl = monitor.url
                )
            }
        )
        assertEquals(WatchCheckOutcome.OutcomeStatus.NOT_MODIFIED, notModOutcome.status)

        // 3. Meaningful change triggers event and marks unread
        WatchRobotsPolicy.clearCacheForTesting()
        val changedOutcome = WatchEngine.checkMonitor(
            context = context,
            monitorId = monitor.id,
            isManual = true,
            robotsEvaluator = allowRobots,
            fetcher = { _, _ ->
                PinnedHttpClient.Response(
                    status = 200,
                    statusText = "OK",
                    body = "<html><body><div id='price-box'>Price: $75\n20% discount active</div></body></html>",
                    finalUrl = monitor.url,
                    etag = "\"v2\""
                )
            }
        )
        assertEquals(WatchCheckOutcome.OutcomeStatus.CHANGED, changedOutcome.status)
        assertTrue(changedOutcome.changed)

        val updated = WatchStore.get(context, monitor.id)!!
        assertTrue(updated.hasUnreadChange)
        assertEquals("Price: $100", updated.previousSnapshotText)
        assertTrue(updated.lastSnapshotText.contains("Price: $75"))
        assertEquals(1, updated.history.size)

        // Notification is posted (with POST_NOTIFICATIONS granted) and only valid token passes validation
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val posted = Notify.postWatchNotification(
            context = context,
            monitorId = monitor.id,
            title = "Product Price",
            host = "shop.example.com",
            summaryText = "Price dropped"
        )
        assertTrue(posted)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val postedNotif = Shadows.shadowOf(nm).allNotifications.lastOrNull()
        assertNotNull(postedNotif)
        val savedIntent = Shadows.shadowOf(postedNotif!!.contentIntent).savedIntent
        assertTrue(Notify.isValidWatchNotificationIntent(context, savedIntent))
        val forgedIntent = Intent(Notify.ACTION_OPEN_WATCH_ALERT).apply {
            putExtra(Notify.EXTRA_WATCH_ID, monitor.id)
            putExtra(Notify.EXTRA_WATCH_TOKEN, "forged-token")
        }
        assertFalse(Notify.isValidWatchNotificationIntent(context, forgedIntent))

        // 4. HTTP 429 triggers backoff cooldown
        WatchRobotsPolicy.clearCacheForTesting()
        val rateLimited = WatchEngine.checkMonitor(
            context = context,
            monitorId = monitor.id,
            isManual = true,
            robotsEvaluator = allowRobots,
            fetcher = { _, _ ->
                PinnedHttpClient.Response(
                    status = 429,
                    statusText = "Too Many Requests",
                    body = "",
                    finalUrl = monitor.url,
                    retryAfter = "300"
                )
            }
        )
        assertEquals(WatchCheckOutcome.OutcomeStatus.ERROR, rateLimited.status)
        val after429 = WatchStore.get(context, monitor.id)!!
        assertTrue(after429.nextAllowedCheckAt > System.currentTimeMillis())

        // Background non-manual check respects cooldown
        val skipped = WatchEngine.checkMonitor(
            context = context,
            monitorId = monitor.id,
            isManual = false,
            robotsEvaluator = allowRobots
        )
        assertEquals(WatchCheckOutcome.OutcomeStatus.SKIPPED_COOLDOWN, skipped.status)

        // 5. robots.txt block prevents fetch
        WatchRobotsPolicy.clearCacheForTesting()
        var fetchedWhenDisallowed = false
        val robotsBlocked = WatchEngine.checkMonitor(
            context = context,
            monitorId = monitor.id,
            isManual = true,
            robotsEvaluator = { RobotsDecision(allowed = false, reason = "Disallowed by site robots.txt") },
            fetcher = { _, _ ->
                fetchedWhenDisallowed = true
                PinnedHttpClient.Response(200, "OK", "body", monitor.url)
            }
        )
        assertEquals(WatchCheckOutcome.OutcomeStatus.BLOCKED_RESTRICTED, robotsBlocked.status)
        assertFalse(fetchedWhenDisallowed)
    }

    @Test
    fun aiSummarizer_usesExistingConfigAndSendsOnlyBoundedDiffWithoutPageUrlOrCookies() = runBlocking {
        PrefsStore.prefs(context).edit()
            .putString("ai_custom_provider", CustomApiProvider.OPENAI.id)
            .putString("ai_custom_model", "gpt-4o-mini")
            .commit()
        AiKeyStore.putKey(context, AiKeyStore.KEY_ACTIVE, "sk-test-watch-key")

        val diff = WatchDiffEngine.diff("Price: $100", "Price: $80")
        var capturedIncludeContext: Boolean? = null
        var capturedUrl: String? = null
        var capturedPrompt = ""

        val fakeRepo = object : AiRepository {
            override suspend fun askPageAssistant(
                config: AiConfigState,
                title: String,
                url: String,
                pageText: String,
                history: List<AiMessage>,
                prompt: String,
                attachments: List<AiAttachment>,
                includePageContext: Boolean,
                onStreamChunk: (String) -> Unit
            ): AiResponse {
                capturedIncludeContext = includePageContext
                capturedUrl = url
                capturedPrompt = prompt
                return AiResponse("Price dropped from $100 to $80.", "gpt-4o-mini")
            }

            override suspend fun fetchAvailableModels(config: AiConfigState): ModelFetchResult =
                ModelFetchResult(emptyList(), fromNetwork = false)
        }

        val summary = WatchAiSummarizer.summarizeChange(
            context = context,
            monitorTitle = "Deal Monitor",
            diffResult = diff,
            beforeText = "Price: $100",
            afterText = "Price: $80",
            repository = fakeRepo
        )
        assertTrue(summary.isSuccess)
        assertEquals("Price dropped from $100 to $80.", summary.getOrNull())
        assertEquals(false, capturedIncludeContext)
        assertEquals("", capturedUrl)
        assertTrue(capturedPrompt.contains("$100"))
        assertTrue(capturedPrompt.contains("$80"))
    }

    @Test
    fun workManagerScheduler_schedulesUpdatesAndCancelsAndWorkerSucceeds() = runBlocking {
        val m = WatchStore.createMonitor(
            context = context,
            title = "Docs Changelog",
            url = "https://example.org/docs",
            intervalMinutes = 60,
            requireUnmetered = false
        )!!
        WatchScheduler.sync(context)

        val wm = WorkManager.getInstance(context)
        val scheduled = wm.getWorkInfosForUniqueWork(WatchScheduler.PERIODIC_WORK_NAME).get()
        assertEquals(1, scheduled.size)
        assertEquals(WorkInfo.State.ENQUEUED, scheduled[0].state)

        // Updating interval and unmetered constraint refreshes unique work cleanly
        WatchStore.upsert(context, m.copy(intervalMinutes = 15, requireUnmetered = true))
        WatchScheduler.sync(context)
        val updatedInfos = wm.getWorkInfosForUniqueWork(WatchScheduler.PERIODIC_WORK_NAME).get()
        assertEquals(1, updatedInfos.size)
        assertEquals(WorkInfo.State.ENQUEUED, updatedInfos[0].state)

        // Pausing all monitors cancels periodic background work
        WatchStore.setEnabled(context, m.id, enabled = false)
        WatchScheduler.sync(context)
        val afterPause = wm.getWorkInfosForUniqueWork(WatchScheduler.PERIODIC_WORK_NAME).get()
        assertTrue(afterPause.isEmpty() || afterPause.all { it.state == WorkInfo.State.CANCELLED })

        // Test Worker execution via TestListenableWorkerBuilder
        val worker = TestListenableWorkerBuilder<WatchWorker>(context).build()
        val result = worker.doWork()
        assertEquals(androidx.work.ListenableWorker.Result.success(), result)
    }

    private class SoftwareVaultCipher : VaultCipher {
        private val aad = "cryndal_vault:v2".toByteArray(StandardCharsets.UTF_8)
        private val rng = SecureRandom()
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256, rng) }.generateKey()

        override fun isAvailable(): Boolean = true

        override fun seal(plain: String): String? = try {
            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            Creds.BLOB_TAG_V2 + Base64.encodeToString(iv + ct, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }

        override fun unseal(blob: String): String? {
            if (!blob.startsWith(Creds.BLOB_TAG_V2)) return null
            return try {
                val all = Base64.decode(blob.substring(Creds.BLOB_TAG_V2.length), Base64.NO_WRAP)
                val iv = all.copyOfRange(0, 12)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.updateAAD(aad)
                String(cipher.doFinal(all, 12, all.size - 12), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }

    private class SoftwareAiCipher : AiKeyStore.KeyCipher {
        private val rng = SecureRandom()
        private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256, rng) }.generateKey()

        override fun isAvailable(): Boolean = true

        override fun seal(plain: String, aad: String): String? = try {
            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
            val ct = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            AiKeyStore.BLOB_TAG_V1 + Base64.encodeToString(iv + ct, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }

        override fun unseal(blob: String, aad: String): String? {
            if (!blob.startsWith(AiKeyStore.BLOB_TAG_V1)) return null
            return try {
                val all = Base64.decode(blob.substring(AiKeyStore.BLOB_TAG_V1.length), Base64.NO_WRAP)
                val iv = all.copyOfRange(0, 12)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.updateAAD(aad.toByteArray(StandardCharsets.UTF_8))
                String(cipher.doFinal(all, 12, all.size - 12), StandardCharsets.UTF_8)
            } catch (_: Exception) {
                null
            }
        }
    }
}
