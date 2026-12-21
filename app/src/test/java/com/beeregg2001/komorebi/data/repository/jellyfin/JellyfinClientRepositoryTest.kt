package com.beeregg2001.komorebi.data.repository.jellyfin

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackMethod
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

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = android.app.Application::class, sdk = [28])
class JellyfinClientRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: JellyfinClientRepository
    private lateinit var config: JellyfinServerConfig

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = JellyfinClientRepository(
            context = androidx.test.core.app.ApplicationProvider.getApplicationContext(),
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
    fun getUserViews_includesMusicAndPlaylists() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "Items": [
                        {"Id": "v1", "Name": "Live TV", "CollectionType": "${JellyfinCollectionType.LIVE_TV}"},
                        {"Id": "v2", "Name": "Music", "CollectionType": "${JellyfinCollectionType.MUSIC}"},
                        {"Id": "v3", "Name": "Movies", "CollectionType": "${JellyfinCollectionType.MOVIES}"},
                        {"Id": "v4", "Name": "Playlists", "CollectionType": "${JellyfinCollectionType.PLAYLISTS}"}
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val views = repository.getUserViews(config).getOrThrow()
        assertEquals(listOf("v1", "v2", "v3", "v4"), views.map { it.id })
    }

    @Test
    fun getUserViews_skipsBooksInPhase1() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "Items": [
                        {"Id": "v1", "Name": "Movies", "CollectionType": "${JellyfinCollectionType.MOVIES}"},
                        {"Id": "v2", "Name": "Books", "CollectionType": "${JellyfinCollectionType.BOOKS}"},
                        {"Id": "v3", "Name": "Music", "CollectionType": "${JellyfinCollectionType.MUSIC}"}
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val views = repository.getUserViews(config).getOrThrow()
        assertEquals(listOf("v1", "v3"), views.map { it.id })
    }

    @Test
    fun getVodItems_queriesExpectedParamsAndMapsMetadata() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "TotalRecordCount": 1,
                      "Items": [
                        {
                          "Id": "m-1",
                          "Name": "Movie One",
                          "Type": "Movie",
                          "Overview": "Great movie",
                          "RunTimeTicks": 36000000000,
                          "ImageTags": {"Primary": "tag1"},
                          "UserData": {"PlaybackPositionTicks": 600000000, "PlayedPercentage": 25.0, "Played": false}
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val page = repository.getVodItems(
            config = config,
            parentId = "lib-movies",
            itemTypes = listOf("Movie"),
            searchTerm = "One",
            sortBy = "DateCreated",
            sortOrder = "Descending",
            startIndex = 10,
            limit = 20,
        ).getOrThrow()

        assertEquals(1, page.totalRecordCount)
        assertEquals(1, page.items.size)
        val item = page.items[0]
        assertEquals("m-1", item.id)
        assertEquals("Movie One", item.name)
        assertEquals(3_600_000L, item.durationMs)
        assertEquals(60_000L, item.playbackPositionMs)
        assertEquals(0.25f, item.progressFraction!!, 0.001f)

        val req = server.takeRequest()
        assertEquals("/Users/user-123/Items", req.requestUrl?.encodedPath)
        assertEquals("lib-movies", req.requestUrl?.queryParameter("ParentId"))
        assertEquals("Movie", req.requestUrl?.queryParameter("IncludeItemTypes"))
        assertEquals("One", req.requestUrl?.queryParameter("SearchTerm"))
        assertEquals("DateCreated", req.requestUrl?.queryParameter("SortBy"))
        assertEquals("Descending", req.requestUrl?.queryParameter("SortOrder"))
        assertEquals("10", req.requestUrl?.queryParameter("StartIndex"))
        assertEquals("20", req.requestUrl?.queryParameter("Limit"))
        assertTrue(req.requestUrl?.queryParameter("Fields").orEmpty().contains("UserData"))
    }

    @Test
    fun getResumeAndLatestAndSeasonsAndEpisodes_mapCorrectly() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"Items":[{"Id":"ep-2","Name":"Ep 2","Type":"Episode","SeriesId":"s-1","SeriesName":"Show","IndexNumber":2,"ParentIndexNumber":1,"UserData":{"PlaybackPositionTicks":10000000}}]}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"Id":"m-9","Name":"Latest Movie","Type":"Movie"}]"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"Items":[{"Id":"sea-1","Name":"Season 1","Type":"Season","IndexNumber":1}]}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"Items":[{"Id":"ep-1","Name":"Ep 1","Type":"Episode","IndexNumber":1,"ParentIndexNumber":1}]}"""),
        )

        val resume = repository.getResumeItems(config).getOrThrow()
        assertEquals(listOf("ep-2"), resume.map { it.id })
        assertTrue(resume[0].isEpisode)

        val latest = repository.getLatestItems(config, parentId = "lib-1").getOrThrow()
        assertEquals(listOf("m-9"), latest.map { it.id })

        val seasons = repository.getSeasons(config, "s-1").getOrThrow()
        assertEquals(listOf("sea-1"), seasons.map { it.id })

        val episodes = repository.getEpisodes(config, "s-1", "sea-1").getOrThrow()
        assertEquals(listOf("ep-1"), episodes.map { it.id })

        val reqResume = server.takeRequest()
        assertEquals("/Users/user-123/Items/Resume", reqResume.requestUrl?.encodedPath)
        assertEquals("Video", reqResume.requestUrl?.queryParameter("MediaTypes"))

        val reqLatest = server.takeRequest()
        assertEquals("/Users/user-123/Items/Latest", reqLatest.requestUrl?.encodedPath)
        assertEquals("lib-1", reqLatest.requestUrl?.queryParameter("ParentId"))

        val reqSeasons = server.takeRequest()
        assertEquals("/Shows/s-1/Seasons", reqSeasons.requestUrl?.encodedPath)

        val reqEpisodes = server.takeRequest()
        assertEquals("/Shows/s-1/Episodes", reqEpisodes.requestUrl?.encodedPath)
        assertEquals("sea-1", reqEpisodes.requestUrl?.queryParameter("SeasonId"))
    }

    @Test
    fun resolveVodPlayback_prefersDirectPlayAndResolvesAudioAndExternalSubtitles() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "PlaySessionId": "ps-vod-1",
                      "MediaSources": [
                        {
                          "Id": "ms-vod-1",
                          "SupportsDirectPlay": true,
                          "SupportsDirectStream": true,
                          "SupportsTranscoding": true,
                          "MediaStreams": [
                            {"Index": 0, "Type": "Video", "Codec": "hevc"},
                            {"Index": 1, "Type": "Audio", "Codec": "aac", "Language": "jpn", "DisplayTitle": "Japanese AAC", "Channels": 2, "IsDefault": true},
                            {"Index": 2, "Type": "Subtitle", "Codec": "subrip", "Language": "jpn", "DisplayTitle": "Japanese SRT", "IsExternal": true}
                          ]
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val info = repository.resolveVodPlayback(config, "m-1", startPositionTicks = 50000L).getOrThrow()

        assertTrue(info.isDirectPlay)
        assertEquals(JellyfinPlaybackMethod.DIRECT_PLAY, info.playMethod)
        assertFalse(info.isHls)
        assertEquals("ms-vod-1", info.mediaSourceId)
        assertEquals("ps-vod-1", info.playSessionId)
        assertEquals(
            "${config.url}/Videos/m-1/stream?Static=true&MediaSourceId=ms-vod-1&PlaySessionId=ps-vod-1",
            info.streamUrl,
        )
        assertEquals(1, info.audioStreams.size)
        assertEquals("Japanese AAC", info.audioStreams[0].displayTitle)
        assertEquals(1, info.subtitleStreams.size)
        assertEquals(
            "${config.url}/Videos/m-1/ms-vod-1/Subtitles/2/Stream.srt",
            info.subtitleStreams[0].externalUrl,
        )

        val req = server.takeRequest()
        assertEquals("50000", req.requestUrl?.queryParameter("StartTimeTicks"))
        assertTrue(req.body.readUtf8().contains("SubtitleProfiles"))
    }

    @Test
    fun resolveVodPlayback_fallsBackToHlsTranscode() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "PlaySessionId": "ps-hls",
                      "MediaSources": [
                        {
                          "Id": "ms-hls",
                          "SupportsDirectPlay": false,
                          "SupportsDirectStream": false,
                          "SupportsTranscoding": true,
                          "TranscodingUrl": "/videos/m-2/main.m3u8?PlaySessionId=ps-hls"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val info = repository.resolveVodPlayback(config, "m-2").getOrThrow()
        assertFalse(info.isDirectPlay)
        assertEquals(JellyfinPlaybackMethod.TRANSCODE, info.playMethod)
        assertTrue(info.isHls)
        assertEquals("${config.url}/videos/m-2/main.m3u8?PlaySessionId=ps-hls", info.streamUrl)
    }

    @Test
    fun reportPlaybackLifecycle_postsStartedProgressAndStopped() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(204))

        assertTrue(
            repository.reportPlaybackStarted(
                config = config,
                itemId = "m-1",
                mediaSourceId = "ms-1",
                playSessionId = "ps-1",
                positionTicks = 1000L,
                playMethod = JellyfinPlaybackMethod.DIRECT_PLAY,
            ).isSuccess,
        )
        assertTrue(
            repository.reportPlaybackProgress(
                config = config,
                itemId = "m-1",
                mediaSourceId = "ms-1",
                playSessionId = "ps-1",
                positionTicks = 2000L,
                isPaused = true,
                playMethod = JellyfinPlaybackMethod.DIRECT_PLAY,
            ).isSuccess,
        )
        assertTrue(
            repository.reportPlaybackStopped(
                config = config,
                itemId = "m-1",
                mediaSourceId = "ms-1",
                playSessionId = "ps-1",
                positionTicks = 3000L,
            ).isSuccess,
        )

        val reqStart = server.takeRequest()
        assertEquals("/Sessions/Playing", reqStart.requestUrl?.encodedPath)
        assertTrue(reqStart.body.readUtf8().contains("\"PlayMethod\":\"DirectPlay\""))

        val reqProgress = server.takeRequest()
        assertEquals("/Sessions/Playing/Progress", reqProgress.requestUrl?.encodedPath)
        val progBody = reqProgress.body.readUtf8()
        assertTrue(progBody.contains("\"IsPaused\":true"))
        assertTrue(progBody.contains("\"PositionTicks\":2000"))

        val reqStop = server.takeRequest()
        assertEquals("/Sessions/Playing/Stopped", reqStop.requestUrl?.encodedPath)
        assertTrue(reqStop.body.readUtf8().contains("\"PositionTicks\":3000"))
    }

    @Test
    fun getItemImageUrl_buildsExpectedUrlWithoutApiKey() {
        val url = repository.getItemImageUrl(config, "item-99", maxWidth = 480, maxHeight = 720)
        assertEquals("${config.url}/Items/item-99/Images/Primary?maxWidth=480&maxHeight=720", url)
        assertFalse(url.contains("api_key"))
    }
}
