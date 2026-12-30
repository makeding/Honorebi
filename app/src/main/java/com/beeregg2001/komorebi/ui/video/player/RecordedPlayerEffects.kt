@file:OptIn(UnstableApi::class)

package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.data.model.ChapterInfo
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.DataBroadcastingVirtualRemoteMode
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.ui.player.DataBroadcastingInputState
import com.beeregg2001.komorebi.ui.player.PlaybackSourceRequest
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.media.session.RecordedPlaybackToken
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRecoveryDecision
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRetry
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchFailureBudget
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchFailureDecision
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchTerminalFailure
import com.beeregg2001.komorebi.viewmodel.VideoPlayerViewModel
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val TAG = "VideoPlayerScreen"

@Composable
internal fun RecordedProgramEntryEffects(
    initialProgram: RecordedProgram,
    currentProgram: RecordedProgram,
    recordedPlaybackToken: RecordedPlaybackToken?,
    recordedPlaybackFence: RecordedPlaybackFence,
    backendType: String,
    fetchedDetail: RecordedProgram?,
    entryError: String?,
    detailRetryFocusRequester: FocusRequester,
    availableQualities: List<StreamQuality>,
    qualityReady: Boolean,
    currentVideoQualityStr: String,
    preferOriginalMpegTs: String,
    requiresRawMmtsPlayback: Boolean,
    mmtsInitialQualityApplied: Boolean,
    commentDefaultDisplayStr: String,
    videoSubtitleDefaultStr: String,
    vs: VideoPlayerState,
    videoPlayerViewModel: VideoPlayerViewModel,
    onCurrentProgramChanged: (RecordedProgram) -> Unit,
    onMmtsInitialQualityApplied: () -> Unit,
) {
    val currentFence by rememberUpdatedState(recordedPlaybackFence)
    val currentOnProgramChanged by rememberUpdatedState(onCurrentProgramChanged)
    val currentOnMmtsApplied by rememberUpdatedState(onMmtsInitialQualityApplied)

    LaunchedEffect(initialProgram.id, recordedPlaybackToken, backendType) {
        if (!currentFence.accepts()) return@LaunchedEffect
        currentOnProgramChanged(initialProgram)
        videoPlayerViewModel.fetchProgramDetail(initialProgram.id)
        if (!initialProgram.needsContainerDetail(backendType)) {
            videoPlayerViewModel.fetchAvailableQualities(initialProgram)
        }
    }

    LaunchedEffect(fetchedDetail, recordedPlaybackToken) {
        if (currentFence.accepts() && fetchedDetail != null && fetchedDetail.id == initialProgram.id) {
            videoPlayerViewModel.fetchAvailableQualities(fetchedDetail)
            currentOnProgramChanged(fetchedDetail)
        }
    }

    LaunchedEffect(entryError) {
        if (entryError != null) detailRetryFocusRequester.safeRequestFocus(TAG)
    }

    val uiContext = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(
        availableQualities,
        qualityReady,
        currentProgram.id,
        currentVideoQualityStr,
        preferOriginalMpegTs,
        requiresRawMmtsPlayback,
    ) {
        if (qualityReady && availableQualities.isNotEmpty()) {
            val selected = chooseRecordedQuality(
                availableQualities = availableQualities,
                currentQuality = vs.currentQuality,
                savedQuality = currentVideoQualityStr,
                preferOriginalMpegTs = preferOriginalMpegTs == "ON",
                isMmtRecording = requiresRawMmtsPlayback,
                mmtsInitialQualityApplied = mmtsInitialQualityApplied,
                preferRawMmts = com.beeregg2001.komorebi.ui.setting.DeviceCapabilityDetector.shouldPreferRawMmtsForRecording(
                    uiContext,
                    currentProgram,
                ),
            )
            val wasAvailable = availableQualities.any { it.value == vs.currentQuality.value }
            vs.currentQuality = selected
            if (shouldPersistRecordedQuality(selected, currentVideoQualityStr, wasAvailable)) {
                videoPlayerViewModel.saveVideoQuality(selected.value)
            }
            if (requiresRawMmtsPlayback) currentOnMmtsApplied()
        }
    }

    LaunchedEffect(commentDefaultDisplayStr) {
        vs.isCommentEnabled = commentDefaultDisplayStr == "ON"
    }

    LaunchedEffect(videoSubtitleDefaultStr) {
        vs.isSubtitleEnabled = videoSubtitleDefaultStr == "ON"
    }
}

