package com.beeregg2001.komorebi.data.repository.jellyfin

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.api.LiveSessionBackendTarget
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewsResponse
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class JellyfinHttpClientTest {

    private lateinit var server: MockWebServer
    private lateinit var httpClient: JellyfinHttpClient
    private lateinit var config: JellyfinServerConfig

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        httpClient = JellyfinHttpClient(
            context = ApplicationProvider.getApplicationContext(),
            okHttpClient = OkHttpClient(),
            gson = Gson(),
        )
        config = JellyfinServerConfig(
            url = server.url("/").toString().trimEnd('/'),
            userId = "user-1",
            accessToken = "tok-1",
            deviceId = "dev-1",
            enabled = true,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun parseBaseUrl_acceptsHttpHttpsAndRejectsInvalidSchemes() {
        assertEquals("http://example.com:8096", httpClient.parseBaseUrl("  http://example.com:8096/ ").toString().trimEnd('/'))
        assertEquals("https://example.com", httpClient.parseBaseUrl("https://example.com/").toString().trimEnd('/'))

        assertThrowsJellyfinApi { httpClient.parseBaseUrl("not-a-url") }
        assertThrowsJellyfinApi { httpClient.parseBaseUrl("ftp://example.com") }
    }

    @Test
    fun requireReadyConfig_validatesEnabledUrlAndCredentials() {
        assertThrowsJellyfinApi { httpClient.requireReadyConfig(config.copy(enabled = false)) }
        assertThrowsJellyfinApi { httpClient.requireReadyConfig(config.copy(userId = " ")) }
        assertThrowsJellyfinApi { httpClient.requireReadyConfig(config.copy(accessToken = "")) }
        assertEquals(config.url, httpClient.requireReadyConfig(config).toString().trimEnd('/'))
    }

    @Test
    fun imageUrls_handleDefaultsBlankInputsAndClamping() {
        assertEquals("", httpClient.getItemImageUrl(config.copy(url = "bad"), "i1"))
        assertEquals("", httpClient.getItemImageUrl(config, "  "))
        assertEquals(
            "${config.url}/Items/item-1/Images/Primary?maxWidth=1&maxHeight=1",
            httpClient.getItemImageUrl(config, " item-1 ", imageType = " ", maxWidth = 0, maxHeight = -5),
        )
        assertEquals(
            "${config.url}/Items/ch-9/Images/Primary?maxHeight=256&maxWidth=256",
            httpClient.getChannelLogoUrl(config, "ch-9"),
        )
        assertEquals("", httpClient.getChannelLogoUrl(config, ""))
    }

    @Test
    fun authorizedAndUnauthenticatedBuilders_attachExpectedHeadersAndTags() {
        val baseUrl = httpClient.parseBaseUrl(config.url)
        val url = baseUrl.newBuilder().addPathSegments("Users/u/Views").build()

        val authReq = httpClient.authorizedRequestBuilder(url, baseUrl, config).get().build()
        assertEquals(HeaderProfileBackends.JELLYFIN, authReq.tag(HeaderProfileBackend::class.java)?.backend)
        assertEquals("http://${baseUrl.host}:${baseUrl.port}", authReq.tag(LiveSessionBackendTarget::class.java)?.origin)
        assertTrue(authReq.header(JellyfinAuthHeader.HEADER_NAME).orEmpty().contains("Token=\"tok-1\""))

        val unauthReq = httpClient.unauthenticatedRequestBuilder(url, baseUrl, "dev-x").get().build()
        assertEquals(HeaderProfileBackends.JELLYFIN, unauthReq.tag(HeaderProfileBackend::class.java)?.backend)
        assertEquals(config.url, unauthReq.tag(LiveSessionBackendTarget::class.java)?.origin)
        assertTrue(unauthReq.header(JellyfinAuthHeader.HEADER_NAME).orEmpty().contains("DeviceId=\"dev-x\""))
        assertTrue(!unauthReq.header(JellyfinAuthHeader.HEADER_NAME).orEmpty().contains("Token="))
    }

    @Test
    fun parseErrorDetail_supportsJsonKeysPlainTextAndRejectsHtmlOrTooLong() {
        assertNull(httpClient.parseErrorDetail("   "))
        assertEquals("Boom", httpClient.parseErrorDetail("""{"Message":"Boom"}"""))
        assertEquals("lower", httpClient.parseErrorDetail("""{"message":"lower"}"""))
        assertEquals("Bad Req", httpClient.parseErrorDetail("""{"title":"Bad Req"}"""))
        assertEquals("err", httpClient.parseErrorDetail("""{"error":"err"}"""))
        assertEquals("plain error", httpClient.parseErrorDetail("  plain error  "))
        assertNull(httpClient.parseErrorDetail("<html><body>error</body></html>"))
        assertNull(httpClient.parseErrorDetail("x".repeat(201)))
    }

    @Test
    fun executeRawAndJson_mapHttpErrorCodesAndMalformedBodies() = runBlocking {
        val baseUrl = httpClient.parseBaseUrl(config.url)
        val url = baseUrl.newBuilder().addPathSegments("test").build()
        val authReq = httpClient.authorizedRequestBuilder(url, baseUrl, config).get().build()
        val unauthReq = httpClient.unauthenticatedRequestBuilder(url, baseUrl, "dev-1").get().build()

        // 401 with token -> session expired
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
        val err401Token = runCatching { httpClient.executeRaw(authReq) }.exceptionOrNull() as JellyfinApiException
        assertEquals(401, err401Token.statusCode)

        // 401 without token -> custom authErrorMessage
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))
        val err401NoToken = runCatching {
            httpClient.executeRaw(unauthReq, authErrorMessage = "custom-auth-error")
        }.exceptionOrNull() as JellyfinApiException
        assertEquals("custom-auth-error", err401NoToken.message)

        // 403 -> authErrorMessage
        server.enqueue(MockResponse().setResponseCode(403).setBody("{}"))
        val err403 = runCatching {
            httpClient.executeRaw(authReq, authErrorMessage = "forbidden-msg")
        }.exceptionOrNull() as JellyfinApiException
        assertEquals(403, err403.statusCode)
        assertEquals("forbidden-msg", err403.message)

        // 500 with JSON detail
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"Message":"Disk full"}"""))
        val err500 = runCatching { httpClient.executeRaw(authReq) }.exceptionOrNull() as JellyfinApiException
        assertEquals(500, err500.statusCode)
        assertEquals("Jellyfin API HTTP 500: Disk full", err500.message)

        // Empty body in executeJson
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))
        val errEmpty = runCatching {
            httpClient.executeJson<JellyfinUserViewsResponse>(authReq)
        }.exceptionOrNull()
        assertTrue(errEmpty is JellyfinApiException)

        // Invalid JSON in executeJson
        server.enqueue(MockResponse().setResponseCode(200).setBody("{not-json"))
        val errJson = runCatching {
            httpClient.executeJson<JellyfinUserViewsResponse>(authReq)
        }.exceptionOrNull()
        assertTrue(errJson is JellyfinApiException)
    }

    private fun assertThrowsJellyfinApi(block: () -> Unit) {
        try {
            block()
            fail("Expected JellyfinApiException")
        } catch (_: JellyfinApiException) {
            // expected
        }
    }
}
