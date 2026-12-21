package com.beeregg2001.komorebi.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioStreamInfo
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinPlaybackMethod
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinClientRepository
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinQueueResumeRepository
import com.beeregg2001.komorebi.ui.video.player.AudioSidePanelTab
import com.beeregg2001.komorebi.ui.video.player.JellyfinAudioRepeatMode
import com.beeregg2001.komorebi.ui.video.player.LyricsPresentationMode
import com.beeregg2001.komorebi.ui.video.player.adjustLyricOffsetDelayMs
import com.beeregg2001.komorebi.ui.video.player.adjustLyricPositionMs
import com.beeregg2001.komorebi.ui.video.player.buildKaraokeTimeline
import com.beeregg2001.komorebi.ui.video.player.computeKaraokeLyricSweepState
import com.beeregg2001.komorebi.ui.video.player.computePlainLyricsScrollFraction
import com.beeregg2001.komorebi.ui.video.player.findActiveLyricLineIndex
import com.beeregg2001.komorebi.ui.video.player.resolveDefaultSidePanelTab
import com.beeregg2001.komorebi.ui.video.player.resolveLyricsPresentationMode
import com.beeregg2001.komorebi.util.SharedGson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class JellyfinAudioPlayerViewModelTest {

    private lateinit var server: MockWebServer
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var jellyfinRepository: JellyfinClientRepository
    private lateinit var viewModel: JellyfinAudioPlayerViewModel
    private val mainDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        server = MockWebServer()
        server.start()
        val context = ApplicationProvider.getApplicationContext<Application>()
        settingsRepository = SettingsRepository(context)
        runBlocking {
            settingsRepository.saveJellyfinCredentials(
                url = server.url("/").toString().trimEnd('/'),
                username = "tester",
                userId = "user-1",
                accessToken = "token-123",
            )
        }
        jellyfinRepository = JellyfinClientRepository(
            context = androidx.test.core.app.ApplicationProvider.getApplicationContext(),
            okHttpClient = OkHttpClient(),
            gson = SharedGson.instance,
        )
        viewModel = JellyfinAudioPlayerViewModel(
            jellyfinRepository = jellyfinRepository,
            settingsRepository = settingsRepository,
            reportDispatcher = Dispatchers.IO,
            resumeRepository = JellyfinQueueResumeRepository(OkHttpClient()),
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test
    fun loadTrack_resolvesAudioPlayback_loadsLyrics_andBuildsArtworkUrl() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/Items/track-1/PlaybackInfo") -> MockResponse().setBody(
                        """
                        {
                          "PlaySessionId": "session-1",
                          "MediaSources": [
                            {
                              "Id": "ms-1",
                              "Container": "flac",
                              "SupportsDirectPlay": true,
                              "MediaStreams": [
                                {
                                  "Index": 0,
                                  "Type": "Audio",
                                  "Codec": "flac",
                                  "BitDepth": 24,
                                  "SampleRate": 96000,
                                  "Channels": 2,
                                  "IsDefault": true
                                }
                              ]
                            }
                          ]
                        }
                        """.trimIndent(),
                    )
                    path.contains("/Audio/track-1/Lyrics") -> MockResponse().setBody(
                        """
                        {
                          "Lyrics": [
                            { "Start": 50000000, "Text": "最初の歌詞" },
                            { "Start": 100000000, "Text": "次の歌詞" }
                          ]
                        }
                        """.trimIndent(),
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val track = sampleAudioTrack(id = "track-1", albumId = "album-99", hasPrimaryImage = false)
        viewModel.loadTrack(track, startPositionMs = 12_000L)

        withTimeout(5_000) {
            viewModel.isResolving.first { !it }
            viewModel.isLyricsLoading.first { !it }
        }

        val info = viewModel.playbackInfo.value
        assertNotNull(info)
        assertEquals("track-1", info?.itemId)
        assertEquals(JellyfinPlaybackMethod.DIRECT_PLAY, info?.playMethod)
        assertTrue(info?.streamUrl.orEmpty().contains("/Audio/track-1/stream"))
        assertEquals(24, info?.audioStreams?.firstOrNull()?.bitDepth)
        assertEquals(96_000, info?.audioStreams?.firstOrNull()?.sampleRate)

        val lyrics = viewModel.lyrics.value
        assertEquals(2, lyrics.size)
        assertEquals(5_000L, lyrics[0].startMs)
        assertEquals("最初の歌詞", lyrics[0].text)

        val artworkUrl = viewModel.getArtworkUrl(track, maxWidth = 600, maxHeight = 600)
        assertTrue(artworkUrl.contains("/Items/album-99/Images/Primary"))
        assertTrue(artworkUrl.contains("maxWidth=600"))
    }

    @Test
    fun loadTrack_cancelsStaleRequest_whenTrackChangesRapidly() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/Items/track-slow/PlaybackInfo") -> MockResponse()
                        .setBodyDelay(350, TimeUnit.MILLISECONDS)
                        .setBody(
                            """
                            {
                              "PlaySessionId": "session-slow",
                              "MediaSources": [{ "Id": "ms-slow", "SupportsDirectPlay": true }]
                            }
                            """.trimIndent(),
                        )
                    path.contains("/Audio/track-slow/Lyrics") -> MockResponse()
                        .setBodyDelay(350, TimeUnit.MILLISECONDS)
                        .setBody("""{ "Lyrics": [{ "Start": 10000000, "Text": "Stale lyric" }] }""")
                    path.contains("/Items/track-fast/PlaybackInfo") -> MockResponse().setBody(
                        """
                        {
                          "PlaySessionId": "session-fast",
                          "MediaSources": [{ "Id": "ms-fast", "SupportsDirectPlay": true }]
                        }
                        """.trimIndent(),
                    )
                    path.contains("/Audio/track-fast/Lyrics") -> MockResponse().setBody(
                        """{ "Lyrics": [{ "Start": 20000000, "Text": "Fresh lyric" }] }""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val slowTrack = sampleAudioTrack(id = "track-slow", name = "Slow")
        val fastTrack = sampleAudioTrack(id = "track-fast", name = "Fast")

        viewModel.loadTrack(slowTrack)
        delay(20)
        viewModel.loadTrack(fastTrack)

        withTimeout(5_000) {
            viewModel.isResolving.first { !it }
            viewModel.isLyricsLoading.first { !it }
        }
        // Wait past the slow response delay to ensure stale results stay ignored
        delay(420)

        assertEquals("track-fast", viewModel.activeTrackId.value)
        assertEquals("track-fast", viewModel.playbackInfo.value?.itemId)
        assertEquals("session-fast", viewModel.playbackInfo.value?.playSessionId)
        assertEquals(listOf("Fresh lyric"), viewModel.lyrics.value.map { it.text })
    }

    @Test
    fun loadLyrics_cachesResultsOnRevisit_andHandles404Gracefully() = runBlocking {
        val lyricsCallsTrack1 = AtomicInteger(0)
        val lyricsCallsTrack2 = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/Audio/track-1/Lyrics") -> {
                        lyricsCallsTrack1.incrementAndGet()
                        MockResponse().setBody("""{ "Lyrics": [{ "Start": 10000000, "Text": "Cached line" }] }""")
                    }
                    path.contains("/Audio/track-2/Lyrics") -> {
                        lyricsCallsTrack2.incrementAndGet()
                        MockResponse().setResponseCode(404)
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val track1 = sampleAudioTrack(id = "track-1")
        val track2 = sampleAudioTrack(id = "track-2")

        viewModel.loadLyrics(track1)
        withTimeout(5_000) { viewModel.isLyricsLoading.first { !it } }
        assertEquals(listOf("Cached line"), viewModel.lyrics.value.map { it.text })
        assertEquals(1, lyricsCallsTrack1.get())

        viewModel.loadLyrics(track2)
        withTimeout(5_000) { viewModel.isLyricsLoading.first { !it } }
        assertTrue(viewModel.lyrics.value.isEmpty())
        assertEquals(1, lyricsCallsTrack2.get())

        // Revisit track1: served from memory cache without extra network call
        viewModel.loadLyrics(track1)
        assertFalse(viewModel.isLyricsLoading.value)
        assertEquals(listOf("Cached line"), viewModel.lyrics.value.map { it.text })
        assertEquals(1, lyricsCallsTrack1.get())
    }

    @Test
    fun toggleFavorite_performsOptimisticUpdate_andRollsBackOnFailure() = runBlocking {
        val failNext = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (failNext.get() == 0) {
                    MockResponse().setBody("""{ "IsFavorite": true }""")
                } else {
                    MockResponse().setResponseCode(500).setBody("""{ "Message": "Server error" }""")
                }
            }
        }

        val track = sampleAudioTrack(id = "track-fav", isFavorite = false)
        val toasts = mutableListOf<String>()

        viewModel.toggleFavorite(track) { toasts.add(it) }
        assertTrue(viewModel.isFavorite(track))
        withTimeout(5_000) {
            while (toasts.isEmpty()) delay(10)
        }
        assertTrue(viewModel.isFavorite(track))
        assertEquals("お気に入りに追加しました", toasts.last())

        // Now fail on removal -> should optimistically flip to false, then roll back to true
        failNext.set(1)
        viewModel.toggleFavorite(track) { toasts.add(it) }
        assertFalse(viewModel.isFavorite(track))
        withTimeout(5_000) {
            while (toasts.size < 2) delay(10)
        }
        assertTrue(viewModel.isFavorite(track))
        assertTrue(toasts.last().startsWith("お気に入りの更新に失敗しました"))
    }

    @Test
    fun reportPlaybackLifecycle_postsStartedProgressAndStoppedWithTicks() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(204)
        }

        val config = JellyfinServerConfig(
            url = server.url("/").toString().trimEnd('/'),
            userId = "user-1",
            accessToken = "token-123",
            deviceId = "dev-1",
            enabled = true,
        )
        val info = JellyfinVodPlaybackInfo(
            itemId = "track-9",
            streamUrl = "${config.url}/Audio/track-9/stream",
            mediaSourceId = "ms-9",
            playSessionId = "ps-9",
            isDirectPlay = true,
            playMethod = JellyfinPlaybackMethod.DIRECT_PLAY,
            isHls = false,
        )

        viewModel.reportPlaybackStarted(config, info, positionMs = 1_500L, isPaused = false)
        val startedReq = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(startedReq)
        assertEquals("/Sessions/Playing", startedReq?.path)
        assertTrue(startedReq?.body?.readUtf8().orEmpty().contains("\"PositionTicks\":15000000"))

        viewModel.reportPlaybackProgress(config, info, positionMs = 12_000L, isPaused = true)
        val progressReq = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(progressReq)
        assertEquals("/Sessions/Playing/Progress", progressReq?.path)
        val progressBody = progressReq?.body?.readUtf8().orEmpty()
        assertTrue(progressBody.contains("\"PositionTicks\":120000000"))
        assertTrue(progressBody.contains("\"IsPaused\":true"))

        viewModel.reportPlaybackStopped(config, info, positionMs = 45_000L)
        val stoppedReq = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(stoppedReq)
        assertEquals("/Sessions/Playing/Stopped", stoppedReq?.path)
        assertTrue(stoppedReq?.body?.readUtf8().orEmpty().contains("\"PositionTicks\":450000000"))
    }

    @Test
    fun karaokeLyricsHelpers_useKaraFinTimeline_noIntroAndLongInterludeThreshold() {
        assertEquals(LyricsPresentationMode.EMPTY, resolveLyricsPresentationMode(emptyList()))
        assertEquals(
            LyricsPresentationMode.PLAIN,
            resolveLyricsPresentationMode(listOf(JellyfinLyricLine(startTicks = null, text = "Line 1"))),
        )

        val synced = listOf(
            JellyfinLyricLine(startTicks = 60_000_000L, text = "First line"),         // 6s
            JellyfinLyricLine(startTicks = 100_000_000L, text = "Second line"),       // 10s (4s gap)
            JellyfinLyricLine(startTicks = 140_000_000L, text = ""),                  // 14s blank spacer
            JellyfinLyricLine(startTicks = 300_000_000L, text = "Short gap line"),    // 30s (20s from 10s -> <= 25s, NO interlude)
            JellyfinLyricLine(startTicks = 600_000_000L, text = "After long break"),  // 60s (30s gap > 25s -> INTERLUDE)
        )
        assertEquals(LyricsPresentationMode.SYNCED, resolveLyricsPresentationMode(synced))

        val timeline = buildKaraokeTimeline(synced, trackDurationMs = 90_000L)
        assertNotNull(timeline)
        timeline!!

        // Blank spacer line is not rendered as a lyric row; its timestamp caps Second line endMs.
        assertEquals(4, timeline.lines.size)
        assertEquals(14_000L, timeline.lines[1].endMs)

        // Before first line: NO intro countdown dots (KaraFin keeps first line calmly centered)
        val intro = computeKaraokeLyricSweepState(synced, positionMs = 2_000L, trackDurationMs = 90_000L)
        assertEquals(0, intro.activeIndex)
        assertFalse(intro.showIntroCountdown)
        assertFalse(intro.showInterludeCountdown)

        // Short 20s gap (between 10s and 30s) must NOT trigger interlude dots (>25s required)
        val shortGap = computeKaraokeLyricSweepState(synced, positionMs = 20_000L, trackDurationMs = 90_000L)
        assertFalse(shortGap.showInterludeCountdown)

        // Long 30s gap (between 30s and 60s): 30s line inferred end is 34s, interlude runs 34s..59.5s
        assertEquals(1, timeline.interludes.size)
        val duringInterlude = computeKaraokeLyricSweepState(synced, positionMs = 46_000L, trackDurationMs = 90_000L)
        assertTrue(duringInterlude.showInterludeCountdown)
        assertTrue(duringInterlude.countdownFraction in 0.4f..0.6f)

        // Up/Down inside interlude steps to surrounding lines cleanly
        assertEquals(30_000L, timeline.previousLineStart(46_000L))
        assertEquals(60_000L, timeline.nextLineStart(46_000L))

        // Mid-line Up/Down & 500ms lead-in
        assertEquals(6_000L, timeline.previousLineStart(11_000L))
        assertEquals(30_000L, timeline.nextLineStart(11_000L))
        assertEquals(1, findActiveLyricLineIndex(synced, 11_000L))

        // Lyric timing offset adjustment matches KaraFin math (adjustedPos = pos - delayMs)
        assertEquals(750L, adjustLyricOffsetDelayMs(500L, 250L))
        assertEquals(9_500L, adjustLyricPositionMs(10_000L, 500L, durationMs = 90_000L))
        assertEquals(10_500L, adjustLyricPositionMs(10_000L, -500L, durationMs = 90_000L))

        // Unsynced plain lyrics keep ~10s intro/outro padding (capped at 1/6 on short tracks)
        assertEquals(0f, computePlainLyricsScrollFraction(5_000L, 240_000L), 0.001f)
        assertEquals(0.5f, computePlainLyricsScrollFraction(120_000L, 240_000L), 0.001f)
        assertEquals(1f, computePlainLyricsScrollFraction(232_000L, 240_000L), 0.001f)
        // Short 30s track caps padding to 5s -> active window [5s..25s]
        assertEquals(0f, computePlainLyricsScrollFraction(4_000L, 30_000L), 0.001f)
        assertEquals(0.5f, computePlainLyricsScrollFraction(15_000L, 30_000L), 0.001f)
        assertEquals(1f, computePlainLyricsScrollFraction(26_000L, 30_000L), 0.001f)
    }

    @Test
    fun karaokeTimeline_firstLineWithLongGapShowsInterludeImmediatelyWithoutGuessingDuration() {
        val lyrics = listOf(
            JellyfinLyricLine(startTicks = 20_000_000L, text = "私の帰る家は"),           // 00:02
            JellyfinLyricLine(startTicks = 290_000_000L, text = "あなたの声のする街角"),  // 00:29 (27s gap > 25s)
            JellyfinLyricLine(startTicks = 340_000_000L, text = "次の行"),               // 00:34 (5s gap)
        )
        val timeline = buildKaraokeTimeline(lyrics, trackDurationMs = 240_000L)
        assertNotNull(timeline)
        timeline!!

        assertEquals(2_001L, timeline.lines[0].endMs)
        assertEquals(1, timeline.interludes.size)
        assertEquals(2_001L, timeline.interludes[0].startMs)
        assertEquals(28_500L, timeline.interludes[0].endMs)

        val rightAfterFirstLine = computeKaraokeLyricSweepState(lyrics, positionMs = 2_500L, trackDurationMs = 240_000L)
        assertTrue(rightAfterFirstLine.showInterludeCountdown)
    }

    @Test
    fun formatAudioSpecBadge_andRepeatModeParsing_formatExpectedStrings() {
        val flacTrack = sampleAudioTrack(
            id = "t1",
            audioCodec = "flac",
            bitDepth = 24,
            sampleRate = 96_000,
        )
        val directPlayInfo = JellyfinVodPlaybackInfo(
            itemId = "t1",
            streamUrl = "http://example/stream",
            mediaSourceId = "ms",
            playSessionId = "ps",
            isDirectPlay = true,
            playMethod = JellyfinPlaybackMethod.DIRECT_PLAY,
            isHls = false,
            audioStreams = listOf(
                JellyfinAudioStreamInfo(
                    index = 0,
                    displayTitle = "FLAC",
                    codec = "flac",
                    bitDepth = 24,
                    sampleRate = 96_000,
                ),
            ),
        )
        assertEquals("DirectPlay · FLAC 24bit/96kHz", formatAudioSpecBadge(flacTrack, directPlayInfo))

        val transcodeInfo = directPlayInfo.copy(
            isDirectPlay = false,
            playMethod = JellyfinPlaybackMethod.TRANSCODE,
            audioStreams = listOf(
                JellyfinAudioStreamInfo(
                    index = 0,
                    displayTitle = "AAC",
                    codec = "aac",
                    bitRate = 320_000,
                ),
            ),
        )
        assertEquals("Transcode · AAC 320kbps", formatAudioSpecBadge(flacTrack, transcodeInfo))

        assertEquals(JellyfinAudioRepeatMode.OFF, JellyfinAudioRepeatMode.fromName("invalid"))
        assertEquals(JellyfinAudioRepeatMode.ALL, JellyfinAudioRepeatMode.fromName("all"))
        assertEquals(JellyfinAudioRepeatMode.ONE, JellyfinAudioRepeatMode.fromName("ONE"))
    }

    @Test
    fun resolveDefaultSidePanelTab_handlesLyricsEmptyLoadingAndManualOverride() {
        val nonBlankLyrics = listOf(JellyfinLyricLine(startTicks = 10_000_000L, text = "歌い出し"))
        val blankOnlyLyrics = listOf(JellyfinLyricLine(startTicks = 10_000_000L, text = "   "))

        // While loading without manual selection -> LYRICS
        assertEquals(
            AudioSidePanelTab.LYRICS,
            resolveDefaultSidePanelTab(
                isLyricsLoading = true,
                lyrics = emptyList(),
                userSelection = null,
            ),
        )
        assertEquals(
            AudioSidePanelTab.LYRICS,
            resolveDefaultSidePanelTab(
                isLyricsLoading = true,
                lyrics = nonBlankLyrics,
                userSelection = null,
            ),
        )

        // Finished loading with lyrics -> LYRICS
        assertEquals(
            AudioSidePanelTab.LYRICS,
            resolveDefaultSidePanelTab(
                isLyricsLoading = false,
                lyrics = nonBlankLyrics,
                userSelection = null,
            ),
        )

        // Finished loading without lyrics or blank-only lyrics -> QUEUE
        assertEquals(
            AudioSidePanelTab.QUEUE,
            resolveDefaultSidePanelTab(
                isLyricsLoading = false,
                lyrics = emptyList(),
                userSelection = null,
            ),
        )
        assertEquals(
            AudioSidePanelTab.QUEUE,
            resolveDefaultSidePanelTab(
                isLyricsLoading = false,
                lyrics = blankOnlyLyrics,
                userSelection = null,
            ),
        )

        // Manual user overrides always take precedence across loading / empty / non-empty
        assertEquals(
            AudioSidePanelTab.LYRICS,
            resolveDefaultSidePanelTab(
                isLyricsLoading = false,
                lyrics = emptyList(),
                userSelection = AudioSidePanelTab.LYRICS,
            ),
        )
        assertEquals(
            AudioSidePanelTab.LYRICS,
            resolveDefaultSidePanelTab(
                isLyricsLoading = true,
                lyrics = emptyList(),
                userSelection = AudioSidePanelTab.LYRICS,
            ),
        )
        assertEquals(
            AudioSidePanelTab.QUEUE,
            resolveDefaultSidePanelTab(
                isLyricsLoading = false,
                lyrics = nonBlankLyrics,
                userSelection = AudioSidePanelTab.QUEUE,
            ),
        )
    }

    private fun sampleAudioTrack(
        id: String,
        name: String = "Sample Track",
        albumId: String = "album-1",
        hasPrimaryImage: Boolean = true,
        isFavorite: Boolean = false,
        audioCodec: String? = "flac",
        bitDepth: Int? = 16,
        sampleRate: Int? = 44_100,
    ): JellyfinVodItem = JellyfinVodItem(
        id = id,
        name = name,
        type = JellyfinVodItem.TYPE_AUDIO,
        hasPrimaryImage = hasPrimaryImage,
        runTimeTicks = 240_000_000L * 10L,
        artists = listOf("Artist A"),
        albumId = albumId,
        albumName = "Album X",
        isFavorite = isFavorite,
        audioCodec = audioCodec,
        bitDepth = bitDepth,
        sampleRate = sampleRate,
    )
}
