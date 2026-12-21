package com.beeregg2001.komorebi.viewmodel

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinClientRepository
import com.beeregg2001.komorebi.util.SharedGson
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = android.app.Application::class, sdk = [28])
class HomeViewModelJellyfinTest {

    private lateinit var server: MockWebServer
    private lateinit var repository: JellyfinClientRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = JellyfinClientRepository(
            context = androidx.test.core.app.ApplicationProvider.getApplicationContext(),
            okHttpClient = OkHttpClient(),
            gson = SharedGson.instance,
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun fetchRawFeed_andMergeAndDeduplicate_fetchesResumeAndLatestAndFiltersRecordedDuplicates() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/Items/Resume") -> MockResponse().setBody(
                        """
                        {
                          "Items": [
                            {
                              "Id": "jf-dup",
                              "Name": "ニュース7",
                              "Type": "Video",
                              "Path": "/recordings/news7.ts",
                              "RunTimeTicks": 18000000000,
                              "UserData": { "PlaybackPositionTicks": 3000000000, "PlayedPercentage": 16.6 }
                            },
                            {
                              "Id": "jf-resume-keep",
                              "Name": "Movie Alpha",
                              "Type": "Movie",
                              "RunTimeTicks": 54000000000,
                              "UserData": { "PlaybackPositionTicks": 9000000000, "PlayedPercentage": 16.6 }
                            }
                          ],
                          "TotalRecordCount": 2
                        }
                        """.trimIndent(),
                    )
                    path.contains("/Items/Latest") -> MockResponse().setBody(
                        """
                        [
                          {
                            "Id": "jf-resume-keep",
                            "Name": "Movie Alpha",
                            "Type": "Movie",
                            "RunTimeTicks": 54000000000
                          },
                          {
                            "Id": "jf-latest-keep",
                            "Name": "Movie Beta",
                            "Type": "Movie",
                            "RunTimeTicks": 60000000000
                          }
                        ]
                        """.trimIndent(),
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val config = JellyfinServerConfig(
            enabled = true,
            url = server.url("/").toString().trimEnd('/'),
            userId = "user-1",
            accessToken = "token-xyz",
            deviceId = "dev-1",
        )
        val loader = JellyfinHomeFeedLoader(repository)
        val raw = loader.fetchRawFeed(config)

        assertEquals(listOf("jf-dup", "jf-resume-keep"), raw.resumeItems.map { it.id })
        assertEquals(listOf("jf-resume-keep", "jf-latest-keep"), raw.latestItems.map { it.id })

        val recorded = listOf(
            RecordedProgram(
                id = 100,
                title = "ニュース7",
                description = "",
                startTime = "2026-04-01T19:00:00+09:00",
                endTime = "2026-04-01T19:30:00+09:00",
                duration = 1800.0,
                isPartiallyRecorded = false,
                recordedVideo = RecordedVideo(
                    id = 100,
                    status = "Recorded",
                    filePath = "/recordings/news7.ts",
                    duration = 1800.0,
                    containerFormat = "MPEG-TS",
                    videoCodec = "H.264",
                    audioCodec = "AAC",
                ),
            ),
        )

        val merged = JellyfinHomeFeedLoader.mergeAndDeduplicate(raw, recorded)
        assertEquals(listOf("jf-resume-keep", "jf-latest-keep"), merged.map { it.id })
    }

    @Test
    fun fetchRawFeed_whenConfigNotReady_returnsEmptyWithoutNetworkRequests() = runBlocking {
        val loader = JellyfinHomeFeedLoader(repository)
        val raw = loader.fetchRawFeed(JellyfinServerConfig(enabled = false))

        assertTrue(raw.resumeItems.isEmpty())
        assertTrue(raw.latestItems.isEmpty())
        assertTrue(raw.recentAudioItems.isEmpty())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun fetchRawFeed_includesRecentlyPlayedAudioWhenPresent() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/Items/Resume") -> MockResponse().setBody("""{"Items":[],"TotalRecordCount":0}""")
                    path.contains("/Items/Latest") -> MockResponse().setBody("""[]""")
                    path.contains("/Users/user-1/Items") && path.contains("IncludeItemTypes=Audio") -> MockResponse().setBody(
                        """
                        {
                          "Items": [
                            {
                              "Id": "audio-1",
                              "Name": "Track One",
                              "Type": "Audio",
                              "Artists": ["Artist A"],
                              "Album": "Album A",
                              "AlbumId": "album-a",
                              "RunTimeTicks": 2100000000
                            }
                          ],
                          "TotalRecordCount": 1
                        }
                        """.trimIndent(),
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val config = JellyfinServerConfig(
            enabled = true,
            url = server.url("/").toString().trimEnd('/'),
            userId = "user-1",
            accessToken = "token-xyz",
            deviceId = "dev-1",
        )
        val loader = JellyfinHomeFeedLoader(repository)
        val raw = loader.fetchRawFeed(config)

        assertEquals(listOf("audio-1"), raw.recentAudioItems.map { it.id })
        assertEquals("Artist A", raw.recentAudioItems.first().displayArtist)
    }
}
