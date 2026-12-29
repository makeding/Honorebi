@file:OptIn(UnstableApi::class)

package com.beeregg2001.komorebi.ui.live

import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.metadata.id3.PrivFrame
import com.beeregg2001.komorebi.data.model.BackendConfig
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.LivePlayerConstants
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.data.repository.LiveStreamSessionLease
import com.beeregg2001.komorebi.ui.player.CaptionDecodeRouter
import com.beeregg2001.komorebi.ui.player.CaptionGenerationFence
import com.beeregg2001.komorebi.media.playback.HdrToneMapping
import com.beeregg2001.komorebi.ui.player.PlayerRuntime
import com.beeregg2001.komorebi.ui.player.PlayerRuntimeState
import com.beeregg2001.komorebi.ui.player.live.LivePlaybackSourceResolver
import com.beeregg2001.komorebi.ui.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.ui.subtitle.NativeCaptionDecoder
import com.beeregg2001.komorebi.ui.subtitle.NativeCaptionLanguage
import com.beeregg2001.komorebi.util.mmts.B60DataBroadcastingCallback
import com.beeregg2001.komorebi.util.mmts.B62SubtitleSample
import com.beeregg2001.komorebi.util.mmts.RawMmtsLayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel as CoroutineChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.sse.EventSource
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

internal data class SessionB62SubtitleSample(
    val token: LiveChannelSessionToken,
    val generation: Long,
    val sample: B62SubtitleSample,
)

internal class LiveStreamStatusException(
    message: String,
    cause: Throwable?,
    val httpStatus: Int?,
) : IOException(message, cause)

internal data class LiveSlotIntent(
    val channel: Channel,
    val source: StreamSource,
    val isEdcbDirect: Boolean,
    val quality: StreamQuality,
)

internal data class LiveNetworkRecoveryRequest(
    val token: LiveChannelSessionToken,
    val run: LivePlaybackSlotController.Run,
)

internal data class LiveSlotStrings(
    val sseConnecting: String,
    val networkCheck: String,
    val streamPreparing: String,
    val streamPreparingEllipsis: String,
    val autoRecoverySuffix: String,
    val autoRecovery: (errorMsg: String, suffix: String) -> String,
    val networkRecovering: String,
    val streamTimeout: String,
    val streamDisconnected: String,
    val statusLoading: String,
    val tunerStartFailed: String,
    val broadcastStopped: String,
    val statusHttpError: (Int) -> String,
    val statusDisconnected: String,
    val audioFocusDenied: String,
)

/** Abstraction over B24/B62 caption & superimpose decoders for JVM testability. */
internal interface LiveSubtitleEngine {
    fun setFontId(fontId: String)
    fun reset(languageId: Int)
    fun flush()
    fun switchLanguage(languageId: Int)
    fun decodeB24(ptsMs: Long, data: ByteArray, captionsEnabled: Boolean): CaptionDecodeRouter.DecodeResult?
    fun decodeB62(sample: B62SubtitleSample, captionsEnabled: Boolean): CaptionDecodeRouter.DecodeResult?
    fun close()
}

internal class NativeLiveSubtitleEngine(
    private val captionDecoder: NativeCaptionDecoder,
    private val superimposeDecoder: NativeCaptionDecoder,
) : LiveSubtitleEngine {
    override fun setFontId(fontId: String) {
        captionDecoder.setFontId(fontId)
        superimposeDecoder.setFontId(fontId)
    }

    override fun reset(languageId: Int) {
        captionDecoder.reset(languageId)
        superimposeDecoder.reset()
    }

    override fun flush() {
        captionDecoder.flush()
    }

    override fun switchLanguage(languageId: Int) {
        captionDecoder.switchLanguage(languageId)
    }

    override fun decodeB24(
        ptsMs: Long,
        data: ByteArray,
        captionsEnabled: Boolean,
    ): CaptionDecodeRouter.DecodeResult? = CaptionDecodeRouter.decodeB24(
        privateData = data,
        captionsEnabled = captionsEnabled,
        captionDecoder = captionDecoder,
        superimposeDecoder = superimposeDecoder,
        ptsMs = ptsMs,
    )

    override fun decodeB62(
        sample: B62SubtitleSample,
        captionsEnabled: Boolean,
    ): CaptionDecodeRouter.DecodeResult? = CaptionDecodeRouter.decodeB62(
        sample = sample,
        captionDecoder = captionDecoder,
        superimposeDecoder = superimposeDecoder,
        captionsEnabled = captionsEnabled,
    )

    override fun close() {
        captionDecoder.close()
        superimposeDecoder.close()
    }
}

internal interface LiveSlotPlayerListener {
    fun onPlayerError(error: PlaybackException)
    fun onPlaybackStateChanged(playbackState: Int)
    fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int)
    fun onIsPlayingChanged(isPlaying: Boolean)
    fun onSubtitleMetadata(ptsMs: Long, privateData: ByteArray)
}

/** Thin wrapper over [PlayerRuntime] so slot state transitions can be tested on the JVM. */
internal interface LiveSlotRuntimeHandle {
    val exoPlayer: ExoPlayer?
    val state: StateFlow<PlayerRuntimeState>
    val playbackState: Int
    val isPlaying: Boolean
    val currentPosition: Long
    val bufferedPosition: Long
    val hasPlayerError: Boolean
    fun play()
    fun pause()
    fun stop()
    fun reprepare(playWhenReady: Boolean)
    fun setVolume(volume: Float)
    fun addListener(listener: LiveSlotPlayerListener)
    fun release()
}

