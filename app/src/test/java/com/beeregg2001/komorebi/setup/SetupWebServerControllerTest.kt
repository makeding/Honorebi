package com.beeregg2001.komorebi.setup

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.ConnectionJellyfinSettings
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinAuthService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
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
class SetupWebServerControllerTest {

    private lateinit var context: Application
    private lateinit var repository: SettingsRepository
    private lateinit var scope: CoroutineScope
    private var dataChangedCount = 0
    private var configChangedCount = 0
    private var authHandler: (Request) -> Response = { req ->
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .header("Content-Type", "application/json; charset=utf-8")
            .body("""{"AccessToken":"web-tok","User":{"Id":"u-web","Name":"web-user"}}""".toResponseBody("application/json".toMediaType()))
            .build()
    }
    private val controllers = mutableListOf<SetupWebServerController>()

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        repository = SettingsRepository(context)
        repository.clearForTesting()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        dataChangedCount = 0
        configChangedCount = 0
    }

    @After
    fun tearDown() {
        controllers.forEach { it.shutdown() }
        controllers.clear()
        scope.cancel()
    }

    private fun createController(
        port: Int = 0,
        host: String? = "127.0.0.1",
        serverFactory: ((Int, String?, io.ktor.server.application.Application.() -> Unit) -> io.ktor.server.engine.EmbeddedServer<io.ktor.server.cio.CIOApplicationEngine, io.ktor.server.cio.CIOApplicationEngine.Configuration>)? = null,
    ): SetupWebServerController {
        val authClient = OkHttpClient.Builder().addInterceptor { authHandler(it.request()) }.build()
        val authService = JellyfinAuthService(context, repository, authClient)
        return SetupWebServerController(
            context = context,
            settingsRepository = repository,
            jellyfinAuthService = authService,
            screensaverImageStore = ScreensaverImageStore(context, repository),
            coroutineScope = scope,
            connectionUpdateMutex = Mutex(),
            onDataChanged = { dataChangedCount++ },
            onConnectionConfigurationChanged = { _, _ -> configChangedCount++ },
            currentHonomiUserName = { "tester" },
            createHonomiPairing = { Result.failure(IllegalStateException("unused")) },
            pollHonomiPairing = { _, _ -> Result.success(null) },
            onHonomiPaired = {},
            onHonomiLogout = {},
            port = port,
            host = host,
            localIpProvider = { "192.168.0.10" },
            serverFactory = serverFactory,
        ).also { controllers += it }
    }

    private suspend fun awaitPort(controller: SetupWebServerController): Int =
        withTimeout(5_000) {
            while (true) {
                val p = controller.resolvedPort()
                if (p != null) return@withTimeout p
                delay(25)
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }

    @Test
    fun startConnectionAndScreensaverSetupRevokePreviousSessionsAndServeHttpRoutes() = runBlocking {
        val controller = createController()
        controller.startConnectionSetup(source = "KONOMITV")
        val firstSession = controller.connectionSetupState.value.session
        assertNotNull(firstSession)
        assertEquals("KONOMITV", firstSession?.source)
        assertEquals("192.168.0.10", controller.localIpAddress.value)

        val port = awaitPort(controller)

        controller.startScreensaverSetup()
        val secondSession = controller.connectionSetupState.value.session
        assertNotNull(secondSession)
        assertNotSame(firstSession, secondSession)
        assertFalse(firstSession!!.accepts(firstSession.token))
        assertEquals("SCREENSAVER", secondSession?.source)

        val client = OkHttpClient()
        // GET / serves setup HTML referencing /submit and token hash
        val html = client.newCall(Request.Builder().url("http://127.0.0.1:$port/").build())
            .execute().use { resp ->
                assertEquals(200, resp.code)
                resp.body.string()
            }
        assertTrue(html.contains("/submit"))
        assertTrue(html.contains("X-Setup-Token"))

        // POST /submit without token is rejected
        val missingToken = client.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$port/submit")
                .post(FormBody.Builder().add("api_key", "AIzaTest").build())
                .build(),
        ).execute().use { it.code }
        assertEquals(401, missingToken)

        // POST /submit with valid token & blank key returns 400
        val blankKey = client.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$port/submit")
                .header("X-Setup-Token", secondSession!!.token)
                .post(FormBody.Builder().add("api_key", "   ").build())
                .build(),
        ).execute().use { it.code }
        assertEquals(400, blankKey)

        // POST /submit with valid token & key saves to repository
        val validSubmit = client.newCall(
            Request.Builder()
                .url("http://127.0.0.1:$port/submit")
                .header("X-Setup-Token", secondSession.token)
                .post(FormBody.Builder().add("api_key", "AIzaValidKey").build())
                .build(),
        ).execute().use { it.code }
        assertEquals(200, validSubmit)
        assertEquals("AIzaValidKey", repository.geminiApiKey.first())

        controller.stopGeminiLocalServer()
        assertFalse(secondSession.accepts(secondSession.token))
        assertNull(controller.connectionSetupState.value.session)
        withTimeout(5_000) {
            while (controller.isServerRunning()) delay(25)
        }
    }

    @Test
    fun startGeminiLocalServerExposesErrorAndRevokesSessionWhenStartFails() = runBlocking {
        val controller = createController(
            serverFactory = { _, _, _ -> throw IllegalStateException("bind failed") },
        )
        controller.startConnectionSetup("KONOMITV")
        val failedSession = controller.connectionSetupState.value.session
        assertNotNull(failedSession)

        withTimeout(5_000) {
            while (controller.connectionSetupState.value.error == null) delay(25)
        }
        assertNotNull(controller.connectionSetupState.value.error)
        assertTrue(controller.connectionSetupState.value.error!!.isNotBlank())
        assertNull(controller.connectionSetupState.value.session)
        assertFalse(failedSession!!.accepts(failedSession.token))
    }

    @Test
    fun saveWebConnectionAndJellyfinSetupActionsRespectSessionAndAuthBranches() = runBlocking {
        val activeController = createController()
        // Without an active session, login/logout/save fail with SetupExpiredException
        try {
            activeController.logoutJellyfinFromSetup()
            fail("Expected SetupExpiredException without active session")
        } catch (_: SetupExpiredException) {
        }

        activeController.startConnectionSetup("JELLYFIN")
        awaitPort(activeController)

        val loggedIn = activeController.loginJellyfinFromSetup(
            JellyfinLoginRequest(url = "https://jf.example.test", username = "web-user", password = "pw"),
        )
        assertTrue(loggedIn.enabled)
        assertTrue(loggedIn.tokenConfigured)
        assertEquals("https://jf.example.test", loggedIn.url)
        assertEquals(1, dataChangedCount)

        // Saving disabled Jellyfin with matching active session preserves existing enabled session
        val current = repository.connectionSettings()
        val preserved = activeController.saveWebConnectionSettings(
            current.copy(
                mainSystem = "TIF",
                jellyfin = ConnectionJellyfinSettings(
                    enabled = false,
                    url = "https://jf.example.test",
                    username = "web-user",
                ),
            ),
        )
        assertTrue(preserved.jellyfin.enabled)
        assertTrue(preserved.jellyfin.tokenConfigured)
        assertEquals("tester", preserved.account?.userName)
        assertEquals(1, configChangedCount)

        // Logout clears credentials while keeping URL
        val loggedOut = activeController.logoutJellyfinFromSetup()
        assertFalse(loggedOut.enabled)
        assertFalse(loggedOut.tokenConfigured)
        assertEquals("https://jf.example.test", loggedOut.url)

        // Saving empty Jellyfin URL clears URL too
        val cleared = activeController.saveWebConnectionSettings(
            repository.connectionSettings().copy(
                mainSystem = "TIF",
                jellyfin = ConnectionJellyfinSettings(enabled = false, url = ""),
            ),
        )
        assertEquals("", cleared.jellyfin.url)
        assertFalse(cleared.jellyfin.enabled)
    }
}
