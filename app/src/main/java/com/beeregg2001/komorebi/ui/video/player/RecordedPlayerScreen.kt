@file:OptIn(UnstableApi::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.player

import moe.huggy.honorebi.media.session.PlaybackSessionController
import com.beeregg2001.komorebi.media.session.PlayerErrorRecovery
import com.beeregg2001.komorebi.media.session.hasHttpResponseCode
import com.beeregg2001.komorebi.media.session.httpResponseCodeOrNull

import com.beeregg2001.komorebi.data.model.ChapterInfo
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
import com.beeregg2001.komorebi.media.session.RecordedPlaybackToken
import com.beeregg2001.komorebi.ui.player.rememberHlgToneMappingContent
import com.beeregg2001.komorebi.media.playback.HdrToneMapping
import com.beeregg2001.komorebi.ui.player.B60MediaPlane
import com.beeregg2001.komorebi.ui.player.DataBroadcastingColorKey
import com.beeregg2001.komorebi.ui.player.DataBroadcastingRemoteCommand
import com.beeregg2001.komorebi.ui.player.rememberDataBroadcastingInputState
import com.beeregg2001.komorebi.ui.player.PlayerControlsAutoHideEffect
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.ui.player.PlayerDirectionalSeekCancelEffect
import com.beeregg2001.komorebi.ui.player.PlayerPlaybackSpeedEffect
import com.beeregg2001.komorebi.ui.player.PlayerScreenOffVideoTrackEffect
import com.beeregg2001.komorebi.ui.player.PlaybackMediaInfo
import com.beeregg2001.komorebi.ui.player.PlaybackSourceFeedback
import com.beeregg2001.komorebi.ui.player.PlaybackSourceRequest
import com.beeregg2001.komorebi.ui.player.rememberPlayerScreenOffState
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionLanguage
import com.beeregg2001.komorebi.ui.video.player.policy.NEXT_EPISODE_COUNTDOWN_WINDOW_MS
import com.beeregg2001.komorebi.ui.video.player.policy.calculateNextEpisodeCountdownStartMs
import com.beeregg2001.komorebi.ui.video.player.policy.isNextEpisodeLandingEligible
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchFailureBudget
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchFailureDecision
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchTerminalFailure
import com.beeregg2001.komorebi.ui.video.player.policy.resolveCompletedRecordingAutomationDurationMs
import com.beeregg2001.komorebi.ui.video.player.policy.resolveRecordingChaseTimelineDurationMs
import com.beeregg2001.komorebi.ui.video.player.policy.resolveCompletedRecordingTimelineDurationMs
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val TAG = "VideoPlayerScreen"

internal fun canResolveRecordedPlaybackUrl(
    program: RecordedProgram,
    backendType: String,
    qualitiesProgramId: Int?,
    qualitiesLoaded: Boolean,
    availableQualities: List<StreamQuality>,
    selectedQuality: StreamQuality,
): Boolean = program.id != 0 && qualitiesLoaded && qualitiesProgramId == program.id &&
    !program.needsContainerDetail(backendType) &&
    selectedQuality.value.isNotBlank() &&
    availableQualities.any { it.value == selectedQuality.value }

internal fun chooseRecordedQuality(
    availableQualities: List<StreamQuality>,
    currentQuality: StreamQuality,
    savedQuality: String,
    preferOriginalMpegTs: Boolean,
    isMmtRecording: Boolean,
    mmtsInitialQualityApplied: Boolean,
    preferRawMmts: Boolean = true,
): StreamQuality {
    if (isMmtRecording && !mmtsInitialQualityApplied) {
        if (preferRawMmts) {
            return availableQualities.firstOrNull { it.isRawMmts } ?: availableQualities.first()
        }
        return availableQualities.firstOrNull { !it.isRawMmts && it.value == savedQuality }
            ?: availableQualities.firstOrNull { !it.isRawMmts && it.value != StreamQuality.ORIGINAL_MPEG_TS_VALUE }
            ?: availableQualities.firstOrNull { !it.isRawMmts }
            ?: availableQualities.first()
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
    controller: PlaybackSessionController,
    program: RecordedProgram,
    initialPositionMs: Long,
    initialQuality: String,
    isNetworkAvailable: Boolean,
    showControls: Boolean,
    onShowControlsChange: (Boolean) -> Unit,
    isSubMenuOpen: Boolean,
    onSubMenuToggle: (Boolean) -> Unit,
    isSceneSearchOpen: Boolean,
    onSceneSearchToggle: (Boolean) -> Unit,
    recentRecordings: List<RecordedProgram>,
    animeChannels: List<Channel>,
    onProgramSelect: (RecordedProgram, RecordedProgramSelectionReason) -> Unit,
    recordedPlaybackToken: RecordedPlaybackToken?,
    isCurrentRecordedPlayback: (RecordedPlaybackToken) -> Boolean,
    isRecordedSwitching: Boolean,
    onProgramReady: (programId: Int, token: RecordedPlaybackToken) -> Unit,
    onRecordedSwitchTerminalFailure: (RecordedPlaybackToken, RecordedSwitchTerminalFailure) -> Unit,
    shouldPersistWatchHistory: () -> Boolean,
    onChannelSelect: (Channel) -> Unit,
    onPlaybackEnded: () -> Unit,
    onBackPressed: () -> Unit,
    onShowToast: (String) -> Unit,
    isPiPMode: Boolean,
    onPiPRequested: () -> Unit,
    videoPlayerViewModel: VideoPlayerViewModel,
    settingsViewModel: SettingsViewModel
) {
    val context = LocalContext.current
    val mobile = moe.huggy.honorebi.ui.mobile.LocalMobilePlayer.current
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
    var isScreenOff by rememberPlayerScreenOffState(isPiPMode)
    val isDeviceInteractive = com.beeregg2001.komorebi.media.LocalDeviceInteractive.current
    val fetchedDetail by videoPlayerViewModel.programDetail.collectAsStateWithLifecycle()

    val tiledThumbnailUrl by videoPlayerViewModel.tiledThumbnailUrl.collectAsStateWithLifecycle()
    val chapters by videoPlayerViewModel.chapters.collectAsStateWithLifecycle()
    val isLiveStream by videoPlayerViewModel.isLiveStream.collectAsStateWithLifecycle()

    val availableQualities by videoPlayerViewModel.availableQualities.collectAsStateWithLifecycle()
    val isQualitiesLoaded by videoPlayerViewModel.isQualitiesLoaded.collectAsStateWithLifecycle()
    val qualitiesProgramId by videoPlayerViewModel.qualitiesProgramId.collectAsStateWithLifecycle()
    val detailRequest by videoPlayerViewModel.programDetailRequest.collectAsStateWithLifecycle()
    val quickVideoCandidates by videoPlayerViewModel.quickVideoCandidates.collectAsStateWithLifecycle()
    val hdrRenderMode by videoPlayerViewModel.hdrRenderMode.collectAsStateWithLifecycle()
    val currentVideoQualityStr by settingsViewModel.videoQuality.collectAsStateWithLifecycle()
    val preferOriginalMpegTs by settingsViewModel.preferOriginalMpegTs.collectAsStateWithLifecycle()
    val backendType by settingsViewModel.backendType.collectAsStateWithLifecycle()

    val playerUiMode by settingsViewModel.playerUiMode.collectAsStateWithLifecycle()
    val isModern = playerUiMode == "MODERN"
    var isBuffering by remember { mutableStateOf(true) }

    val qualityReady = isQualitiesLoaded && qualitiesProgramId == currentProgram.id &&
        !currentProgram.needsContainerDetail(backendType)
    val containerDetailError = detailRequest.error.takeIf {
        initialProgram.needsContainerDetail(backendType) &&
            detailRequest.programId == initialProgram.id
    }
    val qualityLoadError = if (qualityReady && availableQualities.isEmpty()) {
        context.getString(com.beeregg2001.komorebi.R.string.video_quality_load_failed)
    } else null
    val entryError = containerDetailError ?: qualityLoadError
    val detailRetryFocusRequester = remember { FocusRequester() }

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
    val remoteInput = moe.huggy.honorebi.ui.input.LocalRemoteInputHost.current?.dispatcher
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
            if (mobile == null && !hasShownDataBroadcastingHint) {
                hasShownDataBroadcastingHint = true
                onShowToast(
                    context.getString(com.beeregg2001.komorebi.R.string.video_data_broadcast_hint)
                )
            }
        }
    }

    val autoCmSkipStr by settingsViewModel.autoCmSkip.collectAsStateWithLifecycle()
    val cmSkipMode = CmSkipMode.fromPreference(autoCmSkipStr)
    val recordedSeekStepSeconds by settingsViewModel.recordedSeekStepSeconds.collectAsStateWithLifecycle()
    SideEffect { vs.quickSeekStepMs = recordedSeekStepSeconds * 1_000L }

    val commentSpeedStr by settingsViewModel.commentSpeed.collectAsStateWithLifecycle()
    val commentFontSizeStr by settingsViewModel.commentFontSize.collectAsStateWithLifecycle()
    val commentOpacityStr by settingsViewModel.commentOpacity.collectAsStateWithLifecycle()
    val commentMaxLinesStr by settingsViewModel.commentMaxLines.collectAsStateWithLifecycle()
    val commentDefaultDisplayStr by settingsViewModel.commentDefaultDisplay.collectAsStateWithLifecycle()
    val commentEngineStr by settingsViewModel.commentEngine.collectAsStateWithLifecycle()
    val subtitleCommentLayer by settingsViewModel.subtitleCommentLayer.collectAsStateWithLifecycle()
    val videoSubtitleDefaultStr by settingsViewModel.videoSubtitleDefault.collectAsStateWithLifecycle()
    val videoPlaybackSpeedStr by settingsViewModel.videoPlaybackSpeed.collectAsStateWithLifecycle()
    val playerClockMode by settingsViewModel.playerClockMode.collectAsStateWithLifecycle()
    val dataBroadcastingSettings by settingsViewModel.dataBroadcastingSettings.collectAsStateWithLifecycle()
    val timeFormat by settingsViewModel.timeFormat.collectAsStateWithLifecycle()

    val commentSpeed = commentSpeedStr.toFloatOrNull() ?: 1.0f
    val commentFontSizeScale = commentFontSizeStr.toFloatOrNull() ?: 1.0f
    val commentOpacity = commentOpacityStr.toFloatOrNull() ?: 1.0f
    val mobileOpacity = if (mobile != null) remember(commentOpacity) {
        moe.huggy.honorebi.ui.mobile.MobileCommentOpacity(commentOpacity, settingsViewModel::updateCommentOpacity)
    } else null
    val commentMaxLines = commentMaxLinesStr.toIntOrNull() ?: 0
    val commentEngine = remember(commentEngineStr) { DanmakuEngineMode.fromId(commentEngineStr) }

    RecordedProgramEntryEffects(
        initialProgram = initialProgram,
        currentProgram = currentProgram,
        recordedPlaybackToken = recordedPlaybackToken,
        recordedPlaybackFence = recordedPlaybackFence,
        backendType = backendType,
        fetchedDetail = fetchedDetail,
        entryError = entryError,
        detailRetryFocusRequester = detailRetryFocusRequester,
        availableQualities = availableQualities,
        qualityReady = qualityReady,
        currentVideoQualityStr = currentVideoQualityStr,
        preferOriginalMpegTs = preferOriginalMpegTs,
        requiresRawMmtsPlayback = requiresRawMmtsPlayback,
        mmtsInitialQualityApplied = mmtsInitialQualityApplied,
        commentDefaultDisplayStr = commentDefaultDisplayStr,
        videoSubtitleDefaultStr = videoSubtitleDefaultStr,
        vs = vs,
        videoPlayerViewModel = videoPlayerViewModel,
        onCurrentProgramChanged = { currentProgram = it },
        onMmtsInitialQualityApplied = { mmtsInitialQualityApplied = true },
    )


    val allComments = rememberRecordedComments(
        program = currentProgram,
        fence = recordedPlaybackFence,
        viewModel = videoPlayerViewModel,
        onShowToast = onShowToast,
        isActiveSession = isDeviceInteractive,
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

    val isPanelOpen = isSubMenuOpen || isSceneSearchOpen || ui.isChapterListOpen ||
        ui.isKeyframeGridOpen || ui.isProgramInfoOpen || ui.isModernSettingsOpen
    // Loading still gates player input, but only a failure/retry panel covers the controls.
    val isSubOverlayOpen = isPanelOpen || showSourceFeedback
    val controlsVisible = showControls && !isPanelOpen && vs.crop.mode == PlayerCropMode.HIDDEN &&
        (!showSourceFeedback || sourceRequest.isPassiveLoading)
    val subtitleAvoidanceProgressState = animateFloatAsState(
        targetValue = if (controlsVisible && subtitleAvoidanceObstacles.isNotEmpty()) {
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

    val sleepTimerManager = com.beeregg2001.komorebi.media.LocalSleepTimerManager.current
    val sleepTimerState by (sleepTimerManager?.state ?: remember { kotlinx.coroutines.flow.MutableStateFlow(com.beeregg2001.komorebi.media.SleepTimerState()) }).collectAsStateWithLifecycle()

    val handlePlaybackEnded: () -> Unit = {
        if (!hasHandledPlaybackEnd) {
            hasHandledPlaybackEnd = true
            if (sleepTimerManager?.state?.value?.mode == com.beeregg2001.komorebi.media.SleepTimerMode.END_OF_PROGRAM) {
                sleepTimerManager.notifyContentEnded()
            } else {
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
    val recoveryCoordinator = remember(currentProgram.id, recordedPlaybackToken) {
        RecordedPlaybackRecoveryCoordinator(networkRecoveryGate)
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
        recoveryCoordinator.tryRenewOrPark(
            isNetworkAvailable = networkAvailableRef.get(),
            onWaitingChanged = { isWaitingForNetworkRecovery = it },
            onRenewSession = { renewStreamSession(player) },
        )
    }
    val dataBroadcastingCallback = remember(
        dataBroadcastingStore,
        recordedPlaybackFence.identity
    ) {
        FencedB60DataBroadcastingCallback(dataBroadcastingStore, recordedPlaybackFence)
    }
    var videoTracks by remember(currentProgram.id) { mutableStateOf(androidx.media3.common.Tracks.EMPTY) }
    val exoPlayer = rememberManagedExoPlayer(
        controller = controller,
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
            if (requiresRawMmtsPlayback &&
                vs.currentQuality.isRawMmts &&
                com.beeregg2001.komorebi.ui.setting.DeviceCapabilityDetector.isCapabilityRelatedError(error)
            ) {
                val isBs8k = com.beeregg2001.komorebi.ui.setting.DeviceCapabilityDetector.isBs8kProgram(currentProgram)
                com.beeregg2001.komorebi.ui.setting.DeviceCapabilityDetector.markDirectUnsupported(context, isBs8k)
                val transcoded = availableQualities.filterNot { it.isRawMmts }
                val fallback = transcoded.firstOrNull { it.value == currentVideoQualityStr }
                    ?: transcoded.firstOrNull { it.value != StreamQuality.ORIGINAL_MPEG_TS_VALUE }
                    ?: transcoded.firstOrNull()
                if (fallback != null) {
                    val currentPosition = player.currentPosition
                        .takeUnless { it == C.TIME_UNSET || it < 0L }
                        ?: playbackPositionMs
                    pendingPlayerResumePositionMs = currentPosition
                    playbackPositionMs = currentPosition
                    vs.currentQuality = fallback
                    onShowToast("この端末では直接再生に対応していないため、トランスコード再生に切り替えました")
                    return@rememberManagedExoPlayer PlayerErrorRecovery.Handled
                }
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
            if (
                recoveryCoordinator.shouldParkOnFailure(
                    retry = RecordedNetworkRetry.RenewStreamSession,
                    isNetworkAvailable = networkAvailableRef.get(),
                    onWaitingChanged = { isWaitingForNetworkRecovery = it },
                )
            ) {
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


    PlayerScreenOffVideoTrackEffect(player = exoPlayer, isScreenOff = isScreenOff)
    PlayerPlaybackSpeedEffect(
        player = exoPlayer,
        savedSpeedStr = videoPlaybackSpeedStr,
        playbackSpeeds = PLAYBACK_SPEEDS,
        onSpeedApplied = { vs.currentSpeed = it },
    )

    val showHdrRenderMode = isHdrRenderModeSupported &&
        rememberHlgToneMappingContent(videoTracks, currentProgram.id)

    val currentOnProgramReady by rememberUpdatedState(onProgramReady)
    var renderedFrameGeneration by remember(exoPlayer, recordedPlaybackToken) { mutableIntStateOf(0) }
    var isActuallyPlaying by remember(exoPlayer, recordedPlaybackToken) {
        mutableStateOf(exoPlayer.isPlaying)
    }
    RecordedNetworkAndReadyEffects(
        isNetworkAvailable = isNetworkAvailable,
        networkAvailableRef = networkAvailableRef,
        exoPlayer = exoPlayer,
        recoveryCoordinator = recoveryCoordinator,
        recordedPlaybackToken = recordedPlaybackToken,
        currentPlaybackFence = currentPlaybackFence,
        currentProgramId = currentProgram.id,
        onRetryInitialUrl = { initialUrlRetryNonce++ },
        onRenewSession = renewStreamSession,
        onWaitingChanged = { isWaitingForNetworkRecovery = it },
        onTerminalSwitchFailure = currentTerminalSwitchFailure,
        onProgramReady = currentOnProgramReady,
        onRenderedFirstFrame = {
            renderedFrameGeneration++
            if (requiresRawMmtsPlayback && vs.currentQuality.isRawMmts) {
                val isBs8k = com.beeregg2001.komorebi.ui.setting.DeviceCapabilityDetector.isBs8kProgram(currentProgram)
                com.beeregg2001.komorebi.ui.setting.DeviceCapabilityDetector.clearDirectUnsupported(context, isBs8k)
            }
        },
        onIsPlayingChanged = { isActuallyPlaying = it },
    )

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

    val konomiIp by settingsViewModel.konomiIp.collectAsStateWithLifecycle(initialValue = "")
    val konomiPort by settingsViewModel.konomiPort.collectAsStateWithLifecycle(initialValue = "")
    val edcbPlayMethod by settingsViewModel.edcbRecordPlayMethod.collectAsStateWithLifecycle()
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
    val rawMmtsSeekScheduler = remember(exoPlayer, currentProgram.id) {
        RawMmtsSeekScheduler()
    }
    var activeRawMmtsSeekPositionMs by remember(exoPlayer, currentProgram.id) {
        mutableStateOf<Long?>(null)
    }
    var seekResolveJob by remember(exoPlayer, currentProgram.id) {
        mutableStateOf<Job?>(null)
    }

    fun scheduleRawMmtsSeekCommit() {
        rawMmtsSeekScheduler.scheduleCommit(
            scope = scope,
            onActiveTargetChanged = { activeRawMmtsSeekPositionMs = it },
            onSeekTarget = { targetMs -> exoPlayer.seekTo(targetMs) },
        )
    }

    RecordedRawMmtsSeekEffects(
        exoPlayer = exoPlayer,
        sourceIdentity = currentProgram.id,
        activeRawMmtsSeekPositionMs = activeRawMmtsSeekPositionMs,
        rawMmtsSeekScheduler = rawMmtsSeekScheduler,
        vs = vs,
        onActiveTargetChanged = { activeRawMmtsSeekPositionMs = it },
        onScheduleNext = { scheduleRawMmtsSeekCommit() },
        onDisposeCleanup = { seekResolveJob?.cancel() },
    )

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
                rawMmtsSeekScheduler.request(safeTarget)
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

    RecordedSourcePrepareEffect(
        exoPlayer = exoPlayer,
        currentProgram = currentProgram,
        vs = vs,
        backendType = backendType,
        qualitiesProgramId = qualitiesProgramId,
        isQualitiesLoaded = isQualitiesLoaded,
        availableQualities = availableQualities,
        qualityOptionsKey = qualityOptionsKey,
        qualityReady = qualityReady,
        isRecordingChasePlayback = isRecordingChasePlayback,
        currentSessionId = currentSessionId,
        effectiveInitialPositionMs = effectiveInitialPositionMs,
        initialUrlRetryNonce = initialUrlRetryNonce,
        recordedPlaybackToken = recordedPlaybackToken,
        currentPlaybackFence = currentPlaybackFence,
        networkAvailableRef = networkAvailableRef,
        recoveryCoordinator = recoveryCoordinator,
        switchFailureBudget = switchFailureBudget,
        currentStreamUrlRef = currentStreamUrlRef,
        seekResolver = seekResolver,
        videoPlayerViewModel = videoPlayerViewModel,
        isFirstLoadProvider = { isFirstLoad },
        onFirstLoadConsumed = { isFirstLoad = false },
        preparedPlaybackKeyProvider = { preparedPlaybackKey },
        onPreparedPlaybackKeyChanged = { preparedPlaybackKey = it },
        pendingPlayerResumePositionMsProvider = { pendingPlayerResumePositionMs },
        onPendingPlayerResumePositionMsChanged = { pendingPlayerResumePositionMs = it },
        playbackPositionMsProvider = { playbackPositionMs },
        getCurrentPositionMs = getCurrentPositionMs,
        sourceRequestProvider = { sourceRequest },
        onSourceRequestChanged = { sourceRequest = it },
        onBufferingChanged = { isBuffering = it },
        onWaitingChanged = { isWaitingForNetworkRecovery = it },
        onChasePlaylistRefreshed = { lastChasePlaylistRefreshAt = it },
        onRetryInitialUrl = { initialUrlRetryNonce++ },
        onTerminalSwitchFailure = currentTerminalSwitchFailure,
        buildVideoMediaItem = buildVideoMediaItem,
    )

    RecordedPlaybackPollingEffects(
        exoPlayer = exoPlayer,
        currentProgram = currentProgram,
        isLiveStream = isLiveStream,
        isRecordingChasePlayback = isRecordingChasePlayback,
        vs = vs,
        currentSessionId = currentSessionId,
        recordedPlaybackToken = recordedPlaybackToken,
        currentPlaybackFence = currentPlaybackFence,
        trustedPlaybackEndDurationMs = trustedPlaybackEndDurationMs,
        historyPlaybackDurationMs = historyPlaybackDurationMs,
        playbackDurationMsProvider = { playbackDurationMs },
        hasHandledPlaybackEndProvider = { hasHandledPlaybackEnd },
        lastChasePlaylistRefreshAtProvider = { lastChasePlaylistRefreshAt },
        onChasePlaylistRefreshed = { lastChasePlaylistRefreshAt = it },
        currentStreamUrlRef = currentStreamUrlRef,
        videoPlayerViewModel = videoPlayerViewModel,
        getCurrentPositionMs = getCurrentPositionMs,
        getBufferedPositionMs = getBufferedPositionMs,
        onPlaybackStateSampled = { sampledPos, sampledBuffered, sampledDuration ->
            if (sampledPos != null) playbackPositionMs = sampledPos
            bufferedPositionMs = sampledBuffered
            if (sampledDuration != null) playbackDurationMs = sampledDuration
        },
        onBufferingChanged = { isBuffering = it },
        onPlaybackEnded = handlePlaybackEnded,
        buildVideoMediaItem = buildVideoMediaItem,
    )

    RecordedStreamMaintenanceEffect(
        currentProgram = currentProgram,
        vs = vs,
        currentSessionId = currentSessionId,
        isNetworkAvailable = isNetworkAvailable,
        isWaitingForNetworkRecovery = isWaitingForNetworkRecovery,
        isDeviceInteractive = isDeviceInteractive,
        currentStreamUrlRef = currentStreamUrlRef,
        videoPlayerViewModel = videoPlayerViewModel,
    )

    PlayerControlsAutoHideEffect(
        isLoading = isBuffering || sourceRequest is PlaybackSourceRequest.Pending || isRecordedSwitching,
        enabled = showControls && !isSubMenuOpen && !isSceneSearchOpen && !ui.isChapterListOpen &&
            !ui.isProgramInfoOpen && !ui.isModernSettingsOpen && !vs.isSeekBarFocused &&
            !vs.directionalSeek.isHolding &&
            vs.crop.mode == PlayerCropMode.HIDDEN,
        delayMs = if (isStandbyPausedOsdPending) 60_000L else 5_000L,
        lastInteractionTime = vs.lastInteractionTime,
        onAutoHide = {
            isStandbyPausedOsdPending = false
            onShowControlsChange(false)
        },
    )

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
    val toggleComment: () -> Unit = {
        toggleRecordedComment(vs, onShowToast)
    }
    val triggerRecordedCapture: (() -> Unit)? = if (backendType == "KONOMITV") {
        {
            val rootView = (context as? android.app.Activity)?.window?.decorView
            val surfaceView = com.beeregg2001.komorebi.util.CaptureFrameHelper.findVideoSurfaceView(rootView)
            scope.launch {
                val bytes = com.beeregg2001.komorebi.util.CaptureFrameHelper.captureJpeg(surfaceView, rootView)
                if (bytes == null) {
                    onShowToast(context.getString(com.beeregg2001.komorebi.R.string.live_screen_capture_failed))
                } else {
                    videoPlayerViewModel.uploadCapture(bytes) { result ->
                        onShowToast(
                            if (result.isSuccess) context.getString(com.beeregg2001.komorebi.R.string.live_screen_capture_saved)
                            else context.getString(com.beeregg2001.komorebi.R.string.live_screen_capture_save_failed)
                        )
                    }
                }
            }
        }
    } else null
    val toggleScreenOff: () -> Unit = {
        if (!isScreenOff) {
            onSubMenuToggle(false)
            ui.isModernSettingsOpen = false
        }
        isScreenOff = !isScreenOff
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
        onTakeCapture = triggerRecordedCapture,
        onToggleComment = toggleComment,
        onToggleScreenOff = toggleScreenOff,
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
        isCommentEnabled = vs.isCommentEnabled,
        isScreenOff = isScreenOff,
        isDataBroadcastingAvailable = isDataBroadcastingAvailable,
        isDataBroadcastingActive = isDataBroadcastingActive,
    )
    val refreshQuickMenuVideos: () -> Unit = {
        videoPlayerViewModel.refreshQuickVideoCandidates(currentProgram, recentRecordings)
    }
    val recentRecordingsQuickKey = remember(recentRecordings) {
        recentRecordings.take(24).joinToString(separator = "|") { "${it.id}:${it.recordedVideo.status}" }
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
    PlayerDirectionalSeekCancelEffect(showControls = showControls, onCancel = vs.directionalSeek::cancel)

    val nextEpisodeCountdownProgress = recordedCountdownProgress(
        nextEpisodeCountdownStartMs,
        nextEpisodeCountdownEndMs,
        nextEpisodeCountdownRemainingMs
    )

    RecordedOverlayAndFocusEffects(
        useTvFocus = mobile == null,
        context = context,
        exoPlayer = exoPlayer,
        vs = vs,
        ui = ui,
        recordedPlaybackToken = recordedPlaybackToken,
        recordedPlaybackFence = recordedPlaybackFence,
        currentProgramId = currentProgram.id,
        recentRecordingsQuickKey = recentRecordingsQuickKey,
        isModern = isModern,
        isPiPMode = isPiPMode,
        showControls = showControls,
        isSubMenuOpen = isSubMenuOpen,
        isSceneSearchOpen = isSceneSearchOpen,
        isSubOverlayOpen = isSubOverlayOpen,
        showSourceFeedback = showSourceFeedback,
        sourceRequest = sourceRequest,
        isSeekingPreviewVisible = isSeekingPreviewVisible,
        cmSkipMode = cmSkipMode,
        chapters = chapters,
        isActuallyPlaying = isActuallyPlaying,
        deferredSeekTargetMs = deferredSeek.targetMs,
        manuallySelectedCmProvider = { manuallySelectedCm },
        onManuallySelectedCmChanged = { manuallySelectedCm = it },
        autoCmSkipCooldownUntilMsProvider = { autoCmSkipCooldownUntilMs },
        onAutoCmSkipCooldownUntilMsChanged = { autoCmSkipCooldownUntilMs = it },
        getCurrentPositionMs = getCurrentPositionMs,
        onAutoCmSeek = currentAutoCmSeek,
        onShowToast = currentAutoCmToast,
        isDataBroadcastingAvailable = isDataBroadcastingAvailable,
        isDataBroadcastingActive = isDataBroadcastingActive,
        isDataBroadcastingBlank = isDataBroadcastingBlank,
        isDataBroadcastingMode = isDataBroadcastingMode,
        dataBroadcastingInput = dataBroadcastingInput,
        dataBroadcastingVirtualRemoteMode = dataBroadcastingSettings.virtualRemoteMode,
        closeDataBroadcasting = closeDataBroadcasting,
        isStandbyPausedOsdPending = isStandbyPausedOsdPending,
        onStandbyPausedOsdPendingChanged = { isStandbyPausedOsdPending = it },
        onClearOpenQuickVideosOnSubMenuOpen = { openQuickVideosOnSubMenuOpen = false },
        refreshQuickMenuVideos = refreshQuickMenuVideos,
        videoPlayerViewModel = videoPlayerViewModel,
        nextSeriesProgram = nextSeriesProgram,
        onNextEpisodeProgramForEndChanged = { nextEpisodeProgramForEnd = it },
        showNextEpisodeCountdown = showNextEpisodeCountdown,
        nextEpisodeCountdownRemainingMs = nextEpisodeCountdownRemainingMs,
        hasAutoStartedNextEpisode = hasAutoStartedNextEpisode,
        isNextEpisodeCountdownCancelled = isNextEpisodeCountdownCancelled,
        onTriggerNextEpisode = { nextEpisode ->
            hasAutoStartedNextEpisode = true
            hasHandledPlaybackEnd = true
            onProgramSelect(nextEpisode, RecordedProgramSelectionReason.NextEpisode)
        },
    )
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
    val retrySource: () -> Unit = {
        if (sourceRequest is PlaybackSourceRequest.Failed && currentPlaybackFence.accepts()) {
            sourceRequest = PlaybackSourceRequest.Pending((sourceRequest as PlaybackSourceRequest.Failed).failure)
            preparedPlaybackKey = null
            currentSessionId = UUID.randomUUID().toString()
            initialUrlRetryNonce++
        }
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

    RecordedPlayerLayout(
        showNextEpisodeCountdown = showNextEpisodeCountdown,
        cancelNextEpisodeCountdown = cancelNextEpisodeCountdown,
        isPiPMode = isPiPMode,
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { keyEvent ->
                if (mobile != null) return@onPreviewKeyEvent false
                remoteInput?.onConfirmCancel(keyEvent.nativeKeyEvent) {
                    armedManualCmSkipTargetMs = null
                    dataBroadcastingInput.cancelConfirm()
                }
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
            },
        surface = {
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
        },
        overlays = {
            RecordedPlaybackOverlays(
                state = vs,
                comments = allComments,
                currentPositionMs = getEffectivePositionMs,
                commentPositionMs = getCurrentPositionMs,
                commentSpeed = commentSpeed,
                commentFontSizeScale = commentFontSizeScale,
                commentOpacity = mobileOpacity?.value ?: commentOpacity,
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
                controlsVisible = controlsVisible,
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
        },
    ) controls@{
        if (!isPiPMode) {
            if (mobile != null) {
                val failed = sourceRequest as? PlaybackSourceRequest.Failed
                mobile.watch.RecordingFeed(
                    comments = allComments,
                    episodes = quickMenuSeriesPrograms,
                    currentPosition = getEffectivePositionMs,
                    performSeek = performSeek,
                    relatedPrograms = quickMenuRecentPrograms,
                )
                val mobileSubtitleOptions = subtitleLanguages.map { lang ->
                    moe.huggy.honorebi.ui.mobile.MobileSettingsOption(
                        id = "sub_${lang.id}",
                        label = stringResource(com.beeregg2001.komorebi.R.string.video_subtitle_language, lang.id, lang.displayName),
                        selected = lang.id == currentSubtitleLanguageId,
                        onSelect = {
                            currentSubtitleLanguageId = lang.id
                            vs.isSubtitleEnabled = true
                        },
                    )
                }
                val currentSubLang = subtitleLanguages.firstOrNull { it.id == currentSubtitleLanguageId } ?: subtitleLanguages.firstOrNull()
                moe.huggy.honorebi.ui.mobile.MobilePlayerControls(
                    mode = mobile,
                    player = exoPlayer,
                    title = currentProgram.title,
                    audio = vs.currentAudioMode,
                    toggleAudio = toggleAudio,
                    speed = vs.currentSpeed,
                    changeSpeed = setPlaybackSpeed,
                    buffering = isBuffering || sourceRequest is PlaybackSourceRequest.Pending,
                    failure = entryError ?: failed?.failure?.message ?: tsRecoveryFailure,
                    retry = {
                        when {
                            containerDetailError != null -> videoPlayerViewModel.fetchProgramDetail(initialProgram.id)
                            qualityLoadError != null -> videoPlayerViewModel.fetchAvailableQualities(currentProgram)
                            failed != null -> retrySource()
                            tsRecoveryFailure != null -> performSeek(getCurrentPositionMs() + 30_000L)
                        }
                    },
                    qualities = availableQualities,
                    quality = vs.currentQuality,
                    selectQuality = selectQuality,
                    subtitles = vs.isSubtitleEnabled,
                    toggleSubtitles = toggleSubtitle,
                    comments = vs.isCommentEnabled,
                    toggleComments = toggleComment,
                    position = getEffectivePositionMs,
                    durationMs = totalDurationForControls,
                    seek = performSeek,
                    settings = moe.huggy.honorebi.ui.mobile.MobilePlayerSettingsConfig(
                        commentOpacity = mobileOpacity,
                        subtitleOptions = mobileSubtitleOptions,
                        currentSubtitleLabel = currentSubLang?.displayName,
                        crop = vs.crop,
                        cmSkipMode = cmSkipMode,
                        onCmSkipToggle = toggleCmSkipMode,
                        hdrModeLabel = if (showHdrRenderMode) {
                            stringResource(
                                if (hdrRenderMode == com.beeregg2001.komorebi.media.playback.HdrToneMapping.RENDER_MODE_SDR) com.beeregg2001.komorebi.R.string.video_sdr_conversion
                                else com.beeregg2001.komorebi.R.string.video_hlg_unchanged
                            )
                        } else null,
                        hdrActive = showHdrRenderMode && hdrRenderMode == com.beeregg2001.komorebi.media.playback.HdrToneMapping.RENDER_MODE_SDR,
                        onHdrToggle = if (showHdrRenderMode) toggleHdrRenderMode else null,
                        onCapture = triggerRecordedCapture,
                        onPiP = onPiPRequested,
                        sleepTimerLabel = sleepTimerState.formatLabel(context),
                        onSleepTimer = sleepTimerManager?.let { manager ->
                            {
                                val next = manager.cyclePreset()
                                val label = next.formatLabel(context)
                                onShowToast(
                                    if (label != null) context.getString(com.beeregg2001.komorebi.R.string.player_sleep_timer_set_toast, label)
                                    else context.getString(com.beeregg2001.komorebi.R.string.player_sleep_timer_cancelled_toast)
                                )
                            }
                        },
                        dataBroadcastingAvailable = isDataBroadcastingAvailable,
                        dataBroadcastingActive = isDataBroadcastingActive && !isDataBroadcastingBlank,
                        onDataBroadcastingToggle = if (isDataBroadcastingAvailable) openDataBroadcasting else null,
                        onDataBroadcastingKey = if (isDataBroadcastingAvailable) ({ key ->
                            dataBroadcastingInput.reset()
                            if (key == "data") {
                                if (!isDataBroadcastingActive) {
                                    openDataBroadcasting()
                                } else {
                                    dispatchDataBroadcastingRemoteKey("data")
                                }
                            } else if (isDataBroadcastingActive && !isDataBroadcastingBlank) {
                                dispatchDataBroadcastingRemoteKey(key)
                            }
                        }) else null,
                    ),
                )
                return@controls
            }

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
                onCaptureClick = triggerRecordedCapture,
                sleepTimerLabel = sleepTimerState.formatLabel(context),
                onSleepTimerClick = sleepTimerManager?.let { manager ->
                    {
                        val next = manager.cyclePreset()
                        val label = next.formatLabel(context)
                        onShowToast(
                            if (label != null) context.getString(com.beeregg2001.komorebi.R.string.player_sleep_timer_set_toast, label)
                            else context.getString(com.beeregg2001.komorebi.R.string.player_sleep_timer_cancelled_toast)
                        )
                    }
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
            visible = mobile == null &&
                !isPiPMode &&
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
                onRetry = retrySource,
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

// Keep these slots non-inline: one combined Compose method exhausted low DEX registers
// and produced an invalid move at BackHandler in the non-minified build.
@Composable
private fun RecordedPlayerLayout(
    modifier: Modifier,
    showNextEpisodeCountdown: Boolean,
    cancelNextEpisodeCountdown: () -> Unit,
    isPiPMode: Boolean,
    surface: @Composable BoxScope.() -> Unit,
    overlays: @Composable BoxScope.() -> Unit,
    controls: @Composable BoxScope.() -> Unit,
) {
    BackHandler(enabled = showNextEpisodeCountdown, onBack = cancelNextEpisodeCountdown)
    Box(modifier) {
        surface()
        if (!isPiPMode) overlays()
        controls()
    }
}