internal class ExoLiveSlotRuntimeHandle(
    val runtime: PlayerRuntime,
    private val source: StreamSource,
    private val isSessionCurrent: () -> Boolean,
) : LiveSlotRuntimeHandle {
    override val exoPlayer: ExoPlayer get() = runtime.player
    override val state: StateFlow<PlayerRuntimeState> get() = runtime.state
    override val playbackState: Int get() = runtime.player.playbackState
    override val isPlaying: Boolean get() = runtime.player.isPlaying
    override val currentPosition: Long get() = runtime.player.currentPosition
    override val bufferedPosition: Long get() = runtime.player.bufferedPosition
    override val hasPlayerError: Boolean get() = runtime.player.playerError != null

    override fun play() = runtime.play()
    override fun pause() = runtime.pause()
    override fun stop() = runtime.stop()
    override fun reprepare(playWhenReady: Boolean) = runtime.reprepare(playWhenReady)
    override fun setVolume(volume: Float) {
        runtime.player.volume = volume
    }

    override fun addListener(listener: LiveSlotPlayerListener) {
        runtime.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) = listener.onPlayerError(error)
            override fun onPlaybackStateChanged(playbackState: Int) = listener.onPlaybackStateChanged(playbackState)
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
                listener.onPlayWhenReadyChanged(playWhenReady, reason)
            override fun onIsPlayingChanged(isPlaying: Boolean) = listener.onIsPlayingChanged(isPlaying)
            override fun onMetadata(metadata: Metadata) {
                if (source != StreamSource.KONOMITV || !isSessionCurrent()) return
                for (index in 0 until metadata.length()) {
                    val entry = metadata.get(index)
                    if (entry is PrivFrame &&
                        (entry.owner.contains("aribb24", true) || entry.owner.contains("B24", true))
                    ) {
                        listener.onSubtitleMetadata(
                            runtime.player.currentPosition + LivePlayerConstants.SUBTITLE_SYNC_OFFSET_MS,
                            entry.privateData,
                        )
                    }
                }
            }
        })
    }

    override fun release() = runtime.release()
}

internal interface LiveSlotBackend {
    suspend fun resolve(
        channel: Channel,
        source: StreamSource,
        isEdcbDirect: Boolean,
        quality: StreamQuality,
        streamNumber: Int,
    ): LivePlaybackSourceResolver.Request

    suspend fun loadPlaybackPreferences(): Pair<String, String> // audioOutputMode to hdrRenderMode

    fun createRuntime(
        channel: Channel,
        source: StreamSource,
        audioOutputMode: String,
        hdrRenderMode: String,
        isSessionCurrent: () -> Boolean,
    ): LiveSlotRuntimeHandle

    fun installRuntime(
        run: LivePlaybackSlotController.Run,
        handle: LiveSlotRuntimeHandle,
    ): Boolean

    fun startPlayback(
        handle: LiveSlotRuntimeHandle,
        request: LivePlaybackSourceResolver.Request,
        onSubtitleDataReceived: (Long, ByteArray) -> Unit,
        onB62SubtitleDataReceived: (B62SubtitleSample) -> Unit,
        dataBroadcastingCallback: B60DataBroadcastingCallback?,
        rawMmtsLayerController: RawMmtsLayerController?,
        acceptsCurrentSession: () -> Boolean,
    )

    fun createEventSource(
        channelId: String,
        quality: String,
        config: BackendConfig.KonomiTv,
        label: String,
        scope: CoroutineScope,
        isCurrent: () -> Boolean,
        onEvent: (String) -> Unit,
        onExhausted: (Throwable?, Int?) -> Unit,
        log: (String) -> Unit,
    ): LiveStreamEventConnection
}

internal data class LiveSlotBehavior(
    val slot: LivePlaybackSlot,
    val label: String,
    val debounceSwitchMs: Long = 0L,
    val preResolveDelayMs: Long = 0L,
    val enableDataBroadcasting: Boolean = false,
    val enableJikkyo: Boolean = false,
    val onBeforeStop: () -> Unit = {},
    val onAfterStop: () -> Unit = {},
    val onChannelRequested: (Channel, LiveChannelSessionToken, preserveExistingPlayback: Boolean) -> Unit = { _, _, _ -> },
    val onChannelChanged: (Channel) -> Unit = {},
    val onPlaybackPausedOrStopped: () -> Unit = {},
    val onPlaybackStarted: (Channel, StreamSource, LiveChannelSessionToken) -> Unit = { _, _, _ -> },
    val onEnsurePolling: () -> Unit = {},
    val onStopPollingIfIdle: () -> Unit = {},
    val onSessionEnded: () -> Unit = {},
    val onHdrToneMappingRejected: (LiveChannelSessionToken, LiveSlotCoordinator) -> Unit = { _, _ -> },
    val dataBroadcastingCallbackFactory: ((LiveChannelSessionToken) -> B60DataBroadcastingCallback)? = null,
)

/**
 * Single reusable playback coordinator for one live slot (instantiated once for MAIN and once
 * for DUAL). Owns generation fencing, debounce, safe stop, network parking/recovery, server-
 * restart reopen, error classification & retry backoff, SSE binding, and B24/B62 caption decoding.
 */
