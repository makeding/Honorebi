package com.beeregg2001.komorebi.util

import android.app.Application
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class AppUpdaterAutomaticCheckTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("update_install", 0)

    @Test fun manualCheckMarksAvailableUpdateAsUserInitiated() = runBlocking {
        preferences.edit().clear().commit()
        MockWebServer().use { server ->
            val updater = AppUpdater(context, server.url("/version.json").toString())
            server.enqueue(MockResponse().setBody("""
                {"versionCode":999,"versionName":"test","releaseNotes":"notes","apkUrl":"https://example.test/app.apk"}
            """.trimIndent()))
            updater.checkForUpdates(userInitiated = true)
            assertTrue((updater.updateState.value as UpdateState.UpdateAvailable).userInitiated)
        }
    }

    @Test fun dismissingAnOlderAutomaticPromptKeepsANewerManualCheck() = runBlocking {
        preferences.edit().clear().commit()
        MockWebServer().use { server ->
            val updater = AppUpdater(context, server.url("/version.json").toString())
            val manifest = """{"versionCode":999,"versionName":"test","releaseNotes":"notes","apkUrl":"https://example.test/app.apk"}"""
            server.enqueue(MockResponse().setBody(manifest))
            updater.checkForUpdates()
            val automatic = updater.updateState.value as UpdateState.UpdateAvailable
            server.enqueue(MockResponse().setBody(manifest))
            updater.checkForUpdates(userInitiated = true)
            updater.dismissAutomaticUpdate(automatic)
            assertTrue((updater.updateState.value as UpdateState.UpdateAvailable).userInitiated)
        }
    }

    @Test fun automaticCheckCanRetryAfterNetworkFailureAndOnlyReportsTheManifest() = runBlocking {
        preferences.edit().clear().commit()
        MockWebServer().use { server ->
            val updater = AppUpdater(context, server.url("/version.json").toString())
            server.enqueue(MockResponse().setResponseCode(503))
            assertFalse(updater.checkForUpdates(receiveBetaUpdates = false))
            val firstFailure = updater.updateState.value as UpdateState.Error
            assertFalse(firstFailure.installationFailure)

            server.enqueue(MockResponse().setBody("""
                {
                  "versionCode": 999,
                  "versionName": "1.1.8-huggy",
                  "releaseNotes": "Security update",
                  "apkUrl": "https://example.test/app-universal-release.apk"
                }
            """.trimIndent()))
            assertTrue(updater.checkForUpdates(receiveBetaUpdates = false))

            assertEquals(
                UpdateState.UpdateAvailable(
                    "1.1.8-huggy",
                    "Security update",
                    "https://example.test/app-universal-release.apk"
                ),
                updater.updateState.value
            )
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun automaticCheckDoesNotEraseAnInstallerFailure() = runBlocking {
        preferences.edit().clear().putString("error", "Install failed [UPDATE_PREPARE]").commit()
        MockWebServer().use { server ->
            val updater = AppUpdater(context, server.url("/version.json").toString())
            val original = updater.updateState.value as UpdateState.Error
            assertTrue(original.installationFailure)

            assertTrue(updater.checkForUpdates(receiveBetaUpdates = false))

            assertEquals(original, updater.updateState.value)
            assertEquals(0, server.requestCount)
        }
    }

    @Test fun automaticCheckIsThrottledDuringCooldownAndRunsAfterInterval() = runBlocking {
        preferences.edit().clear().commit()
        var currentTimeMs = 1_000_000L
        MockWebServer().use { server ->
            val updater = AppUpdater(context, server.url("/version.json").toString()) { currentTimeMs }
            val manifest = """{"versionCode":0,"versionName":"current","releaseNotes":"notes","apkUrl":"https://example.test/app.apk"}"""
            server.enqueue(MockResponse().setBody(manifest))
            updater.checkForUpdates(receiveBetaUpdates = false)
            assertEquals(1, server.requestCount)

            currentTimeMs += AppUpdater.AUTO_CHECK_INTERVAL_MS - 1L
            assertTrue(updater.checkForUpdates(receiveBetaUpdates = false))
            assertEquals(1, server.requestCount)

            currentTimeMs += 1L
            server.enqueue(MockResponse().setBody(manifest))
            updater.checkForUpdates(receiveBetaUpdates = false)
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun manualCheckAndChannelChangeBypassCooldown() = runBlocking {
        preferences.edit().clear().commit()
        var currentTimeMs = 2_000_000L
        MockWebServer().use { server ->
            val updater = AppUpdater(context, server.url("/version.json").toString()) { currentTimeMs }
            val manifest = """{"versionCode":0,"versionName":"current","releaseNotes":"notes","apkUrl":"https://example.test/app.apk"}"""
            server.enqueue(MockResponse().setBody(manifest))
            updater.checkForUpdates(receiveBetaUpdates = false)
            assertEquals(1, server.requestCount)

            currentTimeMs += 5_000L
            server.enqueue(MockResponse().setBody(manifest))
            updater.checkForUpdates(receiveBetaUpdates = false, userInitiated = true)
            assertEquals(2, server.requestCount)

            server.enqueue(MockResponse().setBody(manifest))
            updater.checkForUpdates(receiveBetaUpdates = true)
            assertEquals(3, server.requestCount)
        }
    }
}