@Composable
internal fun RecordedNetworkAndReadyEffects(
    isNetworkAvailable: Boolean,
    networkAvailableRef: AtomicBoolean,
    exoPlayer: ExoPlayer,
    recoveryCoordinator: RecordedPlaybackRecoveryCoordinator,
    recordedPlaybackToken: RecordedPlaybackToken?,
    currentPlaybackFence: RecordedPlaybackFence,
    currentProgramId: Int,
    onRetryInitialUrl: () -> Unit,
    onRenewSession: suspend (ExoPlayer) -> Boolean,
    onWaitingChanged: (Boolean) -> Unit,
    onTerminalSwitchFailure: (RecordedPlaybackToken, RecordedSwitchTerminalFailure) -> Unit,
    onProgramReady: (programId: Int, token: RecordedPlaybackToken) -> Unit,
    onRenderedFirstFrame: () -> Unit,
    onIsPlayingChanged: (Boolean) -> Unit,
) {
    val latestFence by rememberUpdatedState(currentPlaybackFence)
    val latestProgramId by rememberUpdatedState(currentProgramId)
    val latestOnRetryInitialUrl by rememberUpdatedState(onRetryInitialUrl)
    val latestOnRenewSession by rememberUpdatedState(onRenewSession)
    val latestOnWaitingChanged by rememberUpdatedState(onWaitingChanged)
    val latestOnTerminalSwitchFailure by rememberUpdatedState(onTerminalSwitchFailure)
    val latestOnProgramReady by rememberUpdatedState(onProgramReady)
    val latestOnRenderedFirstFrame by rememberUpdatedState(onRenderedFirstFrame)
    val latestOnIsPlayingChanged by rememberUpdatedState(onIsPlayingChanged)

    LaunchedEffect(
        isNetworkAvailable,
        exoPlayer,
        recoveryCoordinator.networkRecoveryGate,
        recordedPlaybackToken,
    ) {
        recoveryCoordinator.handleNetworkChanged(
            isNetworkAvailable = isNetworkAvailable,
            isFenceAccepted = { latestFence.accepts() },
            isNetworkCurrentlyAvailable = networkAvailableRef::get,
            onRetryInitialUrl = { latestOnRetryInitialUrl() },
            onRepreparePlayer = {
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            },
            onRenewSession = { latestOnRenewSession(exoPlayer) },
            onWaitingChanged = { latestOnWaitingChanged(it) },
            onTerminalSessionRenewalFailure = {
                latestFence.tokenOrNull()?.let { token ->
                    latestOnTerminalSwitchFailure(
                        token,
                        RecordedSwitchTerminalFailure.SessionRenewalFailed,
                    )
                }
            },
        )
    }

    // A player can transition through READY more than once while buffering or
    // renewing a stream. Root only needs the first READY for this program to
    // commit a pending A -> B handoff, so report it exactly once.
    DisposableEffect(exoPlayer, recordedPlaybackToken) {
        fun reportReadyOnce() {
            val token = latestFence.tokenOrNull()
            recoveryCoordinator.reportReadyOnce(
                hasToken = token != null,
                isFenceAccepted = latestFence.accepts(),
            ) {
                latestOnWaitingChanged(false)
                latestOnProgramReady(latestProgramId, token!!)
            }
        }

        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                latestOnRenderedFirstFrame()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) reportReadyOnce()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                latestOnIsPlayingChanged(isPlaying)
            }
        }
        exoPlayer.addListener(listener)
        latestOnIsPlayingChanged(exoPlayer.isPlaying)
        if (exoPlayer.playbackState == Player.STATE_READY) reportReadyOnce()
        onDispose { exoPlayer.removeListener(listener) }
    }
}

