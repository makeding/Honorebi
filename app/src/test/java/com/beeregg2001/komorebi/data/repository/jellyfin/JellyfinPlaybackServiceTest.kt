package com.beeregg2001.komorebi.data.repository.jellyfin

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackMethod
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinQueueItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class JellyfinPlaybackServiceTest {

    private lateinit var server: MockWebServer
    private lateinit var playbackService: JellyfinPlaybackService
    private lateinit var repository: JellyfinClientRepository
    private lateinit var config: JellyfinServerConfig

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val context = ApplicationProvider.getApplicationContext<Application>()
        val client = OkHttpClient()
        val gson = Gson()
        val httpClient = JellyfinHttpClient(context, client, gson)
        val mapper = JellyfinDtoMapper(context)
        playbackService = JellyfinPlaybackService(context, httpClient, mapper, gson)
        repository = JellyfinClientRepository(context, client, gson)
        config = JellyfinServerConfig(
            url = server.url("/").toString().trimEnd('/'),
            userId = "u-1",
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
    fun resolveAudioPlayback_retriesWithGetOnHttp400() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"Message":"Bad profile"}"""))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "PlaySessionId": "ps-fallback",
                      "MediaSources": [
                        {
                          "Id": "ms-fallback",
                          "SupportsDirectPlay": true,
                          "MediaStreams": [
                            {"Index": 1, "Type": "Audio", "Codec": "mp3"}
                          ]
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val info = playbackService.resolveAudioPlayback(config, "aud-1", startPositionTicks = -10L).getOrThrow()
        assertEquals(JellyfinPlaybackMethod.DIRECT_PLAY, info.playMethod)
        assertEquals("ps-fallback", info.playSessionId)
        assertEquals("ms-fallback", info.mediaSourceId)
        assertEquals(1, info.audioStreams.size)
        assertTrue(info.audioStreams[0].displayTitle.isNotBlank())

        val reqPost = server.takeRequest()
        assertEquals("POST", reqPost.method)
        assertEquals("0", reqPost.requestUrl?.queryParameter("StartTimeTicks"))
        val reqGet = server.takeRequest()
        assertEquals("GET", reqGet.method)
        assertEquals("/Items/aud-1/PlaybackInfo", reqGet.requestUrl?.encodedPath)
    }

    @Test
    fun resolveVodPlayback_doesNotRetryOnHttp400AndHandlesDirectStreamAndEmptyMediaSources() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("{}"))
        val err = playbackService.resolveVodPlayback(config, "vid-1").exceptionOrNull() as JellyfinApiException
        assertEquals(400, err.statusCode)
        assertEquals(1, server.requestCount)
        server.takeRequest()

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "PlaySessionId": "ps-ds",
                      "MediaSources": [
                        {
                          "Id": "ms-ds",
                          "SupportsDirectPlay": false,
                          "SupportsDirectStream": true,
                          "DirectStreamUrl": "/Videos/vid-2/stream.mp4?Static=false"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        val dsInfo = repository.resolveVodPlayback(config, "vid-2").getOrThrow()
        assertEquals(JellyfinPlaybackMethod.DIRECT_STREAM, dsInfo.playMethod)
        assertFalse(dsInfo.isDirectPlay)
        assertFalse(dsInfo.isHls)
        assertEquals("${config.url}/Videos/vid-2/stream.mp4?Static=false", dsInfo.streamUrl)
        server.takeRequest()

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"MediaSources":[]}"""))
        assertTrue(playbackService.resolveVodPlayback(config, "vid-empty").isFailure)
    }

    @Test
    fun syncSessionQueue_postsOnlyWhenServerSupportsCapability() = runBlocking {
        val queue = listOf(JellyfinQueueItem(id = "trk-1", playlistItemId = "pi-1"))

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"sessionQueueSupported":false}"""))
        assertTrue(playbackService.syncSessionQueue(config, queue).isSuccess)
        assertEquals(1, server.requestCount)
        assertEquals("/HLrcLib/Capabilities", server.takeRequest().requestUrl?.encodedPath)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"sessionQueueSupported":true}"""))
        server.enqueue(MockResponse().setResponseCode(204))
        assertTrue(repository.syncSessionQueue(config, queue).isSuccess)
        assertEquals("/HLrcLib/Capabilities", server.takeRequest().requestUrl?.encodedPath)
        val syncReq = server.takeRequest()
        assertEquals("POST", syncReq.method)
        assertEquals("/HLrcLib/SessionQueue", syncReq.requestUrl?.encodedPath)
        assertTrue(syncReq.body.readUtf8().contains("pi-1"))
    }

    @Test
    fun reportPlayback_clampsNegativeTicksAndSetsPauseVsTimeUpdateEventName() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(204))
        val queue = listOf(JellyfinQueueItem(id = "m-1", playlistItemId = "pl-1"))

        assertTrue(
            playbackService.reportPlaybackProgress(
                config = config,
                itemId = "m-1",
                mediaSourceId = "ms-1",
                playSessionId = "ps-1",
                positionTicks = -99L,
                isPaused = false,
                playMethod = JellyfinPlaybackMethod.TRANSCODE,
                queue = queue,
                playlistItemId = "pl-1",
            ).isSuccess,
        )
        assertTrue(
            repository.reportPlaybackProgress(
                config = config,
                itemId = "m-1",
                mediaSourceId = "ms-1",
                playSessionId = "ps-1",
                positionTicks = 5000L,
                isPaused = true,
                playMethod = JellyfinPlaybackMethod.DIRECT_PLAY,
            ).isSuccess,
        )

        val bodyPlaying = server.takeRequest().body.readUtf8()
        assertTrue(bodyPlaying.contains("\"PositionTicks\":0"))
        assertTrue(bodyPlaying.contains("\"EventName\":\"TimeUpdate\""))
        assertTrue(bodyPlaying.contains("\"PlaylistItemId\":\"pl-1\""))

        val bodyPaused = server.takeRequest().body.readUtf8()
        assertTrue(bodyPaused.contains("\"PositionTicks\":5000"))
        assertTrue(bodyPaused.contains("\"EventName\":\"Pause\""))
    }
}
