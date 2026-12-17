package com.beeregg2001.komorebi.data.repository.jellyfin

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

class JellyfinClientRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: JellyfinClientRepository
    private lateinit var config: JellyfinServerConfig

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = JellyfinClientRepository(
            okHttpClient = OkHttpClient(),
            gson = Gson(),
        )
        config = JellyfinServerConfig(
            url = server.url("/").toString().trimEnd('/'),
            userId = "user-123",
            accessToken = "token-abc",
            deviceId = "device-xyz",
            enabled = true,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun authHeader_buildsStandardMediaBrowserHeaderWithoutApiKey() {
        val withoutToken = JellyfinAuthHeader.build(
            deviceId = "dev\"1\n",
            token = null,
            device = "Shield TV",
            version = "1.2.13",
        )
        assertEquals(
            "MediaBrowser Client=\"Honorebi\", Device=\"Shield TV\", DeviceId=\"dev1\", Version=\"1.2.13\"",
            withoutToken,
        )

        val withToken = JellyfinAuthHeader.build(
            deviceId = "dev-1",
            token = "secret-tok",
            device = "Shield TV",
            version = "1.2.13",
        )
        assertEquals(
            "MediaBrowser Client=\"Honorebi\", Device=\"Shield TV\", DeviceId=\"dev-1\", Version=\"1.2.13\", Token=\"secret-tok\"",
            withToken,
        )
    }

    @Test
    fun authenticate_postsAuthenticateByNameAndReturnsCredentials() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"User":{"Id":"u-1","Name":"alice"},"AccessToken":"tok-999","ServerId":"srv-1"}"""),
        )

        val result = repository.authenticate(
            serverUrl = config.url,
            username = "alice",
            password = "",
            deviceId = "dev-99",
        )

        assertTrue(result.isSuccess)
        val auth = result.getOrThrow()
        assertEquals("u-1", auth.userId)
        assertEquals("alice", auth.username)
        assertEquals("tok-999", auth.accessToken)
        assertEquals("srv-1", auth.serverId)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/Users/AuthenticateByName", recorded.path)
        assertNull(recorded.requestUrl?.queryParameter("api_key"))
        val authHeader = recorded.getHeader("Authorization").orEmpty()
        assertTrue(authHeader.startsWith("MediaBrowser Client=\"Honorebi\""))
        assertTrue(authHeader.contains("DeviceId=\"dev-99\""))
        assertFalse(authHeader.contains("Token="))
    }

    @Test
    fun authenticate_returnsFailureOn401() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("{}"))

        val result = repository.authenticate(
            serverUrl = config.url,
            username = "alice",
            password = "wrong",
            deviceId = "dev-99",
        )

        assertTrue(result.isFailure)
    }

    @Test
    fun getChannels_mapsChannelsSortsCctvAndFiltersStaleCurrentProgram() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "Items": [
                        {
                          "Id": "ch-c13",
                          "Name": "CCTV-13",
                          "Number": "13",
                          "CurrentProgram": {
                            "Id": "p-active",
                            "ChannelId": "ch-c13",
                            "Name": "News",
                            "Overview": "Live news",
                            "StartDate": "2026-12-17T07:00:00Z",
                            "EndDate": "2026-12-17T08:00:00Z",
                            "Genres": ["News"]
                          }
                        },
                        {
                          "Id": "ch-nhk",
                          "Name": "NHK World",
                          "Number": "101",
                          "CurrentProgram": {
                            "Id": "p-expired",
                            "ChannelId": "ch-nhk",
                            "Name": "Old Show",
                            "StartDate": "2026-12-17T05:00:00Z",
                            "EndDate": "2026-12-17T06:00:00Z"
                          }
                        },
                        {
                          "Id": "ch-c2",
                          "Name": "CCTV-2",
                          "Number": "2"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val now = Instant.parse("2026-12-17T07:30:00Z")
        val result = repository.getChannels(config, now = now)

        assertTrue(result.isSuccess)
        val channels = result.getOrThrow()
        assertEquals(listOf("jellyfin-ch-c2", "jellyfin-ch-nhk", "jellyfin-ch-c13"), channels.map { it.id })

        val c2 = channels[0]
        assertEquals("jellyfin-ch-c2", c2.displayChannelId)
        assertEquals("IPTV", c2.type)
        assertEquals("Jellyfin", c2.source)
        assertTrue(c2.capabilities.liveStream)
        assertTrue(c2.capabilities.liveStreamSession)
        assertTrue(c2.isJellyfin)

        val nhk = channels[1]
        assertNull(nhk.programPresent)

        val c13 = channels[2]
        assertNotNull(c13.programPresent)
        assertEquals("jellyfin-p-active", c13.programPresent?.id)
        assertEquals("News", c13.programPresent?.title)
        assertEquals(3600, c13.programPresent?.duration)

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/LiveTv/Channels", recorded.requestUrl?.encodedPath)
        assertEquals("user-123", recorded.requestUrl?.queryParameter("UserId"))
        assertNull(recorded.requestUrl?.queryParameter("api_key"))
        assertTrue(recorded.getHeader("Authorization").orEmpty().contains("Token=\"token-abc\""))
    }

    @Test
    fun getPrograms_paginatesAndMapsEpgChannelWrappers() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "TotalRecordCount": 2,
                      "Items": [
                        {
                          "Id": "prog-1",
                          "ChannelId": "ch-1",
                          "Name": "Morning",
                          "Overview": "Desc 1",
                          "StartDate": "2026-12-17T07:00:00Z",
                          "EndDate": "2026-12-17T07:30:00Z",
                          "Genres": ["Info"]
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "TotalRecordCount": 2,
                      "Items": [
                        {
                          "Id": "prog-2",
                          "ChannelId": "ch-1",
                          "Name": "Noon",
                          "StartDate": "2026-12-17T07:30:00Z",
                          "EndDate": "2026-12-17T08:00:00Z"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val result = repository.getPrograms(
            config = config,
            startTime = "2026-12-17T07:00:00Z",
            endTime = "2026-12-17T09:00:00Z",
            channelId = "jellyfin-ch-1",
        )

        assertTrue(result.isSuccess)
        val wrappers = result.getOrThrow()
        assertEquals(1, wrappers.size)
        assertEquals("jellyfin-ch-1", wrappers[0].channel.id)
        assertEquals("IPTV", wrappers[0].channel.type)
        assertEquals("Jellyfin", wrappers[0].channel.source)
        assertEquals(listOf("jellyfin-prog-1", "jellyfin-prog-2"), wrappers[0].programs.map { it.id })

        val req1 = server.takeRequest()
        assertEquals("0", req1.requestUrl?.queryParameter("StartIndex"))
        assertEquals("ch-1", req1.requestUrl?.queryParameter("ChannelIds"))
        val req2 = server.takeRequest()
        assertEquals("1", req2.requestUrl?.queryParameter("StartIndex"))
    }

    @Test
    fun getChannelLogoUrl_stripsPrefixAndOmitsApiKey() {
        val url = repository.getChannelLogoUrl(config, "jellyfin-ch-42")
        assertEquals("${config.url}/Items/ch-42/Images/Primary?maxHeight=256&maxWidth=256", url)
        assertFalse(url.contains("api_key"))
    }

    @Test
    fun openLiveStream_resolvesRelativeUrlAndClosesLiveStreamOnLeaseClose() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "PlaySessionId": "play-1",
                      "MediaSources": [
                        {
                          "Id": "ms-1",
                          "LiveStreamId": "ls-777",
                          "TranscodingUrl": "/videos/ch-42/live.m3u8?DeviceId=device-xyz"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        server.enqueue(MockResponse().setResponseCode(204))

        val lease = repository.openLiveStream(config, "jellyfin-ch-42")

        assertEquals("ls-777", lease.id)
        assertEquals("${config.url}/videos/ch-42/live.m3u8?DeviceId=device-xyz", lease.response.streamUrl)
        assertEquals("hls", lease.response.streamType)

        val playbackReq = server.takeRequest()
        assertEquals("POST", playbackReq.method)
        assertEquals("/Items/ch-42/PlaybackInfo", playbackReq.requestUrl?.encodedPath)
        assertEquals("true", playbackReq.requestUrl?.queryParameter("AutoOpenLiveStream"))
        val body = playbackReq.body.readUtf8()
        assertTrue(body.contains("\"DirectPlayProfiles\""))
        assertTrue(body.contains("\"TranscodingProfiles\""))

        lease.close()
        // Second close must be idempotent and not issue another network request.
        lease.close()

        assertEquals(2, server.requestCount)
        val closeReq = server.takeRequest()
        assertEquals("POST", closeReq.method)
        assertEquals("/LiveStreams/Close", closeReq.requestUrl?.encodedPath)
        assertEquals("ls-777", closeReq.requestUrl?.queryParameter("liveStreamId"))
    }

    @Test
    fun getUserViews_skipsMusicInPhase1() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "Items": [
                        {"Id": "v1", "Name": "Live TV", "CollectionType": "${JellyfinCollectionType.LIVE_TV}"},
                        {"Id": "v2", "Name": "Music", "CollectionType": "${JellyfinCollectionType.MUSIC}"},
                        {"Id": "v3", "Name": "Movies", "CollectionType": "${JellyfinCollectionType.MOVIES}"}
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val views = repository.getUserViews(config).getOrThrow()
        assertEquals(listOf("v1", "v3"), views.map { it.id })
    }
}