@Composable
internal fun RecordedRawMmtsSeekEffects(
    exoPlayer: ExoPlayer,
    sourceIdentity: Any,
    activeRawMmtsSeekPositionMs: Long?,
    rawMmtsSeekScheduler: RawMmtsSeekScheduler,
    vs: VideoPlayerState,
    onActiveTargetChanged: (Long?) -> Unit,
    onScheduleNext: () -> Unit,
    onDisposeCleanup: () -> Unit,
) {
    val latestOnActiveTargetChanged by rememberUpdatedState(onActiveTargetChanged)
    val latestOnScheduleNext by rememberUpdatedState(onScheduleNext)
    val latestOnDisposeCleanup by rememberUpdatedState(onDisposeCleanup)

    LaunchedEffect(exoPlayer, activeRawMmtsSeekPositionMs) {
        val activeTargetMs = activeRawMmtsSeekPositionMs ?: return@LaunchedEffect
        rawMmtsSeekScheduler.awaitSettle(
            activeTargetMs = activeTargetMs,
            isActive = { isActive },
            isPlaybackSettled = {
                exoPlayer.playbackState == Player.STATE_READY ||
                    exoPlayer.playbackState == Player.STATE_ENDED
            },
            onTimeout = { targetMs ->
                Log.w(TAG, "Raw MMTS seek settle timed out at position_ms=$targetMs")
            },
            onScheduleNext = {
                latestOnActiveTargetChanged(null)
                latestOnScheduleNext()
            },
            onSettledNoMore = { targetMs ->
                latestOnActiveTargetChanged(null)
                if (vs.pendingSeekPositionMs == targetMs) {
                    vs.pendingSeekPositionMs = null
                }
            },
        )
    }

    DisposableEffect(exoPlayer, sourceIdentity) {
        onDispose {
            rawMmtsSeekScheduler.cancelAndReset()
            latestOnDisposeCleanup()
        }
    }
}

