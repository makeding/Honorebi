package moe.huggy.honorebi.data.honolink

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageInstaller
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowPackageInstaller
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class HonoLinkInstallerTest {
    private val context: Application = RuntimeEnvironment.getApplication()

    private fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun releaseJson(
        tag: String,
        apkUrl: String,
        name: String = "HonoLink-1.0.0.apk",
        size: Long = 1024L,
        digest: String? = null,
    ): String {
        val asset = JSONObject()
            .put("name", name)
            .put("browser_download_url", apkUrl)
            .put("size", size)
        if (digest != null) asset.put("digest", digest)
        return JSONObject()
            .put("tag_name", tag)
            .put("assets", JSONArray().put(asset))
            .toString()
    }

    private fun resultIntent(sessionId: Int, status: Int) = Intent(HonoLinkInstaller.INSTALL_RESULT_ACTION)
        .putExtra(PackageInstaller.EXTRA_SESSION_ID, sessionId)
        .putExtra(PackageInstaller.EXTRA_STATUS, status)

    @Test fun parseReleaseAssetPrefersMatchingAbiThenUniversal() {
        val release = JSONObject()
            .put("tag_name", "v1.2.0")
            .put(
                "assets",
                JSONArray()
                    .put(JSONObject().put("name", "checksums.txt").put("browser_download_url", "https://example/checksums.txt"))
                    .put(JSONObject().put("name", "HonoLink-1.2.0.apk").put("browser_download_url", "https://example/universal.apk").put("size", 100))
                    .put(JSONObject().put("name", "HonoLink-1.2.0-arm64-v8a.apk").put("browser_download_url", "https://example/arm64.apk").put("size", 80)),
            )

        val arm64 = HonoLinkInstaller.parseReleaseAsset(release, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("v1.2.0", arm64?.version)
        assertEquals("https://example/arm64.apk", arm64?.apkUrl)

        val x86 = HonoLinkInstaller.parseReleaseAsset(release, listOf("x86_64"))
        assertEquals("https://example/universal.apk", x86?.apkUrl)
    }

    @Test fun parseReleaseAssetReturnsNullWhenNoApkExists() {
        val release = JSONObject()
            .put("tag_name", "v1.0.0")
            .put("assets", JSONArray().put(JSONObject().put("name", "README.md").put("browser_download_url", "https://example/README.md")))
        assertNull(HonoLinkInstaller.parseReleaseAsset(release, listOf("arm64-v8a")))
    }

    @Test
    @Config(shadows = [HonoLinkRecordingSession::class])
    fun downloadVerifiesSha256CommitsSessionAndHandlesConfirmation() = runBlocking {
        val apkBytes = "HonoLink APK payload"
        MockWebServer().use { server ->
            val apkUrl = server.url("/HonoLink-1.0.0.apk").toString()
            server.enqueue(
                MockResponse().setBody(
                    releaseJson(
                        tag = "v1.0.0",
                        apkUrl = apkUrl,
                        size = apkBytes.length.toLong(),
                        digest = "sha256:${sha256Hex(apkBytes)}",
                    ),
                ),
            )
            server.enqueue(MockResponse().setBody(apkBytes))

            val installer = HonoLinkInstaller(context, server.url("/releases/latest").toString())
            installer.downloadAndInstall()

            val info = context.packageManager.packageInstaller.mySessions.single()
            assertEquals(HonoLinkPlugin.PACKAGE, info.appPackageName)
            assertEquals(HonoLinkInstallState.Preparing, installer.state.value)

            val session = context.packageManager.packageInstaller.openSession(info.sessionId)
            val recorded = Shadow.extract<HonoLinkRecordingSession>(session)
            assertEquals("base.apk", recorded.filename)
            assertEquals(apkBytes, recorded.bytes.toString("UTF-8"))
            assertTrue(recorded.committed)

            // Duplicate call while active must not create a second session.
            installer.downloadAndInstall()
            assertEquals(1, context.packageManager.packageInstaller.mySessions.size)

            installer.handleInstallResult(
                resultIntent(info.sessionId, PackageInstaller.STATUS_PENDING_USER_ACTION)
                    .putExtra(Intent.EXTRA_INTENT, Intent("test.HONOLINK_CONFIRM")),
            )
            assertTrue(installer.state.value is HonoLinkInstallState.AwaitingConfirmation)

            val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
            installer.launchInstallConfirmation(activity)
            assertEquals("test.HONOLINK_CONFIRM", shadowOf(activity).nextStartedActivity.action)
            assertEquals(HonoLinkInstallState.Installing, installer.state.value)

            installer.handleInstallResult(resultIntent(info.sessionId, PackageInstaller.STATUS_SUCCESS))
            assertEquals(HonoLinkInstallState.Idle, installer.state.value)
        }
    }

    @Test
    @Config(shadows = [HonoLinkRecordingSession::class])
    fun digestMismatchAbandonsSessionAndReportsError() = runBlocking {
        MockWebServer().use { server ->
            val apkUrl = server.url("/HonoLink-1.0.0.apk").toString()
            server.enqueue(
                MockResponse().setBody(
                    releaseJson(
                        tag = "v1.0.0",
                        apkUrl = apkUrl,
                        size = 12,
                        digest = "sha256:${"0".repeat(64)}",
                    ),
                ),
            )
            server.enqueue(MockResponse().setBody("corrupt data"))

            val installer = HonoLinkInstaller(context, server.url("/releases/latest").toString())
            installer.downloadAndInstall()

            assertTrue(installer.state.value is HonoLinkInstallState.Error)
            assertTrue(context.packageManager.packageInstaller.mySessions.isEmpty())
        }
    }

    @Test
    @Config(shadows = [HonoLinkRecordingSession::class])
    fun abortedInstallTransitionsToCancelledAndResetClearsIt() = runBlocking {
        MockWebServer().use { server ->
            val apkUrl = server.url("/HonoLink-1.0.0.apk").toString()
            server.enqueue(MockResponse().setBody(releaseJson("v1.0.0", apkUrl)))
            server.enqueue(MockResponse().setBody("apk"))

            val installer = HonoLinkInstaller(context, server.url("/releases/latest").toString())
            installer.downloadAndInstall()
            val id = context.packageManager.packageInstaller.mySessions.single().sessionId

            installer.handleInstallResult(resultIntent(id, PackageInstaller.STATUS_FAILURE_ABORTED))
            assertEquals(HonoLinkInstallState.Cancelled, installer.state.value)

            installer.reset()
            assertEquals(HonoLinkInstallState.Idle, installer.state.value)
        }
    }
}

@Implements(PackageInstaller.Session::class)
class HonoLinkRecordingSession : ShadowPackageInstaller.ShadowSession() {
    var filename: String? = null
    val bytes = ByteArrayOutputStream()
    var committed = false

    @Implementation
    override fun openWrite(name: String, offsetBytes: Long, lengthBytes: Long): OutputStream {
        filename = name
        return bytes
    }

    @Implementation
    override fun commit(statusReceiver: IntentSender) {
        committed = true
        super.commit(statusReceiver)
    }
}
