package com.beeregg2001.komorebi.data.repository.jellyfin

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.ConnectionHeader
import com.beeregg2001.komorebi.data.ConnectionHeaderProfile
import com.beeregg2001.komorebi.data.ConnectionHeaderProfiles
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.interceptor.CloudflareAccessConfiguration
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.setup.JellyfinConnectionTestRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class JellyfinAuthServiceTest {

    private lateinit var context: Application
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        repository = SettingsRepository(context)
        repository.clearForTesting()
    }

    private fun serviceWith(handler: (Request) -> Response): JellyfinAuthService {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain -> handler(chain.request()) }
            .build()
        return JellyfinAuthService(context, repository, client)
    }

    private fun jsonResponse(request: Request, code: Int = 200, body: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .header("Content-Type", "application/json; charset=utf-8")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    private fun htmlResponse(request: Request, code: Int = 200, body: String = "<html>login</html>"): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .header("Content-Type", "text/html; charset=utf-8")
            .body(body.toResponseBody("text/html; charset=utf-8".toMediaType()))
            .build()

    @Test
    fun formatAuthHeaderSanitizesModelAndIncludesOptionalToken() {
        val service = serviceWith { error("no network expected") }
        val withoutToken = service.formatJellyfinAuthHeader(
            deviceId = "dev-1",
            token = null,
            deviceModel = "TV \"Pro\"\nModel",
            appVersion = "2.\"1\"",
        )
        assertEquals(
            """MediaBrowser Client="Honorebi", Device="TV 'Pro'Model", DeviceId="dev-1", Version="2.'1'"""",
            withoutToken,
        )

        val fallback = service.formatJellyfinAuthHeader(
            deviceId = "dev-2",
            token = "tok-xyz",
            deviceModel = "   ",
            appVersion = "",
        )
        assertEquals(
            """MediaBrowser Client="Honorebi", Device="Android TV", DeviceId="dev-2", Version="1.0.0", Token="tok-xyz"""",
            fallback,
        )
    }

    @Test
    fun ensureNotHtmlResponseRejectsHtmlContentTypeAndMarkupBody() {
        val service = serviceWith { error("no network expected") }
        service.ensureNotHtmlResponse("application/json", """{"ok":true}""", "https://jf.example.test")

        try {
            service.ensureNotHtmlResponse("text/html; charset=utf-8", "{}", "https://jf.example.test")
            fail("Expected IllegalStateException for text/html content type")
        } catch (_: IllegalStateException) {
        }

        try {
            service.ensureNotHtmlResponse("application/json", "  <!DOCTYPE html><html>", "https://jf.example.test")
            fail("Expected IllegalStateException for HTML body")
        } catch (_: IllegalStateException) {
        }
    }

    @Test
    fun quickConnectStartAndPollPersistCredentialsWhenAuthenticated() = runBlocking {
        var authenticated = false
        val seenPaths = mutableListOf<String>()
        val seenHeaderConfigs = mutableListOf<CloudflareAccessConfiguration?>()
        val service = serviceWith { req ->
            seenPaths += req.url.encodedPath
            assertEquals(
                HeaderProfileBackends.JELLYFIN,
                req.tag(HeaderProfileBackend::class.java)?.backend,
            )
            seenHeaderConfigs += req.tag(CloudflareAccessConfiguration::class.java)
            when (req.url.encodedPath) {
                "/QuickConnect/Initiate" -> jsonResponse(req, body = """{"Code":"123456","Secret":"sec+1"}""")
                "/QuickConnect/Connect" -> {
                    assertEquals("sec+1", req.url.queryParameter("secret"))
                    jsonResponse(req, body = """{"Authenticated":$authenticated}""")
                }
                "/Users/AuthenticateWithQuickConnect" -> jsonResponse(
                    req,
                    body = """{"AccessToken":"qc-token","User":{"Name":"alice","Id":"uid-qc"}}""",
                )
                else -> error("Unexpected path: ${req.url.encodedPath}")
            }
        }

        val access = ConnectionHeaderProfiles(
            profiles = listOf(ConnectionHeaderProfile("cf", "CF", listOf(ConnectionHeader("X-Key", "val")))),
            assignments = mapOf(HeaderProfileBackends.JELLYFIN to "cf"),
        )
        val session = service.startJellyfinQuickConnect("https://jf.example.test/", access)
        assertEquals("123456", session.code)
        assertEquals("sec+1", session.secret)
        assertEquals("https://jf.example.test", session.url)
        assertEquals(
            mapOf("X-Key" to "val"),
            seenHeaderConfigs.last()?.headersFor("https://jf.example.test/QuickConnect/Initiate"),
        )

        assertFalse(service.pollJellyfinQuickConnect(session))
        authenticated = true
        assertTrue(service.pollJellyfinQuickConnect(session))

        val stored = repository.jellyfinSettings.first()
        assertTrue(stored.isConfigured)
        assertEquals("alice", stored.username)
        assertEquals("uid-qc", stored.userId)
        assertEquals("qc-token", stored.accessToken)
        assertEquals(session.deviceId, stored.deviceId)
        assertEquals(
            listOf(
                "/QuickConnect/Initiate",
                "/QuickConnect/Connect",
                "/QuickConnect/Connect",
                "/Users/AuthenticateWithQuickConnect",
            ),
            seenPaths,
        )
    }

    @Test
    fun authenticateByNameHandlesSuccessErrorsHtmlAndIoFailure() = runBlocking {
        var responder: (Request) -> Response = { req ->
            jsonResponse(
                req,
                body = """{"AccessToken":"pw-token","User":{"Id":"u-42","Name":"bob"}}""",
            )
        }
        val service = serviceWith { req -> responder(req) }

        val outcome = service.authenticateJellyfinCredentials(
            serverUrl = "192.168.1.50:8096/",
            username = "bob",
            password = "secret",
            apiToken = "",
        )
        assertEquals("http://192.168.1.50:8096", outcome.url)
        assertEquals("bob", outcome.username)
        assertEquals("u-42", outcome.userId)
        assertEquals("pw-token", outcome.accessToken)

        // Blank URL
        try {
            service.authenticateJellyfinCredentials("   ", "bob", "pw", "")
            fail("Expected IllegalArgumentException for blank URL")
        } catch (_: IllegalArgumentException) {
        }

        // Blank credentials
        try {
            service.authenticateJellyfinCredentials("https://jf.example.test", " ", "", " ")
            fail("Expected IllegalArgumentException for missing credentials")
        } catch (_: IllegalArgumentException) {
        }

        // HTTP 401
        responder = { req -> jsonResponse(req, code = 401, body = "{}") }
        try {
            service.authenticateJellyfinCredentials("https://jf.example.test", "bob", "bad", "")
            fail("Expected IllegalStateException for 401")
        } catch (_: IllegalStateException) {
        }

        // HTML redirect response
        responder = { req -> htmlResponse(req) }
        try {
            service.authenticateJellyfinCredentials("https://jf.example.test", "bob", "pw", "")
            fail("Expected IllegalStateException for HTML response")
        } catch (_: IllegalStateException) {
        }

        // Missing AccessToken
        responder = { req -> jsonResponse(req, body = """{"User":{"Id":"u-42","Name":"bob"}}""") }
        try {
            service.authenticateJellyfinCredentials("https://jf.example.test", "bob", "pw", "")
            fail("Expected IllegalStateException for missing AccessToken")
        } catch (_: IllegalStateException) {
        }

        // IOException
        responder = { _ -> throw IOException("boom") }
        try {
            service.authenticateJellyfinCredentials("https://jf.example.test", "bob", "pw", "")
            fail("Expected IllegalStateException for IOException")
        } catch (_: IllegalStateException) {
        }
    }

    @Test
    fun verifyApiTokenFallsBackToSystemInfoWhenUsersMeIsNotFoundAndRejects401() = runBlocking {
        var meCode = 200
        var infoCode = 200
        val service = serviceWith { req ->
            when (req.url.encodedPath) {
                "/Users/Me" -> jsonResponse(req, code = meCode, body = """{"Name":"api-user","Id":"u-api"}""")
                "/System/Info" -> jsonResponse(req, code = infoCode, body = """{"Version":"10.9.0"}""")
                else -> error("Unexpected path: ${req.url.encodedPath}")
            }
        }

        val (name, id) = service.verifyJellyfinApiToken(
            normalizedUrl = "https://jf.example.test",
            deviceId = "dev-1",
            token = "tok",
            fallbackUsername = "fallback",
        )
        assertEquals("api-user", name)
        assertEquals("u-api", id)

        meCode = 404
        val (fallbackName, fallbackId) = service.verifyJellyfinApiToken(
            normalizedUrl = "https://jf.example.test",
            deviceId = "dev-1",
            token = "tok",
            fallbackUsername = "",
        )
        assertEquals("API Key", fallbackName)
        assertEquals("", fallbackId)

        infoCode = 404
        try {
            service.verifyJellyfinApiToken("https://jf.example.test", "dev-1", "tok", "")
            fail("Expected IllegalStateException when /System/Info returns 404")
        } catch (_: IllegalStateException) {
        }

        meCode = 401
        try {
            service.verifyJellyfinApiToken("https://jf.example.test", "dev-1", "tok", "")
            fail("Expected IllegalStateException when /Users/Me returns 401")
        } catch (_: IllegalStateException) {
        }
    }

    @Test
    fun testJellyfinConnectionCoversInvalidUrlMissingCredentialsExistingSessionAndConnect() = runBlocking {
        val service = serviceWith { req ->
            when (req.url.encodedPath) {
                "/Users/AuthenticateByName" -> jsonResponse(
                    req,
                    body = """{"AccessToken":"tok-saved","User":{"Id":"u-1","Name":"carol"}}""",
                )
                "/Users/Me" -> jsonResponse(req, body = """{"Name":"carol-resolved","Id":"u-1"}""")
                else -> error("Unexpected path: ${req.url.encodedPath}")
            }
        }

        val invalidUrl = service.testJellyfinConnection(JellyfinConnectionTestRequest(url = "bad host"))
        assertFalse(invalidUrl.ok)
        assertEquals("INVALID_URL", invalidUrl.code)

        val missingCreds = service.testJellyfinConnection(JellyfinConnectionTestRequest(url = "https://jf.example.test"))
        assertFalse(missingCreds.ok)
        assertEquals("CREDENTIALS_REQUIRED", missingCreds.code)

        val connected = service.connectJellyfin("https://jf.example.test", "carol", "pw")
        assertTrue(connected.isSuccess)
        assertNotNull(connected.getOrNull()?.accessToken)
        assertEquals("carol", repository.jellyfinUsername.first())

        val existing = service.testJellyfinConnection(
            JellyfinConnectionTestRequest(url = "https://jf.example.test", username = "carol"),
        )
        assertTrue(existing.ok)
        assertEquals("carol-resolved", existing.username)
    }
}