@Composable
internal fun RecordedSourcePrepareEffect(
    exoPlayer: ExoPlayer,
    currentProgram: RecordedProgram,
    vs: VideoPlayerState,
    backendType: String,
    qualitiesProgramId: Int?,
    isQualitiesLoaded: Boolean,
    availableQualities: List<StreamQuality>,
    qualityOptionsKey: String,
    qualityReady: Boolean,
    isRecordingChasePlayback: Boolean,
    currentSessionId: String,
    effectiveInitialPositionMs: Long,
    initialUrlRetryNonce: Int,
    recordedPlaybackToken: RecordedPlaybackToken?,
    currentPlaybackFence: RecordedPlaybackFence,
    networkAvailableRef: AtomicBoolean,
    recoveryCoordinator: RecordedPlaybackRecoveryCoordinator,
    switchFailureBudget: RecordedSwitchFailureBudget?,
    currentStreamUrlRef: AtomicReference<String?>,
    seekResolver: RecordedSeekResolver,
    videoPlayerViewModel: VideoPlayerViewModel,
    isFirstLoadProvider: () -> Boolean,
    onFirstLoadConsumed: () -> Unit,
    preparedPlaybackKeyProvider: () -> String?,
    onPreparedPlaybackKeyChanged: (String?) -> Unit,
    pendingPlayerResumePositionMsProvider: () -> Long?,
    onPendingPlayerResumePositionMsChanged: (Long?) -> Unit,
    playbackPositionMsProvider: () -> Long,
    getCurrentPositionMs: () -> Long,
    sourceRequestProvider: () -> PlaybackSourceRequest,
    onSourceRequestChanged: (PlaybackSourceRequest) -> Unit,
    onBufferingChanged: (Boolean) -> Unit,
    onWaitingChanged: (Boolean) -> Unit,
    onChasePlaylistRefreshed: (Long) -> Unit,
    onRetryInitialUrl: () -> Unit,
    onTerminalSwitchFailure: (RecordedPlaybackToken, RecordedSwitchTerminalFailure) -> Unit,
    buildVideoMediaItem: (String) -> MediaItem,
) {
    val latestFence by rememberUpdatedState(currentPlaybackFence)
    val latestGetCurrentPositionMs by rememberUpdatedState(getCurrentPositionMs)
    val latestBuildMediaItem by rememberUpdatedState(buildVideoMediaItem)
    val latestOnRetryInitialUrl by rememberUpdatedState(onRetryInitialUrl)
    val latestOnTerminalSwitchFailure by rememberUpdatedState(onTerminalSwitchFailure)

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
        if (preparedPlaybackKeyProvider() == playbackKey && exoPlayer.mediaItemCount > 0) {
            return@LaunchedEffect
        }

        if (
            recoveryCoordinator.shouldParkOnFailure(
                retry = RecordedNetworkRetry.ResolveInitialUrl,
                isNetworkAvailable = networkAvailableRef.get(),
                onWaitingChanged = onWaitingChanged,
            )
        ) {
            onBufferingChanged(true)
            return@LaunchedEffect
        }

        if (
            !canResolveRecordedPlaybackUrl(
                currentProgram,
                backendType,
                qualitiesProgramId,
                isQualitiesLoaded,
                availableQualities,
                vs.currentQuality,
            )
        ) {
            return@LaunchedEffect
        }

        onBufferingChanged(true)
        val currentSourceRequest = sourceRequestProvider()
        onSourceRequestChanged(
            PlaybackSourceRequest.Pending(
                (currentSourceRequest as? PlaybackSourceRequest.Failed)?.failure
                    ?: (currentSourceRequest as? PlaybackSourceRequest.Pending)?.previousFailure,
            ),
        )
        val isFirstLoad = isFirstLoadProvider()
        val resumePositionMs = resolveRecreatedPlayerStartPositionMs(
            explicitResumePositionMs = pendingPlayerResumePositionMsProvider(),
            isFirstLoad = isFirstLoad,
            retainedPlaybackPositionMs = playbackPositionMsProvider(),
        )
        val offsetPositionMs = when {
            resumePositionMs != null -> resumePositionMs
            isFirstLoad && effectiveInitialPositionMs > 0 -> effectiveInitialPositionMs
            else -> latestGetCurrentPositionMs()
        }
        vs.playbackOffsetMs = offsetPositionMs
        val offsetSec = offsetPositionMs / 1000.0

        val requestToken = recordedPlaybackToken
        val source = videoPlayerViewModel.resolvePlaybackSource(
            currentProgram.id,
            vs.currentQuality.value,
            currentSessionId,
            offsetSec,
            isRecordingChasePlayback,
        )

        if (!latestFence.accepts()) return@LaunchedEffect
        val url = source.url
        if (url.isNotBlank()) {
            onSourceRequestChanged(PlaybackSourceRequest.Ready)
            onWaitingChanged(false)
            currentStreamUrlRef.set(url)
            val mediaItem = latestBuildMediaItem(url)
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
            onFirstLoadConsumed()
            if (isRecordingChasePlayback) {
                onChasePlaylistRefreshed(System.currentTimeMillis())
            }
            exoPlayer.prepare()
            onPreparedPlaybackKeyChanged(playbackKey)
            exoPlayer.playWhenReady = true
            onPendingPlayerResumePositionMsChanged(null)
        } else {
            if (
                recoveryCoordinator.shouldParkOnFailure(
                    retry = RecordedNetworkRetry.ResolveInitialUrl,
                    isNetworkAvailable = networkAvailableRef.get(),
                    onWaitingChanged = onWaitingChanged,
                )
            ) {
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
                    if (latestFence.accepts()) latestOnRetryInitialUrl()
                }
                is RecordedSwitchFailureDecision.Terminal -> {
                    if (token != null && latestFence.accepts()) {
                        latestOnTerminalSwitchFailure(token, decision.failure)
                    }
                }
                null -> {
                    onBufferingChanged(false)
                    onSourceRequestChanged(
                        PlaybackSourceRequest.Failed(
                            source.failure
                                ?: com.beeregg2001.komorebi.common.userFacingFailure(null, "RECORDED_SOURCE"),
                        ),
                    )
                }
                else -> Unit
            }
        }
    }
}

