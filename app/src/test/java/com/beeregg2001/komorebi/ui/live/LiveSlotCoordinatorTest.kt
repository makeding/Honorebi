@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.media.live.LiveChannelSessionCoordinator
import com.beeregg2001.komorebi.media.live.LiveChannelSessionToken
import com.beeregg2001.komorebi.media.live.LivePlaybackSlot
import com.beeregg2001.komorebi.media.live.LivePlaybackSlotController
import com.beeregg2001.komorebi.media.live.LiveSlotBackend
import com.beeregg2001.komorebi.media.live.LiveSlotBehavior
import com.beeregg2001.komorebi.media.live.LiveSlotCoordinator
import com.beeregg2001.komorebi.media.live.LiveSlotPlayerListener
import com.beeregg2001.komorebi.media.live.LiveSlotRuntimeHandle
import com.beeregg2001.komorebi.media.live.LiveSlotStrings
import com.beeregg2001.komorebi.media.live.LiveStreamEventConnection
import com.beeregg2001.komorebi.media.live.LiveSubtitleEngine

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import com.beeregg2001.komorebi.data.model.BackendConfig
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.media.subtitle.CaptionDecodeRouter
import com.beeregg2001.komorebi.media.playback.HdrToneMapping
import com.beeregg2001.komorebi.media.playback.HdrToneMappingRejectedException
import com.beeregg2001.komorebi.media.runtime.PlayerRuntimeState
import com.beeregg2001.komorebi.media.live.LivePlaybackSourceResolver
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionLanguage
import com.beeregg2001.komorebi.util.mmts.B60DataBroadcastingCallback
import com.beeregg2001.komorebi.util.mmts.B62SubtitleSample
import com.beeregg2001.komorebi.util.mmts.RawMmtsLayerController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LiveSlotCoordinatorTest {
    private val testStrings = LiveSlotStrings(
        sseConnecting = "Connecting",
        networkCheck = "Check network",
        streamPreparing = "Preparing",
        streamPreparingEllipsis = "Preparing...",
        autoRecoverySuffix = "retrying",
        autoRecovery = { msg, suffix -> "$msg ($suffix)" },
        networkRecovering = "Recovering",
        streamTimeout = "Timeout",
        streamDisconnected = "Disconnected",
        statusLoading = "Loading",
        tunerStartFailed = "Tuner failed",
        broadcastStopped = "Broadcast stopped",
        statusHttpError = { code -> "HTTP $code" },
        statusDisconnected = "Status disconnected",
        audioFocusDenied = "Audio focus denied",
    )

    private fun testChannel(id: String, displayId: String = id) = Channel(
        id = id,
        displayChannelId = displayId,
        name = "Ch $id",
        channelNumber = "011",
        type = "GR",
        isWatchable = true,
        isDisplay = true,
        programPresent = null,
        programFollowing = null,
    )

    private val defaultQuality = StreamQuality(label = "1080p", value = "1080p")

    private class FakeRuntimeHandle(
        override var playbackState: Int = Player.STATE_READY,
        override var isPlaying: Boolean = true,
        override var currentPosition: Long = 1_000L,
        override var bufferedPosition: Long = 2_000L,
        override var hasPlayerError: Boolean = false,
    ) : LiveSlotRuntimeHandle {
        override val exoPlayer: ExoPlayer? = null
        val mutableState = MutableStateFlow(PlayerRuntimeState(playbackState = playbackState, isPlaying = isPlaying))
        override val state: StateFlow<PlayerRuntimeState> = mutableState
        val listeners = mutableListOf<LiveSlotPlayerListener>()
        var playCalls = 0
        var pauseCalls = 0
        var stopCalls = 0
        var reprepareCalls = 0
        var lastVolume: Float? = null
        var released = false

        override fun play() { playCalls++ }
        override fun pause() { pauseCalls++ }
        override fun stop() { stopCalls++ }
        override fun reprepare(playWhenReady: Boolean) { reprepareCalls++ }
        override fun setVolume(volume: Float) { lastVolume = volume }
        override fun addListener(listener: LiveSlotPlayerListener) { listeners.add(listener) }
        override fun release() { released = true }
    }

    private class FakeSubtitleEngine : LiveSubtitleEngine {
        var appliedFontId: String? = null
        var resetCalls = 0
        var flushCalls = 0
        var languageId: Int? = null
        var closed = false
        var b24Result: CaptionDecodeRouter.DecodeResult? = null
        var b62Result: CaptionDecodeRouter.DecodeResult? = null

        override fun setFontId(fontId: String) { this.appliedFontId = fontId }
        override fun reset(languageId: Int) { resetCalls++; this.languageId = languageId }
        override fun flush() { flushCalls++ }
        override fun switchLanguage(languageId: Int) { this.languageId = languageId }
        override fun decodeB24(ptsMs: Long, data: ByteArray, captionsEnabled: Boolean) = b24Result
        override fun decodeB62(sample: B62SubtitleSample, captionsEnabled: Boolean) = b62Result
        override fun close() { closed = true }
    }

    private class FakeEventSourceFactory : EventSource.Factory {
        val sources = mutableListOf<FakeSource>()
        override fun newEventSource(request: Request, listener: EventSourceListener): EventSource {
            return FakeSource(request, listener).also { sources.add(it) }
        }

        class FakeSource(private val req: Request, val listener: EventSourceListener) : EventSource {
            var cancelled = false
            override fun request(): Request = req
            override fun cancel() { cancelled = true }
            fun emit(data: String) = listener.onEvent(this, null, null, data)
        }
    }

    private class FakeBackend(
        var hdrMode: String = HdrToneMapping.RENDER_MODE_ORIGINAL,
        var resolver: suspend (Channel, StreamSource, Boolean, StreamQuality, Int) -> LivePlaybackSourceResolver.Request = { ch, src, edcb, q, _ ->
            LivePlaybackSourceResolver.Request(
                url = "http://localhost/${ch.id}",
                source = src,
                isEdcbDirect = edcb,
                quality = q,
                config = BackendConfig.KonomiTv("127.0.0.1", "7000"),
            )
        },
    ) : LiveSlotBackend {
        val resolvedChannels = mutableListOf<String>()
        val createdRuntimes = mutableListOf<FakeRuntimeHandle>()
        val eventFactory = FakeEventSourceFactory()
        var lastOnEvent: ((String) -> Unit)? = null
        var lastOnExhausted: ((Throwable?, Int?) -> Unit)? = null
        var lastSubtitleCb: ((Long, ByteArray) -> Unit)? = null
        var lastB62Cb: ((B62SubtitleSample) -> Unit)? = null

        override suspend fun resolve(
            channel: Channel,
            source: StreamSource,
            isEdcbDirect: Boolean,
            quality: StreamQuality,
            streamNumber: Int,
        ): LivePlaybackSourceResolver.Request {
            resolvedChannels.add(channel.id)
            return resolver(channel, source, isEdcbDirect, quality, streamNumber)
        }

        override suspend fun loadPlaybackPreferences(): Pair<String, String> = "AUTO" to hdrMode

        override fun createRuntime(
            channel: Channel,
            source: StreamSource,
            audioOutputMode: String,
            hdrRenderMode: String,
            isSessionCurrent: () -> Boolean,
        ): LiveSlotRuntimeHandle = FakeRuntimeHandle().also { createdRuntimes.add(it) }

        override fun installRuntime(run: LivePlaybackSlotController.Run, handle: LiveSlotRuntimeHandle): Boolean =
            run.isCurrent() && !run.isRecovering()

        override fun startPlayback(
            handle: LiveSlotRuntimeHandle,
            request: LivePlaybackSourceResolver.Request,
            onSubtitleDataReceived: (Long, ByteArray) -> Unit,
            onB62SubtitleDataReceived: (B62SubtitleSample) -> Unit,
            dataBroadcastingCallback: B60DataBroadcastingCallback?,
            rawMmtsLayerController: RawMmtsLayerController?,
            acceptsCurrentSession: () -> Boolean,
        ) {
            lastSubtitleCb = onSubtitleDataReceived
            lastB62Cb = onB62SubtitleDataReceived
        }

        override fun createEventSource(
            channelId: String,
            quality: String,
            config: BackendConfig.KonomiTv,
            label: String,
            scope: CoroutineScope,
            isCurrent: () -> Boolean,
            onEvent: (String) -> Unit,
            onExhausted: (Throwable?, Int?) -> Unit,
            log: (String) -> Unit,
        ): LiveStreamEventConnection {
            lastOnEvent = onEvent
            lastOnExhausted = onExhausted
            return LiveStreamEventConnection(
                factory = eventFactory,
                request = Request.Builder().url("http://localhost/events/$channelId").build(),
                scope = scope,
                isCurrent = isCurrent,
                onEvent = onEvent,
                onExhausted = onExhausted,
                log = log,
            )
        }
    }

    private fun createCoordinator(
        scope: CoroutineScope,
        sessions: LiveChannelSessionCoordinator = LiveChannelSessionCoordinator(),
        backend: FakeBackend = FakeBackend(),
        subtitleEngine: FakeSubtitleEngine = FakeSubtitleEngine(),
        slot: LivePlaybackSlot = LivePlaybackSlot.MAIN,
        label: String = if (slot == LivePlaybackSlot.MAIN) "main" else "dual",
        debounceSwitchMs: Long = 0L,
        preResolveDelayMs: Long = 0L,
        isNetworkAvailable: () -> Boolean = { true },
        isChannelAllowed: (Channel) -> Boolean = { true },
        isSubtitleEnabled: () -> Boolean = { true },
        onBeforeStop: () -> Unit = {},
        onStopPollingIfIdle: () -> Unit = {},
        onHdrRejected: (LiveChannelSessionToken, LiveSlotCoordinator) -> Unit = { _, _ -> },
        delayFn: suspend (Long) -> Unit = { },
        slotController: LivePlaybackSlotController = LivePlaybackSlotController(label),
    ) = LiveSlotCoordinator(
        behavior = LiveSlotBehavior(
            slot = slot,
            label = label,
            debounceSwitchMs = debounceSwitchMs,
            preResolveDelayMs = preResolveDelayMs,
            onBeforeStop = onBeforeStop,
            onStopPollingIfIdle = onStopPollingIfIdle,
            onHdrToneMappingRejected = onHdrRejected,
        ),
        scope = scope,
        channelSessions = sessions,
        backend = backend,
        subtitleEngine = subtitleEngine,
        rawMmtsLayerController = null,
        strings = testStrings,
        isNetworkAvailable = isNetworkAvailable,
        isChannelAllowed = isChannelAllowed,
        isSubtitleEnabled = isSubtitleEnabled,
        currentSubtitleLanguageId = { 1 },
        isAudioFocusPlaybackAllowed = { true },
        analyzeError = { error -> "${error.message}\n[${error.errorCodeName}]" },
        isCapabilityError = { error ->
            error.errorCodeName.contains("DECOD") ||
                error.message?.contains("codec capabilities", ignoreCase = true) == true
        },
        isHdrRejection = { HdrToneMapping.rejectionCause(it) != null },
        ioDispatcher = Dispatchers.Unconfined,
        mainDispatcher = Dispatchers.Unconfined,
        defaultDispatcher = Dispatchers.Unconfined,
        mainImmediateDispatcher = Dispatchers.Unconfined,
        delayFn = delayFn,
        slotController = slotController,
    )

    @Test
    fun channelSwitchDebounceCancelsSupersededRequestAndPreservesOnlyFinalCommit() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val backend = FakeBackend()
        val debounceGate = CompletableDeferred<Unit>()
        val committed = mutableListOf<String>()
        val coordinator = createCoordinator(
            scope = scope,
            backend = backend,
            debounceSwitchMs = 100L,
            delayFn = { ms -> if (ms == 100L) debounceGate.await() },
        )
        try {
            // Start initial channel (no debounce because currentChannel == null).
            coordinator.play(testChannel("gr1"), StreamSource.KONOMITV, false, defaultQuality) {
                committed.add(it.id)
            }
            assertEquals(listOf("gr1"), committed)
            assertEquals(listOf("gr1"), backend.resolvedChannels)
            assertTrue(coordinator.hasActiveRuntime())

            // Rapid switch: gr2 -> gr3 while debounce gate is held.
            coordinator.play(testChannel("gr2"), StreamSource.KONOMITV, false, defaultQuality) {
                committed.add(it.id)
            }
            // Existing playback is preserved during debounce!
            assertTrue(coordinator.hasActiveRuntime())
            coordinator.play(testChannel("gr3"), StreamSource.KONOMITV, false, defaultQuality) {
                committed.add(it.id)
            }
            debounceGate.complete(Unit)

            assertEquals(listOf("gr1", "gr3"), committed)
            assertEquals(listOf("gr1", "gr3"), backend.resolvedChannels)
            assertEquals("gr3", coordinator.currentChannel?.id)
        } finally {
            coordinator.stop("test")
            coordinator.close()
            scope.cancel()
        }
    }

    @Test
    fun channelSwitchImmediatelyMutesAndPausesOutgoingPlayerBeforeDebounceCompletes() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val backend = FakeBackend()
        val debounceGate = CompletableDeferred<Unit>()
        val coordinator = createCoordinator(
            scope = scope,
            backend = backend,
            debounceSwitchMs = 100L,
            delayFn = { ms -> if (ms == 100L) debounceGate.await() },
        )
        try {
            coordinator.play(testChannel("gr1"), StreamSource.KONOMITV, false, defaultQuality)
            val outgoing = backend.createdRuntimes.single()
            assertNull(outgoing.lastVolume)
            assertEquals(0, outgoing.pauseCalls)

            // Initiate switch while debounce gate holds resolve.
            coordinator.play(testChannel("gr2"), StreamSource.KONOMITV, false, defaultQuality)
            assertEquals(0f, outgoing.lastVolume)
            assertTrue(outgoing.pauseCalls >= 1)
            assertTrue(coordinator.hasActiveRuntime())

            debounceGate.complete(Unit)
            assertTrue(outgoing.stopCalls >= 1)
            assertEquals("gr2", coordinator.currentChannel?.id)
        } finally {
            coordinator.stop("test")
            coordinator.close()
            scope.cancel()
        }
    }

    @Test
    fun networkDropParksWithoutSpendingRetryBudgetAndRegainRetriesOnce() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val backend = FakeBackend()
        var networkOnline = true
        val slotController = LivePlaybackSlotController("main")
        val coordinator = createCoordinator(
            scope = scope,
            backend = backend,
            isNetworkAvailable = { networkOnline },
            slotController = slotController,
        )
        try {
            coordinator.play(testChannel("gr1"), StreamSource.KONOMITV, false, defaultQuality)
            val token = requireNotNull(coordinator.sessionToken.value)
            val run = slotController.begin()
            // Re-play so run matches current? Instead trigger error via runtime listener!
            coordinator.play(testChannel("gr1"), StreamSource.KONOMITV, false, defaultQuality)
            val runtime = backend.createdRuntimes.last()
            networkOnline = false
            coordinator.onDeviceNetworkChanged(false)

            runtime.listeners.single().onPlayerError(
                PlaybackException("lost", IOException("down"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED),
            )

            assertEquals("Offline", coordinator.sseStatus.value)
            assertEquals(testStrings.networkCheck, coordinator.sseDetail.value)
            assertNull(coordinator.playerError.value)
            assertEquals(0, coordinator.currentAutoRetryCount)
            assertFalse(coordinator.hasActiveRuntime())

            // Regain network -> replays saved intent once!
            val resolvesBefore = backend.resolvedChannels.size
            networkOnline = true
            coordinator.onDeviceNetworkChanged(true)
            assertEquals(resolvesBefore + 1, backend.resolvedChannels.size)
            assertEquals("gr1", backend.resolvedChannels.last())
            assertTrue(coordinator.hasActiveRuntime())

            // Duplicate true edge must NOT replay again.
            coordinator.onDeviceNetworkChanged(true)
            assertEquals(resolvesBefore + 1, backend.resolvedChannels.size)
        } finally {
            coordinator.stop("test")
            coordinator.close()
            scope.cancel()
        }
    }

    @Test
    fun edcbTranscode404RetriesReprepareUpToFiveTimesBeforeNormalRecovery() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val backend = FakeBackend()
        val delays = mutableListOf<Long>()
        val coordinator = createCoordinator(
            scope = scope,
            backend = backend,
            delayFn = { delays.add(it) },
        )
        try {
            coordinator.play(testChannel("edcb1"), StreamSource.EDCB, isEdcbDirect = false, quality = defaultQuality)
            val runtime = backend.createdRuntimes.last()
            val error404 = PlaybackException(
                "404",
                HttpDataSource.InvalidResponseCodeException(
                    404,
                    "Not Found",
                    null,
                    emptyMap(),
                    DataSpec.Builder().setUri("http://localhost/hls").build(),
                    ByteArray(0),
                ),
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            )

            repeat(5) { attempt ->
                runtime.listeners.single().onPlayerError(error404)
                assertEquals(attempt + 1, coordinator.currentAutoRetryCount)
                assertEquals(attempt + 1, runtime.reprepareCalls)
                assertNull(coordinator.playerError.value)
                assertEquals(testStrings.streamPreparing, coordinator.sseDetail.value)
            }
            assertEquals(List(5) { LiveSlotCoordinator.EDCB_404_RETRY_DELAY_MS }, delays)

            // 6th failure now exceeds EDCB 404 budget and autoRetryCount >= MAX_AUTO_RETRY -> terminal error!
            runtime.listeners.single().onPlayerError(error404)
            assertEquals("Error", coordinator.sseStatus.value)
            assertNotNull(coordinator.playerError.value)
            assertFalse(coordinator.hasActiveRuntime())
        } finally {
            coordinator.stop("test")
            coordinator.close()
            scope.cancel()
        }
    }

    @Test
    fun terminalErrorAfterMaxAutoRetriesSetsErrorAndCapabilityFlag() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val backend = FakeBackend()
        val coordinator = createCoordinator(scope = scope, backend = backend)
        try {
            coordinator.play(testChannel("gr1"), StreamSource.KONOMITV, false, defaultQuality)
            val capError = PlaybackException(
                "decoder exceeded codec capabilities",
                null,
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            )

            // Retry 1
            backend.createdRuntimes.last().listeners.single().onPlayerError(capError)
            assertEquals(1, coordinator.currentAutoRetryCount)
            assertNull(coordinator.playerError.value)

            // Retry 2
            backend.createdRuntimes.last().listeners.single().onPlayerError(capError)
            assertEquals(2, coordinator.currentAutoRetryCount)
            assertNull(coordinator.playerError.value)

            // 3rd failure -> terminal
            backend.createdRuntimes.last().listeners.single().onPlayerError(capError)
            assertEquals("Error", coordinator.sseStatus.value)
            assertNotNull(coordinator.playerError.value)
            assertTrue(coordinator.playerErrorIsCapabilityRelated.value)
            assertFalse(coordinator.hasActiveRuntime())
        } finally {
            coordinator.stop("test")
            coordinator.close()
            scope.cancel()
        }
    }

    @Test
    fun transientKonomiUnrecognizedErrorRetriesIndefinitelyWithExponentialBackoff() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val backend = FakeBackend()
        val delays = mutableListOf<Long>()
        val coordinator = createCoordinator(
            scope = scope,
            backend = backend,
            delayFn = { delays.add(it) },
        )
        try {
            coordinator.play(testChannel("gr1"), StreamSource.KONOMITV, false, defaultQuality)
            val transient = PlaybackException(
                "E-01M temporary tuner failure",
                IOException("E-01M"),
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            )

            repeat(4) {
                backend.createdRuntimes.last().listeners.single().onPlayerError(transient)
                assertNull(coordinator.playerError.value)
                assertEquals(it + 1, coordinator.currentAutoRetryCount)
            }
            assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L), delays)
        } finally {
            coordinator.stop("test")
            coordinator.close()
            scope.cancel()
        }
    }

    @Test
    fun hdrToneMappingRejectionIsSlotScopedAndDualSlotRemainsIsolated() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val sessions = LiveChannelSessionCoordinator()
        val mainBackend = FakeBackend(hdrMode = HdrToneMapping.RENDER_MODE_SDR)
        val dualBackend = FakeBackend(hdrMode = HdrToneMapping.RENDER_MODE_SDR)
        val rejectedSlots = mutableListOf<LivePlaybackSlot>()
        val main = createCoordinator(
            scope = scope,
            sessions = sessions,
            backend = mainBackend,
            slot = LivePlaybackSlot.MAIN,
            onHdrRejected = { _, coord -> rejectedSlots.add(coord.slot) },
        )
        val dual = createCoordinator(
            scope = scope,
            sessions = sessions,
            backend = dualBackend,
            slot = LivePlaybackSlot.DUAL,
            onHdrRejected = { _, coord -> rejectedSlots.add(coord.slot) },
        )
        try {
            main.play(testChannel("bs4k1"), StreamSource.KONOMITV, false, defaultQuality)
            dual.play(testChannel("gr2"), StreamSource.KONOMITV, false, defaultQuality)
            assertTrue(main.wasStartedWithHdrToneMapping())
            assertTrue(dual.wasStartedWithHdrToneMapping())

            val hdrError = PlaybackException(
                "HDR rejected",
                HdrToneMappingRejectedException("LUT unsupported"),
                PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED,
            )
            mainBackend.createdRuntimes.last().listeners.single().onPlayerError(hdrError)

            assertEquals(listOf(LivePlaybackSlot.MAIN), rejectedSlots)
            // Dual must remain completely undisturbed.
            assertTrue(dual.hasActiveRuntime())
            assertEquals("gr2", dual.currentChannel?.id)
            assertFalse(dualBackend.createdRuntimes.last().released)

            // Stopping main must not stop dual.
            main.stop("user_exit_main")
            assertFalse(main.hasActiveRuntime())
            assertTrue(dual.hasActiveRuntime())
        } finally {
            main.stop("test")
            dual.stop("test")
            main.close()
            dual.close()
            scope.cancel()
        }
    }

    @Test
    fun sseServerRestartAndOfflineTransitionsWorkCorrectly() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val backend = FakeBackend()
        val coordinator = createCoordinator(scope = scope, backend = backend)
        try {
            coordinator.play(testChannel("gr1"), StreamSource.KONOMITV, false, defaultQuality)
            val source = backend.eventFactory.sources.last()
            val resolvesAfterStart = backend.resolvedChannels.size

            source.emit("""{"status":"ONAir","detail":"OnAirです"}""")
            assertEquals("ONAir", coordinator.sseStatus.value)
            assertEquals("", coordinator.sseDetail.value)

            // Transition to Standby pauses runtime.
            val runtime = backend.createdRuntimes.last()
            source.emit("""{"status":"Standby","detail":"Waiting"}""")
            assertEquals(1, runtime.pauseCalls)

            // Server Restart reopens stream automatically.
            source.emit("""{"status":"Restart","detail":"Restarting"}""")
            assertEquals(resolvesAfterStart + 1, backend.resolvedChannels.size)
        } finally {
            coordinator.stop("test")
            coordinator.close()
            scope.cancel()
        }
    }

    @Test
    fun b62SubtitleDecodingHonorsSessionFenceAndStopClearsLanguages() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val backend = FakeBackend()
        val subtitleEngine = FakeSubtitleEngine()
        val coordinator = createCoordinator(
            scope = scope,
            backend = backend,
            subtitleEngine = subtitleEngine,
        )
        try {
            val lang = NativeCaptionLanguage(id = 1, iso6392Code = "jpn")
            val cue = NativeCaptionCue(
                ptsMs = 1_000L,
                durationMs = 0L,
                clearScreen = false,
                planeWidth = 960,
                planeHeight = 540,
                images = emptyList(),
                type = NativeCaptionCue.TYPE_CAPTION,
            )
            subtitleEngine.b62Result = CaptionDecodeRouter.DecodeResult(
                type = NativeCaptionCue.TYPE_CAPTION,
                render = true,
                cues = listOf(cue),
                languages = listOf(lang),
            )

            coordinator.play(testChannel("gr1"), StreamSource.KONOMITV, false, defaultQuality)
            val staleToken = requireNotNull(coordinator.sessionToken.value)
            val sample = B62SubtitleSample(
                timeUs = 1_000_000L,
                data = byteArrayOf(1, 2, 3),
                type = NativeCaptionCue.TYPE_CAPTION,
                operationMode = 0,
                timingMode = 0,
                referenceStartTimeUs = null,
                mpuSequenceNumber = null,
                resources = emptyList(),
                discontinuity = false,
            )
            coordinator.enqueueB62Subtitle(staleToken, sample)
            assertEquals(listOf(lang), coordinator.subtitleLanguages.value)

            // Stop resets decoder, clears languages.
            coordinator.stopSafely("switch", endSession = true)
            assertTrue(coordinator.subtitleLanguages.value.isEmpty())
            assertTrue(subtitleEngine.resetCalls >= 1)

            // Enqueuing for stale token after stop must be ignored.
            coordinator.enqueueB62Subtitle(staleToken, sample)
            assertTrue(coordinator.subtitleLanguages.value.isEmpty())
        } finally {
            coordinator.stop("test")
            coordinator.close()
            scope.cancel()
        }
    }

    @Test
    fun observePlaybackHealthResetsAutoRetryCountAfterSustainedProgress() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val backend = FakeBackend()
        val coordinator = createCoordinator(scope = scope, backend = backend)
        try {
            coordinator.play(testChannel("gr1"), StreamSource.KONOMITV, false, defaultQuality)
            val err = PlaybackException("glitch", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
            backend.createdRuntimes.last().listeners.single().onPlayerError(err)
            assertEquals(1, coordinator.currentAutoRetryCount)

            val runtime = backend.createdRuntimes.last()
            var now = 0L
            var pos = 1_000L
            repeat(12) {
                runtime.currentPosition = pos
                coordinator.observePlaybackHealth(now)
                now += 1_000L
                pos += 1_000L
            }
            assertEquals(0, coordinator.currentAutoRetryCount)
        } finally {
            coordinator.stop("test")
            coordinator.close()
            scope.cancel()
        }
    }
}
