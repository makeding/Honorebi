@file:OptIn(UnstableApi::class)

package com.beeregg2001.komorebi.viewmodel

import com.beeregg2001.komorebi.media.live.ExoLiveSlotRuntimeHandle
import com.beeregg2001.komorebi.media.live.LiveAudioFocus
import com.beeregg2001.komorebi.media.live.LiveChannelSessionCoordinator
import com.beeregg2001.komorebi.media.live.LiveChannelSessionToken
import com.beeregg2001.komorebi.media.live.LiveComment
import com.beeregg2001.komorebi.media.live.LiveHistorySessionCoordinator
import com.beeregg2001.komorebi.media.live.LiveJikkyoManager
import com.beeregg2001.komorebi.media.live.LivePlaybackSlot
import com.beeregg2001.komorebi.media.live.LivePlaybackSlotController
import com.beeregg2001.komorebi.media.live.LiveSessionDataBroadcastingCallback
import com.beeregg2001.komorebi.media.live.LiveSignalInfoSampler
import com.beeregg2001.komorebi.media.live.LiveSlotBackend
import com.beeregg2001.komorebi.media.live.LiveSlotBehavior
import com.beeregg2001.komorebi.media.live.LiveSlotCoordinator
import com.beeregg2001.komorebi.media.live.LiveSlotRuntimeHandle
import com.beeregg2001.komorebi.media.live.LiveSlotStrings
import com.beeregg2001.komorebi.media.live.LiveStreamEventConnection
import com.beeregg2001.komorebi.media.live.LiveStreamStatusException
import com.beeregg2001.komorebi.media.live.NativeLiveSubtitleEngine
import com.beeregg2001.komorebi.media.live.SignalMetadata

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import com.beeregg2001.komorebi.NativeLib
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.model.BackendConfig
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.data.repository.ChannelLogoCache
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import com.beeregg2001.komorebi.media.playback.HdrToneMapping
import com.beeregg2001.komorebi.media.playback.PlaybackQualityCatalog
import com.beeregg2001.komorebi.media.runtime.PlayerRuntime
import com.beeregg2001.komorebi.media.runtime.PlayerRuntimeState
import com.beeregg2001.komorebi.media.live.LivePlaybackSourceResolver
import com.beeregg2001.komorebi.media.live.livePlayerProfile
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionDecoder
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionLanguage
import com.beeregg2001.komorebi.util.TsReadExDataSourceFactory
import com.beeregg2001.komorebi.util.mmts.B60DataBroadcastingCallback
import com.beeregg2001.komorebi.util.mmts.B60DataBroadcastingStore
import com.beeregg2001.komorebi.util.mmts.B62SubtitleSample
import com.beeregg2001.komorebi.util.mmts.RawMmtsLayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.sse.EventSources
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@RequiresApi(Build.VERSION_CODES.O)
@HiltViewModel
class LivePlayerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository,
    @javax.inject.Named("access") private val accessHttpClient: OkHttpClient,
    private val livePlaybackSourceResolver: LivePlaybackSourceResolver,
    private val channelLogoCache: ChannelLogoCache,
    private val playbackQualityCatalog: PlaybackQualityCatalog,
    private val liveJikkyoManager: LiveJikkyoManager,
    private val nhkExclusionRepository: com.beeregg2001.komorebi.data.repository.NHKExclusionRepository,
    private val watchHistoryRepository: WatchHistoryRepository,
    private val konomiRepository: com.beeregg2001.komorebi.data.repository.KonomiRepository,
) : ViewModel() {

    fun uploadCapture(
        jpegBytes: ByteArray,
        onResult: (Result<com.beeregg2001.komorebi.data.model.CaptureItem>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(konomiRepository.uploadCapture(jpegBytes))
        }
    }

    companion object {
        private const val TAG = "LivePlayerViewModel"
        internal const val CHANNEL_SWITCH_STREAM_DEBOUNCE_MS = 100L
        private const val DUAL_PRE_RESOLVE_DELAY_MS = 600L
    }

    val hdrRenderMode: StateFlow<String> = settingsRepository.hdrRenderMode.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        "ORIGINAL"
    )
    val isHdrToSdrToneMappingSupported: Boolean
        get() = HdrToneMapping.isSupported

    val dataBroadcastingStore = B60DataBroadcastingStore()
    private val channelSessions = LiveChannelSessionCoordinator()

    private val _playbackNotices = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val playbackNotices: SharedFlow<String> = _playbackNotices.asSharedFlow()

    private val _currentSubtitleLanguageId = MutableStateFlow(1)
    val currentSubtitleLanguageId: StateFlow<Int> = _currentSubtitleLanguageId.asStateFlow()

    private val _availableSources = MutableStateFlow<List<StreamSource>>(emptyList())
    val availableSources: StateFlow<List<StreamSource>> = _availableSources.asStateFlow()

    private val _availableQualities =
        MutableStateFlow<List<StreamQuality>>(StreamQuality.DEFAULT_QUALITIES)
    val availableQualities: StateFlow<List<StreamQuality>> = _availableQualities.asStateFlow()

    private val _isQualitiesLoaded = MutableStateFlow(false)
    val isQualitiesLoaded: StateFlow<Boolean> = _isQualitiesLoaded.asStateFlow()

    private val _currentLogoUrl = MutableStateFlow("")
    val currentLogoUrl: StateFlow<String> = _currentLogoUrl.asStateFlow()

    private val _shouldCropLogo = MutableStateFlow(false)
    val shouldCropLogo: StateFlow<Boolean> = _shouldCropLogo.asStateFlow()

    val liveComments: SharedFlow<LiveComment> = liveJikkyoManager.liveComments

    private val _mainBackendType = MutableStateFlow("KONOMITV")
    val mainBackendType: StateFlow<String> = _mainBackendType.asStateFlow()

    @Volatile
    private var isSubtitleEnabled = false

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val hdrModeUpdateMutex = Mutex()
    private val liveAudioFocus = LiveAudioFocus(context) { allowed ->
        mainCoordinator.onAudioFocusChanged(allowed)
        dualCoordinator.onAudioFocusChanged(allowed)
    }

    private val okHttpClient = accessHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    val dataBroadcastingHttpClient: OkHttpClient
        get() = okHttpClient

    private val slotStrings = LiveSlotStrings(
        sseConnecting = context.getString(R.string.appstrings_sse_connecting),
        networkCheck = context.getString(R.string.live_vm_network_check),
        streamPreparing = context.getString(R.string.live_vm_stream_preparing),
        streamPreparingEllipsis = context.getString(R.string.live_vm_stream_preparing_ellipsis),
        autoRecoverySuffix = context.getString(R.string.live_vm_auto_recovery_suffix),
        autoRecovery = { errorMsg, suffix ->
            context.getString(R.string.live_vm_auto_recovery, errorMsg, suffix)
        },
        networkRecovering = context.getString(R.string.live_vm_network_recovering),
        streamTimeout = context.getString(R.string.live_vm_stream_timeout),
        streamDisconnected = context.getString(R.string.live_vm_stream_disconnected),
        statusLoading = context.getString(R.string.appstrings_status_loading),
        tunerStartFailed = context.getString(R.string.appstrings_err_tuner_start_failed),
        broadcastStopped = context.getString(R.string.live_vm_broadcast_stopped),
        statusHttpError = { code -> context.getString(R.string.live_vm_status_http_error, code) },
        statusDisconnected = context.getString(R.string.live_vm_status_disconnected),
        audioFocusDenied = context.getString(R.string.live_vm_audio_focus_denied),
    )

    private val historySessionCoordinator = LiveHistorySessionCoordinator(
        createSaver = { watchHistoryRepository.createLiveWatchHistorySaver() },
    )

    private val mainCoordinator: LiveSlotCoordinator = createSlotCoordinator(
        behavior = LiveSlotBehavior(
            slot = LivePlaybackSlot.MAIN,
            label = "main",
            debounceSwitchMs = CHANNEL_SWITCH_STREAM_DEBOUNCE_MS,
            preResolveDelayMs = 0L,
            enableDataBroadcasting = true,
            enableJikkyo = true,
            onBeforeStop = {
                historySessionCoordinator.save(mainCoordinator.currentSource, final = true)
            },
            onAfterStop = { liveJikkyoManager.stopJikkyo() },
            onChannelRequested = { channel, token, preserveExistingPlayback ->
                if (!preserveExistingPlayback) {
                    dataBroadcastingStore.beginSession(channel.id)
                }
                viewModelScope.launch {
                    val logoUrl = channelLogoCache.getChannelLogoUrl(channel)
                    if (channelSessions.isCurrent(token)) _currentLogoUrl.value = logoUrl
                }
            },
            onChannelChanged = { channel ->
                if (mainCoordinator.currentChannel?.id != channel.id) setSubtitleLanguage(1)
                dataBroadcastingStore.beginSession(channel.id)
            },
            onPlaybackPausedOrStopped = {
                historySessionCoordinator.save(mainCoordinator.currentSource, final = false)
            },
            onPlaybackStarted = { channel, source, token ->
                if (!channel.isJellyfin) {
                    liveJikkyoManager.startJikkyo(channel, source, token, channelSessions::isCurrent)
                }
            },
            onEnsurePolling = ::ensureSignalPolling,
            onStopPollingIfIdle = ::stopSignalPollingIfIdle,
            onSessionEnded = ::releaseAudioFocusIfIdle,
            onHdrToneMappingRejected = ::handleHdrToneMappingRejected,
            dataBroadcastingCallbackFactory = { token ->
                LiveSessionDataBroadcastingCallback(token, channelSessions, dataBroadcastingStore)
            },
        ),
    )

    private val dualCoordinator: LiveSlotCoordinator = createSlotCoordinator(
        behavior = LiveSlotBehavior(
            slot = LivePlaybackSlot.DUAL,
            label = "dual",
            debounceSwitchMs = 0L,
            preResolveDelayMs = DUAL_PRE_RESOLVE_DELAY_MS,
            enableDataBroadcasting = false,
            enableJikkyo = false,
            onEnsurePolling = ::ensureSignalPolling,
            onStopPollingIfIdle = ::stopSignalPollingIfIdle,
            onSessionEnded = ::releaseAudioFocusIfIdle,
            onHdrToneMappingRejected = ::handleHdrToneMappingRejected,
        ),
    )

    private val signalInfoSampler = LiveSignalInfoSampler(
        scope = viewModelScope,
        hasActiveRuntime = {
            mainCoordinator.hasActiveRuntime() || dualCoordinator.hasActiveRuntime()
        },
        sampleMetadata = {
            mainCoordinator.sampleSignalMetadata { seconds ->
                String.format(context.getString(R.string.live_vm_buffer_seconds), seconds)
            }
        },
        onPollTick = { now ->
            mainCoordinator.observePlaybackHealth(now)
            mainCoordinator.currentPlaybackSnapshot()?.let { (isPlaying, positionMs, bufferedMs) ->
                historySessionCoordinator.observe(
                    channelId = mainCoordinator.currentChannel?.id,
                    source = mainCoordinator.currentSource,
                    isPlaying = isPlaying,
                    mediaPositionMs = positionMs,
                    bufferedPositionMs = bufferedMs,
                    nowElapsedMs = now,
                    nowEpochMs = System.currentTimeMillis(),
                )
            }
            dualCoordinator.observePlaybackHealth(now)
        },
        nowElapsedMs = { SystemClock.elapsedRealtime() },
        isOnMainThread = { Looper.myLooper() == Looper.getMainLooper() },
    )

    // Public StateFlows & SharedFlows (preserving exact external contract).
    val mainPlayer: StateFlow<ExoPlayer?> = mainCoordinator.player
    val mainRuntimeState: StateFlow<PlayerRuntimeState> = mainCoordinator.runtimeState
    val mainSessionToken: StateFlow<LiveChannelSessionToken?> = mainCoordinator.sessionToken
    val mainRawMmtsQualities: StateFlow<List<StreamQuality>> = mainCoordinator.rawMmtsQualities
    val mainPlayerError: StateFlow<String?> = mainCoordinator.playerError
    val mainPlayerErrorIsCapabilityRelated: StateFlow<Boolean> =
        mainCoordinator.playerErrorIsCapabilityRelated
    val mainSseStatus: StateFlow<String> = mainCoordinator.sseStatus
    val mainSseDetail: StateFlow<String> = mainCoordinator.sseDetail
    val mainSignalInfo: StateFlow<SignalMetadata> = signalInfoSampler.signalInfo
    val mainSubtitleEvents: SharedFlow<NativeCaptionCue> = mainCoordinator.subtitleEvents
    val mainSubtitleLanguages: StateFlow<List<NativeCaptionLanguage>> =
        mainCoordinator.subtitleLanguages

    val dualPlayer: StateFlow<ExoPlayer?> = dualCoordinator.player
    val dualRuntimeState: StateFlow<PlayerRuntimeState> = dualCoordinator.runtimeState
    val dualSessionToken: StateFlow<LiveChannelSessionToken?> = dualCoordinator.sessionToken
    val dualSseStatus: StateFlow<String> = dualCoordinator.sseStatus
    val dualSseDetail: StateFlow<String> = dualCoordinator.sseDetail
    val dualSubtitleEvents: SharedFlow<NativeCaptionCue> = dualCoordinator.subtitleEvents
    val dualSubtitleLanguages: StateFlow<List<NativeCaptionLanguage>> =
        dualCoordinator.subtitleLanguages

    init {
        viewModelScope.launch {
            nhkExclusionRepository.state.collect { exclusion ->
                if (exclusion.isLoaded) {
                    if (mainCoordinator.currentChannel?.let(nhkExclusionRepository::isExcluded) == true) {
                        stopAllPlayers()
                    } else if (dualCoordinator.currentChannel?.let(nhkExclusionRepository::isExcluded) == true) {
                        stopDualPlayer()
                    }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.subtitleFont.collect { fontId ->
                mainCoordinator.setSubtitleFont(fontId)
                dualCoordinator.setSubtitleFont(fontId)
            }
        }
        viewModelScope.launch {
            settingsRepository.backendType.collect { type ->
                _mainBackendType.value = type
                _shouldCropLogo.value = type == "KONOMITV"
            }
        }
    }

    private fun createSlotCoordinator(behavior: LiveSlotBehavior): LiveSlotCoordinator {
        val tsDataSourceFactory = TsReadExDataSourceFactory(NativeLib(), emptyArray()).apply {
            cloudflareAccessConfiguration = { settingsRepository.awaitCloudflareAccessConfigurationBlocking() }
        }
        val rawMmtsLayerController = RawMmtsLayerController()
        val subtitleEngine = NativeLiveSubtitleEngine(
            captionDecoder = NativeCaptionDecoder(context),
            superimposeDecoder = NativeCaptionDecoder(
                captionType = NativeCaptionDecoder.TYPE_SUPERIMPOSE,
                context = context,
            ),
        )
        val backend = object : LiveSlotBackend {
            override suspend fun resolve(
                channel: Channel,
                source: StreamSource,
                isEdcbDirect: Boolean,
                quality: StreamQuality,
                streamNumber: Int,
            ): LivePlaybackSourceResolver.Request = livePlaybackSourceResolver.resolve(
                channel, source, isEdcbDirect, quality, streamNumber, tsDataSourceFactory,
            )

            override suspend fun loadPlaybackPreferences(): Pair<String, String> =
                settingsRepository.audioOutputMode.first() to settingsRepository.hdrRenderMode.first()

            override fun createRuntime(
                channel: Channel,
                source: StreamSource,
                audioOutputMode: String,
                hdrRenderMode: String,
                isSessionCurrent: () -> Boolean,
            ): LiveSlotRuntimeHandle = ExoLiveSlotRuntimeHandle(
                runtime = PlayerRuntime(
                    context,
                    livePlayerProfile(audioOutputMode, hdrRenderMode, channel.type == "BS4K"),
                ),
                source = source,
                isSessionCurrent = isSessionCurrent,
            )

            override fun installRuntime(
                run: LivePlaybackSlotController.Run,
                handle: LiveSlotRuntimeHandle,
            ): Boolean = run.installRuntime((handle as ExoLiveSlotRuntimeHandle).runtime)

            override fun startPlayback(
                handle: LiveSlotRuntimeHandle,
                request: LivePlaybackSourceResolver.Request,
                onSubtitleDataReceived: (Long, ByteArray) -> Unit,
                onB62SubtitleDataReceived: (B62SubtitleSample) -> Unit,
                dataBroadcastingCallback: B60DataBroadcastingCallback?,
                rawMmtsLayerController: RawMmtsLayerController?,
                acceptsCurrentSession: () -> Boolean,
            ) {
                val runtime = (handle as ExoLiveSlotRuntimeHandle).runtime
                val mediaSource = livePlaybackSourceResolver.createMediaSource(
                    request = request,
                    factory = tsDataSourceFactory,
                    onSubtitleDataReceived = onSubtitleDataReceived,
                    onB62SubtitleDataReceived = onB62SubtitleDataReceived,
                    dataBroadcastingCallback = dataBroadcastingCallback,
                    rawMmtsLayerController = rawMmtsLayerController,
                    acceptsCurrentSession = acceptsCurrentSession,
                )
                rawMmtsLayerController?.let { controller ->
                    livePlaybackSourceResolver.attachRawMmtsLayerSelection(
                        runtime = runtime,
                        request = request,
                        rawMmtsLayerController = controller,
                        acceptsCurrentSession = acceptsCurrentSession,
                        onNotice = { _playbackNotices.tryEmit(it) },
                    )
                }
                if (acceptsCurrentSession()) {
                    val playbackAllowed = liveAudioFocus.acquire()
                    if (!playbackAllowed && !liveAudioFocus.isAwaitingGain) {
                        throw IOException(slotStrings.audioFocusDenied)
                    }
                    runtime.load(mediaSource, playWhenReady = playbackAllowed)
                }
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
                val request = Request.Builder()
                    .url(UrlBuilder.getKonomiTvLiveEventsUrl(config.ip, config.port, channelId, quality))
                    .header("User-Agent", "Komorebi/1.0 ($label)")
                    .build()
                return LiveStreamEventConnection(
                    factory = EventSources.createFactory(okHttpClient),
                    request = request,
                    scope = scope,
                    isCurrent = isCurrent,
                    onEvent = onEvent,
                    onExhausted = onExhausted,
                    log = log,
                )
            }
        }
        return LiveSlotCoordinator(
            behavior = behavior,
            scope = viewModelScope,
            channelSessions = channelSessions,
            backend = backend,
            subtitleEngine = subtitleEngine,
            rawMmtsLayerController = rawMmtsLayerController,
            strings = slotStrings,
            isNetworkAvailable = ::currentDeviceNetworkAvailable,
            isChannelAllowed = { channel ->
                nhkExclusionRepository.state.value.isLoaded && !nhkExclusionRepository.isExcluded(channel)
            },
            isSubtitleEnabled = { isSubtitleEnabled },
            currentSubtitleLanguageId = { _currentSubtitleLanguageId.value },
            isAudioFocusPlaybackAllowed = { liveAudioFocus.playbackAllowed },
            analyzeError = ::analyzePlayerError,
            isCapabilityError = ::isCapabilityRelatedError,
            logInfo = { Log.i(TAG, it) },
            logWarn = { msg, tr -> if (tr != null) Log.w(TAG, msg, tr) else Log.w(TAG, msg) },
            logError = { msg, tr -> if (tr != null) Log.e(TAG, msg, tr) else Log.e(TAG, msg) },
            logDebug = { Log.d(TAG, it) },
        )
    }

    private fun ensureSignalPolling() = signalInfoSampler.ensurePolling()
    private fun stopSignalPollingIfIdle() = signalInfoSampler.stopPollingIfIdle()

    private fun releaseAudioFocusIfIdle() {
        if (!mainCoordinator.hasActiveRuntime() && !dualCoordinator.hasActiveRuntime()) {
            liveAudioFocus.release()
        }
    }

    private fun handleHdrToneMappingRejected(
        token: LiveChannelSessionToken,
        coordinator: LiveSlotCoordinator,
    ) {
        if (!coordinator.wasStartedWithHdrToneMapping()) return
        if (!coordinator.beginHdrToneMappingRecovery()) return
        viewModelScope.launch {
            try {
                if (!channelSessions.isCurrent(token)) return@launch
                val transitioned = hdrModeUpdateMutex.withLock {
                    if (settingsRepository.hdrRenderMode.first() == HdrToneMapping.RENDER_MODE_SDR) {
                        settingsRepository.saveString(
                            SettingsRepository.HDR_RENDER_MODE,
                            HdrToneMapping.RENDER_MODE_ORIGINAL,
                        )
                        true
                    } else {
                        false
                    }
                }
                if (transitioned) {
                    _playbackNotices.emit(context.getString(R.string.live_vm_hdr_failed))
                }
                if (!channelSessions.isCurrent(token)) return@launch
                coordinator.replayCurrent()
            } finally {
                coordinator.endHdrToneMappingRecovery()
            }
        }
    }

    suspend fun getInitialEdcbDirect(): Boolean {
        val backendStr = settingsRepository.backendType.first()
        val prefStr = settingsRepository.preferredStreamSource.first()
        if (backendStr == "EDCB") {
            if (prefStr == "EDCB") return true
            if (prefStr == "KONOMITV") return false
        } else if (backendStr == "KONOMITV" || backendStr == "MIRAKURUN_ONLY") {
            if (prefStr == "EDCB") return true
        }
        return false
    }

    fun fetchAvailableQualities(source: StreamSource, isEdcbDirect: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            _isQualitiesLoaded.value = false
            try {
                _availableQualities.value = playbackQualityCatalog.live(source, isEdcbDirect)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load stream qualities", e)
                val currentLive = settingsRepository.liveQuality.first()
                _availableQualities.value = listOf(
                    StreamQuality(
                        label = context.getString(R.string.live_vm_configured_quality, currentLive),
                        value = currentLive,
                        isRawTs = false
                    )
                )
            } finally {
                _isQualitiesLoaded.value = true
            }
        }
    }

    fun saveLiveQuality(qualityValue: String) {
        viewModelScope.launch {
            settingsRepository.saveString(SettingsRepository.LIVE_QUALITY, qualityValue)
        }
    }

    suspend fun getInitialStreamSource(): StreamSource {
        val backendStr = settingsRepository.backendType.first()
        val prefStr = settingsRepository.preferredStreamSource.first()

        val mainSource = when (backendStr) {
            "EDCB" -> StreamSource.EDCB
            "MIRAKURUN_ONLY", "MIRAKURUN" -> StreamSource.MIRAKURUN
            else -> StreamSource.KONOMITV
        }

        val preferredSource = when (prefStr) {
            "EDCB" -> StreamSource.EDCB
            "MIRAKURUN" -> StreamSource.MIRAKURUN
            "KONOMITV" -> mainSource
            else -> mainSource
        }

        val sources = mutableListOf<StreamSource>()
        if (settingsRepository.getBackendConfig(preferredSource).isValid) sources.add(preferredSource)
        if (!sources.contains(mainSource) && settingsRepository.getBackendConfig(mainSource).isValid) {
            sources.add(mainSource)
        }
        if (sources.isEmpty()) sources.add(mainSource)

        _availableSources.value = sources
        return sources.first()
    }

    fun releasePlayers(reason: String = "unspecified") {
        Log.w(
            TAG,
            "Releasing live players: reason=$reason, " +
                "main=${mainCoordinator.player.value != null}, dual=${dualCoordinator.player.value != null}, " +
                "mainChannel=${mainCoordinator.currentChannel?.displayChannelId}, " +
                "dualChannel=${dualCoordinator.currentChannel?.displayChannelId}"
        )
        liveAudioFocus.release()
        mainCoordinator.clearIntent()
        dualCoordinator.clearIntent()
        mainCoordinator.stopSafely(reason, endSession = false)
        dualCoordinator.stopSafely(reason, endSession = false)
        mainCoordinator.endSession()
        dualCoordinator.endSession()
        signalInfoSampler.stopPollingIfIdle()
    }

    /** Called by the root's connectivity state, which owns the process-wide network callback. */
    fun onDeviceNetworkChanged(available: Boolean) {
        viewModelScope.launch(Dispatchers.Main.immediate) {
            mainCoordinator.onDeviceNetworkChanged(available)
            dualCoordinator.onDeviceNetworkChanged(available)
        }
    }

    // LAN backends remain reachable without a validated Internet/default network.
    @Suppress("DEPRECATION")
    private fun currentDeviceNetworkAvailable(): Boolean =
        connectivityManager.allNetworks.any { connectivityManager.getNetworkCapabilities(it) != null }

    fun playMainChannel(
        channel: Channel,
        source: StreamSource,
        isEdcbDirect: Boolean,
        quality: StreamQuality,
        isAutoRetry: Boolean = false,
        onPlaybackRequestCommitted: (Channel) -> Unit = {},
    ) {
        mainCoordinator.play(
            channel = channel,
            source = source,
            isEdcbDirect = isEdcbDirect,
            quality = quality,
            isAutoRetry = isAutoRetry,
            onPlaybackRequestCommitted = onPlaybackRequestCommitted,
        )
    }

    fun playDualChannel(
        channel: Channel,
        source: StreamSource,
        isEdcbDirect: Boolean,
        quality: StreamQuality,
        isAutoRetry: Boolean = false,
    ) {
        dualCoordinator.play(
            channel = channel,
            source = source,
            isEdcbDirect = isEdcbDirect,
            quality = quality,
            isAutoRetry = isAutoRetry,
        )
    }

    fun stopAllPlayers() {
        liveAudioFocus.release()
        mainCoordinator.stopSafely("stop_all", endSession = false)
        dualCoordinator.stopSafely("stop_all", endSession = false)
        mainCoordinator.endSession()
        dualCoordinator.endSession()
    }

    fun setHdrRenderMode(mode: String) {
        val normalizedMode = if (mode == "SDR_TONE_MAP" && isHdrToSdrToneMappingSupported) {
            "SDR_TONE_MAP"
        } else {
            "ORIGINAL"
        }
        viewModelScope.launch {
            settingsRepository.saveString(SettingsRepository.HDR_RENDER_MODE, normalizedMode)
            val channel = mainCoordinator.currentChannel ?: return@launch
            val quality = mainCoordinator.currentQuality ?: return@launch
            playMainChannel(
                channel = channel,
                source = mainCoordinator.currentSource,
                isEdcbDirect = mainCoordinator.isEdcbDirect,
                quality = quality,
            )
        }
    }

    fun stopDualPlayer() {
        dualCoordinator.stop("stop_dual")
    }

    fun setSubtitlesEnabled(enabled: Boolean) {
        this.isSubtitleEnabled = enabled
        mainCoordinator.setSubtitlesEnabled(enabled)
        dualCoordinator.setSubtitlesEnabled(enabled)
    }

    fun setSubtitleLanguage(languageId: Int) {
        if (languageId !in 1..2) return
        _currentSubtitleLanguageId.value = languageId
        mainCoordinator.setSubtitleLanguage(languageId)
        dualCoordinator.setSubtitleLanguage(languageId)
    }

    fun setVolumes(mainVolume: Float, dualVolume: Float) {
        mainCoordinator.setVolume(mainVolume)
        dualCoordinator.setVolume(dualVolume)
    }

    fun switchRawMmtsLayer(quality: StreamQuality, mainAudio: Boolean): Boolean {
        if (!quality.isRawMmts) return false
        val mainParameters = mainCoordinator.buildRawMmtsLayerSelection(
            videoPacketId = quality.videoPacketId,
            mainAudio = mainAudio,
        ) ?: return false
        val dualParameters = if (dualCoordinator.currentQuality?.isRawMmts == true) {
            dualCoordinator.buildRawMmtsLayerSelection(
                videoPacketId = quality.videoPacketId,
                mainAudio = mainAudio,
            )
        } else {
            null
        }

        mainCoordinator.applyRawMmtsLayerSelection(quality, mainParameters)
        if (dualParameters != null) {
            dualCoordinator.applyRawMmtsLayerSelection(quality, dualParameters)
        }
        Log.i(
            TAG,
            "Raw MMTS layer switched in place: videoPacketId=" +
                (quality.videoPacketId?.let { "0x${it.toString(16)}" } ?: "primary")
        )
        return true
    }

    fun switchMainRawMmtsAudio(mainAudio: Boolean): Boolean =
        mainCoordinator.switchRawMmtsAudio(mainAudio)

    fun retry() = mainCoordinator.resetRetryState()
    fun retryMain() = mainCoordinator.retry()
    fun retryDual() = dualCoordinator.retry()

    fun setSignalInfoEnabled(enabled: Boolean) = signalInfoSampler.setEnabled(enabled)

    private fun analyzePlayerError(error: PlaybackException): String {
        val cause = error.cause
        val message = when {
            cause is LiveStreamStatusException -> context.getString(R.string.live_vm_retry_cause, cause.message)
            cause is TimeoutCancellationException -> context.getString(R.string.live_vm_stream_timeout_retry)
            cause is retrofit2.HttpException -> when (cause.code()) {
                401, 403 -> context.getString(R.string.live_vm_network_tv_denied)
                404 -> context.getString(R.string.live_vm_network_tv_missing)
                422 -> context.getString(R.string.live_vm_network_tv_invalid)
                else -> context.getString(R.string.live_vm_network_tv_unavailable)
            }
            cause is HttpDataSource.InvalidResponseCodeException -> when (cause.responseCode) {
                404 -> context.getString(R.string.appstrings_err_channel_not_found)
                503 -> context.getString(R.string.appstrings_err_tuner_full)
                422 -> context.getString(R.string.live_vm_csrf_error)
                else -> String.format(context.getString(R.string.appstrings_err_server_http), cause.responseCode)
            }
            cause is HttpDataSource.HttpDataSourceException -> when (cause.cause) {
                is java.net.ConnectException -> context.getString(R.string.appstrings_err_connection_refused)
                is java.net.SocketTimeoutException -> context.getString(R.string.appstrings_err_timeout)
                else -> context.getString(R.string.appstrings_err_network)
            }
            cause is IOException -> String.format(context.getString(R.string.appstrings_err_data_read), cause.message)
            !error.message.isNullOrBlank() -> error.message!!
            else -> "${context.getString(R.string.appstrings_err_unknown)}\n(${error.errorCodeName})"
        }
        val safeCode = (cause as? HttpDataSource.InvalidResponseCodeException)
            ?.let { "HTTP_${it.responseCode}" }
            ?: (cause as? retrofit2.HttpException)?.let { "HTTP_${it.code()}" }
            ?: (cause as? LiveStreamStatusException)?.httpStatus?.let { "HTTP_$it" }
            ?: error.errorCodeName
        return "$message\n[$safeCode]"
    }

    private fun isCapabilityRelatedError(error: PlaybackException): Boolean {
        val errorName = error.errorCodeName.uppercase()
        if (errorName.contains("DECOD") || errorName.contains("FORMAT_EXCEEDS_CAPABILITIES")) {
            return true
        }
        return generateSequence(error.cause) { it.cause }
            .any { cause ->
                val name = cause.javaClass.name
                name.contains("MediaCodec", ignoreCase = true) ||
                    cause.message?.contains("codec capabilities", ignoreCase = true) == true ||
                    cause.message?.contains("format exceeds", ignoreCase = true) == true
            }
    }

    override fun onCleared() {
        super.onCleared()
        releasePlayers()
        mainCoordinator.close()
        dualCoordinator.close()
    }
}