@Composable
internal fun RecordedPlaybackPollingEffects(
    exoPlayer: ExoPlayer,
    currentProgram: RecordedProgram,
    isLiveStream: Boolean,
    isRecordingChasePlayback: Boolean,
    vs: VideoPlayerState,
    currentSessionId: String,
    recordedPlaybackToken: RecordedPlaybackToken?,
    currentPlaybackFence: RecordedPlaybackFence,
    trustedPlaybackEndDurationMs: Long,
    historyPlaybackDurationMs: Long,
    playbackDurationMsProvider: () -> Long,
    hasHandledPlaybackEndProvider: () -> Boolean,
    lastChasePlaylistRefreshAtProvider: () -> Long,
    onChasePlaylistRefreshed: (Long) -> Unit,
    currentStreamUrlRef: AtomicReference<String?>,
    videoPlayerViewModel: VideoPlayerViewModel,
    getCurrentPositionMs: () -> Long,
    getBufferedPositionMs: () -> Long,
    onPlaybackStateSampled: (positionMs: Long?, bufferedPositionMs: Long, durationMs: Long?) -> Unit,
    onBufferingChanged: (Boolean) -> Unit,
    onPlaybackEnded: () -> Unit,
    buildVideoMediaItem: (String) -> MediaItem,
) {
    val latestGetCurrentPositionMs by rememberUpdatedState(getCurrentPositionMs)
    val latestGetBufferedPositionMs by rememberUpdatedState(getBufferedPositionMs)
    val latestOnPlaybackStateSampled by rememberUpdatedState(onPlaybackStateSampled)
    val latestOnPlaybackEnded by rememberUpdatedState(onPlaybackEnded)
    val latestHasHandledPlaybackEnd by rememberUpdatedState(hasHandledPlaybackEndProvider)
    val latestHistoryDurationMs by rememberUpdatedState(historyPlaybackDurationMs)
    val latestFence by rememberUpdatedState(currentPlaybackFence)
    val latestBuildMediaItem by rememberUpdatedState(buildVideoMediaItem)
    val latestLastChaseRefreshAt by rememberUpdatedState(lastChasePlaylistRefreshAtProvider)
    val latestOnChaseRefreshed by rememberUpdatedState(onChasePlaylistRefreshed)
    val latestOnBufferingChanged by rememberUpdatedState(onBufferingChanged)
    val latestDurationProvider by rememberUpdatedState(playbackDurationMsProvider)

    // This state feeds playback recovery and persistence. Display-only progress is
    // sampled by PlayerControls while visible so it cannot recompose the whole player.
    val playbackStatePollIntervalMs = IDLE_PLAYBACK_STATE_POLL_MS
    LaunchedEffect(
        exoPlayer,
        currentProgram.id,
        isLiveStream,
        isRecordingChasePlayback,
        playbackStatePollIntervalMs,
    ) {
        while (isActive) {
            val sampledPosition = if (vs.pendingSeekPositionMs == null) latestGetCurrentPositionMs() else null
            val sampledBuffered = latestGetBufferedPositionMs()
            val rawDuration = exoPlayer.duration
            val sampledDuration = if (rawDuration != C.TIME_UNSET && rawDuration > 0L) {
                if (isLiveStream && !isRecordingChasePlayback) {
                    vs.playbackOffsetMs + rawDuration
                } else {
                    rawDuration
                }.coerceAtLeast(latestDurationProvider())
            } else {
                null
            }
            latestOnPlaybackStateSampled(sampledPosition, sampledBuffered, sampledDuration)
            delay(playbackStatePollIntervalMs)
        }
    }

    LaunchedEffect(currentProgram.id, trustedPlaybackEndDurationMs) {
        if (trustedPlaybackEndDurationMs <= PLAYBACK_END_FALLBACK_WINDOW_MS) {
            return@LaunchedEffect
        }
        while (isActive && !latestHasHandledPlaybackEnd()) {
            val remainingMs = trustedPlaybackEndDurationMs - latestGetCurrentPositionMs()
            if (remainingMs in 0..PLAYBACK_END_FALLBACK_WINDOW_MS) {
                delay(remainingMs + PLAYBACK_END_FALLBACK_GRACE_MS)
                if (
                    !latestHasHandledPlaybackEnd() &&
                    exoPlayer.playbackState == Player.STATE_READY &&
                    latestGetCurrentPositionMs() >= trustedPlaybackEndDurationMs - 1_500L
                ) {
                    latestOnPlaybackEnded()
                }
            }
            delay(500L)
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
            if (now - latestLastChaseRefreshAt() < CHASE_PLAYBACK_PLAYLIST_REFRESH_INTERVAL_MS) {
                continue
            }

            val currentPos = latestGetCurrentPositionMs()
            if (currentPos <= 0L) {
                latestOnChaseRefreshed(now)
                continue
            }
            val remainingBufferMs = (exoPlayer.bufferedPosition - exoPlayer.currentPosition).coerceAtLeast(0L)
            if (
                exoPlayer.playbackState != Player.STATE_BUFFERING &&
                remainingBufferMs > CHASE_PLAYBACK_REFRESH_BUFFER_THRESHOLD_MS
            ) {
                continue
            }

            latestOnChaseRefreshed(now)
            val newUrl = videoPlayerViewModel.resolveStreamUrl(
                currentProgram.id,
                vs.currentQuality.value,
                currentSessionId,
                currentPos / 1000.0,
                isRecordingChasePlayback,
            )
            if (!latestFence.accepts()) return@LaunchedEffect
            if (newUrl.isNotEmpty()) {
                Log.i(
                    TAG,
                    "Refreshing chase playback playlist. [video=${currentProgram.id}, position_ms=$currentPos]",
                )
                latestOnBufferingChanged(true)
                currentStreamUrlRef.set(newUrl)
                exoPlayer.setMediaItem(latestBuildMediaItem(newUrl))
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
            val positionMs = vs.pendingSeekPositionMs ?: latestGetCurrentPositionMs()
            if (positionMs < 5_000L) continue
            if (
                lastCheckpointPositionMs >= 0L &&
                kotlin.math.abs(positionMs - lastCheckpointPositionMs) < 5_000L
            ) {
                continue
            }
            videoPlayerViewModel.updateWatchHistory(
                currentProgram,
                positionMs / 1000.0,
                latestHistoryDurationMs / 1000.0,
            )
            lastCheckpointPositionMs = positionMs
        }
    }
}

@Composable
internal fun RecordedStreamMaintenanceEffect(
    currentProgram: RecordedProgram,
    vs: VideoPlayerState,
    currentSessionId: String,
    isNetworkAvailable: Boolean,
    isWaitingForNetworkRecovery: Boolean,
    isDeviceInteractive: Boolean,
    currentStreamUrlRef: AtomicReference<String?>,
    videoPlayerViewModel: VideoPlayerViewModel,
) {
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
                currentSessionId,
            ) { currentStreamUrlRef.get() }
        }
        onDispose { videoPlayerViewModel.stopStreamMaintenance() }
    }
}