internal class LiveSlotCoordinator(
    private val behavior: LiveSlotBehavior,
    private val scope: CoroutineScope,
    private val channelSessions: LiveChannelSessionCoordinator,
    private val backend: LiveSlotBackend,
    private val subtitleEngine: LiveSubtitleEngine,
    private val rawMmtsLayerController: RawMmtsLayerController? = null,
    private val strings: LiveSlotStrings,
    private val isNetworkAvailable: () -> Boolean,
    private val isChannelAllowed: (Channel) -> Boolean,
    private val isSubtitleEnabled: () -> Boolean,
    private val currentSubtitleLanguageId: () -> Int,
    private val isAudioFocusPlaybackAllowed: () -> Boolean,
    private val analyzeError: (PlaybackException) -> String,
    private val isCapabilityError: (PlaybackException) -> Boolean,
    private val isHdrRejection: (PlaybackException) -> Boolean = { HdrToneMapping.rejectionCause(it) != null },
    private val logInfo: (String) -> Unit = {},
    private val logWarn: (String, Throwable?) -> Unit = { _, _ -> },
    private val logError: (String, Throwable?) -> Unit = { _, _ -> },
    private val logDebug: (String) -> Unit = {},
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val mainImmediateDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
    private val slotController: LivePlaybackSlotController = LivePlaybackSlotController(behavior.label) { logInfo(it) },
) {
    val slot: LivePlaybackSlot get() = behavior.slot
    val label: String get() = behavior.label

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    private val _runtimeState = MutableStateFlow(PlayerRuntimeState())
    val runtimeState: StateFlow<PlayerRuntimeState> = _runtimeState.asStateFlow()

    private val _sessionToken = MutableStateFlow<LiveChannelSessionToken?>(null)
    val sessionToken: StateFlow<LiveChannelSessionToken?> = _sessionToken.asStateFlow()

    private val _playerError = MutableStateFlow<String?>(null)
    val playerError: StateFlow<String?> = _playerError.asStateFlow()

    private val _playerErrorIsCapabilityRelated = MutableStateFlow(false)
    val playerErrorIsCapabilityRelated: StateFlow<Boolean> =
        _playerErrorIsCapabilityRelated.asStateFlow()

    private val _sseStatus = MutableStateFlow("Standby")
    val sseStatus: StateFlow<String> = _sseStatus.asStateFlow()

    private val _sseDetail = MutableStateFlow(strings.sseConnecting)
    val sseDetail: StateFlow<String> = _sseDetail.asStateFlow()

    private val _subtitleEvents = MutableSharedFlow<NativeCaptionCue>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val subtitleEvents: SharedFlow<NativeCaptionCue> = _subtitleEvents.asSharedFlow()

    private val _subtitleLanguages = MutableStateFlow<List<NativeCaptionLanguage>>(emptyList())
    val subtitleLanguages: StateFlow<List<NativeCaptionLanguage>> = _subtitleLanguages.asStateFlow()

    val rawMmtsQualities: StateFlow<List<StreamQuality>> =
        rawMmtsLayerController?.qualities ?: MutableStateFlow(emptyList())

    private val captionFence = CaptionGenerationFence { true }
    private val b62SubtitleSamples = CoroutineChannel<SessionB62SubtitleSample>(
        capacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val networkRecoveryGate = LiveNetworkRecoveryGate(isNetworkAvailable())
    private var networkRecoveryRequest: LiveNetworkRecoveryRequest? = null
    private val playbackMutex = Mutex()
    private val playbackHealth = LivePlaybackHealth()
    private val hdrToneMappingRecoveryRunning = AtomicBoolean(false)
    private val runtimeReleaseScope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private var pendingRuntimeReleaseJob: Job? = null

    private var runtimeStateJob: Job? = null
    private var subtitleConsumerJob: Job? = null
    private var activeRuntimeHandle: LiveSlotRuntimeHandle? = null

    private var _currentSource = StreamSource.KONOMITV
    val currentSource: StreamSource get() = _currentSource

    private var _isEdcbDirect = false
    val isEdcbDirect: Boolean get() = _isEdcbDirect

    private var _currentChannel: Channel? = null
    val currentChannel: Channel? get() = _currentChannel

    private var _currentQuality: StreamQuality? = null
    val currentQuality: StreamQuality? get() = _currentQuality

    private var autoRetryCount = 0
    private var intent: LiveSlotIntent? = null

    @Volatile
    private var requestedHdrRenderMode: String = HdrToneMapping.RENDER_MODE_ORIGINAL

    val currentAutoRetryCount: Int get() = autoRetryCount

    init {
        subtitleConsumerJob = scope.launch(defaultDispatcher) {
            for (sample in b62SubtitleSamples) {
                if (!channelSessions.isCurrent(sample.token) || !captionFence.accepts(sample.generation)) {
                    continue
                }
                decodeB62Subtitle(sample)
            }
        }
    }

    fun hasActiveRuntime(): Boolean = activeRuntimeHandle != null || slotController.currentRuntime() != null

    fun hasActiveLease(): Boolean = slotController.currentLease() != null

    fun currentRuntimeHandle(): LiveSlotRuntimeHandle? = activeRuntimeHandle

    fun currentExoPlayer(): ExoPlayer? = _player.value

    fun setVolume(volume: Float) {
        _player.value?.volume = volume
        activeRuntimeHandle?.setVolume(volume)
    }

    fun setSubtitleFont(fontId: String) {
        subtitleEngine.setFontId(fontId)
    }

    fun setSubtitlesEnabled(enabled: Boolean) {
        if (!enabled) subtitleEngine.flush()
    }

    fun setSubtitleLanguage(languageId: Int) {
        subtitleEngine.switchLanguage(languageId)
    }

    fun clearIntent() {
        intent = null
    }

    fun onAudioFocusChanged(allowed: Boolean) {
        val handle = activeRuntimeHandle ?: return
        if (!allowed) {
            handle.pause()
        } else if (_sseStatus.value == "ONAir" || slotController.currentLease() != null) {
            handle.play()
        }
    }

    fun observePlaybackHealth(nowElapsedMs: Long): Boolean {
        val handle = activeRuntimeHandle ?: return false
        val stable = playbackHealth.observe(nowElapsedMs, handle.isPlaying, handle.currentPosition)
        if (stable && autoRetryCount > 0) {
            logInfo("$label recovery stable token=${_sessionToken.value?.epoch} position=${handle.currentPosition}")
            autoRetryCount = 0
        }
        return stable
    }

    fun currentPlaybackSnapshot(): Triple<Boolean, Long, Long>? {
        val handle = activeRuntimeHandle ?: return null
        return Triple(handle.isPlaying, handle.currentPosition, handle.bufferedPosition)
    }

    fun sampleSignalMetadata(formatBufferSeconds: (Float) -> String): SignalMetadata? {
        val player = _player.value ?: return null
        return LiveSignalInfoSampler.sampleFromPlayer(player, formatBufferSeconds)
    }

    fun resetRetryState() {
        autoRetryCount = 0
        _playerError.value = null
        _playerErrorIsCapabilityRelated.value = false
    }

    fun retry() {
        val savedIntent = intent ?: return
        resetRetryState()
        play(savedIntent.channel, savedIntent.source, savedIntent.isEdcbDirect, savedIntent.quality)
    }

    fun beginHdrToneMappingRecovery(): Boolean =
        hdrToneMappingRecoveryRunning.compareAndSet(false, true)

    fun endHdrToneMappingRecovery() {
        hdrToneMappingRecoveryRunning.set(false)
    }

    fun wasStartedWithHdrToneMapping(): Boolean =
        requestedHdrRenderMode == HdrToneMapping.RENDER_MODE_SDR

    fun replayCurrent() {
        val target = intent ?: run {
            val ch = _currentChannel ?: return
            val q = _currentQuality ?: return
            LiveSlotIntent(ch, _currentSource, _isEdcbDirect, q)
        }
        play(target.channel, target.source, target.isEdcbDirect, target.quality, isAutoRetry = true)
    }

    fun buildRawMmtsLayerSelection(
        videoPacketId: Int?,
        mainAudio: Boolean,
    ): TrackSelectionParameters? {
        val player = _player.value ?: return null
        return rawMmtsLayerController?.buildLayerSelection(player, videoPacketId, mainAudio)
    }

    fun applyRawMmtsLayerSelection(quality: StreamQuality, parameters: TrackSelectionParameters) {
        val player = _player.value ?: return
        player.trackSelectionParameters = parameters
        rawMmtsLayerController?.setLayerMode(quality.videoPacketId, null)
        _currentQuality = quality
    }

    fun switchRawMmtsAudio(mainAudio: Boolean): Boolean {
        if (_currentQuality?.isRawMmts != true) return false
        val player = _player.value ?: return false
        val parameters = rawMmtsLayerController?.buildAudioSelection(player, mainAudio)
            ?: return false
        player.trackSelectionParameters = parameters
        return true
    }

    fun play(
        channel: Channel,
        source: StreamSource,
        isEdcbDirect: Boolean,
        quality: StreamQuality,
        isAutoRetry: Boolean = false,
        onPlaybackRequestCommitted: (Channel) -> Unit = {},
    ) {
        if (!isChannelAllowed(channel)) return
        if (channel.displayChannelId.isBlank() || channel.displayChannelId == "null") return
        val shouldDebounce =
            behavior.debounceSwitchMs > 0L && !isAutoRetry && _currentChannel != null && _currentChannel?.id != channel.id
        val preserveExistingPlayback = shouldDebounce && hasActiveRuntime()
        if (!isAutoRetry) intent = LiveSlotIntent(channel, source, isEdcbDirect, quality)
        val token = beginSession(channel.id)
        logInfo("$label request channel=${channel.id} source=$source quality=${quality.value} token=${token.epoch} retry=$isAutoRetry")
        if (!isAutoRetry) {
            autoRetryCount = 0
            networkRecoveryGate.onPlaybackStarted()
            networkRecoveryRequest = null
            _playerError.value = null
            _playerErrorIsCapabilityRelated.value = false
        }
        // Silence outgoing audio immediately on channel switch for crisp zapping feedback.
        muteAndPauseHandle(activeRuntimeHandle, stopStream = !preserveExistingPlayback)

        if (!preserveExistingPlayback) {
            behavior.onBeforeStop()
            behavior.onChannelChanged(channel)
            _currentChannel = channel
            _player.value = null
            clearRuntimeState()
            activeRuntimeHandle = null
        }
        behavior.onChannelRequested(channel, token, preserveExistingPlayback)

        playbackHealth.reset()
        val run = if (preserveExistingPlayback) {
            slotController.begin(releaseExistingPlayback = false)
        } else {
            val (nextRun, detachedRuntime) = slotController.beginDetachingRuntime()
            if (detachedRuntime != null) {
                scheduleDeferredRuntimeRelease(detachedRuntime)
            }
            nextRun
        }
        val job = scope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
            try {
                if (shouldDebounce) delayFn(behavior.debounceSwitchMs)
                if (!channelSessions.isCurrent(token)) return@launch
                if (!isAutoRetry) {
                    withContext(mainImmediateDispatcher) {
                        if (channelSessions.isCurrent(token)) onPlaybackRequestCommitted(channel)
                    }
                }
                playbackMutex.withLock {
                    withContext(mainDispatcher) {
                        if (!channelSessions.isCurrent(token)) return@withContext
                        stopSafely(
                            reason = if (shouldDebounce) "channel_switch" else "start_$label",
                            endSession = false,
                            releaseSlot = false,
                            deferRuntimeRelease = true,
                        )
                        behavior.onChannelChanged(channel)
                        _currentChannel = channel
                        _sseStatus.value = "Standby"
                        if (!isAutoRetry || !(_sseDetail.value.contains("自動復旧") || _sseDetail.value.endsWith(strings.autoRecoverySuffix))) {
                            _sseDetail.value = strings.streamPreparingEllipsis
                        }
                    }
                }
                if (behavior.preResolveDelayMs > 0L && !isAutoRetry) {
                    delayFn(behavior.preResolveDelayMs)
                }
                if (!channelSessions.isCurrent(token)) return@launch

                run.withCreatedResource(
                    create = {
                        backend.resolve(channel, source, isEdcbDirect, quality, slot.streamNumber)
                    },
                    leaseOf = { it.upstreamSession },
                ) { resolvedRequest, commitLease ->
                    logInfo(
                        "$label resolve channel=${channel.id} source=${resolvedRequest.source} " +
                            "quality=${resolvedRequest.quality.value} token=${token.epoch} " +
                            "session=${resolvedRequest.upstreamSession?.id}"
                    )
                    if (!channelSessions.isCurrent(token)) return@withCreatedResource
                    _currentSource = resolvedRequest.source
                    _isEdcbDirect = resolvedRequest.isEdcbDirect
                    _currentQuality = resolvedRequest.quality

                    val (audioOutputMode, hdrRenderMode) = backend.loadPlaybackPreferences()
                    if (!channelSessions.isCurrent(token)) return@withCreatedResource
                    withContext(mainDispatcher) {
                        awaitPendingRuntimeRelease()
                        if (!channelSessions.isCurrent(token)) return@withContext
                        val handle = backend.createRuntime(
                            channel = channel,
                            source = resolvedRequest.source,
                            audioOutputMode = audioOutputMode,
                            hdrRenderMode = hdrRenderMode,
                            isSessionCurrent = { channelSessions.isCurrent(token) },
                        )
                        if (!channelSessions.isCurrent(token)) {
                            handle.release()
                            return@withContext
                        }
                        if (!backend.installRuntime(run, handle)) {
                            handle.release()
                            return@withContext
                        }
                        requestedHdrRenderMode = hdrRenderMode
                        activeRuntimeHandle = handle
                        behavior.onEnsurePolling()
                        _player.value = handle.exoPlayer
                        bindRuntimeState(handle)
                        attachRuntimeListeners(handle, resolvedRequest.source, token, run)
                        if (resolvedRequest.source == StreamSource.MIRAKURUN || resolvedRequest.source == StreamSource.EDCB) {
                            _sseStatus.value = "ONAir"
                            _sseDetail.value = ""
                        } else if (!channel.supportsLiveStreamSession() && resolvedRequest.config is BackendConfig.KonomiTv) {
                            startSse(
                                channel.displayChannelId,
                                resolvedRequest.apiQuality,
                                resolvedRequest.config,
                                token,
                                run,
                            )
                        }
                        backend.startPlayback(
                            handle = handle,
                            request = resolvedRequest,
                            onSubtitleDataReceived = { pts, data ->
                                decodeAndEmitB24Subtitle(token, pts, data)
                            },
                            onB62SubtitleDataReceived = { sample ->
                                enqueueB62Subtitle(token, sample)
                            },
                            dataBroadcastingCallback = if (behavior.enableDataBroadcasting && channel.capabilities.dataBroadcasting) {
                                behavior.dataBroadcastingCallbackFactory?.invoke(token)
                            } else {
                                null
                            },
                            rawMmtsLayerController = rawMmtsLayerController,
                            acceptsCurrentSession = { channelSessions.isCurrent(token) },
                        )
                        if (!commitLease()) return@withContext
                        if (behavior.enableJikkyo) {
                            behavior.onPlaybackStarted(channel, resolvedRequest.source, token)
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                logError("$label stream creation timed out: channel=${channel.id} token=${token.epoch}", e)
                withContext(mainDispatcher) {
                    if (channelSessions.isCurrent(token) && run.isCurrent()) {
                        handleError(
                            PlaybackException(
                                strings.streamTimeout,
                                e,
                                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                            ),
                            token,
                            run,
                        )
                    }
                }
            } catch (e: CancellationException) {
                logDebug("play($label): Job cancelled.")
            } catch (e: Exception) {
                logError("play($label): Failed", e)
                withContext(mainDispatcher) {
                    if (!channelSessions.isCurrent(token)) return@withContext
                    handleError(
                        PlaybackException(e.message, e, PlaybackException.ERROR_CODE_UNSPECIFIED),
                        token,
                        run,
                    )
                }
            }
        }
        run.attachStartupJob(job)
        job.start()
    }

    private fun muteAndPauseHandle(handle: LiveSlotRuntimeHandle?, stopStream: Boolean = false) {
        if (handle == null) return
        runCatching { handle.setVolume(0f) }
        runCatching { handle.pause() }
        if (stopStream) {
            runCatching { handle.stop() }
        }
    }

    private fun scheduleDeferredRuntimeRelease(runtime: PlayerRuntime) {
        val previousJob = pendingRuntimeReleaseJob
        pendingRuntimeReleaseJob = runtimeReleaseScope.launch {
            previousJob?.join()
            withContext(NonCancellable) {
                runCatching { runtime.release() }
                    .onFailure { logWarn("$label deferred runtime release failed", it) }
            }
        }
    }

    private suspend fun awaitPendingRuntimeRelease() {
        val job = pendingRuntimeReleaseJob ?: return
        job.join()
        if (pendingRuntimeReleaseJob === job) {
            pendingRuntimeReleaseJob = null
        }
    }

    fun stop(reason: String) {
        endSession()
        muteAndPauseHandle(activeRuntimeHandle, stopStream = true)
        slotController.stop(reason)
        stopSafely(reason = reason, endSession = false, releaseSlot = false)
    }

    fun stopSafely(
        reason: String = "unspecified",
        endSession: Boolean = true,
        releaseSlot: Boolean = true,
        preserveTerminalStatus: Boolean = false,
        deferRuntimeRelease: Boolean = false,
    ) {
        behavior.onBeforeStop()
        muteAndPauseHandle(activeRuntimeHandle, stopStream = deferRuntimeRelease)
        logWarn(
            "Stopping $label playback: reason=$reason, " +
                "player=${_player.value != null}, channel=${_currentChannel?.displayChannelId}, " +
                "source=$_currentSource, quality=${_currentQuality?.value}",
            null,
        )
        _player.value = null
        clearRuntimeState()
        rawMmtsLayerController?.reset()
        activeRuntimeHandle = null
        if (releaseSlot) {
            slotController.stop(reason)
        } else if (deferRuntimeRelease) {
            val detachedRuntime = slotController.detachPlayback(reason)
            if (detachedRuntime != null) {
                scheduleDeferredRuntimeRelease(detachedRuntime)
            }
        } else {
            slotController.releasePlayback(reason)
        }
        behavior.onStopPollingIfIdle()
        captionFence.reset()
        b62SubtitleSamples.clearPending()
        subtitleEngine.reset(currentSubtitleLanguageId())
        _subtitleLanguages.value = emptyList()

        if (!preserveTerminalStatus) {
            _sseStatus.value = "Standby"
            _sseDetail.value = strings.sseConnecting
        }
        behavior.onAfterStop()
        if (endSession) {
            endSession()
            behavior.onSessionEnded()
        }
    }

    fun onDeviceNetworkChanged(available: Boolean) {
        if (networkRecoveryGate.onNetworkChanged(available) == LiveNetworkRecoveryDecision.RecoverNow) {
            recoverAfterNetworkRegain()
        }
    }

    internal fun parkForNetwork(token: LiveChannelSessionToken, run: LivePlaybackSlotController.Run) {
        networkRecoveryRequest = LiveNetworkRecoveryRequest(token, run)
        run.blockPlaybackInstallation()
        playbackHealth.reset()
        _playerError.value = null
        _playerErrorIsCapabilityRelated.value = false
        _sseStatus.value = "Offline"
        _sseDetail.value = strings.networkCheck
        stopSafely(
            reason = "${label}_waiting_for_network",
            endSession = false,
            releaseSlot = false,
            preserveTerminalStatus = true,
        )
    }

    private fun recoverAfterNetworkRegain() {
        val request = networkRecoveryRequest ?: return
        networkRecoveryRequest = null
        if (!channelSessions.isCurrent(request.token) || !request.run.isCurrent()) return
        request.run.launchRecoveryWhenIdle(scope) {
            if (!channelSessions.isCurrent(request.token) || !request.run.isCurrent()) return@launchRecoveryWhenIdle
            intent?.let { savedIntent ->
                logInfo("$label retrying after device network regained token=${request.token.epoch}")
                play(
                    savedIntent.channel,
                    savedIntent.source,
                    savedIntent.isEdcbDirect,
                    savedIntent.quality,
                    isAutoRetry = true,
                )
            }
        }
    }

    internal fun reopenAfterServerRestart(
        token: LiveChannelSessionToken,
        run: LivePlaybackSlotController.Run,
    ) {
        if (!isNetworkAvailable()) {
            networkRecoveryGate.onRecoveryNeeded(currentlyAvailable = false)
            parkForNetwork(token, run)
            return
        }
        run.launchRecovery(scope) {
            if (!channelSessions.isCurrent(token) || !run.isCurrent()) return@launchRecovery
            intent?.let { savedIntent ->
                logInfo("$label reopening server-restarted stream token=${token.epoch}")
                play(
                    savedIntent.channel,
                    savedIntent.source,
                    savedIntent.isEdcbDirect,
                    savedIntent.quality,
                    isAutoRetry = true,
                )
            }
        }
    }

    internal fun handleError(
        error: PlaybackException,
        token: LiveChannelSessionToken,
        run: LivePlaybackSlotController.Run,
    ) {
        if (!channelSessions.isCurrent(token) || !run.isCurrent() || run.isRecovering()) return
        if (networkRecoveryGate.onRecoveryNeeded(isNetworkAvailable()) ==
            LiveNetworkRecoveryDecision.WaitForNetwork
        ) {
            parkForNetwork(token, run)
            return
        }
        if (isHdrRejection(error)) {
            behavior.onHdrToneMappingRejected(token, this)
            return
        }
        run.launchRecovery(scope) {
            if (!channelSessions.isCurrent(token) || !run.isCurrent()) return@launchRecovery
            val cause = error.cause
            val is404 =
                cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 404
            val isEdcbTranscode = _currentSource == StreamSource.EDCB && !_isEdcbDirect
            val retryTransiently = LiveStreamRecoveryPolicy.shouldRetryIndefinitely(
                _currentSource,
                error.errorCodeName,
                generateSequence(error.cause) { it.cause }.map { it.javaClass.name to it.message },
            ) && !isCapabilityError(error)

            if (isEdcbTranscode && is404 && autoRetryCount < MAX_EDCB_404_RETRY) {
                autoRetryCount++
                logWarn("$label EDCB HLS 404: Retrying prepare... ($autoRetryCount/$MAX_EDCB_404_RETRY)", null)
                _sseDetail.value = strings.streamPreparing
                delayFn(EDCB_404_RETRY_DELAY_MS)
                if (channelSessions.isCurrent(token) && run.isCurrent()) {
                    activeRuntimeHandle?.reprepare(playWhenReady = isAudioFocusPlaybackAllowed())
                }
                return@launchRecovery
            }

            val errorMsg = analyzeError(error)
            if (retryTransiently || autoRetryCount < MAX_AUTO_RETRY) {
                autoRetryCount++
                playbackHealth.reset()
                logWarn("$label recovery attempt=$autoRetryCount token=${token.epoch} error=${error.errorCode}", error)
                stopSafely("${label}_player_error_retry", endSession = false, releaseSlot = false)
                _sseDetail.value = if (retryTransiently) {
                    strings.autoRecovery(errorMsg, strings.autoRecoverySuffix)
                } else {
                    strings.networkRecovering
                }
                delayFn(if (retryTransiently) LiveStreamRecoveryPolicy.retryDelayMs(autoRetryCount) else STANDARD_RETRY_DELAY_MS)
                if (!channelSessions.isCurrent(token) || !run.isCurrent()) return@launchRecovery
                if (!isNetworkAvailable()) {
                    networkRecoveryGate.onRecoveryNeeded(currentlyAvailable = false)
                    parkForNetwork(token, run)
                    return@launchRecovery
                }
                intent?.let { savedIntent ->
                    play(
                        savedIntent.channel,
                        savedIntent.source,
                        savedIntent.isEdcbDirect,
                        savedIntent.quality,
                        isAutoRetry = true,
                    )
                }
            } else {
                _playerError.value = errorMsg
                _sseStatus.value = "Error"
                _sseDetail.value = errorMsg
                _playerErrorIsCapabilityRelated.value = isCapabilityError(error)
                stopSafely("${label}_player_error_exhausted", preserveTerminalStatus = true)
            }
        }
    }

    internal fun handleSseEvent(
        data: String,
        channelId: String,
        quality: String,
        token: LiveChannelSessionToken,
        run: LivePlaybackSlotController.Run,
    ) {
        try {
            val json = JSONObject(data)
            val status = json.optString("status", "Unknown")
            val detail = json.optString("detail", strings.statusLoading)
            logInfo(
                "$label SSE status=$status detail=$detail clients=${json.optInt("client_count", -1)} " +
                    "channel=$channelId quality=$quality token=${token.epoch} " +
                    "mediaState=${activeRuntimeHandle?.playbackState}"
            )
            _sseStatus.value = status
            _sseDetail.value = if (detail.contains("OnAirです")) "" else detail
            if (status == "Offline" && !isNetworkAvailable()) {
                networkRecoveryGate.onRecoveryNeeded(currentlyAvailable = false)
                parkForNetwork(token, run)
            } else if (status == "Error" || (status == "Offline" &&
                    (detail.contains("失敗") || detail.contains("エラー")))
            ) {
                handleError(
                    PlaybackException(
                        detail.ifEmpty { strings.tunerStartFailed },
                        null,
                        PlaybackException.ERROR_CODE_UNSPECIFIED,
                    ),
                    token,
                    run,
                )
            } else {
                val handle = activeRuntimeHandle
                val invalid = handle?.hasPlayerError == true ||
                    handle?.playbackState == Player.STATE_ENDED
                when (run.broadcastState.onStatus(status, invalid)) {
                    LiveBroadcastStreamAction.PAUSE -> handle?.pause()
                    LiveBroadcastStreamAction.RECOVER_OFFLINE -> {
                        val reason = detail.takeUnless { it.isBlank() || it == "ライブストリームは Offline です。" }
                            ?: strings.broadcastStopped
                        logWarn("$label established stream went Offline; reopening media token=${token.epoch}", null)
                        handleError(
                            PlaybackException(
                                reason,
                                LiveStreamStatusException(reason, null, null),
                                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                            ),
                            token,
                            run,
                        )
                    }
                    LiveBroadcastStreamAction.REOPEN_AFTER_RESTART -> {
                        reopenAfterServerRestart(token, run)
                    }
                    LiveBroadcastStreamAction.RECOVER_INVALID_MEDIA -> handleError(
                        PlaybackException(
                            strings.streamDisconnected,
                            null,
                            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                        ),
                        token,
                        run,
                    )
                    LiveBroadcastStreamAction.PLAY -> if (isAudioFocusPlaybackAllowed()) handle?.play()
                    LiveBroadcastStreamAction.NONE -> Unit
                }
            }
        } catch (error: JSONException) {
            logWarn("$label invalid SSE payload token=${token.epoch}", error)
        }
    }

    internal fun handleSseExhausted(
        cause: Throwable?,
        code: Int?,
        token: LiveChannelSessionToken,
        run: LivePlaybackSlotController.Run,
    ) {
        val reason = if (code != null) strings.statusHttpError(code) else strings.statusDisconnected
        handleError(
            PlaybackException(
                reason,
                LiveStreamStatusException(reason, cause, code),
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            ),
            token,
            run,
        )
    }

    private fun startSse(
        channelId: String,
        quality: String,
        config: BackendConfig.KonomiTv,
        token: LiveChannelSessionToken,
        run: LivePlaybackSlotController.Run,
    ) {
        val connection = backend.createEventSource(
            channelId = channelId,
            quality = quality,
            config = config,
            label = label,
            scope = scope,
            isCurrent = { channelSessions.isCurrent(token) && run.isCurrent() && !run.isRecovering() },
            onEvent = { data -> handleSseEvent(data, channelId, quality, token, run) },
            onExhausted = { cause, code -> handleSseExhausted(cause, code, token, run) },
            log = { logInfo("$label SSE token=${token.epoch} $it") },
        )
        if (run.installEventSource(connection)) connection.start()
    }

    private fun bindRuntimeState(handle: LiveSlotRuntimeHandle) {
        runtimeStateJob?.cancel()
        _runtimeState.value = handle.state.value
        runtimeStateJob = scope.launch(mainImmediateDispatcher) {
            handle.state.collect { state ->
                if (activeRuntimeHandle === handle) {
                    _runtimeState.value = state
                    if (slotController.currentLease() != null && state.playbackState == Player.STATE_READY) {
                        _sseStatus.value = "ONAir"
                        _sseDetail.value = ""
                    }
                }
            }
        }
    }

    private fun clearRuntimeState() {
        runtimeStateJob?.cancel()
        runtimeStateJob = null
        _runtimeState.value = PlayerRuntimeState()
    }

    private fun attachRuntimeListeners(
        handle: LiveSlotRuntimeHandle,
        source: StreamSource,
        token: LiveChannelSessionToken,
        run: LivePlaybackSlotController.Run,
    ) {
        handle.addListener(object : LiveSlotPlayerListener {
            override fun onPlayerError(error: PlaybackException) = handleError(error, token, run)

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (channelSessions.isCurrent(token)) {
                    logInfo(
                        "$label state=$playbackState channel=${token.channelId} token=${token.epoch} " +
                            "position=${handle.currentPosition} playing=${handle.isPlaying}"
                    )
                }
                if (playbackState == Player.STATE_ENDED &&
                    source == StreamSource.KONOMITV &&
                    channelSessions.isCurrent(token) &&
                    run.isCurrent()
                ) {
                    handleError(
                        PlaybackException(
                            strings.streamDisconnected,
                            null,
                            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                        ),
                        token,
                        run,
                    )
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (channelSessions.isCurrent(token)) {
                    logInfo("$label playWhenReady=$playWhenReady reason=$reason token=${token.epoch}")
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (channelSessions.isCurrent(token)) {
                    logInfo("$label playing=$isPlaying token=${token.epoch} position=${handle.currentPosition}")
                }
                if (channelSessions.isCurrent(token) && !isPlaying) {
                    playbackHealth.reset()
                    behavior.onPlaybackPausedOrStopped()
                }
            }

            override fun onSubtitleMetadata(ptsMs: Long, privateData: ByteArray) {
                if (source != StreamSource.KONOMITV || !channelSessions.isCurrent(token)) return
                decodeAndEmitB24Subtitle(token, ptsMs, privateData)
            }
        })
    }

    internal fun decodeAndEmitB24Subtitle(
        token: LiveChannelSessionToken,
        ptsMs: Long,
        data: ByteArray,
    ) {
        val generation = captionFence.token()
        if (!captionFence.accepts(generation) || !channelSessions.isCurrent(token)) return
        val result = subtitleEngine.decodeB24(ptsMs, data, isSubtitleEnabled()) ?: return
        if (!captionFence.accepts(generation) || !channelSessions.isCurrent(token)) return
        if (result.type == NativeCaptionCue.TYPE_CAPTION) _subtitleLanguages.value = result.languages
        if (result.render) result.cues.forEach(_subtitleEvents::tryEmit)
    }

    internal fun enqueueB62Subtitle(
        token: LiveChannelSessionToken,
        sample: B62SubtitleSample,
    ) {
        val generation = captionFence.token()
        if (channelSessions.isCurrent(token) && captionFence.accepts(generation)) {
            b62SubtitleSamples.trySend(SessionB62SubtitleSample(token, generation, sample))
        }
    }

    private suspend fun decodeB62Subtitle(sample: SessionB62SubtitleSample) {
        val isCurrent = {
            channelSessions.isCurrent(sample.token) && captionFence.accepts(sample.generation)
        }
        if (!isCurrent()) return
        val result = subtitleEngine.decodeB62(sample.sample, isSubtitleEnabled()) ?: return
        if (!isCurrent()) return
        withContext(mainImmediateDispatcher) {
            if (!isCurrent()) return@withContext
            if (result.type == NativeCaptionCue.TYPE_CAPTION) _subtitleLanguages.value = result.languages
            if (result.render) result.cues.forEach(_subtitleEvents::tryEmit)
        }
    }

    internal fun beginSession(channelId: String): LiveChannelSessionToken =
        channelSessions.begin(slot, channelId).also { _sessionToken.value = it }

    internal fun endSession() {
        channelSessions.end(slot)
        _sessionToken.value = null
    }

    fun close() {
        subtitleConsumerJob?.cancel()
        subtitleConsumerJob = null
        b62SubtitleSamples.close()
        subtitleEngine.close()
    }

    private fun CoroutineChannel<SessionB62SubtitleSample>.clearPending() {
        while (tryReceive().isSuccess) Unit
    }

    companion object {
        const val MAX_AUTO_RETRY = 2
        const val MAX_EDCB_404_RETRY = 5
        const val EDCB_404_RETRY_DELAY_MS = 2_500L
        const val STANDARD_RETRY_DELAY_MS = 2_000L
    }
}
