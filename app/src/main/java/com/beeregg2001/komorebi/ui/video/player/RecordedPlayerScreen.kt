@file:OptIn(UnstableApi::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.player

import androidx.compose.ui.res.stringResource

import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.viewmodel.VideoPlayerViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.ui.player.RecordedPlaybackToken
import com.beeregg2001.komorebi.ui.player.rememberHlgToneMappingContent
import com.beeregg2001.komorebi.ui.player.HdrToneMapping
import com.beeregg2001.komorebi.ui.player.B60MediaPlane
import com.beeregg2001.komorebi.ui.player.DataBroadcastingColorKey
import com.beeregg2001.komorebi.ui.player.DataBroadcastingRemoteCommand
import com.beeregg2001.komorebi.ui.player.rememberDataBroadcastingInputState
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.ui.player.PlaybackMediaInfo
import com.beeregg2001.komorebi.ui.player.PlaybackSourceFeedback
import com.beeregg2001.komorebi.ui.player.PlaybackSourceRequest
import com.beeregg2001.komorebi.ui.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.ui.subtitle.NativeCaptionLanguage
import com.beeregg2001.komorebi.ui.video.player.policy.NEXT_EPISODE_COUNTDOWN_WINDOW_MS
import com.beeregg2001.komorebi.ui.video.player.policy.calculateNextEpisodeCountdownStartMs
import com.beeregg2001.komorebi.ui.video.player.policy.isNextEpisodeLandingEligible
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchFailureBudget
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchFailureDecision
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchTerminalFailure
import com.beeregg2001.komorebi.ui.video.player.policy.resolveCompletedRecordingAutomationDurationMs
import com.beeregg2001.komorebi.ui.video.player.policy.resolveRecordingChaseTimelineDurationMs
import com.beeregg2001.komorebi.ui.video.player.policy.resolveCompletedRecordingTimelineDurationMs
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRecoveryDecision
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRecoveryGate
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRetry
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedTsRecoveryPolicy
import com.beeregg2001.komorebi.ui.player.DanmakuEngineMode
import com.beeregg2001.komorebi.util.mmts.B60DataBroadcastingStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.UUID

private const val TAG = "VideoPlayerScreen"

internal fun canResolveRecordedPlaybackUrl(
    program: RecordedProgram,
    backendType: String,
    qualitiesProgramId: Int?,
    qualitiesLoaded: Boolean,
    availableQualities: List<StreamQuality>,
    selectedQuality: StreamQuality,
): Boolean = program.id != 0 && qualitiesLoaded && qualitiesProgramId == program.id &&
    (backendType != "KONOMITV" || program.recordedVideo.containerFormat.isNotBlank()) &&
    selectedQuality.value.isNotBlank() &&
    availableQualities.any { it.value == selectedQuality.value }

internal fun chooseRecordedQuality(
    availableQualities: List<StreamQuality>,
    currentQuality: StreamQuality,
    savedQuality: String,
    preferOriginalMpegTs: Boolean,
    isMmtRecording: Boolean,
    mmtsInitialQualityApplied: Boolean,
): StreamQuality {
    if (isMmtRecording && !mmtsInitialQualityApplied) {
        return availableQualities.firstOrNull { it.isRawMmts } ?: availableQualities.first()
    }
    val preferredOriginal = if (preferOriginalMpegTs && !isMmtRecording) {
        availableQualities.firstOrNull { it.value == StreamQuality.ORIGINAL_MPEG_TS_VALUE }
    } else null
    return preferredOriginal
        ?: availableQualities.firstOrNull { it.value == currentQuality.value }
        ?: (if (!isMmtRecording) availableQualities.firstOrNull { it.value == savedQuality } else null)
        ?: availableQualities.firstOrNull { it.value != StreamQuality.ORIGINAL_MPEG_TS_VALUE }
        ?: availableQualities.first()
}

internal fun shouldPersistRecordedQuality(
    selectedQuality: StreamQuality,
    savedQuality: String,
    wasAvailable: Boolean,
): Boolean = !wasAvailable &&
    selectedQuality.value != StreamQuality.ORIGINAL_MPEG_TS_VALUE &&
    selectedQuality.value != StreamQuality.RECORDED_COPY_HLS_VALUE &&
    !selectedQuality.isRawMmts &&
    savedQuality != StreamQuality.ORIGINAL_MPEG_TS_VALUE

@UnstableApi
@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun RecordedPlayerScreen(
    program: RecordedProgram,
    initialPositionMs: Long = 0,
    initialQuality: String = "1080p-60fps",
    isNetworkAvailable: Boolean = true,
    showControls: Boolean,
    onShowControlsChange: (Boolean) -> Unit,
    isSubMenuOpen: Boolean,
    onSubMenuToggle: (Boolean) -> Unit,
    isSceneSearchOpen: Boolean,
    onSceneSearchToggle: (Boolean) -> Unit,
    recentRecordings: List<RecordedProgram> = emptyList(),
    animeChannels: List<Channel> = emptyList(),
    onProgramSelect: (RecordedProgram, RecordedProgramSelectionReason) -> Unit = { _, _ -> },
    recordedPlaybackToken: RecordedPlaybackToken? = null,
    isCurrentRecordedPlayback: (RecordedPlaybackToken) -> Boolean = { true },
    isRecordedSwitching: Boolean = false,
    onProgramReady: (programId: Int, token: RecordedPlaybackToken) -> Unit = { _, _ -> },
    onRecordedSwitchTerminalFailure: (RecordedPlaybackToken, RecordedSwitchTerminalFailure) -> Unit = { _, _ -> },
    shouldPersistWatchHistory: () -> Boolean = { true },
    onChannelSelect: (Channel) -> Unit = {},
    onPlaybackEnded: () -> Unit = {},
    onBackPressed: () -> Unit,
    onShowToast: (String) -> Unit,
    isPiPMode: Boolean = false,
    onPiPRequested: () -> Unit = {},
    videoPlayerViewModel: VideoPlayerViewModel,
    settingsViewModel: SettingsViewModel
) {
    val context = LocalContext.current
    val initialProgram = program
    val recordedPlaybackFence = remember(recordedPlaybackToken, initialProgram.id) {
        RecordedPlaybackFence(
            token = recordedPlaybackToken,
            isCurrent = isCurrentRecordedPlayback,
            identity = recordedPlaybackToken ?: "recorded:${initialProgram.id}",
        )
    }
    val scope = rememberCoroutineScope()

    var currentProgram by remember(initialProgram) { mutableStateOf(initialProgram) }
    var isScreenOff by remember { mutableStateOf(false) }
    val isDeviceInteractive = com.beeregg2001.komorebi.media.LocalDeviceInteractive.current
    LaunchedEffect(isDeviceInteractive, isPiPMode) {
        if (!isDeviceInteractive || isPiPMode) isScreenOff = false
    }
    val fetchedDetail by videoPlayerViewModel.programDetail.collectAsState()

    val tiledThumbnailUrl by videoPlayerViewModel.tiledThumbnailUrl.collectAsState()
    val chapters by videoPlayerViewModel.chapters.collectAsState()
    val isLiveStream by videoPlayerViewModel.isLiveStream.collectAsState()

    val availableQualities by videoPlayerViewModel.availableQualities.collectAsState()
    val isQualitiesLoaded by videoPlayerViewModel.isQualitiesLoaded.collectAsState()
    val qualitiesProgramId by videoPlayerViewModel.qualitiesProgramId.collectAsState()
    val detailRequest by videoPlayerViewModel.programDetailRequest.collectAsState()
    val quickVideoCandidates by videoPlayerViewModel.quickVideoCandidates.collectAsState()
    val hdrRenderMode by videoPlayerViewModel.hdrRenderMode.collectAsState()
    val currentVideoQualityStr by settingsViewModel.videoQuality.collectAsState()
    val preferOriginalMpegTs by settingsViewModel.preferOriginalMpegTs.collectAsState()
    val backendType by settingsViewModel.backendType.collectAsState()

    val playerUiMode by settingsViewModel.playerUiMode.collectAsState()
    val isModern = playerUiMode == "MODERN"
    var isBuffering by remember { mutableStateOf(true) }

    LaunchedEffect(initialProgram.id, recordedPlaybackToken, backendType) {
        if (!recordedPlaybackFence.accepts()) return@LaunchedEffect
        currentProgram = initialProgram
        videoPlayerViewModel.fetchProgramDetail(initialProgram.id)
        if (backendType != "KONOMITV" || initialProgram.recordedVideo.containerFormat.isNotBlank()) {
            videoPlayerViewModel.fetchAvailableQualities(initialProgram)
        }
    }

    LaunchedEffect(fetchedDetail, recordedPlaybackToken) {
        if (recordedPlaybackFence.accepts() && fetchedDetail != null && fetchedDetail?.id == initialProgram.id) {
            videoPlayerViewModel.fetchAvailableQualities(fetchedDetail!!)
            currentProgram = fetchedDetail!!
        }
    }

    val qualityReady = isQualitiesLoaded && qualitiesProgramId == currentProgram.id &&
        (backendType != "KONOMITV" || currentProgram.recordedVideo.containerFormat.isNotBlank())
    val containerDetailError = detailRequest.error.takeIf {
        backendType == "KONOMITV" && initialProgram.recordedVideo.containerFormat.isBlank() &&
            detailRequest.programId == initialProgram.id
    }
    val qualityLoadError = if (qualityReady && availableQualities.isEmpty()) {
        context.getString(com.beeregg2001.komorebi.R.string.video_quality_load_failed)
    } else null
    val entryError = containerDetailError ?: qualityLoadError
    val detailRetryFocusRequester = remember { FocusRequester() }
    LaunchedEffect(entryError) {
        if (entryError != null) detailRetryFocusRequester.safeRequestFocus(TAG)
    }

    val isRecordingChasePlayback =
        currentProgram.isRecording || currentProgram.recordedVideo.status == "Recording"
    val effectiveInitialPositionMs = remember(
        currentProgram.id,
        currentProgram.recordingStartMargin,
        isRecordingChasePlayback,
        initialPositionMs
    ) {
        if (isRecordingChasePlayback && initialPositionMs <= 0L) {
            ((currentProgram.recordingStartMargin + 2.0).coerceAtLeast(0.0) * 1000.0).toLong()
        } else {
            initialPositionMs
        }
    }
    var playbackPositionMs by remember(currentProgram.id) {
        mutableLongStateOf(effectiveInitialPositionMs.coerceAtLeast(0L))
    }
    var playbackDurationMs by remember(currentProgram.id) { mutableLongStateOf(0L) }
    var bufferedPositionMs by remember(currentProgram.id) { mutableLongStateOf(0L) }
    var pendingPlayerResumePositionMs by remember(currentProgram.id) {
        mutableStateOf<Long?>(null)
    }
    var armedManualCmSkipTargetMs by remember(currentProgram.id) {
        mutableStateOf<Long?>(null)
    }
    val requiresRawMmtsPlayback = currentProgram.requiresRawMmtsPlayback
    var mmtsInitialQualityApplied by remember(currentProgram.id) { mutableStateOf(false) }
    val isHdrRenderModeSupported =
        requiresRawMmtsPlayback && videoPlayerViewModel.isHdrToSdrToneMappingSupported
    val enableHdrToSdrToneMapping =
        isHdrRenderModeSupported && hdrRenderMode == HdrToneMapping.RENDER_MODE_SDR

    val vs = rememberVideoPlayerState()
    var isStandbyPausedOsdPending by remember(currentProgram.id) { mutableStateOf(false) }
    val dataBroadcastingInput = rememberDataBroadcastingInputState(currentProgram.id)
    val dataBroadcastingChannel = remember(currentProgram) {
        currentProgram.toDataBroadcastingChannel()
    }
    val dataBroadcastingStore = remember(currentProgram.id) {
        B60DataBroadcastingStore().apply {
            beginSession(dataBroadcastingChannel.id)
        }
    }
    var isDataBroadcastingMode by rememberSaveable(currentProgram.id) {
        mutableStateOf(false)
    }
    var isDataBroadcastingBlank by rememberSaveable(currentProgram.id) {
        mutableStateOf(false)
    }
    var dataBroadcastingMediaPlane by remember(currentProgram.id) {
        mutableStateOf<B60MediaPlane?>(null)
    }
    var isB60CaptionSubscribed by remember(currentProgram.id) {
        mutableStateOf(false)
    }
    var dataBroadcastingRemoteSequence by rememberSaveable { mutableLongStateOf(0L) }
    var dataBroadcastingRemoteCommand by remember(currentProgram.id) {
        mutableStateOf<DataBroadcastingRemoteCommand?>(null)
    }
    var hasShownDataBroadcastingHint by rememberSaveable { mutableStateOf(false) }
    val isDataBroadcastingAvailable = requiresRawMmtsPlayback && vs.currentQuality.isRawMmts
    val isDataBroadcastingActive = isDataBroadcastingAvailable && isDataBroadcastingMode
    val dispatchDataBroadcastingRemoteKey: (String) -> Unit = { key ->
        dataBroadcastingRemoteSequence += 1L
        dataBroadcastingRemoteCommand = DataBroadcastingRemoteCommand(
            id = dataBroadcastingRemoteSequence,
            key = key
        )
    }
    val dispatchDataBroadcastingColorKey: (DataBroadcastingColorKey) -> Unit = { colorKey ->
        dispatchDataBroadcastingRemoteKey(recordedDataBroadcastingRemoteKey(colorKey))
    }
    val closeDataBroadcasting: () -> Unit = {
        isDataBroadcastingMode = false
        isDataBroadcastingBlank = false
        isB60CaptionSubscribed = false
        dataBroadcastingMediaPlane = null
        dataBroadcastingRemoteCommand = null
        dataBroadcastingInput.reset()
    }
    val openDataBroadcasting: () -> Unit = {
        if (isDataBroadcastingAvailable && !isDataBroadcastingMode) {
            isDataBroadcastingMode = true
            isDataBroadcastingBlank = false
            dataBroadcastingInput.reset()
            onSubMenuToggle(false)
            onShowControlsChange(false)
            if (!hasShownDataBroadcastingHint) {
                hasShownDataBroadcastingHint = true
                onShowToast(
                    context.getString(com.beeregg2001.komorebi.R.string.video_data_broadcast_hint)
                )
            }
        }
    }

    val autoCmSkipStr by settingsViewModel.autoCmSkip.collectAsState()
    val cmSkipMode = CmSkipMode.fromPreference(autoCmSkipStr)
    val recordedSeekStepSeconds by settingsViewModel.recordedSeekStepSeconds.collectAsState()
    SideEffect { vs.quickSeekStepMs = recordedSeekStepSeconds * 1_000L }

    LaunchedEffect(
        availableQualities,
        qualityReady,
        currentProgram.id,
        currentVideoQualityStr,
        preferOriginalMpegTs,
        requiresRawMmtsPlayback
    ) {
        if (qualityReady && availableQualities.isNotEmpty()) {
            val selected = chooseRecordedQuality(
                availableQualities = availableQualities,
                currentQuality = vs.currentQuality,
                savedQuality = currentVideoQualityStr,
                preferOriginalMpegTs = preferOriginalMpegTs == "ON",
                isMmtRecording = requiresRawMmtsPlayback,
                mmtsInitialQualityApplied = mmtsInitialQualityApplied,
            )
            val wasAvailable = availableQualities.any { it.value == vs.currentQuality.value }
            vs.currentQuality = selected
            if (shouldPersistRecordedQuality(selected, currentVideoQualityStr, wasAvailable)) {
                videoPlayerViewModel.saveVideoQuality(selected.value)
            }
            if (requiresRawMmtsPlayback) mmtsInitialQualityApplied = true
        }
    }

    val commentSpeedStr by settingsViewModel.commentSpeed.collectAsState()
    val commentFontSizeStr by settingsViewModel.commentFontSize.collectAsState()
    val commentOpacityStr by settingsViewModel.commentOpacity.collectAsState()
    val commentMaxLinesStr by settingsViewModel.commentMaxLines.collectAsState()
    val commentDefaultDisplayStr by settingsViewModel.commentDefaultDisplay.collectAsState()
    val commentEngineStr by settingsViewModel.commentEngine.collectAsState()
    val subtitleCommentLayer by settingsViewModel.subtitleCommentLayer.collectAsState()
    val videoSubtitleDefaultStr by settingsViewModel.videoSubtitleDefault.collectAsState()
    val videoPlaybackSpeedStr by settingsViewModel.videoPlaybackSpeed.collectAsState()
    val playerClockMode by settingsViewModel.playerClockMode.collectAsState()
    val dataBroadcastingSettings by settingsViewModel.dataBroadcastingSettings.collectAsState()
    val timeFormat by settingsViewModel.timeFormat.collectAsState()

    val commentSpeed = commentSpeedStr.toFloatOrNull() ?: 1.0f
    val commentFontSizeScale = commentFontSizeStr.toFloatOrNull() ?: 1.0f
    val commentOpacity = commentOpacityStr.toFloatOrNull() ?: 1.0f
    val commentMaxLines = commentMaxLinesStr.toIntOrNull() ?: 0
    val commentEngine = remember(commentEngineStr) { DanmakuEngineMode.fromId(commentEngineStr) }

    LaunchedEffect(commentDefaultDisplayStr) {
        vs.isCommentEnabled = commentDefaultDisplayStr == "ON"
    }
    LaunchedEffect(videoSubtitleDefaultStr) {
        vs.isSubtitleEnabled = videoSubtitleDefaultStr == "ON"
    }


    val allComments = rememberRecordedComments(
        currentProgram, recordedPlaybackFence, videoPlayerViewModel, onShowToast
    )
    val isEmulator =
        remember { Build.FINGERPRINT.startsWith("generic") || Build.MODEL.contains("google_sdk") }
    var currentSessionId by remember(recordedPlaybackToken, vs.currentQuality.value, isRecordingChasePlayback) {
        mutableStateOf(UUID.randomUUID().toString())
    }
    val currentStreamUrlRef = remember(recordedPlaybackToken) { AtomicReference<String?>(null) }
    val recordedCaptions = com.beeregg2001.komorebi.ui.subtitle.rememberRecordedCaptionState(recordedPlaybackToken to currentProgram.id)
    val captionSourceGeneration = recordedCaptions.timeline.generation
    var subtitleLanguages by remember(recordedPlaybackToken) {
        mutableStateOf(emptyList<NativeCaptionLanguage>())
    }
    var currentSubtitleLanguageId by remember(recordedPlaybackToken) { mutableIntStateOf(1) }

    var sourceRequest by remember(recordedPlaybackFence.identity, vs.currentQuality.value) {
        mutableStateOf<PlaybackSourceRequest>(PlaybackSourceRequest.Ready)
    }
    val showSourceFeedback = sourceRequest != PlaybackSourceRequest.Ready && !isRecordedSwitching && entryError == null
    val ui = remember { RecordedPlayerUiState() }
    var subtitleAvoidanceObstacles by remember { mutableStateOf(emptyList<Rect>()) }

    var videoWidth by remember { mutableStateOf(0) }
    var videoHeight by remember { mutableStateOf(0) }
    var pixelWidthHeightRatio by remember { mutableStateOf(1f) }

    var isSeekingPreviewVisible by remember { mutableStateOf(false) }
    var seekingPreviewJob by remember { mutableStateOf<Job?>(null) }

    val openProgramInfo: () -> Unit = {
        ui.infoFromMenu = isSubMenuOpen
        ui.infoFromButton = false
        onSubMenuToggle(false)
        ui.isProgramInfoOpen = true
        onShowControlsChange(true)
    }
    val closeProgramInfo: () -> Unit = {
        ui.isProgramInfoOpen = false
        onShowControlsChange(true)
        if (ui.infoFromMenu) onSubMenuToggle(true)
        scope.launch {
            delay(150)
            (if (ui.infoFromMenu) ui.subMenuFocusRequester else if (ui.infoFromButton) ui.infoFocusRequester else ui.mainFocusRequester).safeRequestFocus(TAG)
        }
    }

    val isSubOverlayOpen =
        isSubMenuOpen || isSceneSearchOpen || ui.isChapterListOpen || ui.isKeyframeGridOpen || ui.isProgramInfoOpen || ui.isModernSettingsOpen || showSourceFeedback
    val subtitleAvoidanceProgressState = animateFloatAsState(
        targetValue = if (
            showControls &&
            !isSubOverlayOpen &&
            vs.crop.mode == PlayerCropMode.HIDDEN &&
            subtitleAvoidanceObstacles.isNotEmpty()
        ) {
            1f
        } else {
            0f
        },
        animationSpec = tween(durationMillis = 180),
        label = "playerControlsSubtitleAvoidance"
    )

    val buildVideoMediaItem: (String) -> MediaItem = { url ->
        val mediaItemBuilder = MediaItem.Builder().setUri(url)
        if (
            url.contains("/raw-mmts/mpegts") ||
            url.substringBefore('?').endsWith("/download")
        ) {
            mediaItemBuilder.setMimeType(MimeTypes.VIDEO_MP2T)
        } else if (url.contains("/api/streams/") || url.contains("/api/videos/") || url.contains("konomi.tv") || url.contains(
                "m3u8"
            )
        ) {
            mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            if (isRecordingChasePlayback) {
                mediaItemBuilder.setLiveConfiguration(
                    MediaItem.LiveConfiguration.Builder()
                        .setTargetOffsetMs(CHASE_PLAYBACK_TARGET_LIVE_OFFSET_MS)
                        .setMinOffsetMs(CHASE_PLAYBACK_MIN_LIVE_OFFSET_MS)
                        .setMaxOffsetMs(CHASE_PLAYBACK_MAX_LIVE_OFFSET_MS)
                        .setMinPlaybackSpeed(1f)
                        .setMaxPlaybackSpeed(1f)
                        .build()
                )
            }
        }
        mediaItemBuilder.build()
    }

    val triggerSeekingPreview: () -> Unit = {
        isSeekingPreviewVisible = true
        seekingPreviewJob?.cancel()
        seekingPreviewJob = scope.launch { delay(2000); isSeekingPreviewVisible = false }
    }

    val isBackground = remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasHandledPlaybackEnd by remember(currentProgram.id) { mutableStateOf(false) }
    var hasAutoStartedNextEpisode by remember(currentProgram.id) { mutableStateOf(false) }
    var isNextEpisodeCountdownCancelled by remember(currentProgram.id) { mutableStateOf(false) }
    var nextEpisodeProgramForEnd by remember(currentProgram.id) { mutableStateOf<RecordedProgram?>(null) }
    var openQuickVideosOnSubMenuOpen by remember(currentProgram.id) { mutableStateOf(false) }
    val isNextEpisodeLandingEligible = remember(currentProgram.id, currentProgram.genres) {
        isNextEpisodeLandingEligible(currentProgram)
    }

    val handlePlaybackEnded: () -> Unit = {
        if (!hasHandledPlaybackEnd) {
            hasHandledPlaybackEnd = true
            val nextEpisode = nextEpisodeProgramForEnd
            if (
                isNextEpisodeLandingEligible &&
                nextEpisode != null &&
                !hasAutoStartedNextEpisode &&
                !isNextEpisodeCountdownCancelled
            ) {
                hasAutoStartedNextEpisode = true
                onProgramSelect(nextEpisode, RecordedProgramSelectionReason.NextEpisode)
            } else {
                openQuickVideosOnSubMenuOpen = true
                onPlaybackEnded()
                onSubMenuToggle(true)
                onShowControlsChange(false)
            }
        }
    }

    val switchFailureBudget = remember(recordedPlaybackToken, isRecordedSwitching) {
        RecordedSwitchFailureBudget().takeIf { isRecordedSwitching }
    }
    val networkAvailableRef = remember { AtomicBoolean(isNetworkAvailable) }
    SideEffect { networkAvailableRef.set(isNetworkAvailable) }
    // Connectivity ownership follows the player/program lifetime so error
    // callbacks and the online-edge effect share one recovery gate.
    val networkRecoveryGate = remember(currentProgram.id) {
        RecordedNetworkRecoveryGate(initiallyAvailable = isNetworkAvailable)
    }
    var isWaitingForNetworkRecovery by remember(currentProgram.id) {
        mutableStateOf(false)
    }
    var initialUrlRetryNonce by remember(recordedPlaybackToken) { mutableIntStateOf(0) }
    val currentPlaybackFence by rememberUpdatedState(recordedPlaybackFence)
    val currentTerminalSwitchFailure by rememberUpdatedState(onRecordedSwitchTerminalFailure)
    // 録画ファイル直接再生 (オリジナル画質の MPEG-TS) では、シーク先のバイト位置を HonomiTV 側で解決する。
    // ファイルサイズ比例の推定だと可変ビットレートの録画で数十秒〜数分手前に着地し、再生再開が大きく遅れるため。
    val usesResolvedByteSeek = (!isLiveStream || isRecordingChasePlayback) &&
        currentProgram.recordedVideo.containerFormat.equals("MPEG-TS", ignoreCase = true) &&
        vs.currentQuality.value == StreamQuality.ORIGINAL_MPEG_TS_VALUE
    val seekResolver = remember(currentProgram.id, usesResolvedByteSeek) {
        RecordedSeekResolver(
            videoId = currentProgram.id,
            enabled = usesResolvedByteSeek,
            resolvePosition = { videoId, timeSeconds ->
                videoPlayerViewModel.resolveSeekPosition(videoId, timeSeconds)
            },
        )
    }
    val tsRecoveryEnabled = usesResolvedByteSeek && !isRecordingChasePlayback && !isLiveStream &&
        currentProgram.recordedVideo.videoCodec.equals("MPEG-2", ignoreCase = true)
    val tsRecoveryPolicy = remember(recordedPlaybackFence.identity, vs.currentQuality.value, enableHdrToSdrToneMapping) {
        RecordedTsRecoveryPolicy()
    }
    val sourceBytesRead = remember(tsRecoveryPolicy) { AtomicLong(0L) }
    var tsRecoveryFailure by remember(tsRecoveryPolicy) { mutableStateOf<String?>(null) }
    var serverErrorRetryCount by remember(recordedPlaybackFence.identity, vs.currentQuality.value) {
        mutableIntStateOf(0)
    }
    val renewStreamSession: suspend (ExoPlayer) -> Boolean = { player ->
        if (!currentPlaybackFence.accepts() || currentProgram.id == 0 || vs.currentQuality.value.isBlank()) {
            false
        } else {
            val rawPosition = player.currentPosition
            val resumePositionMs = if (rawPosition == C.TIME_UNSET || rawPosition < 0L) {
                playbackPositionMs
            } else if (isLiveStream && !isRecordingChasePlayback) {
                vs.playbackOffsetMs + rawPosition
            } else {
                rawPosition
            }.coerceAtLeast(0L)

            val newSessionId = UUID.randomUUID().toString()
            currentSessionId = newSessionId
            vs.playbackOffsetMs = resumePositionMs
            isBuffering = true
            val newUrl = videoPlayerViewModel.resolveStreamUrl(
                currentProgram.id, vs.currentQuality.value, newSessionId,
                resumePositionMs / 1000.0, isRecordingChasePlayback,
            )
            if (!currentPlaybackFence.accepts() || newUrl.isEmpty()) {
                false
            } else {
                Log.i(TAG, "Recovered expired stream session for video=${currentProgram.id}, quality=${vs.currentQuality.value}")
                currentStreamUrlRef.set(newUrl)
                val mediaItem = buildVideoMediaItem(newUrl)
                if (resumePositionMs > 0L && (!isLiveStream || isRecordingChasePlayback)) {
                    player.setMediaItem(mediaItem, seekResolver.resolve(resumePositionMs))
                } else {
                    player.setMediaItem(mediaItem)
                }
                player.prepare()
                player.playWhenReady = true
                true
            }
        }
    }
    val recoverExpiredStreamSession: suspend (ExoPlayer) -> Boolean = { player ->
        if (
            networkRecoveryGate.onFailure(
                RecordedNetworkRetry.RenewStreamSession,
                networkAvailableRef.get(),
            ) == RecordedNetworkRecoveryDecision.WaitForNetwork
        ) {
            isWaitingForNetworkRecovery = true
            true
        } else {
            renewStreamSession(player)
        }
    }
    val dataBroadcastingCallback = remember(
        dataBroadcastingStore,
        recordedPlaybackFence.identity
    ) {
        FencedB60DataBroadcastingCallback(dataBroadcastingStore, recordedPlaybackFence)
    }
    var videoTracks by remember(currentProgram.id) { mutableStateOf(androidx.media3.common.Tracks.EMPTY) }
    val exoPlayer = rememberManagedExoPlayer(
        program = currentProgram,
        seekResolutionRef = seekResolver.resolutionRef,
        sourceBytesRead = sourceBytesRead,
        recordedPlaybackFence = recordedPlaybackFence,
        vs = vs,
        isLiveStream = isLiveStream,
        scope = scope,
        onSubtitleCue = { recordedCaptions.timeline.offer(captionSourceGeneration, it) },
        subtitleLanguageId = currentSubtitleLanguageId,
        subtitleResetSerial = recordedCaptions.resetSerial,
        onSubtitleLanguagesChanged = { subtitleLanguages = it },
        onVideoTracksChanged = { videoTracks = it },
        onVideoSizeChanged = { w, h, ratio ->
            videoWidth = w
            videoHeight = h
            pixelWidthHeightRatio = ratio
        },
        onBufferingChanged = { buffering ->
            isBuffering = buffering
            if (!buffering && tsRecoveryFailure == null) {
                serverErrorRetryCount = 0
            }
        },
        settingsViewModel = settingsViewModel,
        onPlaybackEnded = {
            handlePlaybackEnded()
        },
        dataBroadcastingCallback = dataBroadcastingCallback,
        enableHdrToSdrToneMapping = enableHdrToSdrToneMapping,
        isNetworkAvailable = networkAvailableRef::get,
        onStreamSessionExpired = recoverExpiredStreamSession,
        onPlayerErrorRecovery = { player, error ->
            if (HdrToneMapping.rejectionCause(error) != null) {
                val currentPosition = player.currentPosition
                    .takeUnless { it == C.TIME_UNSET || it < 0L }
                    ?: playbackPositionMs
                pendingPlayerResumePositionMs = currentPosition
                playbackPositionMs = currentPosition
                videoPlayerViewModel.setHdrRenderMode(HdrToneMapping.RENDER_MODE_ORIGINAL)
                onShowToast(
                    context.getString(com.beeregg2001.komorebi.R.string.video_tone_mapping_failed)
                )
                return@rememberManagedExoPlayer PlayerErrorRecovery.Handled
            }
            if (tsRecoveryEnabled && error.isTsDamageError()) {
                tsRecoveryPolicy.failureReason = if (error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED) {
                    context.getString(com.beeregg2001.komorebi.R.string.video_decode_failed, error.errorCodeName)
                } else {
                    context.getString(com.beeregg2001.komorebi.R.string.video_parse_failed, error.errorCodeName)
                }
                tsRecoveryPolicy.pendingError = true
                return@rememberManagedExoPlayer PlayerErrorRecovery.Handled
            }
            val networkRetry = RecordedNetworkRetry.RenewStreamSession
            if (
                networkRecoveryGate.onFailure(networkRetry, networkAvailableRef.get()) ==
                RecordedNetworkRecoveryDecision.WaitForNetwork
            ) {
                isWaitingForNetworkRecovery = true
                return@rememberManagedExoPlayer PlayerErrorRecovery.Handled
            }
            val token = currentPlaybackFence.tokenOrNull()
            if (!currentPlaybackFence.accepts() || token == null) return@rememberManagedExoPlayer PlayerErrorRecovery.UseDefault
            val budget = switchFailureBudget
            if (budget == null) {
                val httpStatusCode = error.httpResponseCodeOrNull()
                if (httpStatusCode != null && httpStatusCode >= 500) {
                    serverErrorRetryCount += 1
                    if (serverErrorRetryCount <= 2 && renewStreamSession(player)) {
                        return@rememberManagedExoPlayer PlayerErrorRecovery.Handled
                    }
                    isBuffering = false
                    tsRecoveryFailure = context.getString(com.beeregg2001.komorebi.R.string.video_generation_failed, httpStatusCode)
                    onShowControlsChange(true)
                    return@rememberManagedExoPlayer PlayerErrorRecovery.Handled
                }
                return@rememberManagedExoPlayer PlayerErrorRecovery.UseDefault
            }
            val decision = if (error.hasHttpResponseCode(422)) budget.onHttp422() else budget.onPlaybackError()
            when (decision) {
                RecordedSwitchFailureDecision.RenewSession -> {
                    if (renewStreamSession(player)) PlayerErrorRecovery.Handled else {
                        val terminal = budget.onSessionRenewalUrlUnavailable()
                            as RecordedSwitchFailureDecision.Terminal
                        currentTerminalSwitchFailure(token, terminal.failure)
                        PlayerErrorRecovery.Handled
                    }
                }
                RecordedSwitchFailureDecision.Reprepare -> PlayerErrorRecovery.Reprepare
                is RecordedSwitchFailureDecision.Terminal -> {
                    currentTerminalSwitchFailure(token, decision.failure)
                    PlayerErrorRecovery.Handled
                }
                RecordedSwitchFailureDecision.RetryInitialUrl -> PlayerErrorRecovery.Handled
            }
        },
        onStopOrDispose = { player ->
            val pendingPositionMs = vs.pendingSeekPositionMs
            // 画質の初期化中に作られた空の Player は、Raw MMTS Player への
            // 再構築時に dispose される。未準備の0秒でレジューム位置を消さず、
            // シーク中なら底層 Player の旧位置より UI の最終目標を優先する。
            if (shouldPersistWatchHistory() && (player.mediaItemCount > 0 || pendingPositionMs != null)) {
                val rawPosition = player.currentPosition
                val posMs = resolvePersistablePlaybackPositionMs(
                    pendingSeekPositionMs = pendingPositionMs,
                    rawPlayerPositionMs = rawPosition.takeUnless { it == C.TIME_UNSET },
                    fallbackPositionMs = playbackPositionMs,
                    isPlayerReady = player.playbackState == Player.STATE_READY,
                    isLiveStream = isLiveStream,
                    isRecordingChasePlayback = isRecordingChasePlayback,
                    playbackOffsetMs = vs.playbackOffsetMs
                )
                // A legitimate renderer/source reconstruction must resume the
                // old instance's last UI/pending position instead of asking
                // the new, empty player (which necessarily reports zero).
                playbackPositionMs = posMs
                videoPlayerViewModel.updateWatchHistory(currentProgram, posMs / 1000.0)
            }
        },
        onPausedAfterStandby = {
            isStandbyPausedOsdPending = true
            onShowControlsChange(true)
        },
    )

    RecordedTsRecovery(
        player = exoPlayer,
        enabled = tsRecoveryEnabled,
        networkAvailable = isNetworkAvailable,
        fence = recordedPlaybackFence,
        policy = tsRecoveryPolicy,
        bytesRead = sourceBytesRead,
        resolver = seekResolver,
        onSeek = { recordedCaptions.seek() },
        onFailure = { message -> isBuffering = false; tsRecoveryFailure = message; onShowControlsChange(true) },
    )

    com.beeregg2001.komorebi.ui.screensaver.TrackPlayerIdle(exoPlayer, currentProgram.title, currentProgram.channel?.name.orEmpty())


    LaunchedEffect(exoPlayer, isScreenOff) {
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, isScreenOff)
            .build()
    }

    LaunchedEffect(exoPlayer, videoPlaybackSpeedStr) {
        val saved = videoPlaybackSpeedStr.toFloatOrNull()?.takeIf { it in PLAYBACK_SPEEDS } ?: 1.0f
        vs.currentSpeed = saved
        exoPlayer.setPlaybackSpeed(saved)
    }

    val showHdrRenderMode = isHdrRenderModeSupported &&
        rememberHlgToneMappingContent(videoTracks, currentProgram.id)

    LaunchedEffect(isNetworkAvailable, exoPlayer, networkRecoveryGate, recordedPlaybackToken) {
        when (val decision = networkRecoveryGate.onNetworkChanged(isNetworkAvailable)) {
            is RecordedNetworkRecoveryDecision.Retry -> when (decision.operation) {
                RecordedNetworkRetry.ResolveInitialUrl -> initialUrlRetryNonce++
                RecordedNetworkRetry.RepreparePlayer -> {
                    delay(500L)
                    if (!currentPlaybackFence.accepts()) return@LaunchedEffect
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                    isWaitingForNetworkRecovery = false
                }
                RecordedNetworkRetry.RenewStreamSession -> {
                    // The old playlist may have expired while offline. Mint a
                    // fresh session instead of preparing the stale URL.
                    delay(500L)
                    var renewed = renewStreamSession(exoPlayer)
                    if (!renewed && networkAvailableRef.get()) {
                        delay(1_000L)
                        renewed = renewStreamSession(exoPlayer)
                    }
                    if (!renewed) {
                        if (!networkAvailableRef.get()) {
                            networkRecoveryGate.onFailure(
                                RecordedNetworkRetry.RenewStreamSession,
                                networkAvailable = false,
                            )
                        } else {
                            isWaitingForNetworkRecovery = false
                            currentPlaybackFence.tokenOrNull()?.let { token ->
                                if (currentPlaybackFence.accepts()) currentTerminalSwitchFailure(
                                    token, RecordedSwitchTerminalFailure.SessionRenewalFailed,
                                )
                            }
                        }
                    } else {
                        isWaitingForNetworkRecovery = false
                    }
                }
            }
            else -> Unit
        }
    }

    // A player can transition through READY more than once while buffering or
    // renewing a stream. Root only needs the first READY for this program to
    // commit a pending A -> B handoff, so report it exactly once.
    val currentOnProgramReady by rememberUpdatedState(onProgramReady)
    var hasReportedProgramReady by remember(recordedPlaybackToken) { mutableStateOf(false) }
    var renderedFrameGeneration by remember(exoPlayer, recordedPlaybackToken) { mutableIntStateOf(0) }
    var isActuallyPlaying by remember(exoPlayer, recordedPlaybackToken) {
        mutableStateOf(exoPlayer.isPlaying)
    }
    DisposableEffect(exoPlayer, recordedPlaybackToken) {
        fun reportReadyOnce() {
            val token = currentPlaybackFence.tokenOrNull()
            if (!hasReportedProgramReady && token != null && currentPlaybackFence.accepts()) {
                hasReportedProgramReady = true
                networkRecoveryGate.onReady()
                isWaitingForNetworkRecovery = false
                currentOnProgramReady(currentProgram.id, token)
            }
        }

        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                renderedFrameGeneration++
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) reportReadyOnce()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isActuallyPlaying = isPlaying
            }
        }
        exoPlayer.addListener(listener)
        isActuallyPlaying = exoPlayer.isPlaying
        if (exoPlayer.playbackState == Player.STATE_READY) reportReadyOnce()
        onDispose { exoPlayer.removeListener(listener) }
    }

    com.beeregg2001.komorebi.ui.subtitle.UpdateRecordedCaptionState(
        recordedCaptions, vs.isSubtitleEnabled, currentSubtitleLanguageId, exoPlayer,
    ) { exoPlayer.currentPosition }
    val subtitleCue = recordedCaptions.caption
    val superimposeCue = recordedCaptions.superimpose

    val positionReaders = recordedPositionReaders(
        player = exoPlayer,
        retainedPositionMs = { playbackPositionMs },
        isLiveStream = isLiveStream,
        isRecordingChasePlayback = isRecordingChasePlayback,
        playbackOffsetMs = { vs.playbackOffsetMs },
    )
    val getCurrentPositionMs = positionReaders.current
    val getBufferedPositionMs = positionReaders.buffered

    // This state feeds playback recovery and persistence.  Display-only progress is
    // sampled by PlayerControls while visible so it cannot recompose the whole player.
    val playbackStatePollIntervalMs = IDLE_PLAYBACK_STATE_POLL_MS
    LaunchedEffect(
        exoPlayer,
        currentProgram.id,
        isLiveStream,
        isRecordingChasePlayback,
        playbackStatePollIntervalMs
    ) {
        while (isActive) {
            val currentPosition = getCurrentPositionMs()
            if (vs.pendingSeekPositionMs == null) {
                playbackPositionMs = currentPosition
            }

            bufferedPositionMs = getBufferedPositionMs()

            val rawDuration = exoPlayer.duration
            if (rawDuration != C.TIME_UNSET && rawDuration > 0L) {
                playbackDurationMs = if (isLiveStream && !isRecordingChasePlayback) {
                    vs.playbackOffsetMs + rawDuration
                } else {
                    rawDuration
                }.coerceAtLeast(playbackDurationMs)
            }

            delay(playbackStatePollIntervalMs)
        }
    }

    val konomiIp by settingsViewModel.konomiIp.collectAsState(initial = "")
    val konomiPort by settingsViewModel.konomiPort.collectAsState(initial = "")
    val edcbPlayMethod by settingsViewModel.edcbRecordPlayMethod.collectAsState()
    val isEdcbDirect = (backendType == "EDCB" && edcbPlayMethod == "DIRECT")

    val systemArtworkUrl = remember(
        currentProgram.id,
        currentProgram.directThumbnailUrl,
        currentProgram.apiThumbnailUrl,
        backendType,
        konomiIp,
        konomiPort
    ) {
        currentProgram.directThumbnailUrl
            ?: currentProgram.apiThumbnailUrl
            ?: if (currentProgram.id != 0) {
                UrlBuilder.getThumbnailUrl(
                    backendType,
                    konomiIp,
                    konomiPort,
                    currentProgram.id.toString()
                )
            } else null
    }
    val deferredSeek = remember(exoPlayer, recordedPlaybackFence.identity, vs.currentQuality.value) {
        DeferredRecordedSeek()
    }
    val getEffectivePositionMs = { deferredSeek.targetMs ?: vs.pendingSeekPositionMs ?: getCurrentPositionMs() }

    val usesSerializedRawMmtsSeek = requiresRawMmtsPlayback && vs.currentQuality.isRawMmts
    val usesMmtServerTimeline = requiresRawMmtsPlayback &&
        vs.currentQuality.value == StreamQuality.RECORDED_COPY_HLS_VALUE
    val usesExtractorByteSeek = isEdcbDirect || usesSerializedRawMmtsSeek || (
        currentProgram.recordedVideo.containerFormat.equals("MPEG-TS", ignoreCase = true) &&
            vs.currentQuality.value == StreamQuality.ORIGINAL_MPEG_TS_VALUE
        )
    val rawMmtsSeekCoordinator = remember(exoPlayer, currentProgram.id) {
        RawMmtsSeekCoordinator()
    }
    var pendingRawMmtsSeekJob by remember(exoPlayer, currentProgram.id) {
        mutableStateOf<Job?>(null)
    }
    var activeRawMmtsSeekPositionMs by remember(exoPlayer, currentProgram.id) {
        mutableStateOf<Long?>(null)
    }
    var seekResolveJob by remember(exoPlayer, currentProgram.id) {
        mutableStateOf<Job?>(null)
    }

    fun scheduleRawMmtsSeekCommit() {
        pendingRawMmtsSeekJob?.cancel()
        pendingRawMmtsSeekJob = scope.launch {
            delay(RAW_MMTS_SEEK_DEBOUNCE_MS)
            rawMmtsSeekCoordinator.beginNext()?.let { targetMs ->
                activeRawMmtsSeekPositionMs = targetMs
                exoPlayer.seekTo(targetMs)
            }
            pendingRawMmtsSeekJob = null
        }
    }

    LaunchedEffect(exoPlayer, activeRawMmtsSeekPositionMs) {
        val activeTargetMs = activeRawMmtsSeekPositionMs ?: return@LaunchedEffect
        val startedAt = SystemClock.elapsedRealtime()
        delay(RAW_MMTS_SEEK_MIN_SETTLE_MS)
        while (isActive) {
            val playbackSettled =
                (exoPlayer.playbackState == Player.STATE_READY ||
                    exoPlayer.playbackState == Player.STATE_ENDED)
            if (playbackSettled) break
            if (SystemClock.elapsedRealtime() - startedAt >= RAW_MMTS_SEEK_SETTLE_TIMEOUT_MS) {
                Log.w(TAG, "Raw MMTS seek settle timed out at position_ms=$activeTargetMs")
                break
            }
            delay(50L)
        }

        val hasQueuedTarget = rawMmtsSeekCoordinator.finish(activeTargetMs)
        activeRawMmtsSeekPositionMs = null
        if (hasQueuedTarget) {
            scheduleRawMmtsSeekCommit()
        } else if (vs.pendingSeekPositionMs == activeTargetMs) {
            vs.pendingSeekPositionMs = null
        }
    }

    DisposableEffect(exoPlayer, currentProgram.id) {
        onDispose {
            pendingRawMmtsSeekJob?.cancel()
            pendingRawMmtsSeekJob = null
            seekResolveJob?.cancel()
            rawMmtsSeekCoordinator.reset()
        }
    }

    val totalDurationForControls =
        if (isRecordingChasePlayback) {
            resolveRecordingChaseTimelineDurationMs(playbackDurationMs)
        } else {
            resolveCompletedRecordingTimelineDurationMs(
                usesNativeMmtDuration = usesSerializedRawMmtsSeek || usesMmtServerTimeline,
                konomiReportedDurationMs =
                    (currentProgram.recordedVideo.duration * 1000).toLong(),
                nativePlayerDurationMs = playbackDurationMs,
                playbackPositionMs = playbackPositionMs,
                bufferedPositionMs = bufferedPositionMs,
            )
        }
    val trustedPlaybackEndDurationMs =
        if (isRecordingChasePlayback) {
            0L
        } else {
            resolveCompletedRecordingAutomationDurationMs(
                requiresRawMmtsPlayback = requiresRawMmtsPlayback,
                isRawMmtsPlayback = usesSerializedRawMmtsSeek,
                isMmtCopyHlsPlayback = usesMmtServerTimeline,
                konomiReportedDurationMs =
                    (currentProgram.recordedVideo.duration * 1000).toLong(),
                nativePlayerDurationMs = playbackDurationMs,
            )
        }

    val historyPlaybackDurationMs by rememberUpdatedState(trustedPlaybackEndDurationMs)

    LaunchedEffect(isSubMenuOpen, currentProgram.id) {
        if (!isSubMenuOpen) openQuickVideosOnSubMenuOpen = false
    }

    LaunchedEffect(currentProgram.id, trustedPlaybackEndDurationMs) {
        if (
            trustedPlaybackEndDurationMs <= PLAYBACK_END_FALLBACK_WINDOW_MS
        ) {
            return@LaunchedEffect
        }
        while (isActive && !hasHandledPlaybackEnd) {
            val remainingMs = trustedPlaybackEndDurationMs - getCurrentPositionMs()
            if (remainingMs in 0..PLAYBACK_END_FALLBACK_WINDOW_MS) {
                delay(remainingMs + PLAYBACK_END_FALLBACK_GRACE_MS)
                if (
                    !hasHandledPlaybackEnd &&
                    exoPlayer.playbackState == Player.STATE_READY &&
                    getCurrentPositionMs() >= trustedPlaybackEndDurationMs - 1_500L
                ) {
                    handlePlaybackEnded()
                }
            }
            delay(500L)
        }
    }

    val canOpenSceneSearch =
        !isRecordingChasePlayback &&
                currentProgram.recordedVideo.hasKeyFrames != false &&
                !tiledThumbnailUrl.isNullOrBlank() &&
                totalDurationForControls > 0L

    var manuallySelectedCm by remember(recordedPlaybackToken) { mutableStateOf<ChapterInfo?>(null) }
    val performSeek: (Long) -> Unit = seek@ { targetMs: Long ->
        if (!currentPlaybackFence.accepts()) return@seek
        // プレイリスト未取得時に推測した位置へシークしない。
        if (isRecordingChasePlayback && totalDurationForControls <= 0L) return@seek
        manuallySelectedCm = chapters.firstOrNull {
            it.isCm && targetMs >= it.startTimeMs && targetMs < it.endTimeMs
        }
        if (usesExtractorByteSeek && !exoPlayer.isCurrentMediaItemSeekable) {
            if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@seek
            deferredSeek.request(targetMs.coerceIn(0L,
                if (totalDurationForControls > 0L) totalDurationForControls else Long.MAX_VALUE))
            return@seek
        }
        deferredSeek.cancel()
        recordedCaptions.seek()
        val resumeAfterFailure = tsRecoveryFailure != null || exoPlayer.playerError != null
        tsRecoveryFailure = null
        tsRecoveryPolicy.userSeek()
        val safeTarget = targetMs.coerceIn(
            0L,
            if (totalDurationForControls > 0) totalDurationForControls else Long.MAX_VALUE
        )
        // 一瞬だけpendingSeekに記録してUI表示をサクサク進める
        vs.pendingSeekPositionMs = safeTarget
        playbackPositionMs = safeTarget
        if (!usesSerializedRawMmtsSeek) {
            scope.launch {
                delay(800)
                if (vs.pendingSeekPositionMs == safeTarget) {
                    vs.pendingSeekPositionMs = null
                }
            }
        }

        if (isLiveStream && !isRecordingChasePlayback) {
            seekResolveJob?.cancel()
            sourceRequest = PlaybackSourceRequest.Pending()
            seekResolveJob = scope.launch {
                isBuffering = true; exoPlayer.pause()
                vs.playbackOffsetMs = safeTarget
                val newOffsetSec = safeTarget / 1000.0
                val source = videoPlayerViewModel.resolvePlaybackSource(
                    currentProgram.id,
                    vs.currentQuality.value,
                    currentSessionId,
                    newOffsetSec,
                    isRecordingChasePlayback
                )
                if (!currentPlaybackFence.accepts()) return@launch
                val newUrl = source.url
                if (newUrl.isNotBlank()) {
                    sourceRequest = PlaybackSourceRequest.Ready
                    currentStreamUrlRef.set(newUrl)
                    exoPlayer.setMediaItem(buildVideoMediaItem(newUrl))
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                } else {
                    pendingPlayerResumePositionMs = safeTarget
                    isBuffering = false
                    sourceRequest = PlaybackSourceRequest.Failed(source.failure
                        ?: com.beeregg2001.komorebi.common.userFacingFailure(null, "RECORDED_SOURCE"))
                }
            }
        } else {
            val commitSeek = {
                // サーバーでキーフレーム位置を解決してからシークする (解決できなければ従来通り比例シーク)
                seekResolveJob?.cancel()
                seekResolveJob = scope.launch {
                    val resolvedTargetMs = seekResolver.resolve(safeTarget)
                    if (!currentPlaybackFence.accepts()) return@launch
                    exoPlayer.seekTo(resolvedTargetMs)
                    if (exoPlayer.playbackState == Player.STATE_IDLE) {
                        exoPlayer.prepare()
                    }
                    if (resumeAfterFailure) exoPlayer.playWhenReady = true
                }
                if (currentProgram.id != 0) {
                    videoPlayerViewModel.updateWatchHistory(
                        currentProgram,
                        safeTarget / 1_000.0
                    )
                }
            }
            if (usesSerializedRawMmtsSeek) {
                rawMmtsSeekCoordinator.request(safeTarget)
                if (currentProgram.id != 0) {
                    // Player がまだ旧位置で BUFFERING 中でも、退出時に失わないよう
                    // 最終 UI 目標を先にチェックポイントする。
                    videoPlayerViewModel.updateWatchHistory(
                        currentProgram,
                        safeTarget / 1_000.0
                    )
                }
                scheduleRawMmtsSeekCommit()
            } else {
                commitSeek()
            }
        }
        Unit
    }

    AwaitRecordedSeek(
        pending = deferredSeek,
        player = exoPlayer,
        playbackIdentity = currentSessionId,
        isCurrent = { currentPlaybackFence.accepts() },
        commit = performSeek,
    )

    val skipToNextChapter = {
        val basePos = getEffectivePositionMs()
        val nextChapter = chapters.find { it.startTimeMs > basePos + 3000 }
        if (nextChapter != null) {
            performSeek(nextChapter.startTimeMs)
        } else {
            onShowToast(context.getString(com.beeregg2001.komorebi.R.string.video_no_next_chapter))
        }
    }

    val skipToPreviousChapter = {
        val basePos = getEffectivePositionMs()
        val reversedChapters = chapters.sortedByDescending { it.startTimeMs }
        val prevChapter = reversedChapters.find { it.startTimeMs < basePos - 5000 }
        if (prevChapter != null) {
            performSeek(prevChapter.startTimeMs)
        } else {
            performSeek(0L)
        }
    }

    val currentAutoCmSeek by rememberUpdatedState(performSeek)
    val currentAutoCmToast by rememberUpdatedState(onShowToast)
    var autoCmSkipCooldownUntilMs by remember(recordedPlaybackToken) { mutableLongStateOf(0L) }
    LaunchedEffect(
        exoPlayer,
        recordedPlaybackToken,
        cmSkipMode,
        chapters,
        isActuallyPlaying,
        showControls,
        isSeekingPreviewVisible,
        vs.directionalSeek.isHolding,
        vs.pendingSeekPositionMs,
        deferredSeek.targetMs,
    ) {
        if (!shouldRunAutoCmSkipPolling(cmSkipMode, chapters, isActuallyPlaying) ||
            showControls || isSeekingPreviewVisible || vs.directionalSeek.isHolding ||
            vs.pendingSeekPositionMs != null || deferredSeek.targetMs != null) {
            return@LaunchedEffect
        }
        while (isActive && exoPlayer.isPlaying) {
            val cooldownRemainingMs = autoCmSkipCooldownUntilMs - SystemClock.elapsedRealtime()
            if (cooldownRemainingMs > 0L) delay(cooldownRemainingMs)
            if (!exoPlayer.isPlaying) return@LaunchedEffect
            val positionMs = getCurrentPositionMs()
            val selectedCm = manuallySelectedCm
            if (selectedCm != null && positionMs !in selectedCm.startTimeMs until selectedCm.endTimeMs) {
                manuallySelectedCm = null
            }
            val targetMs = if (manuallySelectedCm == null) autoCmSkipTargetMs(positionMs, chapters) else null
            if (targetMs != null) {
                currentAutoCmSeek(targetMs)
                manuallySelectedCm = null
                currentAutoCmToast(context.getString(com.beeregg2001.komorebi.R.string.video_cm_skipped))
                autoCmSkipCooldownUntilMs = SystemClock.elapsedRealtime() + 3_500L
            } else {
                delay(500)
            }
        }
    }

    var isFirstLoad by remember { mutableStateOf(true) }
    var preparedPlaybackKey by remember { mutableStateOf<String?>(null) }
    var lastChasePlaylistRefreshAt by remember(
        currentProgram.id,
        vs.currentQuality.value,
        isRecordingChasePlayback
    ) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    val qualityOptionsKey = remember(availableQualities) {
        availableQualities.joinToString(separator = "|") { it.value }
    }

    LaunchedEffect(currentProgram.id, recordedPlaybackToken) {
        isFirstLoad = true
        preparedPlaybackKey = null
        currentStreamUrlRef.set(null)
        vs.playbackOffsetMs = 0L
        vs.pendingSeekPositionMs = null
        pendingPlayerResumePositionMs = null
        playbackPositionMs = effectiveInitialPositionMs.coerceAtLeast(0L)
        playbackDurationMs = 0L
        bufferedPositionMs = 0L
    }

    LaunchedEffect(
        exoPlayer,
        currentProgram.id,
        vs.currentQuality.value,
        qualityOptionsKey,
        qualityReady,
        isRecordingChasePlayback,
        initialUrlRetryNonce,
        recordedPlaybackToken,
    ) {
        val playbackKey = "video:${currentProgram.id}:${vs.currentQuality.value}:$isRecordingChasePlayback"
        if (preparedPlaybackKey == playbackKey && exoPlayer.mediaItemCount > 0) {
            return@LaunchedEffect
        }

        if (
            networkRecoveryGate.onFailure(
                RecordedNetworkRetry.ResolveInitialUrl,
                networkAvailableRef.get(),
            ) == RecordedNetworkRecoveryDecision.WaitForNetwork
        ) {
            isBuffering = true
            isWaitingForNetworkRecovery = true
            return@LaunchedEffect
        }


        if (!canResolveRecordedPlaybackUrl(currentProgram, backendType, qualitiesProgramId,
                isQualitiesLoaded, availableQualities, vs.currentQuality)) return@LaunchedEffect

        isBuffering = true
        sourceRequest = PlaybackSourceRequest.Pending(
            (sourceRequest as? PlaybackSourceRequest.Failed)?.failure
                ?: (sourceRequest as? PlaybackSourceRequest.Pending)?.previousFailure
        )
        val resumePositionMs = resolveRecreatedPlayerStartPositionMs(
            explicitResumePositionMs = pendingPlayerResumePositionMs,
            isFirstLoad = isFirstLoad,
            retainedPlaybackPositionMs = playbackPositionMs,
        )
        val offsetPositionMs = when {
            resumePositionMs != null -> resumePositionMs
            isFirstLoad && effectiveInitialPositionMs > 0 -> effectiveInitialPositionMs
            else -> getCurrentPositionMs()
        }
        vs.playbackOffsetMs = offsetPositionMs
        val offsetSec = offsetPositionMs / 1000.0

        val requestToken = recordedPlaybackToken
        val source = videoPlayerViewModel.resolvePlaybackSource(
            currentProgram.id,
            vs.currentQuality.value,
            currentSessionId,
            offsetSec,
            isRecordingChasePlayback
        )

        if (!currentPlaybackFence.accepts()) return@LaunchedEffect
        val url = source.url
        if (url.isNotBlank()) {
            sourceRequest = PlaybackSourceRequest.Ready
            isWaitingForNetworkRecovery = false
            currentStreamUrlRef.set(url)
            val mediaItem = buildVideoMediaItem(url)
            val startPositionMs = when {
                resumePositionMs != null && (!source.usesTranscodingLiveWindow || isRecordingChasePlayback) ->
                    resumePositionMs
                isFirstLoad && effectiveInitialPositionMs > 0 &&
                    (!source.usesTranscodingLiveWindow || isRecordingChasePlayback) -> effectiveInitialPositionMs
                else -> null
            }
            if (startPositionMs != null) {
                exoPlayer.setMediaItem(mediaItem, seekResolver.resolve(startPositionMs))
            } else {
                exoPlayer.setMediaItem(mediaItem)
            }
            isFirstLoad = false
            if (isRecordingChasePlayback) {
                lastChasePlaylistRefreshAt = System.currentTimeMillis()
            }
            exoPlayer.prepare()
            preparedPlaybackKey = playbackKey
            exoPlayer.playWhenReady = true
            pendingPlayerResumePositionMs = null
        } else {
            if (
                networkRecoveryGate.onFailure(
                    RecordedNetworkRetry.ResolveInitialUrl,
                    networkAvailableRef.get(),
                ) == RecordedNetworkRecoveryDecision.WaitForNetwork
            ) {
                isWaitingForNetworkRecovery = true
                return@LaunchedEffect
            }
            val token = requestToken
            val decision = switchFailureBudget?.onInitialUrlUnavailable()
            when (decision) {
                RecordedSwitchFailureDecision.RetryInitialUrl -> {
                    // A freshly-created recorded session can race the backend's
                    // URL minting. Retry just once; ordinary enter keeps its
                    // existing non-terminal behavior because it has no budget.
                    delay(1_000L)
                    if (currentPlaybackFence.accepts()) initialUrlRetryNonce++
                }
                is RecordedSwitchFailureDecision.Terminal -> {
                    if (token != null && currentPlaybackFence.accepts()) currentTerminalSwitchFailure(token, decision.failure)
                }
                null -> {
                    isBuffering = false
                    sourceRequest = PlaybackSourceRequest.Failed(source.failure
                        ?: com.beeregg2001.komorebi.common.userFacingFailure(null, "RECORDED_SOURCE"))
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(
        exoPlayer,
        currentProgram.id,
        vs.currentQuality.value,
        currentSessionId,
        isRecordingChasePlayback,
        recordedPlaybackToken,
    ) {
        if (
            !isRecordingChasePlayback ||
            vs.currentQuality.isRawMmts ||
            vs.currentQuality.value == StreamQuality.ORIGINAL_MPEG_TS_VALUE
        ) {
            return@LaunchedEffect
        }
        while (isActive) {
            delay(5_000L)
            if (!exoPlayer.playWhenReady || currentProgram.id == 0 || vs.currentQuality.value.isBlank()) {
                continue
            }
            val now = System.currentTimeMillis()
            if (now - lastChasePlaylistRefreshAt < CHASE_PLAYBACK_PLAYLIST_REFRESH_INTERVAL_MS) {
                continue
            }

            val currentPos = getCurrentPositionMs()
            if (currentPos <= 0L) {
                lastChasePlaylistRefreshAt = now
                continue
            }
            val remainingBufferMs = (exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L)
            if (
                exoPlayer.playbackState != Player.STATE_BUFFERING &&
                remainingBufferMs > CHASE_PLAYBACK_REFRESH_BUFFER_THRESHOLD_MS
            ) {
                continue
            }

            lastChasePlaylistRefreshAt = now
            val newUrl = videoPlayerViewModel.resolveStreamUrl(
                currentProgram.id,
                vs.currentQuality.value,
                currentSessionId,
                currentPos / 1000.0,
                isRecordingChasePlayback
            )
            if (!currentPlaybackFence.accepts()) return@LaunchedEffect
            if (newUrl.isNotEmpty()) {
                Log.i(
                    TAG,
                    "Refreshing chase playback playlist. [video=${currentProgram.id}, position_ms=$currentPos]"
                )
                isBuffering = true
                currentStreamUrlRef.set(newUrl)
                exoPlayer.setMediaItem(buildVideoMediaItem(newUrl))
                exoPlayer.prepare()
                exoPlayer.seekTo(currentPos)
                exoPlayer.playWhenReady = true
            }
        }
    }

    LaunchedEffect(exoPlayer, currentProgram.id, isLiveStream, isRecordingChasePlayback) {
        if (currentProgram.id == 0) return@LaunchedEffect
        var lastCheckpointPositionMs = -1L
        while (isActive) {
            delay(WATCH_HISTORY_CHECKPOINT_INTERVAL_MS)
            if (exoPlayer.mediaItemCount == 0) continue
            val positionMs = vs.pendingSeekPositionMs ?: getCurrentPositionMs()
            if (positionMs < 5_000L) continue
            if (
                lastCheckpointPositionMs >= 0L &&
                kotlin.math.abs(positionMs - lastCheckpointPositionMs) < 5_000L
            ) {
                continue
            }
            videoPlayerViewModel.updateWatchHistory(currentProgram, positionMs / 1000.0, historyPlaybackDurationMs / 1000.0)
            lastCheckpointPositionMs = positionMs
        }
    }

    LaunchedEffect(isSceneSearchOpen, ui.isChapterListOpen, ui.isKeyframeGridOpen) {
        if (isSceneSearchOpen || ui.isChapterListOpen || ui.isKeyframeGridOpen) {
            vs.wasPlayingBeforeSceneSearch = exoPlayer.isPlaying
            if (vs.wasPlayingBeforeSceneSearch) exoPlayer.pause()
        } else if (vs.wasPlayingBeforeSceneSearch) {
            exoPlayer.play()
        }
    }

    LaunchedEffect(vs.indicatorState) {
        if (vs.indicatorState != null) {
            delay(2000); vs.indicatorState = null
        }
    }

    LaunchedEffect(
        isDataBroadcastingAvailable,
        isDataBroadcastingActive,
        isDataBroadcastingBlank,
        isPiPMode
    ) {
        if ((!isDataBroadcastingAvailable || isPiPMode) && isDataBroadcastingMode) {
            closeDataBroadcasting()
        } else if (!isDataBroadcastingActive || isDataBroadcastingBlank) {
            dataBroadcastingInput.reset()
        } else {
            dataBroadcastingInput.onDataBroadcastingActivated(dataBroadcastingSettings.virtualRemoteMode)
        }
    }

    LaunchedEffect(
        isDataBroadcastingActive,
        dataBroadcastingInput.isVirtualRemoteVisible,
        dataBroadcastingInput.virtualRemoteInteractionSequence,
        dataBroadcastingSettings.virtualRemoteMode,
    ) {
        if (
            isDataBroadcastingActive &&
            dataBroadcastingInput.isVirtualRemoteVisible &&
            dataBroadcastingSettings.virtualRemoteMode !=
                com.beeregg2001.komorebi.data.DataBroadcastingVirtualRemoteMode.ALWAYS
        ) {
            delay(10_000L)
            dataBroadcastingInput.closeVirtualRemote()
        }
    }

    DisposableEffect(
        currentProgram.recordedVideo.id,
        vs.currentQuality.value,
        currentSessionId,
        isNetworkAvailable,
        isWaitingForNetworkRecovery,
        isDeviceInteractive,
    ) {
        if (
            isDeviceInteractive &&
            isNetworkAvailable &&
            !isWaitingForNetworkRecovery &&
            !vs.currentQuality.isRawMmts &&
            vs.currentQuality.value != StreamQuality.ORIGINAL_MPEG_TS_VALUE
        ) {
            videoPlayerViewModel.startStreamMaintenance(
                currentProgram,
                vs.currentQuality.value,
                currentSessionId
            ) { currentStreamUrlRef.get() }
        }
        onDispose { videoPlayerViewModel.stopStreamMaintenance() }
    }

    LaunchedEffect(showControls) {
        if (!showControls) isStandbyPausedOsdPending = false
    }

    LaunchedEffect(vs.lastInteractionTime) {
        if (isStandbyPausedOsdPending && vs.lastInteractionTime > 0L) {
            isStandbyPausedOsdPending = false
        }
    }

    LaunchedEffect(
        showControls,
        isStandbyPausedOsdPending,
        isSubMenuOpen,
        isSceneSearchOpen,
        ui.isChapterListOpen,
        ui.isProgramInfoOpen,
        ui.isModernSettingsOpen,
        vs.crop.mode,
        vs.lastInteractionTime,
        vs.isSeekBarFocused,
        vs.directionalSeek.isHolding
    ) {
        if (showControls && !isSubMenuOpen && !isSceneSearchOpen && !ui.isChapterListOpen &&
            !ui.isProgramInfoOpen && !ui.isModernSettingsOpen && !vs.isSeekBarFocused &&
            !vs.directionalSeek.isHolding &&
            vs.crop.mode == PlayerCropMode.HIDDEN
        ) {
            delay(if (isStandbyPausedOsdPending) 60_000L else 5_000L)
            isStandbyPausedOsdPending = false
            onShowControlsChange(false)
        }
    }

    LaunchedEffect(
        isSubMenuOpen,
        isSceneSearchOpen,
        ui.isChapterListOpen,
        ui.isProgramInfoOpen,
        ui.isModernSettingsOpen,
        showControls,
        recordedPlaybackFence.identity,
        vs.crop.mode,
        showSourceFeedback,
    ) {
        if (isPiPMode) return@LaunchedEffect
        val isImmediateModernControlsFocus =
            sourceRequest == PlaybackSourceRequest.Ready &&
                !isSubMenuOpen &&
                showControls &&
                isModern &&
                !isSubOverlayOpen
        if (isImmediateModernControlsFocus) {
            withFrameNanos { }
        } else {
            delay(150)
        }
        if (sourceRequest != PlaybackSourceRequest.Ready) {
            // The retry surface owns focus until it disappears. Re-entering modern
            // controls must restore focus even if they were already visible before it.
            ui.wasControlsVisible = false
            return@LaunchedEffect
        }

        if (isSubMenuOpen) {
            ui.subMenuFocusRequester.safeRequestFocus(TAG)
        } else if (showControls && isModern && !isSubOverlayOpen && vs.crop.mode == PlayerCropMode.HIDDEN) {
            if (!ui.wasControlsVisible) {
                ui.playerControlsFocusRequester.safeRequestFocus(TAG)
            }
        } else if (!isSubOverlayOpen && vs.crop.mode == PlayerCropMode.HIDDEN) {
            ui.mainFocusRequester.safeRequestFocus(TAG)
        }

        ui.wasControlsVisible = showControls
    }

    val seriesQuickPrograms = remember(currentProgram, recentRecordings) {
        buildRecordedSeriesQuickPrograms(currentProgram, recentRecordings)
    }
    val recentQuickPrograms = remember(currentProgram, recentRecordings) {
        buildRecordedRecentQuickPrograms(currentProgram, recentRecordings)
    }
    val quickMenuSeriesPrograms = remember(
        currentProgram.id,
        seriesQuickPrograms,
        quickVideoCandidates
    ) {
        chooseRecordedQuickPrograms(
            currentProgramId = currentProgram.id,
            fetchedSourceProgramId = quickVideoCandidates.sourceProgramId,
            fetchedPrograms = quickVideoCandidates.seriesPrograms,
            fallbackPrograms = seriesQuickPrograms
        )
    }
    val quickMenuRecentPrograms = remember(
        currentProgram.id,
        recentQuickPrograms,
        quickVideoCandidates
    ) {
        chooseRecordedQuickPrograms(
            currentProgramId = currentProgram.id,
            fetchedSourceProgramId = quickVideoCandidates.sourceProgramId,
            fetchedPrograms = quickVideoCandidates.recentPrograms,
            fallbackPrograms = recentQuickPrograms
        )
    }
    val nextSeriesProgram = remember(currentProgram.id, quickMenuSeriesPrograms) {
        nextRecordedSeriesProgram(currentProgram.id, quickMenuSeriesPrograms)
    }
    val previousSeriesProgram = remember(currentProgram.id, quickMenuSeriesPrograms) {
        previousRecordedSeriesProgram(currentProgram.id, quickMenuSeriesPrograms)
    }
    val toggleAudio: () -> Unit = {
        toggleRecordedAudio(vs, onShowToast)
    }
    val setPlaybackSpeed: (Float) -> Unit = { speed ->
        val clamped = PLAYBACK_SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f
        vs.currentSpeed = clamped
        exoPlayer.setPlaybackSpeed(clamped)
        onShowToast(context.getString(com.beeregg2001.komorebi.R.string.video_speed_changed, clamped))
        settingsViewModel.updateVideoPlaybackSpeed(clamped)
    }
    val toggleSpeed: () -> Unit = {
        cycleRecordedPlaybackSpeed(vs, exoPlayer, onShowToast)
        settingsViewModel.updateVideoPlaybackSpeed(vs.currentSpeed)
    }
    val toggleSubtitle: () -> Unit = {
        toggleRecordedSubtitle(vs, onShowToast)
        if (!vs.isSubtitleEnabled) recordedCaptions.clear(NativeCaptionCue.TYPE_CAPTION)
    }
    val toggleSubtitleLanguage: () -> Unit = {
        val (languageId, message) = nextRecordedSubtitleLanguage(
            currentSubtitleLanguageId,
            subtitleLanguages
        )
        currentSubtitleLanguageId = languageId
        onShowToast(message)
    }
    val toggleLCrop: () -> Unit = {
        toggleRecordedLCrop(vs) {
            ui.isModernSettingsOpen = false
            onSubMenuToggle(false)
            onShowControlsChange(false)
        }
    }
    RecordedSystemMediaSession(
        player = exoPlayer,
        program = currentProgram,
        artworkUrl = systemArtworkUrl,
        isLoading = isBuffering,
        previousProgram = previousSeriesProgram,
        nextProgram = nextSeriesProgram,
        onProgramSelect = onProgramSelect,
        currentPositionMs = getEffectivePositionMs,
        performSeek = performSeek,
        onStop = onBackPressed,
        chapters = chapters,
        cmSkipMode = cmSkipMode,
        totalDurationMs = totalDurationForControls,
        isChasePlayback = isRecordingChasePlayback,
        onSkipNextChapter = { skipToNextChapter() },
        onSkipPreviousChapter = { skipToPreviousChapter() },
        onCycleAudioTrack = toggleAudio,
        onToggleSubtitle = toggleSubtitle,
        onCycleSubtitleLanguage = toggleSubtitleLanguage,
        onSetPlaybackSpeed = setPlaybackSpeed,
        onCyclePlaybackSpeed = toggleSpeed,
        onToggleLCrop = toggleLCrop,
        onDispatchDataBroadcastKey = { key ->
            dataBroadcastingInput.reset()
            if (key == "data") {
                if (!isDataBroadcastingAvailable) {
                    onShowToast(context.getString(com.beeregg2001.komorebi.R.string.video_data_broadcast_unavailable))
                } else if (!isDataBroadcastingActive) {
                    openDataBroadcasting()
                } else {
                    dispatchDataBroadcastingRemoteKey("data")
                }
            } else if (isDataBroadcastingActive && !isDataBroadcastingBlank) {
                dispatchDataBroadcastingRemoteKey(key)
            }
        },
        audioMode = vs.currentAudioMode.name,
        isSubtitleEnabled = vs.isSubtitleEnabled,
        subtitleLanguageId = currentSubtitleLanguageId,
        subtitleLanguages = subtitleLanguages,
        isLCropEnabled = vs.crop.isEnabled,
        isDataBroadcastingAvailable = isDataBroadcastingAvailable,
        isDataBroadcastingActive = isDataBroadcastingActive,
    )
    LaunchedEffect(nextSeriesProgram?.id) {
        nextEpisodeProgramForEnd = nextSeriesProgram
    }
    val refreshQuickMenuVideos: () -> Unit = {
        videoPlayerViewModel.refreshQuickVideoCandidates(currentProgram, recentRecordings)
    }
    val recentRecordingsQuickKey = remember(recentRecordings) {
        recentRecordings.take(24).joinToString(separator = "|") { "${it.id}:${it.recordedVideo.status}" }
    }
    LaunchedEffect(currentProgram.id, recentRecordingsQuickKey, showControls, isSubOverlayOpen) {
        if (showControls || isSubOverlayOpen) {
            videoPlayerViewModel.cancelQuickVideoRefresh()
            return@LaunchedEffect
        }
        delay(QUICK_MENU_REFRESH_DEBOUNCE_MS)
        if (showControls || isSubOverlayOpen) {
            return@LaunchedEffect
        }
        refreshQuickMenuVideos()
    }

    val nextEpisodeCountdownStartMs = remember(
        currentProgram.id,
        currentProgram.channel,
        trustedPlaybackEndDurationMs,
        allComments.size
    ) {
        calculateNextEpisodeCountdownStartMs(
            program = currentProgram,
            comments = allComments,
            totalDurationMs = trustedPlaybackEndDurationMs
        )
    }
    val nextEpisodeCountdownEndMs =
        (nextEpisodeCountdownStartMs + NEXT_EPISODE_COUNTDOWN_WINDOW_MS)
            .coerceAtMost(trustedPlaybackEndDurationMs)
            .coerceAtLeast(nextEpisodeCountdownStartMs)
    val isUserSeekingOrScrubbing =
        isSeekingPreviewVisible ||
            vs.directionalSeek.isHolding ||
            deferredSeek.targetMs != null ||
            vs.pendingSeekPositionMs != null
    val nextEpisodeCountdownRemainingMs =
        (nextEpisodeCountdownEndMs - getCurrentPositionMs()).coerceAtLeast(0L)
    val showNextEpisodeCountdown =
        nextSeriesProgram != null &&
                isNextEpisodeLandingEligible &&
                !isRecordingChasePlayback &&
                !hasAutoStartedNextEpisode &&
                !isNextEpisodeCountdownCancelled &&
                !isUserSeekingOrScrubbing &&
                trustedPlaybackEndDurationMs > NEXT_EPISODE_COUNTDOWN_WINDOW_MS &&
                exoPlayer.playbackState == Player.STATE_READY &&
                getCurrentPositionMs() >= nextEpisodeCountdownStartMs
    RunRecordedDirectionalSeek(
        state = vs,
        playbackIdentity = exoPlayer to recordedPlaybackFence.identity,
        enabled = !isPiPMode && !isSubOverlayOpen && !isDataBroadcastingActive && !showNextEpisodeCountdown &&
            vs.crop.mode == PlayerCropMode.HIDDEN,
        durationMs = totalDurationForControls,
    )
    LaunchedEffect(showControls) { if (!showControls) vs.directionalSeek.cancel() }

    val nextEpisodeCountdownProgress = recordedCountdownProgress(
        nextEpisodeCountdownStartMs,
        nextEpisodeCountdownEndMs,
        nextEpisodeCountdownRemainingMs
    )

    // サブオーバーレイ（クイックメニュー・シーン検索等）を開いている間は自動再生しない。
    // 閉じた時に再評価するため isSubOverlayOpen をキーに含める。
    LaunchedEffect(
        showNextEpisodeCountdown,
        nextEpisodeCountdownRemainingMs,
        nextSeriesProgram?.id,
        isSubOverlayOpen
    ) {
        val nextEpisode = nextSeriesProgram
        if (
            showNextEpisodeCountdown &&
            !isSubOverlayOpen &&
            nextEpisodeCountdownRemainingMs <= 500L &&
            !hasAutoStartedNextEpisode &&
            !isNextEpisodeCountdownCancelled
        ) {
            nextEpisode?.let {
                hasAutoStartedNextEpisode = true
                hasHandledPlaybackEnd = true
                onProgramSelect(it, RecordedProgramSelectionReason.NextEpisode)
            }
        }
    }
    val playNextEpisodeNow: () -> Unit = {
        val nextEpisode = nextSeriesProgram
        if (nextEpisode != null && !hasAutoStartedNextEpisode) {
            hasAutoStartedNextEpisode = true
            hasHandledPlaybackEnd = true
            onProgramSelect(nextEpisode, RecordedProgramSelectionReason.NextEpisode)
        }
    }
    val cancelNextEpisodeCountdown: () -> Unit = {
        isNextEpisodeCountdownCancelled = true
    }

    BackHandler(enabled = showNextEpisodeCountdown) {
        cancelNextEpisodeCountdown()
    }

    val openKeyframeGrid: () -> Unit = {
        onShowControlsChange(true)
        if (canOpenSceneSearch) {
            onSceneSearchToggle(false)
            onSubMenuToggle(false)
            ui.isChapterListOpen = false
            ui.isKeyframeGridOpen = true
        } else {
            onShowToast(
                if (isRecordingChasePlayback) {
                    context.getString(com.beeregg2001.komorebi.R.string.video_thumbnail_recording)
                } else {
                    context.getString(com.beeregg2001.komorebi.R.string.video_thumbnail_missing)
                }
            )
        }
    }

    val speedUp: () -> Unit = {
        val idx = PLAYBACK_SPEEDS.indexOf(vs.currentSpeed).coerceAtLeast(0)
        val next = PLAYBACK_SPEEDS[(idx + 1).coerceAtMost(PLAYBACK_SPEEDS.lastIndex)]
        vs.currentSpeed = next
        exoPlayer.setPlaybackSpeed(next)
        onShowToast(context.getString(com.beeregg2001.komorebi.R.string.video_speed_changed, next))
        settingsViewModel.updateVideoPlaybackSpeed(next)
    }
    val speedDown: () -> Unit = {
        val idx = PLAYBACK_SPEEDS.indexOf(vs.currentSpeed).coerceAtLeast(0)
        val next = PLAYBACK_SPEEDS[(idx - 1).coerceAtLeast(0)]
        vs.currentSpeed = next
        exoPlayer.setPlaybackSpeed(next)
        onShowToast(context.getString(com.beeregg2001.komorebi.R.string.video_speed_changed, next))
        settingsViewModel.updateVideoPlaybackSpeed(next)
    }
    val selectQuality: (StreamQuality) -> Unit = selectQuality@ { quality ->
        if (vs.currentQuality != quality) {
            Log.i(TAG, "Caption quality transition: ${vs.currentQuality.value} -> ${quality.value}, elapsed_ms=${android.os.SystemClock.elapsedRealtime()}")
            recordedCaptions.switchQuality()
            pendingPlayerResumePositionMs = getCurrentPositionMs()
            vs.playbackOffsetMs = getCurrentPositionMs()
            vs.currentQuality = quality
            if (
                !quality.isRawMmts &&
                quality.value != StreamQuality.ORIGINAL_MPEG_TS_VALUE &&
                quality.value != StreamQuality.RECORDED_COPY_HLS_VALUE
            ) {
                videoPlayerViewModel.saveVideoQuality(quality.value)
            }
            onShowToast(context.getString(com.beeregg2001.komorebi.R.string.appstrings_toast_quality_changed, quality.label))
        }
        ui.isModernSettingsOpen = false
        onSubMenuToggle(false)
        vs.lastInteractionTime = System.currentTimeMillis()
    }
    val toggleComment: () -> Unit = {
        toggleRecordedComment(vs, onShowToast)
    }
    val labelContext = LocalContext.current
    val toggleCmSkipMode: () -> Unit = {
        val nextMode = cmSkipMode.next()
        settingsViewModel.setCmSkipMode(nextMode)
        onShowToast(labelContext.getString(com.beeregg2001.komorebi.R.string.video_cm_skip_changed, labelContext.getString(nextMode.displayLabel)))
    }
    val toggleHdrRenderMode: () -> Unit = {
        val nextMode = nextRecordedHdrRenderMode(hdrRenderMode)
        pendingPlayerResumePositionMs = getCurrentPositionMs()
        playbackPositionMs = pendingPlayerResumePositionMs ?: playbackPositionMs
        videoPlayerViewModel.setHdrRenderMode(nextMode)
        onShowToast(recordedHdrRenderModeMessage(nextMode))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { keyEvent ->
                handleRecordedPlayerKeyEvent(
                    keyEvent = keyEvent,
                    isPiPMode = isPiPMode,
                    isDataBroadcastingAvailable = isDataBroadcastingAvailable,
                    isDataBroadcastingActive = isDataBroadcastingActive,
                    isDataBroadcastingBlank = isDataBroadcastingBlank,
                    dataBroadcastingInput = dataBroadcastingInput,
                    scope = scope,
                    dispatchDataBroadcastingRemoteKey = dispatchDataBroadcastingRemoteKey,
                    dispatchDataBroadcastingColorKey = dispatchDataBroadcastingColorKey,
                    openDataBroadcasting = openDataBroadcasting,
                    onShowToast = onShowToast,
                    isProgramInfoOpen = ui.isProgramInfoOpen,
                    openProgramInfo = openProgramInfo,
                    closeProgramInfo = closeProgramInfo,
                    isSubOverlayOpen = isSubOverlayOpen,
                    state = vs,
                    cmSkipMode = cmSkipMode,
                    currentPositionMs = getCurrentPositionMs,
                    chapters = chapters,
                    showControls = showControls,
                    showNextEpisodeCountdown = showNextEpisodeCountdown,
                    armedManualCmSkipTargetMs = armedManualCmSkipTargetMs,
                    onArmedManualCmSkipTargetChange = {
                        armedManualCmSkipTargetMs = it
                    },
                    performSeek = performSeek,
                    isModern = isModern,
                    canOpenSceneSearch = canOpenSceneSearch,
                    totalDurationMs = totalDurationForControls,
                    triggerSeekingPreview = triggerSeekingPreview,
                    onShowControlsChange = onShowControlsChange,
                    onPiPRequested = onPiPRequested,
                    onBackPressed = onBackPressed,
                    onSceneSearchToggle = onSceneSearchToggle,
                    onSettingsMenuToggle = {
                        ui.isModernSettingsOpen = true
                        onShowControlsChange(true)
                    },
                    onChapterListToggle = { ui.isChapterListOpen = it },
                    onSubMenuToggle = onSubMenuToggle,
                    onQuickMenuRequested = refreshQuickMenuVideos,
                    exoPlayerIsPlaying = exoPlayer.playWhenReady,
                    onPause = exoPlayer::pause,
                    onPlay = exoPlayer::play,
                    onSkipPreviousChapter = { skipToPreviousChapter() },
                    onSkipNextChapter = { skipToNextChapter() },
                    onSpeedUp = speedUp,
                    onSpeedDown = speedDown
                )
            }
    ) {
        RecordedMediaSurface(
            isDataBroadcastingActive = isDataBroadcastingActive,
            dataBroadcastingStore = dataBroadcastingStore,
            dataBroadcastingChannel = dataBroadcastingChannel,
            dataBroadcastingSettings = dataBroadcastingSettings,
            exoPlayer = exoPlayer,
            dataBroadcastingRemoteCommand = dataBroadcastingRemoteCommand,
            onRemoteCommandConsumed = { consumedId ->
                if (dataBroadcastingRemoteCommand?.id == consumedId) {
                    dataBroadcastingRemoteCommand = null
                }
            },
            onMediaPlane = { dataBroadcastingMediaPlane = it },
            onCaptionSubscription = { tags -> isB60CaptionSubscribed = tags.isNotEmpty() },
            onBlankModeChanged = { isBlank ->
                isDataBroadcastingBlank = isBlank
                if (isBlank) isB60CaptionSubscribed = false
            },
            closeDataBroadcasting = closeDataBroadcasting,
            dataBroadcastingMediaPlane = dataBroadcastingMediaPlane,
            isDataBroadcastingBlank = isDataBroadcastingBlank,
            videoWidth = videoWidth,
            videoHeight = videoHeight,
            pixelWidthHeightRatio = pixelWidthHeightRatio,
            state = vs,
            renderedFrameGeneration = renderedFrameGeneration,
            mainFocusRequester = ui.mainFocusRequester,
            isPiPMode = isPiPMode,
            isSubOverlayOpen = isSubOverlayOpen
        )

        if (!isPiPMode) {
            RecordedPlaybackOverlays(
                state = vs,
                comments = allComments,
                currentPositionMs = getEffectivePositionMs,
                commentPositionMs = getCurrentPositionMs,
                commentSpeed = commentSpeed,
                commentFontSizeScale = commentFontSizeScale,
                commentOpacity = commentOpacity,
                commentMaxLines = commentMaxLines,
                commentEngine = commentEngine,
                isCommentPlaybackActive = isActuallyPlaying,
                isEmulator = isEmulator,
                recordedPlaybackFence = recordedPlaybackFence,
                subtitleCue = if (isB60CaptionSubscribed) null else subtitleCue.value,
                superimposeCue = superimposeCue.value,
                subtitleAvoidanceObstacles = subtitleAvoidanceObstacles,
                subtitleAvoidanceProgressProvider = { subtitleAvoidanceProgressState.value },
                onAvoidanceObstaclesChanged = { obstacles ->
                    if (obstacles.isNotEmpty() && subtitleAvoidanceObstacles != obstacles) {
                        subtitleAvoidanceObstacles = obstacles
                    }
                },
                infoFocusRequester = ui.infoFocusRequester,
                presentation = rememberRecordedProgramPresentation(currentProgram, videoPlayerViewModel, backendType),
                subtitleCommentLayer = subtitleCommentLayer,
                isBuffering = isBuffering && (sourceRequest == PlaybackSourceRequest.Ready || isRecordedSwitching),
                onLCropClose = {
                    closeRecordedLCrop(vs)
                    scope.launch {
                        delay(100)
                        if (vs.crop.mode == PlayerCropMode.HIDDEN && !isPiPMode && !isSubOverlayOpen) {
                            ui.mainFocusRequester.safeRequestFocusWithRetry(TAG)
                        }
                    }
                },
                cmSkipMode = cmSkipMode,
                isDataBroadcastingActive = isDataBroadcastingActive,
                nextCountdownProgram = nextSeriesProgram,
                showNextEpisodeCountdown = showNextEpisodeCountdown,
                nextEpisodeCountdownProgress = nextEpisodeCountdownProgress,
                onPlayNextEpisodeNow = playNextEpisodeNow,
                onCancelNextEpisodeCountdown = cancelNextEpisodeCountdown,
                program = currentProgram,
                mediaInfo = remember(currentProgram) { PlaybackMediaInfo.recorded(currentProgram) },
                timeFormat = timeFormat,
                playerClockMode = playerClockMode,
                tiledThumbnailUrl = tiledThumbnailUrl,
                showControls = showControls,
                isSubOverlayOpen = isSubOverlayOpen,
                isSeekingPreviewVisible = isSeekingPreviewVisible || vs.directionalSeek.isHolding,
                isModern = isModern,
                isPlaying = exoPlayer.playWhenReady,
                chapters = chapters,
                totalDurationMs = totalDurationForControls,
                initialControlsPositionMs = getEffectivePositionMs(),
                initialBufferedPositionMs = bufferedPositionMs,
                controlsPositionMs = getEffectivePositionMs,
                controlsBufferedPositionMs = getBufferedPositionMs,
                playerControlsFocusRequester = ui.playerControlsFocusRequester,
                onSeekBarFocusChanged = {
                    if (vs.isSeekBarFocused && !it) vs.directionalSeek.cancel()
                    vs.isSeekBarFocused = it
                },
                onPlayPauseToggle = {
                    vs.lastInteractionTime = System.currentTimeMillis()
                    vs.togglePlayPause(exoPlayer.playWhenReady)
                    if (exoPlayer.playWhenReady) exoPlayer.pause() else exoPlayer.play()
                },
                onSeekBack = {
                    vs.lastInteractionTime = System.currentTimeMillis()
                    performSeek((getEffectivePositionMs() - 10_000).coerceAtLeast(0L))
                },
                onSeekForward = {
                    vs.lastInteractionTime = System.currentTimeMillis()
                    performSeek(
                        (getEffectivePositionMs() + 30_000)
                            .coerceAtMost(totalDurationForControls)
                    )
                },
                onSeekRequested = performSeek,
                onSkipPreviousChapter = {
                    vs.lastInteractionTime = System.currentTimeMillis()
                    skipToPreviousChapter()
                },
                onSkipNextChapter = {
                    vs.lastInteractionTime = System.currentTimeMillis()
                    skipToNextChapter()
                },
                canOpenKeyframeGrid = canOpenSceneSearch,
                onOpenKeyframeGrid = openKeyframeGrid,
                onOpenChapterList = {
                    ui.isChapterListOpen = true
                    onShowControlsChange(true)
                },
                onOpenProgramInfo = { openProgramInfo(); ui.infoFromButton = true },
                onOpenSettings = {
                    if (isModern) {
                        ui.isModernSettingsOpen = true
                    } else {
                        onSubMenuToggle(true)
                    }
                },
                isProgramInfoOpen = ui.isProgramInfoOpen,
                onCloseProgramInfo = closeProgramInfo,
                isSceneSearchOpen = isSceneSearchOpen,
                onCloseSceneSearch = { onSceneSearchToggle(false) },
                isChapterListOpen = ui.isChapterListOpen,
                onCloseChapterList = { ui.isChapterListOpen = false },
                isKeyframeGridOpen = ui.isKeyframeGridOpen,
                onCloseKeyframeGrid = { ui.isKeyframeGridOpen = false }
            )

            if (!showSourceFeedback) RecordedPlayerMenus(
                isModernSettingsOpen = ui.isModernSettingsOpen,
                program = currentProgram,
                seriesPrograms = quickMenuSeriesPrograms,
                quickPrograms = quickMenuRecentPrograms,
                animeChannels = animeChannels,
                backendType = backendType,
                konomiIp = konomiIp,
                konomiPort = konomiPort,
                state = vs,
                subtitleLanguages = subtitleLanguages,
                currentSubtitleLanguageId = currentSubtitleLanguageId,
                cmSkipMode = cmSkipMode,
                hdrRenderMode = hdrRenderMode,
                isHdrRenderModeSupported = showHdrRenderMode,
                isDataBroadcastingAvailable = isDataBroadcastingAvailable,
                isDataBroadcastingActive = isDataBroadcastingActive,
                availableQualities = availableQualities,
                subMenuFocusRequester = ui.subMenuFocusRequester,
                onAudioToggle = toggleAudio,
                onSpeedToggle = toggleSpeed,
                onProgramInfo = openProgramInfo,
                onSubtitleToggle = toggleSubtitle,
                onSubtitleLanguageToggle = toggleSubtitleLanguage,
                onQualitySelect = selectQuality,
                onCommentToggle = toggleComment,
                onLCropToggle = toggleLCrop,
                onCmSkipModeToggle = toggleCmSkipMode,
                onHdrRenderModeToggle = toggleHdrRenderMode,
                onDataBroadcastingToggle = openDataBroadcasting,
                onVideoSelect = { selectedProgram ->
                    if (selectedProgram.id != currentProgram.id) {
                        onProgramSelect(
                            selectedProgram,
                            RecordedProgramSelectionReason.QuickSelect
                        )
                    }
                },
                onChannelSelect = onChannelSelect,
                canOpenKeyframeGrid = canOpenSceneSearch,
                onOpenKeyframeGrid = openKeyframeGrid,
                openQuickVideosInitially = openQuickVideosOnSubMenuOpen,
                isSubMenuOpen = isSubMenuOpen,
                onCloseModernSettings = { ui.isModernSettingsOpen = false },
                onCloseSubMenu = { onSubMenuToggle(false) },
                onPiPRequested = onPiPRequested,
                onScreenOff = {
                    onSubMenuToggle(false)
                    isScreenOff = true
                },
                isModern = isModern
            )
        }

        if (isScreenOff && !isPiPMode) {
            com.beeregg2001.komorebi.ui.player.PlayerScreenOffOverlay(
                onDismiss = { isScreenOff = false },
            )
        }

        com.beeregg2001.komorebi.ui.player.SharedDataBroadcastingVirtualRemoteHost(
            visible = !isPiPMode &&
                isDataBroadcastingActive &&
                !isDataBroadcastingBlank &&
                dataBroadcastingInput.isVirtualRemoteVisible,
            inputState = dataBroadcastingInput,
            onBack = { dispatchDataBroadcastingRemoteKey("back") },
            onBlank = { dispatchDataBroadcastingRemoteKey("data") },
            onColorKey = dispatchDataBroadcastingColorKey,
            onRemoteKey = dispatchDataBroadcastingRemoteKey,
        )

        if (!isPiPMode && entryError != null) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.85f))
                    .testTag("recorded-container-detail-error"),
                contentAlignment = Alignment.Center
            ) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.tv.material3.Text(
                        stringResource(if (containerDetailError != null) com.beeregg2001.komorebi.R.string.video_container_failed else com.beeregg2001.komorebi.R.string.video_quality_failed),
                        color = Color.White
                    )
                    Spacer(Modifier.height(8.dp))
                    androidx.tv.material3.Text(entryError, color = Color.White)
                    Spacer(Modifier.height(16.dp))
                    androidx.tv.material3.Button(
                        onClick = {
                            if (containerDetailError != null) videoPlayerViewModel.fetchProgramDetail(initialProgram.id)
                            else videoPlayerViewModel.fetchAvailableQualities(currentProgram)
                        },
                        modifier = Modifier.focusRequester(detailRetryFocusRequester)
                            .testTag("recorded-container-detail-retry")
                    ) { androidx.tv.material3.Text(context.getString(com.beeregg2001.komorebi.R.string.appstrings_button_retry_tv)) }
                }
            }
        }
        if (!isPiPMode && showSourceFeedback) {
            PlaybackSourceFeedback(
                request = sourceRequest,
                modifier = Modifier.align(Alignment.Center),
                onRetry = {
                    if (sourceRequest is PlaybackSourceRequest.Failed && currentPlaybackFence.accepts()) {
                        sourceRequest = PlaybackSourceRequest.Pending((sourceRequest as PlaybackSourceRequest.Failed).failure)
                        preparedPlaybackKey = null
                        currentSessionId = UUID.randomUUID().toString()
                        initialUrlRetryNonce++
                    }
                },
            )
        }
        if (!isPiPMode && !isSubOverlayOpen && sourceRequest == PlaybackSourceRequest.Ready && tsRecoveryFailure != null) {
            RecordedTsFailure(
                message = tsRecoveryFailure!!,
                onSeekForward = { performSeek(getCurrentPositionMs() + 30_000L) },
                onQuality = { onSubMenuToggle(true) },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 96.dp),
            )
        }
    }
}