@Composable
internal fun RecordedOverlayAndFocusEffects(
    useTvFocus: Boolean,
    context: Context,
    exoPlayer: ExoPlayer,
    vs: VideoPlayerState,
    ui: RecordedPlayerUiState,
    recordedPlaybackToken: RecordedPlaybackToken?,
    recordedPlaybackFence: RecordedPlaybackFence,
    currentProgramId: Int,
    recentRecordingsQuickKey: String,
    isModern: Boolean,
    isPiPMode: Boolean,
    showControls: Boolean,
    isSubMenuOpen: Boolean,
    isSceneSearchOpen: Boolean,
    isSubOverlayOpen: Boolean,
    showSourceFeedback: Boolean,
    sourceRequest: PlaybackSourceRequest,
    isSeekingPreviewVisible: Boolean,
    cmSkipMode: CmSkipMode,
    chapters: List<ChapterInfo>,
    isActuallyPlaying: Boolean,
    deferredSeekTargetMs: Long?,
    manuallySelectedCmProvider: () -> ChapterInfo?,
    onManuallySelectedCmChanged: (ChapterInfo?) -> Unit,
    autoCmSkipCooldownUntilMsProvider: () -> Long,
    onAutoCmSkipCooldownUntilMsChanged: (Long) -> Unit,
    getCurrentPositionMs: () -> Long,
    onAutoCmSeek: (Long) -> Unit,
    onShowToast: (String) -> Unit,
    isDataBroadcastingAvailable: Boolean,
    isDataBroadcastingActive: Boolean,
    isDataBroadcastingBlank: Boolean,
    isDataBroadcastingMode: Boolean,
    dataBroadcastingInput: DataBroadcastingInputState,
    dataBroadcastingVirtualRemoteMode: DataBroadcastingVirtualRemoteMode,
    closeDataBroadcasting: () -> Unit,
    isStandbyPausedOsdPending: Boolean,
    onStandbyPausedOsdPendingChanged: (Boolean) -> Unit,
    onClearOpenQuickVideosOnSubMenuOpen: () -> Unit,
    refreshQuickMenuVideos: () -> Unit,
    videoPlayerViewModel: VideoPlayerViewModel,
    nextSeriesProgram: RecordedProgram?,
    onNextEpisodeProgramForEndChanged: (RecordedProgram?) -> Unit,
    showNextEpisodeCountdown: Boolean,
    nextEpisodeCountdownRemainingMs: Long,
    hasAutoStartedNextEpisode: Boolean,
    isNextEpisodeCountdownCancelled: Boolean,
    onTriggerNextEpisode: (RecordedProgram) -> Unit,
) {
    val latestAutoCmSeek by rememberUpdatedState(onAutoCmSeek)
    val latestAutoCmToast by rememberUpdatedState(onShowToast)
    val latestGetCurrentPositionMs by rememberUpdatedState(getCurrentPositionMs)
    val latestManuallySelectedCm by rememberUpdatedState(manuallySelectedCmProvider)
    val latestOnManuallySelectedCmChanged by rememberUpdatedState(onManuallySelectedCmChanged)
    val latestAutoCmCooldown by rememberUpdatedState(autoCmSkipCooldownUntilMsProvider)
    val latestOnAutoCmCooldownChanged by rememberUpdatedState(onAutoCmSkipCooldownUntilMsChanged)
    val latestCloseDataBroadcasting by rememberUpdatedState(closeDataBroadcasting)
    val latestRefreshQuickMenuVideos by rememberUpdatedState(refreshQuickMenuVideos)
    val latestOnTriggerNextEpisode by rememberUpdatedState(onTriggerNextEpisode)
    val latestSourceRequest by rememberUpdatedState(sourceRequest)
    val latestIsSubOverlayOpen by rememberUpdatedState(isSubOverlayOpen)
    val latestIsPiPMode by rememberUpdatedState(isPiPMode)
    val latestIsModern by rememberUpdatedState(isModern)

    LaunchedEffect(isSubMenuOpen, currentProgramId) {
        if (!isSubMenuOpen) onClearOpenQuickVideosOnSubMenuOpen()
    }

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
        deferredSeekTargetMs,
    ) {
        if (
            !shouldRunAutoCmSkipPolling(cmSkipMode, chapters, isActuallyPlaying) ||
            showControls || isSeekingPreviewVisible || vs.directionalSeek.isHolding ||
            vs.pendingSeekPositionMs != null || deferredSeekTargetMs != null
        ) {
            return@LaunchedEffect
        }
        while (isActive && exoPlayer.isPlaying) {
            val cooldownRemainingMs = latestAutoCmCooldown() - SystemClock.elapsedRealtime()
            if (cooldownRemainingMs > 0L) delay(cooldownRemainingMs)
            if (!exoPlayer.isPlaying) return@LaunchedEffect
            val positionMs = latestGetCurrentPositionMs()
            val selectedCm = latestManuallySelectedCm()
            if (selectedCm != null && positionMs !in selectedCm.startTimeMs until selectedCm.endTimeMs) {
                latestOnManuallySelectedCmChanged(null)
            }
            val targetMs = if (latestManuallySelectedCm() == null) autoCmSkipTargetMs(positionMs, chapters) else null
            if (targetMs != null) {
                latestAutoCmSeek(targetMs)
                latestOnManuallySelectedCmChanged(null)
                latestAutoCmToast(context.getString(R.string.video_cm_skipped))
                latestOnAutoCmCooldownChanged(SystemClock.elapsedRealtime() + 3_500L)
            } else {
                delay(500)
            }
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
            delay(2000)
            vs.indicatorState = null
        }
    }

    LaunchedEffect(
        isDataBroadcastingAvailable,
        isDataBroadcastingActive,
        isDataBroadcastingBlank,
        isPiPMode,
    ) {
        if ((!isDataBroadcastingAvailable || isPiPMode) && isDataBroadcastingMode) {
            latestCloseDataBroadcasting()
        } else if (!isDataBroadcastingActive || isDataBroadcastingBlank) {
            dataBroadcastingInput.reset()
        } else {
            dataBroadcastingInput.onDataBroadcastingActivated(dataBroadcastingVirtualRemoteMode)
        }
    }

    LaunchedEffect(
        isDataBroadcastingActive,
        dataBroadcastingInput.isVirtualRemoteVisible,
        dataBroadcastingInput.virtualRemoteInteractionSequence,
        dataBroadcastingVirtualRemoteMode,
    ) {
        if (
            isDataBroadcastingActive &&
            dataBroadcastingInput.isVirtualRemoteVisible &&
            dataBroadcastingVirtualRemoteMode != DataBroadcastingVirtualRemoteMode.ALWAYS
        ) {
            delay(10_000L)
            dataBroadcastingInput.closeVirtualRemote()
        }
    }

    LaunchedEffect(showControls) {
        if (!showControls) onStandbyPausedOsdPendingChanged(false)
    }

    LaunchedEffect(vs.lastInteractionTime) {
        if (isStandbyPausedOsdPending && vs.lastInteractionTime > 0L) {
            onStandbyPausedOsdPendingChanged(false)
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
        if (!useTvFocus || latestIsPiPMode) return@LaunchedEffect
        val isImmediateModernControlsFocus =
            latestSourceRequest == PlaybackSourceRequest.Ready &&
                !isSubMenuOpen &&
                showControls &&
                latestIsModern &&
                !latestIsSubOverlayOpen
        if (isImmediateModernControlsFocus) {
            withFrameNanos { }
        } else {
            delay(150)
        }
        if (latestSourceRequest != PlaybackSourceRequest.Ready) {
            // The retry surface owns focus until it disappears. Re-entering modern
            // controls must restore focus even if they were already visible before it.
            ui.wasControlsVisible = false
            return@LaunchedEffect
        }

        if (isSubMenuOpen) {
            ui.subMenuFocusRequester.safeRequestFocus(TAG)
        } else if (showControls && latestIsModern && !latestIsSubOverlayOpen && vs.crop.mode == PlayerCropMode.HIDDEN) {
            if (!ui.wasControlsVisible) {
                ui.playerControlsFocusRequester.safeRequestFocus(TAG)
            }
        } else if (!latestIsSubOverlayOpen && vs.crop.mode == PlayerCropMode.HIDDEN) {
            ui.mainFocusRequester.safeRequestFocus(TAG)
        }

        ui.wasControlsVisible = showControls
    }

    LaunchedEffect(nextSeriesProgram?.id) {
        onNextEpisodeProgramForEndChanged(nextSeriesProgram)
    }

    LaunchedEffect(currentProgramId, recentRecordingsQuickKey, showControls, isSubOverlayOpen) {
        if (showControls || isSubOverlayOpen) {
            videoPlayerViewModel.cancelQuickVideoRefresh()
            return@LaunchedEffect
        }
        delay(QUICK_MENU_REFRESH_DEBOUNCE_MS)
        if (showControls || isSubOverlayOpen) {
            return@LaunchedEffect
        }
        latestRefreshQuickMenuVideos()
    }

    // サブオーバーレイ（クイックメニュー・シーン検索等）を開いている間は自動再生しない。
    // 閉じた時に再評価するため isSubOverlayOpen をキーに含める。
    LaunchedEffect(
        showNextEpisodeCountdown,
        nextEpisodeCountdownRemainingMs,
        nextSeriesProgram?.id,
        isSubOverlayOpen,
    ) {
        val nextEpisode = nextSeriesProgram
        if (
            showNextEpisodeCountdown &&
            !isSubOverlayOpen &&
            nextEpisodeCountdownRemainingMs <= 500L &&
            !hasAutoStartedNextEpisode &&
            !isNextEpisodeCountdownCancelled
        ) {
            nextEpisode?.let { latestOnTriggerNextEpisode(it) }
        }
    }
}
