package com.beeregg2001.komorebi.setup

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.*
import com.google.gson.GsonBuilder
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.routing
import io.ktor.server.routing.post
import io.ktor.server.response.respondText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ConnectionSetupHttpTest {
    @Test fun accountPairingPollsOnTheTvAndAllAccountRoutesRequireAnOpenQrSession() = runBlocking {
        val active = ConnectionSetupSession()
        var user: String? = null
        val paired = java.util.concurrent.CountDownLatch(1)
        var creates = 0
        var logouts = 0
        val server = embeddedServer(CIO, host = "127.0.0.1", port = 0) {
            routing {
                connectionAccountRoutes(ApplicationProvider.getApplicationContext<Application>(), { active }, { ConnectionAccountSettings(user) }, { "https://tv.example.org:443" },
                    {
                        creates++
                        com.beeregg2001.komorebi.data.model.DeviceAuthRequest("private-device-code", "USERCODE",
                            "https://tv.example.org/device-auth", 30, 1)
                    }, { _, session ->
                        assertTrue(session.accepts(active.token))
                        user = "huggy"; paired.countDown(); ConnectionAccountSettings(user)
                    }, { user = null; logouts++ })
            }
        }.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().first().port
            val client = OkHttpClient()
            fun request(path: String, post: Boolean = false, token: String = active.token): Pair<Int, String> {
                val builder = Request.Builder().url("http://127.0.0.1:$port/api/connections/account$path")
                    .header("X-Setup-Token", token)
                if (post) builder.post("{}".toRequestBody("application/json".toMediaType()))
                return client.newCall(builder.build()).execute().use { it.code to it.body!!.string() }
            }
            assertEquals(401, request("", token = "").first)
            assertEquals(401, request("/pair", true, "wrong").first)
            assertEquals(401, request("/logout", true, "wrong").first)
            assertEquals(0, creates); assertEquals(0, logouts)
            val start = request("/pair", true)
            assertEquals(start.second, 200, start.first)
            assertTrue(start.second.contains("https://tv.example.org/device-auth"))
            assertFalse(start.second.contains("private-device-code"))
            assertEquals(200, request("/pair", true).first)
            assertEquals(1, creates)
            // No browser status polling: the TV still obtains and saves the provider session.
            assertTrue(paired.await(5, java.util.concurrent.TimeUnit.SECONDS))
            val status = request("/pair")
            assertEquals(200, status.first); assertTrue(status.second.contains("success")); assertTrue(status.second.contains("huggy"))
            assertEquals(200, request("/logout", true).first); assertNull(user); assertEquals(1, logouts)
            active.revoke()
            assertEquals(401, request("").first)
            assertEquals(401, request("/pair", true).first)
            assertEquals(401, request("/logout", true).first)
            assertEquals(1, creates); assertEquals(1, logouts)
        } finally { active.revoke(); server.stop(0, 1000) }
    }

    @Test fun actualHttpSaveReadbackAndSessionLifetimeUsePersistedRepository() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repository = SettingsRepository(context)
        val gson = GsonBuilder().serializeNulls().create()
        var session: ConnectionSetupSession? = ConnectionSetupSession("test-token")
        val browserPreview = System.getenv("HONOREBI_SETUP_BROWSER_PREVIEW") == "1"
        val browserFinished = java.util.concurrent.CountDownLatch(1)
        val server = embeddedServer(CIO, host = "127.0.0.1", port = if (browserPreview) 8081 else 0) {
            routing {
                connectionSetupRoutes(ApplicationProvider.getApplicationContext<Application>(), { session }, { repository.connectionSettings() },
                    { repository.saveConnectionSettings(it) },
                    { path -> context.assets.open(path).use { it.readBytes() } })
                if (browserPreview) {
                    connectionAccountRoutes(ApplicationProvider.getApplicationContext<Application>(), { session }, { ConnectionAccountSettings() }, { "https://changed.example.org:443" },
                        { error("Browser acceptance does not contact a provider") }, { _, _ -> ConnectionAccountSettings() }, {})
                    post("/__test__/finish") {
                        if (session?.accepts(call.request.headers["X-Setup-Token"]) == true) {
                            browserFinished.countDown()
                            call.respondText("finished")
                        } else call.respondText("unauthorized", status = io.ktor.http.HttpStatusCode.Unauthorized)
                    }
                }
            }
        }.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().first().port
            val client = OkHttpClient()
            fun request(path: String, snapshot: ConnectionSettingsSnapshot? = null, token: String = "test-token"): Pair<Int, String> {
                val builder = Request.Builder().url("http://127.0.0.1:$port$path").header("X-Setup-Token", token)
                if (snapshot != null) builder.post(gson.toJson(snapshot).toRequestBody("application/json".toMediaType()))
                return client.newCall(builder.build()).execute().use { it.code to it.body!!.string() }
            }
            val initial = repository.connectionSettings()
            val epgOnly = initial.copy(sources = initial.sources.map {
                it.copy(host = if (it.id == "EPGSTATION") "epg.local" else "")
            }, mainSystem = "KONOMITV")
            val epgResponse = request("/api/connections", epgOnly)
            assertEquals(epgResponse.second, 200, epgResponse.first)
            val epgSaved = gson.fromJson(epgResponse.second, ConnectionSettingsSnapshot::class.java)
            assertEquals("EPGSTATION", epgSaved.mainSystem)
            assertEquals(epgSaved, SettingsRepository(context).connectionSettings())
            assertTrue(repository.isInitialized.first())
            assertEquals("http://epg.local:8888", repository.getStreamSourceUrl(com.beeregg2001.komorebi.data.model.StreamSource.EPGSTATION))
            val one = initial.copy(sources = initial.sources.map {
                it.copy(host = if (it.id == "EDCB") "192.168.1.20" else "")
            }, mainSystem = "KONOMITV")
            val first = request("/api/connections", one)
            assertEquals(first.second, 200, first.first)
            val saved = gson.fromJson(first.second, ConnectionSettingsSnapshot::class.java)
            assertEquals("EDCB", saved.mainSystem)
            assertEquals(saved, repository.connectionSettings())
            assertEquals("EDCB", repository.backendType.first())
            assertTrue(repository.isInitialized.first())
            // Browser saveBody deliberately omits read-only account/labels/presence flags and unchanged secrets.
            val browserBody = gson.toJsonTree(saved).asJsonObject.apply {
                remove("account")
                getAsJsonArray("sources").forEach { it.asJsonObject.remove("label") }
            }
            val browserRequest = Request.Builder().url("http://127.0.0.1:$port/api/connections")
                .header("X-Setup-Token", "test-token")
                .post(gson.toJson(browserBody).toRequestBody("application/json".toMediaType())).build()
            client.newCall(browserRequest).execute().use {
                assertEquals(it.body!!.string(), 200, it.code)
            }
            val reloaded = SettingsRepository(context)
            assertEquals(saved, reloaded.connectionSettings())
            val readback = request("/api/connections")
            assertEquals(200, readback.first)
            assertEquals(saved, gson.fromJson(readback.second, ConnectionSettingsSnapshot::class.java))

            val two = saved.copy(sources = saved.sources.map {
                if (it.id == "KONOMITV") it.copy(host = "https://tv.example.org", port = "443") else it
            }, mainSystem = "EDCB")
            assertEquals(200, request("/api/connections", two).first)
            assertEquals("EDCB", repository.backendType.first())
            assertEquals(200, request("/api/connections", two.copy(mainSystem = "KONOMITV")).first)
            val expanded = repository.connectionSettings().copy(
                preferredSource = "MIRAKURUN", edcbRecordPlayMethod = "API",
                headerProfiles = ConnectionHeaderProfiles(
                    listOf(ConnectionHeaderProfile("access", "Access", listOf(ConnectionHeader("X-Access", "access-secret")))),
                    mapOf("KONOMITV" to "access"),
                ),
                smbServers = listOf(ConnectionSmbSettings("nas", "NAS", "192.168.1.50", "445", "user", "smb-secret")),
            )
            val full = request("/api/connections", expanded)
            assertEquals(full.second, 200, full.first)
            assertFalse(full.second.contains("access-secret")); assertFalse(full.second.contains("smb-secret"))
            val redacted = gson.fromJson(full.second, ConnectionSettingsSnapshot::class.java)
            assertTrue(redacted.headerProfiles.profiles.single().headers.single().valueConfigured)
            assertTrue(redacted.smbServers.single().passwordConfigured)
            assertEquals("MIRAKURUN", redacted.preferredSource); assertEquals("API", redacted.edcbRecordPlayMethod)
            assertEquals(200, request("/api/connections", redacted.copy(smbServers = redacted.smbServers.map { it.copy(name = "Renamed") })).first)
            assertTrue(repository.connectionSettings().smbServers.single().passwordConfigured)
            assertTrue(repository.connectionSettings().headerProfiles.profiles.single().headers.single().valueConfigured)
            val invalidAccess = request("/api/connections", redacted.copy(headerProfiles = redacted.headerProfiles.copy(
                profiles = listOf(ConnectionHeaderProfile("access", "", emptyList())))))
            assertEquals(400, invalidAccess.first)
            val current = repository.connectionSettings()
            val bad = current.copy(sources = current.sources.map { if (it.id == "EDCB") it.copy(port = "0") else it })
            val rejected = request("/api/connections", bad)
            assertEquals(400, rejected.first)
            assertTrue(rejected.second.contains("INVALID_CONNECTION"))
            assertEquals(current, repository.connectionSettings())
            assertEquals(401, request("/api/connections", token = "wrong").first)

            session = ConnectionSetupSession("test-token", "EDCB")
            val scoped = current.copy(sources = current.sources.map { if (it.id == "EDCB") it.copy(host = "192.168.1.21") else it })
            assertEquals(200, request("/api/connections", scoped).first)
            val otherSource = scoped.copy(sources = scoped.sources.map { if (it.id == "KONOMITV") it.copy(host = "https://changed.example.org") else it })
            assertEquals(200, request("/api/connections", otherSource).first)
            assertEquals(otherSource, repository.connectionSettings())
            assertEquals(200, request("/api/connections").first) // same link works for repeated visits
            session!!.revoke()
            assertEquals(401, request("/api/connections").first)
            assertEquals(401, request("/api/connections", one).first)
            assertEquals(otherSource, repository.connectionSettings())
            session = ConnectionSetupSession() // reopening generates a different secret
            assertEquals(43, session!!.token.length)
            assertEquals(401, request("/api/connections").first)
            assertEquals(200, request("/api/connections", token = session!!.token).first)
            assertEquals(401, request("/api/connections?token=${session!!.token}", token = "").first)
            session = null
            assertEquals(401, request("/api/connections").first)
            assertEquals(401, request("/api/connections", one).first)

            val html = request("/connections/")
            assertEquals(html.second, 200, html.first)
            assertTrue(html.second.contains("/connections/assets/"))
            val assets = Regex("(?:src|href)=\"(/connections/assets/[^\"]+)\"").findAll(html.second).map { it.groupValues[1] }.toList()
            assertTrue(assets.isNotEmpty())
            assets.forEach { assertEquals(it, 200, request(it).first) }
            if (browserPreview) {
                session = ConnectionSetupSession("browser-acceptance")
                assertTrue("Browser acceptance must finish within five minutes", browserFinished.await(300, java.util.concurrent.TimeUnit.SECONDS))
            }
        } finally { session?.revoke(); server.stop(0, 1000) }
    }

    @Test fun placeholderAndUnconfiguredSelectionCannotOverrideAConfiguredSource() {
        val configured = ConnectionSourcePolicy.configured(ConnectionSourcePolicy.KONOMI_PLACEHOLDER, "7000",
            "", "4510", "", "8888", "192.168.1.10", "40772")
        assertEquals(listOf(ConnectionSource.MIRAKURUN), configured)
        assertEquals("MIRAKURUN_ONLY", ConnectionSourcePolicy.resolve("KONOMITV", configured))
        assertEquals("KONOMITV", ConnectionSourcePolicy.resolve(null, emptyList()))
    }

    @Test fun smbConnectionTestRouteValidatesSessionAndInputAndBuildsShareUrls() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repository = SettingsRepository(context)
        val gson = GsonBuilder().serializeNulls().create()
        var session: ConnectionSetupSession? = ConnectionSetupSession("smb-token")
        var lastRequest: SmbConnectionTestRequest? = null
        var lastPassword: String? = null
        val server = embeddedServer(CIO, host = "127.0.0.1", port = 0) {
            routing {
                connectionSetupRoutes(ApplicationProvider.getApplicationContext<Application>(), 
                    session = { session },
                    read = { repository.connectionSettings() },
                    save = { repository.saveConnectionSettings(it) },
                    readAsset = { path -> context.assets.open(path).use { it.readBytes() } },
                    testSmb = { req ->
                        lastRequest = req
                        lastPassword = req.password ?: repository.storedSmbPassword(req.id)
                        SmbConnectionTestResult(ok = true, itemCount = 3, message = "接続に成功しました（3 件）")
                    },
                )
            }
        }.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().first().port
            val client = OkHttpClient()
            fun postTest(body: String, token: String = "smb-token"): Pair<Int, String> {
                val request = Request.Builder().url("http://127.0.0.1:$port/api/connections/smb/test")
                    .header("X-Setup-Token", token)
                    .post(body.toRequestBody("application/json".toMediaType())).build()
                return client.newCall(request).execute().use { it.code to it.body!!.string() }
            }

            assertEquals(401, postTest("""{"ip":"192.168.1.50","port":"445"}""", token = "wrong").first)
            assertEquals(400, postTest("""{"ip":"","port":"445"}""").first)
            assertEquals(400, postTest("""{"ip":"192.168.1.50","port":"99999"}""").first)

            val initial = repository.connectionSettings()
            repository.saveConnectionSettings(
                initial.copy(
                    mainSystem = "TIF",
                    smbServers = listOf(ConnectionSmbSettings("nas-1", "NAS", "192.168.1.50/Recorded", "445", "alice", "stored-pass")),
                ),
            )

            val okWithStored = postTest("""{"id":"nas-1","ip":"192.168.1.50/Recorded","port":"445","user":"alice"}""")
            assertEquals(200, okWithStored.first)
            val result = gson.fromJson(okWithStored.second, SmbConnectionTestResult::class.java)
            assertTrue(result.ok)
            assertEquals(3, result.itemCount)
            assertEquals("192.168.1.50/Recorded", lastRequest?.ip)
            assertEquals("stored-pass", lastPassword)

            val okWithOverride = postTest("""{"id":"nas-1","ip":"192.168.1.50","port":"","user":"alice","password":""}""")
            assertEquals(200, okWithOverride.first)
            assertEquals("445", lastRequest?.port)
            assertEquals("", lastPassword)

            assertEquals(
                "smb://192.168.1.50:445/" to "",
                com.beeregg2001.komorebi.ui.video.smb.SmbConnectionTester.buildTestUrl("192.168.1.50", "445"),
            )
            assertEquals(
                "smb://192.168.1.50:445/Recorded/" to "Recorded",
                com.beeregg2001.komorebi.ui.video.smb.SmbConnectionTester.buildTestUrl("192.168.1.50/Recorded/", ""),
            )
        } finally {
            session?.revoke()
            server.stop(0, 1000)
        }
    }

    @Test fun jellyfinConnectionTestRouteAndSnapshotRoundTripRedactSecrets() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repository = SettingsRepository(context)
        val gson = GsonBuilder().serializeNulls().create()
        val session = ConnectionSetupSession("jf-token")
        var lastRequest: JellyfinConnectionTestRequest? = null
        val server = embeddedServer(CIO, host = "127.0.0.1", port = 0) {
            routing {
                connectionSetupRoutes(ApplicationProvider.getApplicationContext<Application>(), 
                    session = { session },
                    read = { repository.connectionSettings() },
                    save = { repository.saveConnectionSettings(it) },
                    readAsset = { path -> context.assets.open(path).use { it.readBytes() } },
                    testJellyfin = { req ->
                        lastRequest = req
                        JellyfinConnectionTestResult(ok = true, username = req.username.ifBlank { "alice" }, message = "接続に成功しました。")
                    },
                )
            }
        }.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().first().port
            val client = OkHttpClient()
            fun post(path: String, body: String, token: String = "jf-token"): Pair<Int, String> {
                val request = Request.Builder().url("http://127.0.0.1:$port$path")
                    .header("X-Setup-Token", token)
                    .post(body.toRequestBody("application/json".toMediaType())).build()
                return client.newCall(request).execute().use { it.code to it.body!!.string() }
            }

            assertEquals(401, post("/api/connections/jellyfin/test", """{"url":"http://192.168.1.10:8096"}""", token = "wrong").first)
            assertEquals(400, post("/api/connections/jellyfin/test", """{"url":"   "}""").first)
            val testRes = post("/api/connections/jellyfin/test", """{"url":"192.168.1.10:8096/","username":"alice","password":"pw"}""")
            assertEquals(testRes.second, 200, testRes.first)
            assertEquals("http://192.168.1.10:8096", lastRequest?.url)
            assertTrue(gson.fromJson(testRes.second, JellyfinConnectionTestResult::class.java).ok)

            val initial = repository.connectionSettings()
            val savedRes = post(
                "/api/connections",
                gson.toJson(
                    initial.copy(
                        jellyfin = ConnectionJellyfinSettings(
                            enabled = true,
                            url = "192.168.1.10:8096/",
                            username = "alice",
                            apiToken = "jf-secret-token",
                        ),
                    ),
                ),
            )
            assertEquals(savedRes.second, 200, savedRes.first)
            assertFalse(savedRes.second.contains("jf-secret-token"))
            val parsed = gson.fromJson(savedRes.second, ConnectionSettingsSnapshot::class.java)
            assertTrue(parsed.jellyfin.enabled)
            assertEquals("http://192.168.1.10:8096", parsed.jellyfin.url)
            assertEquals("alice", parsed.jellyfin.username)
            assertTrue(parsed.jellyfin.tokenConfigured)
            assertNull(parsed.jellyfin.apiToken)
            assertNull(parsed.jellyfin.password)
        } finally {
            session.revoke()
            server.stop(0, 1000)
        }
    }

    @Test fun jellyfinLoginAndLogoutRoutesValidateTokenPersistAndKeepUrlOnLogout() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repository = SettingsRepository(context)
        val gson = GsonBuilder().serializeNulls().create()
        val session = ConnectionSetupSession("jf-auth-token")
        var lastLoginReq: JellyfinLoginRequest? = null
        val server = embeddedServer(CIO, host = "127.0.0.1", port = 0) {
            routing {
                connectionSetupRoutes(ApplicationProvider.getApplicationContext<Application>(), 
                    session = { session },
                    read = { repository.connectionSettings() },
                    save = { repository.saveConnectionSettings(it) },
                    readAsset = { path -> context.assets.open(path).use { it.readBytes() } },
                    loginJellyfin = { req ->
                        lastLoginReq = req
                        repository.saveJellyfinCredentials(
                            url = req.url,
                            username = req.username,
                            userId = "u-login",
                            accessToken = "tok-login",
                            enabled = true,
                        )
                        ConnectionJellyfinSettings(
                            enabled = true,
                            url = req.url,
                            username = req.username,
                            tokenConfigured = true,
                        )
                    },
                    logoutJellyfin = {
                        repository.clearJellyfinCredentials(keepUrl = true)
                        repository.connectionSettings().jellyfin
                    },
                )
            }
        }.start(wait = false)
        try {
            val port = server.engine.resolvedConnectors().first().port
            val client = OkHttpClient()
            fun post(path: String, body: String, token: String = "jf-auth-token"): Pair<Int, String> {
                val request = Request.Builder().url("http://127.0.0.1:$port$path")
                    .header("X-Setup-Token", token)
                    .post(body.toRequestBody("application/json".toMediaType())).build()
                return client.newCall(request).execute().use { it.code to it.body!!.string() }
            }

            assertEquals(401, post("/api/connections/jellyfin/login", """{"url":"http://192.168.1.10:8096","username":"alice","password":""}""", token = "bad").first)
            assertEquals(400, post("/api/connections/jellyfin/login", """{"url":"http://192.168.1.10:8096","username":"  ","password":""}""").first)

            val loginRes = post("/api/connections/jellyfin/login", """{"url":"192.168.1.10:8096/","username":"alice","password":""}""")
            assertEquals(loginRes.second, 200, loginRes.first)
            assertEquals("http://192.168.1.10:8096", lastLoginReq?.url)
            assertEquals("alice", lastLoginReq?.username)
            assertEquals("", lastLoginReq?.password)
            val loggedIn = gson.fromJson(loginRes.second, ConnectionJellyfinSettings::class.java)
            assertTrue(loggedIn.enabled)
            assertTrue(loggedIn.tokenConfigured)
            assertEquals("alice", loggedIn.username)
            assertNull(loggedIn.apiToken)

            val logoutRes = post("/api/connections/jellyfin/logout", """{}""")
            assertEquals(logoutRes.second, 200, logoutRes.first)
            val loggedOut = gson.fromJson(logoutRes.second, ConnectionJellyfinSettings::class.java)
            assertFalse(loggedOut.enabled)
            assertFalse(loggedOut.tokenConfigured)
            assertEquals("http://192.168.1.10:8096", loggedOut.url)
            assertEquals("", loggedOut.username)
        } finally {
            session.revoke()
            server.stop(0, 1000)
        }
    }
}
