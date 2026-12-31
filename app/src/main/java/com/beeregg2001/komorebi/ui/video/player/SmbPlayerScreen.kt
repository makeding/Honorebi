@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beeregg2001.komorebi.ui.video.player

import moe.huggy.honorebi.media.session.PlaybackSessionController
import com.beeregg2001.komorebi.media.session.PlayerErrorRecovery

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.rememberScrollState
import com.beeregg2001.komorebi.ui.player.PlaybackLoadingNotice
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.tv.material3.Button
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.ui.SubtitleView
import com.beeregg2001.komorebi.common.UserFacingFailure
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.remote.HonomiRemoteSubtitleLanguage
import com.beeregg2001.komorebi.media.RemotePlaybackCapabilities
import com.beeregg2001.komorebi.media.SystemMediaSession
import com.beeregg2001.komorebi.ui.player.PlaybackSourceFeedback
import com.beeregg2001.komorebi.ui.player.PlaybackSourceRequest
import com.beeregg2001.komorebi.ui.player.PlayerControlsAutoHideEffect
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.ui.player.PlayerDirectionalSeekCancelEffect
import com.beeregg2001.komorebi.ui.player.PlayerPlaybackSpeedEffect
import com.beeregg2001.komorebi.ui.player.PlayerScreenOffVideoTrackEffect
import com.beeregg2001.komorebi.ui.player.PlayerSurface
import com.beeregg2001.komorebi.ui.player.PlaybackMediaInfo
import com.beeregg2001.komorebi.ui.player.PlaybackUiCapabilities
import com.beeregg2001.komorebi.ui.player.rememberPlayerScreenOffState
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.ui.player.PlayerProgramPanel
import com.beeregg2001.komorebi.ui.player.PlayerProgramPresentation
import com.beeregg2001.komorebi.ui.player.PlayerShellSubtitleLayer
import com.beeregg2001.komorebi.ui.player.PlayerSubtitleMode
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionLanguage
import com.beeregg2001.komorebi.ui.subtitle.NativeCaptionOverlay
import com.beeregg2001.komorebi.ui.subtitle.UpdateRecordedCaptionState
import com.beeregg2001.komorebi.ui.subtitle.rememberRecordedCaptionState
import com.beeregg2001.komorebi.data.smb.SmbDirectoryReader
import com.beeregg2001.komorebi.ui.video.smb.SmbEpisodeResolver
import com.beeregg2001.komorebi.data.smb.SmbItem
import com.beeregg2001.komorebi.ui.video.smb.SmbPlaybackMetadata
import com.beeregg2001.komorebi.ui.video.smb.SmbThumbnailCapturer
import com.beeregg2001.komorebi.data.smb.SmbTitleFormatter
import com.beeregg2001.komorebi.data.smb.SmbTitleMode
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleLoader
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleOverlay
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitlePanel
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitlePickerDialog
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleShiftHud
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSourceType
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleTrack
import com.beeregg2001.komorebi.ui.video.smb.subtitle.formatSubtitleShift
import com.beeregg2001.komorebi.ui.video.player.policy.NEXT_EPISODE_COUNTDOWN_WINDOW_MS
import com.beeregg2001.komorebi.ui.video.player.policy.SmbPlaybackRecoveryDecision
import com.beeregg2001.komorebi.ui.video.player.policy.SmbPlaybackRecoveryPolicy
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel

/** Local-file playback deliberately has no RecordedProgram, provider URL, EPG or watch-history path. */
@Composable
internal fun SmbPlayerScreen(
    controller: PlaybackSessionController,
    item: SmbItem,
    metadata: SmbPlaybackMetadata,
    initialPositionMs: Long,
    showControls: Boolean,
    onShowControlsChange: (Boolean) -> Unit,
    isSubMenuOpen: Boolean,
    onSubMenuToggle: (Boolean) -> Unit,
    onBackPressed: () -> Unit,
    onShowToast: (String) -> Unit,
    isPiPMode: Boolean,
    onPiPRequested: () -> Unit,
    settingsViewModel: SettingsViewModel,
    saveHistory: Boolean = true,
) {
    var activeItem by remember(item.path) { mutableStateOf(item) }
    var activeInitialPositionMs by remember(item.path) { mutableLongStateOf(initialPositionMs) }
    val activeMetadata = remember(activeItem, metadata, item.path) {
        if (activeItem.path == item.path) metadata else SmbPlaybackMetadata.from(activeItem)
    }
    key(activeItem.path) {
        SmbPlayerContent(
            controller = controller,
            item = activeItem,
            metadata = activeMetadata,
            initialPositionMs = activeInitialPositionMs,
            showControls = showControls,
            onShowControlsChange = onShowControlsChange,
            isSubMenuOpen = isSubMenuOpen,
            onSubMenuToggle = onSubMenuToggle,
            onBackPressed = onBackPressed,
            onShowToast = onShowToast,
            isPiPMode = isPiPMode,
            onPiPRequested = onPiPRequested,
            settingsViewModel = settingsViewModel,
            saveHistory = saveHistory,
            onPlayNextEpisode = { nextItem ->
                activeItem = nextItem
                activeInitialPositionMs = 0L
            },
        )
    }
}

@Composable
private fun SmbPlayerContent(
    controller: PlaybackSessionController,
    item: SmbItem,
    metadata: SmbPlaybackMetadata,
    initialPositionMs: Long,
    showControls: Boolean,
    onShowControlsChange: (Boolean) -> Unit,
    isSubMenuOpen: Boolean,
    onSubMenuToggle: (Boolean) -> Unit,
    onBackPressed: () -> Unit,
    onShowToast: (String) -> Unit,
    isPiPMode: Boolean,
    onPiPRequested: () -> Unit,
    settingsViewModel: SettingsViewModel,
    saveHistory: Boolean = true,
    onPlayNextEpisode: (SmbItem) -> Unit,
) {
    val mobile = moe.huggy.honorebi.ui.mobile.LocalMobilePlayer.current
    val state = rememberVideoPlayerState()
    var isScreenOff by rememberPlayerScreenOffState(isPiPMode)
    val fence = remember(metadata.stableId) {
        RecordedPlaybackFence(token = null, isCurrent = { true }, identity = metadata.stableId)
    }
    var buffering by remember { mutableStateOf(true) }
    var positionMs by remember(metadata.stableId) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var durationMs by remember(metadata.stableId) { mutableLongStateOf(0L) }
    val captions = rememberRecordedCaptionState(metadata.stableId)
    var subtitleLanguages by remember(metadata.stableId) { mutableStateOf(emptyList<NativeCaptionLanguage>()) }
    var subtitleLanguageId by remember(metadata.stableId) { mutableLongStateOf(1L) }
    var isProgramInfoOpen by remember(metadata.stableId) { mutableStateOf(false) }
    var isModernSettingsOpen by remember(metadata.stableId) { mutableStateOf(false) }
    var isSubtitlePanelOpen by remember(metadata.stableId) { mutableStateOf(false) }
    var isSubtitlePickerOpen by remember(metadata.stableId) { mutableStateOf(false) }
    var isSubtitleShiftHudOpen by remember(metadata.stableId) { mutableStateOf(false) }
    var embeddedSmbSubtitles by remember(metadata.stableId) { mutableStateOf(emptyList<SmbSubtitleTrack>()) }
    var externalSmbSubtitles by remember(metadata.stableId) { mutableStateOf(emptyList<SmbSubtitleTrack>()) }
    var selectedSmbSubtitleId by remember(metadata.stableId) { mutableStateOf<String?>(null) }
    var smbSubtitleShiftMs by remember(metadata.stableId) { mutableLongStateOf(0L) }
    var embeddedCues by remember(metadata.stableId) { mutableStateOf(emptyList<Cue>()) }
    var liveSubtitlePositionMs by remember(metadata.stableId) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    val allSmbSubtitleTracks = remember(embeddedSmbSubtitles, externalSmbSubtitles) {
        embeddedSmbSubtitles + externalSmbSubtitles
    }
    val activeSmbSubtitleTrack = remember(allSmbSubtitleTracks, selectedSmbSubtitleId, state.isSubtitleEnabled) {
        if (state.isSubtitleEnabled) allSmbSubtitleTracks.firstOrNull { it.id == selectedSmbSubtitleId } else null
    }
    val isEmbeddedSelected = activeSmbSubtitleTrack?.sourceType == SmbSubtitleSourceType.EMBEDDED
    val smbSubtitleSummary = remember(state.isSubtitleEnabled, activeSmbSubtitleTrack, allSmbSubtitleTracks, smbSubtitleShiftMs) {
        if (!state.isSubtitleEnabled || activeSmbSubtitleTrack == null) {
            "OFF"
        } else {
            val idx = allSmbSubtitleTracks.indexOf(activeSmbSubtitleTrack) + 1
            val shiftSuffix = if (
                smbSubtitleShiftMs != 0L &&
                activeSmbSubtitleTrack.sourceType != SmbSubtitleSourceType.EMBEDDED
            ) {
                " (${formatSubtitleShift(smbSubtitleShiftMs)})"
            } else {
                ""
            }
            "Sub $idx$shiftSuffix"
        }
    }
    val anySubtitleOverlayOpen = isSubtitlePanelOpen || isSubtitlePickerOpen || isSubtitleShiftHudOpen
    val isSubOverlayOpen = isSubMenuOpen || isModernSettingsOpen || isProgramInfoOpen || anySubtitleOverlayOpen
    var nextEpisodeItem by remember(metadata.stableId) { mutableStateOf<SmbItem?>(null) }
    var smbQuickSwitchSections by remember(metadata.stableId) { mutableStateOf<List<QuickSwitchSection>>(emptyList()) }
    var hasAutoStartedNextEpisode by remember(metadata.stableId) { mutableStateOf(false) }
    var isNextEpisodeCountdownCancelled by remember(metadata.stableId) { mutableStateOf(false) }
    var livePlaybackPositionMs by remember(metadata.stableId) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    val smbServers by settingsViewModel.smbServerList.collectAsStateWithLifecycle()
    val isHistoryDisabled = remember(item.path) { settingsViewModel.isSmbHistoryDisabled(item.path) }
    val shouldSaveHistory = saveHistory && !isHistoryDisabled
    val rootView = androidx.compose.ui.platform.LocalView.current
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var capturedThumbPath by remember(metadata.stableId, shouldSaveHistory) {
        mutableStateOf(
            if (!shouldSaveHistory) {
                null
            } else {
                SmbThumbnailCapturer.validCachedFileFor(appContext, item.path)?.absolutePath
                    ?: item.thumbnailUrl?.takeIf { java.io.File(it).exists() }
            },
        )
    }
    var sourceRequest by remember(metadata.stableId) {
        mutableStateOf<PlaybackSourceRequest>(PlaybackSourceRequest.Pending())
    }
    val recoveryPolicy = remember(metadata.stableId) { SmbPlaybackRecoveryPolicy() }
    val timeFormat by settingsViewModel.timeFormat.collectAsStateWithLifecycle()
    val playerClockMode by settingsViewModel.playerClockMode.collectAsStateWithLifecycle()
    val playerUiMode by settingsViewModel.playerUiMode.collectAsStateWithLifecycle()
    val videoPlaybackSpeedStr by settingsViewModel.videoPlaybackSpeed.collectAsStateWithLifecycle()
    val smbSubtitleEnabledStr by settingsViewModel.smbSubtitleEnabled.collectAsStateWithLifecycle()
    val smbSubtitleStyleStr by settingsViewModel.smbSubtitleStyle.collectAsStateWithLifecycle()
    val smbSubtitleSizeStr by settingsViewModel.smbSubtitleSize.collectAsStateWithLifecycle()
    val smbSubtitleStyle = remember(smbSubtitleStyleStr) {
        com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle.fromKey(smbSubtitleStyleStr)
    }
    val smbSubtitleSize = remember(smbSubtitleSizeStr) {
        com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSize.fromKey(smbSubtitleSizeStr)
    }
    val smbTitleModeStr by settingsViewModel.smbTitleMode.collectAsStateWithLifecycle()
    val displayMetadata = remember(metadata, item.name, smbTitleModeStr) {
        metadata.copy(title = SmbTitleFormatter.formatTitle(item.name, SmbTitleMode.fromKey(smbTitleModeStr), item.path))
    }
    val nextEpisodeTitle = remember(nextEpisodeItem, smbTitleModeStr) {
        nextEpisodeItem?.let { SmbTitleFormatter.formatTitle(it.name, SmbTitleMode.fromKey(smbTitleModeStr), it.path) }
    }
    val isModern = playerUiMode == "MODERN"
    var subtitleAvoidanceObstacles by remember { mutableStateOf(emptyList<Rect>()) }
    val subtitleAvoidanceProgress by animateFloatAsState(
        targetValue = if (
            showControls && !isSubtitleShiftHudOpen &&
                sourceRequest == PlaybackSourceRequest.Ready &&
                !state.crop.isEnabled && subtitleAvoidanceObstacles.isNotEmpty()
        ) 1f else 0f,
        label = "smbControlsSubtitleAvoidance",
    )
    val mainFocusRequester = remember { FocusRequester() }
    val subMenuFocusRequester = remember { FocusRequester() }
    val controlsFocusRequester = remember { FocusRequester() }
    val programInfoCloseFocusRequester = remember { FocusRequester() }
    val nextEpisodeCountdownStartMs = remember(durationMs) {
        (durationMs - NEXT_EPISODE_COUNTDOWN_WINDOW_MS).coerceAtLeast(0L)
    }
    val nextEpisodeCountdownEndMs = durationMs.coerceAtLeast(nextEpisodeCountdownStartMs)
    val nextEpisodeCountdownRemainingMs =
        (nextEpisodeCountdownEndMs - livePlaybackPositionMs).coerceAtLeast(0L)
    val showNextEpisodeCountdown =
        nextEpisodeItem != null &&
            !isPiPMode &&
            !hasAutoStartedNextEpisode &&
            !isNextEpisodeCountdownCancelled &&
            !state.directionalSeek.isHolding &&
            sourceRequest == PlaybackSourceRequest.Ready &&
            durationMs > NEXT_EPISODE_COUNTDOWN_WINDOW_MS &&
            livePlaybackPositionMs >= nextEpisodeCountdownStartMs
    val nextEpisodeCountdownProgress = recordedCountdownProgress(
        nextEpisodeCountdownStartMs,
        nextEpisodeCountdownEndMs,
        nextEpisodeCountdownRemainingMs,
    )
    LaunchedEffect(
        showControls,
        isSubMenuOpen,
        isModernSettingsOpen,
        isProgramInfoOpen,
        anySubtitleOverlayOpen,
        showNextEpisodeCountdown,
        sourceRequest,
        state.crop.mode,
        isPiPMode,
    ) {
        if (mobile != null || isPiPMode || state.crop.mode != PlayerCropMode.HIDDEN || anySubtitleOverlayOpen || showNextEpisodeCountdown) return@LaunchedEffect
        withFrameNanos { }
        when {
            isProgramInfoOpen -> programInfoCloseFocusRequester.safeRequestFocusWithRetry(
                tag = "SmbPlayerScreen",
                isCurrent = { isProgramInfoOpen && !isPiPMode },
            )
            isSubMenuOpen -> subMenuFocusRequester.safeRequestFocusWithRetry(
                tag = "SmbPlayerScreen",
                isCurrent = { isSubMenuOpen && !isPiPMode },
            )
            !isModernSettingsOpen && sourceRequest == PlaybackSourceRequest.Ready && showControls -> {
                controlsFocusRequester.safeRequestFocusWithRetry(
                    tag = "SmbPlayerScreen",
                    isCurrent = {
                        !isModernSettingsOpen && !isSubMenuOpen && !isProgramInfoOpen && !anySubtitleOverlayOpen &&
                            !showNextEpisodeCountdown &&
                            sourceRequest == PlaybackSourceRequest.Ready && showControls &&
                            state.crop.mode == PlayerCropMode.HIDDEN
                    },
                )
            }
            !isModernSettingsOpen && sourceRequest !is PlaybackSourceRequest.Failed -> {
                mainFocusRequester.safeRequestFocusWithRetry(
                    tag = "SmbPlayerScreen",
                    isCurrent = {
                        !isModernSettingsOpen && !isSubMenuOpen && !isProgramInfoOpen && !anySubtitleOverlayOpen &&
                            !showNextEpisodeCountdown &&
                            sourceRequest !is PlaybackSourceRequest.Failed &&
                            (!showControls || sourceRequest != PlaybackSourceRequest.Ready) &&
                            state.crop.mode == PlayerCropMode.HIDDEN
                    },
                )
            }
        }
    }
    val assController = remember(item.path) { com.beeregg2001.komorebi.ui.subtitle.AssTrackController(appContext) }
    val assActive by assController.active.collectAsStateWithLifecycle()
    val player = rememberManagedExoPlayer(
        controller = controller,
        program = null,
        recordedPlaybackFence = fence,
        isLiveStream = false,
        vs = state,
        scope = androidx.compose.runtime.rememberCoroutineScope(),
        onSubtitleCue = { cue -> captions.timeline.offer(captions.timeline.generation, cue) },
        subtitleLanguageId = subtitleLanguageId.toInt(),
        subtitleResetSerial = captions.resetSerial,
        onSubtitleLanguagesChanged = { subtitleLanguages = it },
        onVideoSizeChanged = { _, _, _ -> },
        onBufferingChanged = { isBuffering ->
            buffering = isBuffering
        },
        onDurationChanged = {
            durationMs = it.coerceAtLeast(0L)
            if (sourceRequest !is PlaybackSourceRequest.Failed) {
                sourceRequest = PlaybackSourceRequest.Ready
                recoveryPolicy.onReady()
            }
        },
        onPlaybackEnded = {
            val nextEpisode = nextEpisodeItem
            if (nextEpisode != null && !hasAutoStartedNextEpisode && !isNextEpisodeCountdownCancelled) {
                hasAutoStartedNextEpisode = true
                onShowControlsChange(false)
                onPlayNextEpisode(nextEpisode)
            } else {
                onShowControlsChange(true)
            }
        },
        onPlayerErrorRecovery = { failedPlayer, error ->
            positionMs = currentPositionMs(failedPlayer, positionMs)
            val failure = smbPlaybackFailure(appContext, error)
            when (recoveryPolicy.onPlayerError()) {
                SmbPlaybackRecoveryDecision.Reprepare -> {
                    sourceRequest = PlaybackSourceRequest.Pending(failure)
                    PlayerErrorRecovery.Reprepare
                }
                SmbPlaybackRecoveryDecision.ShowFailure -> {
                    buffering = false
                    sourceRequest = PlaybackSourceRequest.Failed(failure)
                    isProgramInfoOpen = false
                    isModernSettingsOpen = false
                    onSubMenuToggle(false)
                    onShowControlsChange(true)
                    PlayerErrorRecovery.Handled
                }
            }
        },
        onStopOrDispose = { stoppedPlayer ->
            val currentPos = if (
                stoppedPlayer.playbackState == Player.STATE_READY ||
                stoppedPlayer.playbackState == Player.STATE_ENDED ||
                sourceRequest == PlaybackSourceRequest.Ready
            ) {
                currentPositionMs(stoppedPlayer, positionMs)
            } else {
                positionMs
            }
            positionMs = currentPos
            if (shouldSaveHistory) {
                settingsViewModel.saveSmbWatchProgress(item, currentPos, durationMs, capturedThumbPath)
            }
        },
        onPausedAfterStandby = { onShowControlsChange(true) },
        settingsViewModel = settingsViewModel,
        assController = assController,
    )
    DisposableEffect(assController) { onDispose { assController.close() } }
    com.beeregg2001.komorebi.ui.screensaver.TrackPlayerIdle(player, metadata.title, metadata.location)

    LaunchedEffect(player, metadata.stableId, initialPositionMs) {
        sourceRequest = PlaybackSourceRequest.Pending()
        player.setMediaItem(
            MediaItem.Builder()
                .setUri(item.path)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(metadata.title).build())
                .build(),
            initialPositionMs.coerceAtLeast(0L),
        )
        player.prepare()
        player.playWhenReady = true
    }
    PlayerPlaybackSpeedEffect(
        player = player,
        savedSpeedStr = videoPlaybackSpeedStr,
        playbackSpeeds = PLAYBACK_SPEEDS,
        onSpeedApplied = { state.currentSpeed = it },
    )
    LaunchedEffect(smbSubtitleEnabledStr) {
        state.isSubtitleEnabled = smbSubtitleEnabledStr == "ON"
    }
    LaunchedEffect(player, state.isPlayerPlaying, metadata.stableId, shouldSaveHistory) {
        if (!shouldSaveHistory) return@LaunchedEffect
        if (!state.isPlayerPlaying) {
            val pos = currentPositionMs(player, positionMs)
            if (pos > 0L) {
                settingsViewModel.saveSmbWatchProgress(item, pos, durationMs, capturedThumbPath)
            }
            return@LaunchedEffect
        }
        while (true) {
            val pos = currentPositionMs(player, positionMs)
            settingsViewModel.saveSmbWatchProgress(item, pos, durationMs, capturedThumbPath)
            kotlinx.coroutines.delay(10_000L)
        }
    }
    LaunchedEffect(sourceRequest, state.isPlayerPlaying, metadata.stableId, shouldSaveHistory) {
        if (!shouldSaveHistory || sourceRequest != PlaybackSourceRequest.Ready || !state.isPlayerPlaying || capturedThumbPath != null) {
            return@LaunchedEffect
        }
        repeat(3) { attempt ->
            kotlinx.coroutines.delay(if (attempt == 0) 2_500L else 8_000L)
            val thumb = SmbThumbnailCapturer.captureFromView(appContext, rootView, item.path)
            if (thumb != null) {
                capturedThumbPath = thumb
                settingsViewModel.updateSmbThumbnail(item.path, thumb)
                return@LaunchedEffect
            }
        }
    }
    LaunchedEffect(item.path, smbServers, smbTitleModeStr) {
        val parentDir = item.path.substringBeforeLast('/', "")
        val reader = SmbDirectoryReader()
        val folderItems = if (parentDir.isNotEmpty() && smbServers.isNotEmpty()) {
            runCatching {
                reader.read("$parentDir/", smbServers)
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        nextEpisodeItem = SmbEpisodeResolver.findNextEpisode(item, folderItems)

        val titleMode = SmbTitleMode.fromKey(smbTitleModeStr)
        val currentFolderName = parentDir.substringAfterLast('/')
        val currentSeasonNum = SmbEpisodeResolver.seasonNumberFromFolderName(currentFolderName)
        val grandParentDir = parentDir.substringBeforeLast('/', "")

        val builtSections = if (currentSeasonNum != null && grandParentDir.isNotEmpty() && smbServers.isNotEmpty()) {
            val siblingDirs = runCatching {
                reader.read("$grandParentDir/", smbServers)
            }.getOrDefault(emptyList())
                .filter { it.isDirectory }
                .mapNotNull { dir ->
                    val sNum = SmbEpisodeResolver.seasonNumberFromFolderName(dir.name)
                    if (sNum != null) sNum to dir else null
                }
                .sortedWith(compareBy({ it.first }, { it.second.name }))

            if (siblingDirs.size > 1) {
                siblingDirs.mapNotNull { (sNum, dir) ->
                    val dirItems = if (dir.path.trimEnd('/') == parentDir.trimEnd('/')) {
                        folderItems
                    } else {
                        runCatching {
                            reader.read("${dir.path.trimEnd('/')}/", smbServers)
                        }.getOrDefault(emptyList())
                    }
                    val sortedVideos = SmbEpisodeResolver.sortByEpisode(
                        dirItems.filter(SmbEpisodeResolver::isVideoFile),
                        ascending = true,
                    )
                    if (sortedVideos.isEmpty()) {
                        null
                    } else {
                        QuickSwitchSection(
                            title = dir.name.ifBlank { "S$sNum" },
                            items = sortedVideos.map { video ->
                                QuickSwitchEpisodeItem(
                                    id = video.path,
                                    title = SmbTitleFormatter.formatTitle(video.name, titleMode, video.path),
                                    subtitle = if (video.path == item.path) appContext.getString(R.string.smb_player_now_playing) else "",
                                    isCurrent = video.path == item.path,
                                    onSelect = {
                                        if (video.path != item.path) {
                                            onShowControlsChange(false)
                                            onPlayNextEpisode(video)
                                        }
                                    },
                                )
                            },
                        )
                    }
                }
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        smbQuickSwitchSections = if (builtSections.isNotEmpty()) {
            builtSections
        } else {
            val sortedVideos = SmbEpisodeResolver.sortByEpisode(
                folderItems.filter(SmbEpisodeResolver::isVideoFile),
                ascending = true,
            )
            if (sortedVideos.size > 1) {
                listOf(
                    QuickSwitchSection(
                        title = currentFolderName.ifBlank { appContext.getString(R.string.smb_player_folder) },
                        items = sortedVideos.map { video ->
                            QuickSwitchEpisodeItem(
                                id = video.path,
                                title = SmbTitleFormatter.formatTitle(video.name, titleMode, video.path),
                                subtitle = if (video.path == item.path) appContext.getString(R.string.smb_player_now_playing) else "",
                                isCurrent = video.path == item.path,
                                onSelect = {
                                    if (video.path != item.path) {
                                        onShowControlsChange(false)
                                        onPlayNextEpisode(video)
                                    }
                                },
                            )
                        },
                    ),
                )
            } else {
                emptyList()
            }
        }
    }
    LaunchedEffect(
        player,
        sourceRequest,
        durationMs,
        nextEpisodeItem?.path,
        state.isPlayerPlaying,
        hasAutoStartedNextEpisode,
        isNextEpisodeCountdownCancelled,
    ) {
        livePlaybackPositionMs = currentPositionMs(player, positionMs)
        if (
            sourceRequest != PlaybackSourceRequest.Ready ||
            nextEpisodeItem == null ||
            durationMs <= NEXT_EPISODE_COUNTDOWN_WINDOW_MS ||
            hasAutoStartedNextEpisode ||
            isNextEpisodeCountdownCancelled
        ) {
            return@LaunchedEffect
        }
        while (true) {
            val currentPos = currentPositionMs(player, positionMs)
            livePlaybackPositionMs = currentPos
            val delayMs = when {
                currentPos >= nextEpisodeCountdownStartMs -> 100L
                state.isPlayerPlaying -> 500L
                else -> 1_000L
            }
            kotlinx.coroutines.delay(delayMs)
        }
    }
    LaunchedEffect(
        showNextEpisodeCountdown,
        nextEpisodeCountdownRemainingMs,
        nextEpisodeItem?.path,
        isSubOverlayOpen,
    ) {
        val nextEpisode = nextEpisodeItem
        if (
            showNextEpisodeCountdown &&
            !isSubOverlayOpen &&
            nextEpisodeCountdownRemainingMs <= 500L &&
            !hasAutoStartedNextEpisode &&
            !isNextEpisodeCountdownCancelled &&
            nextEpisode != null
        ) {
            hasAutoStartedNextEpisode = true
            onShowControlsChange(false)
            onPlayNextEpisode(nextEpisode)
        }
    }
    val playNextEpisodeNow: () -> Unit = {
        val nextEpisode = nextEpisodeItem
        if (nextEpisode != null && !hasAutoStartedNextEpisode) {
            hasAutoStartedNextEpisode = true
            onShowControlsChange(false)
            onPlayNextEpisode(nextEpisode)
        }
    }
    val cancelNextEpisodeCountdown: () -> Unit = {
        isNextEpisodeCountdownCancelled = true
    }
    BackHandler(enabled = mobile == null && showNextEpisodeCountdown && !isSubOverlayOpen) {
        cancelNextEpisodeCountdown()
    }
    LaunchedEffect(item.path, smbServers) {
        val discovered = SmbSubtitleLoader.discoverCompanionTracks(
            videoPath = item.path,
            videoName = item.name,
            servers = smbServers,
            directoryReader = SmbDirectoryReader(),
        )
        if (discovered.isNotEmpty()) {
            val existingPaths = externalSmbSubtitles.mapNotNull { it.path }.toSet()
            val merged = externalSmbSubtitles + discovered.filter { it.path !in existingPaths }
            externalSmbSubtitles = merged
            if (selectedSmbSubtitleId == null) {
                selectedSmbSubtitleId = merged.first().id
                state.isSubtitleEnabled = true
            }
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                val textTracks = tracks.groups.mapIndexedNotNull { groupIdx, group ->
                    if (group.type != C.TRACK_TYPE_TEXT) return@mapIndexedNotNull null
                    (0 until group.length).map { trackIdx ->
                        val format = group.getTrackFormat(trackIdx)
                        val label = format.label?.takeIf { it.isNotBlank() }
                            ?: format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
                            ?: appContext.getString(R.string.smb_player_embedded_subtitle, trackIdx + 1)
                        SmbSubtitleTrack(
                            id = "emb:$groupIdx:$trackIdx",
                            label = label,
                            sourceType = SmbSubtitleSourceType.EMBEDDED,
                            embeddedGroupIndex = groupIdx,
                            embeddedTrackIndex = trackIdx,
                        )
                    }
                }.flatten()
                embeddedSmbSubtitles = textTracks
                if (selectedSmbSubtitleId == null && textTracks.isNotEmpty()) {
                    selectedSmbSubtitleId = textTracks.first().id
                }
            }

            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                embeddedCues = cueGroup.cues
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player, activeSmbSubtitleTrack, state.isSubtitleEnabled) {
        embeddedCues = emptyList()
        val builder = player.trackSelectionParameters.buildUpon()
        if (state.isSubtitleEnabled && activeSmbSubtitleTrack?.sourceType == SmbSubtitleSourceType.EMBEDDED) {
            val group = player.currentTracks.groups.getOrNull(activeSmbSubtitleTrack.embeddedGroupIndex)
            if (group != null && group.type == C.TRACK_TYPE_TEXT) {
                builder
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(
                        androidx.media3.common.TrackSelectionOverride(
                            group.mediaTrackGroup,
                            activeSmbSubtitleTrack.embeddedTrackIndex,
                        ),
                    )
            }
        } else {
            builder
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        }
        player.trackSelectionParameters = builder.build()
    }
    LaunchedEffect(
        player,
        state.isSubtitleEnabled,
        activeSmbSubtitleTrack,
        state.isPlayerPlaying,
        isSubtitleShiftHudOpen,
        smbSubtitleShiftMs,
    ) {
        liveSubtitlePositionMs = currentPositionMs(player, positionMs)
        if (!state.isSubtitleEnabled || activeSmbSubtitleTrack == null ||
            activeSmbSubtitleTrack.sourceType == SmbSubtitleSourceType.EMBEDDED
        ) {
            return@LaunchedEffect
        }
        while (true) {
            liveSubtitlePositionMs = currentPositionMs(player, positionMs)
            kotlinx.coroutines.delay(if (state.isPlayerPlaying) 80L else 250L)
        }
    }
    LaunchedEffect(isModern) {
        if (isModern) onSubMenuToggle(false) else isModernSettingsOpen = false
    }
    val remoteSubtitleLanguages = remember(subtitleLanguages) {
        subtitleLanguages.map { HonomiRemoteSubtitleLanguage(id = it.id, displayName = it.displayName) }
    }
    SystemMediaSession(
        player = player,
        title = metadata.title,
        subtitle = metadata.location,
        artworkUrl = metadata.thumbnailUrl,
        mediaType = MediaMetadata.MEDIA_TYPE_VIDEO,
        isLoading = buffering,
        onSeekRelative = { delta -> player.seekTo((currentPositionMs(player, positionMs) + delta).coerceAtLeast(0L)) },
        onStop = onBackPressed,
        remoteCapabilities = RemotePlaybackCapabilities(
            seekTo = { targetMs -> player.seekTo(targetMs.coerceAtLeast(0L)) },
            cycleAudioTrack = { toggleRecordedAudio(state, onShowToast) },
            toggleSubtitle = {
                toggleRecordedSubtitle(state, onShowToast)
                settingsViewModel.updateSmbSubtitleEnabled(state.isSubtitleEnabled)
            },
            cycleSubtitleLanguage = {
                val (id, message) = nextRecordedSubtitleLanguage(subtitleLanguageId.toInt(), subtitleLanguages)
                subtitleLanguageId = id.toLong()
                onShowToast(message)
            },
            setPlaybackSpeed = { speed ->
                val clamped = PLAYBACK_SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f
                state.currentSpeed = clamped
                player.setPlaybackSpeed(clamped)
                onShowToast(appContext.getString(R.string.smb_player_speed, clamped))
                settingsViewModel.updateVideoPlaybackSpeed(clamped)
            },
            cyclePlaybackSpeed = {
                cycleRecordedPlaybackSpeed(state, player, onShowToast)
                settingsViewModel.updateVideoPlaybackSpeed(state.currentSpeed)
            },
            toggleLCrop = {
                toggleRecordedLCrop(state) {
                    onShowControlsChange(false)
                    onSubMenuToggle(false)
                    isModernSettingsOpen = false
                }
            },
            toggleScreenOff = {
                if (!isScreenOff) {
                    onSubMenuToggle(false)
                    isModernSettingsOpen = false
                }
                isScreenOff = !isScreenOff
            },
            audioMode = state.currentAudioMode.name,
            isSubtitleEnabled = state.isSubtitleEnabled,
            subtitleLanguageId = subtitleLanguageId.toInt(),
            subtitleLanguages = remoteSubtitleLanguages,
            canChangeSpeed = true,
            isLCropEnabled = state.crop.isEnabled,
            isScreenOff = isScreenOff,
        ),
    )
    UpdateRecordedCaptionState(captions, state.isSubtitleEnabled, subtitleLanguageId.toInt(), player) {
        currentPositionMs(player, positionMs)
    }
    RunRecordedDirectionalSeek(
        state = state,
        playbackIdentity = player,
        enabled = !isPiPMode && !isSubOverlayOpen && !showNextEpisodeCountdown &&
            sourceRequest == PlaybackSourceRequest.Ready &&
            state.crop.mode == com.beeregg2001.komorebi.ui.player.PlayerCropMode.HIDDEN,
        durationMs = durationMs,
    )
    PlayerDirectionalSeekCancelEffect(showControls = showControls, onCancel = state.directionalSeek::cancel)
    PlayerControlsAutoHideEffect(
        isLoading = buffering || sourceRequest is PlaybackSourceRequest.Pending,
        enabled = showControls && !isSubMenuOpen && !isModernSettingsOpen && !isProgramInfoOpen &&
            !anySubtitleOverlayOpen && !state.isSeekBarFocused &&
            !state.directionalSeek.isHolding &&
            state.crop.mode == PlayerCropMode.HIDDEN,
        delayMs = 5_000L,
        lastInteractionTime = state.lastInteractionTime,
        onAutoHide = { onShowControlsChange(false) },
    )
    PlayerScreenOffVideoTrackEffect(player = player, isScreenOff = isScreenOff)

    BackHandler(enabled = mobile == null && !isPiPMode && sourceRequest != PlaybackSourceRequest.Ready) {
        onBackPressed()
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (mobile != null) return@onPreviewKeyEvent false
                val allowWhileLoading = sourceRequest is PlaybackSourceRequest.Pending &&
                    !isSubOverlayOpen && !showNextEpisodeCountdown &&
                    state.crop.mode == PlayerCropMode.HIDDEN &&
                    (event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP ||
                        event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BACK ||
                        event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE)
                state.handleKeyEvent(
                    keyEvent = event,
                    isPiPMode = isPiPMode,
                    isModern = isModern,
                    showControls = showControls,
                    isSubOverlayOpen = isSubOverlayOpen || showNextEpisodeCountdown ||
                        (sourceRequest != PlaybackSourceRequest.Ready && !allowWhileLoading) ||
                        state.crop.mode != com.beeregg2001.komorebi.ui.player.PlayerCropMode.HIDDEN,
                    chapters = emptyList(),
                    canOpenSceneSearch = false,
                    totalDurationMs = durationMs,
                    getCurrentPositionMs = { currentPositionMs(player, positionMs) },
                    performSeek = { target -> captions.seek(); player.seekTo(target.coerceAtLeast(0L)) },
                    triggerSeekingPreview = {},
                    onShowControlsChange = onShowControlsChange,
                    onPiPRequested = onPiPRequested,
                    onBackPressed = onBackPressed,
                    onSceneSearchToggle = {},
                    onSettingsMenuToggle = { isModernSettingsOpen = true },
                    onChapterListToggle = {},
                    onSubMenuToggle = onSubMenuToggle,
                    exoPlayerIsPlaying = player.isPlaying,
                    onPause = player::pause,
                    onPlay = player::play,
                    onSkipPreviousChapter = {},
                    onSkipNextChapter = {},
                    onSpeedUp = {
                        stepVideoPlaybackSpeed(state, player, PLAYBACK_SPEEDS, +1, onShowToast) {
                            settingsViewModel.updateVideoPlaybackSpeed(it)
                        }
                    },
                    onSpeedDown = {
                        stepVideoPlaybackSpeed(state, player, PLAYBACK_SPEEDS, -1, onShowToast) {
                            settingsViewModel.updateVideoPlaybackSpeed(it)
                        }
                    },
                )
            },
    ) {
        SharedVideoPlayerSurface(
            player = player,
            crop = state.crop,
            focusRequester = mainFocusRequester,
            canFocus = !isPiPMode && !isSubMenuOpen && !isModernSettingsOpen && !isProgramInfoOpen && !anySubtitleOverlayOpen &&
                state.crop.mode == PlayerCropMode.HIDDEN &&
                sourceRequest !is PlaybackSourceRequest.Failed,
        )
        PlayerShellSubtitleLayer(
            mode = PlayerSubtitleMode.Hybrid(
                standard = PlayerSubtitleMode.Standard(
                    visible = state.isSubtitleEnabled && activeSmbSubtitleTrack != null &&
                        activeSmbSubtitleTrack.assData == null && !(assActive && isEmbeddedSelected),
                    embeddedCues = embeddedCues,
                    isEmbeddedSelected = isEmbeddedSelected,
                    externalCues = activeSmbSubtitleTrack?.cues.orEmpty(),
                    positionMs = liveSubtitlePositionMs,
                    shiftMs = smbSubtitleShiftMs,
                    subtitleStyle = smbSubtitleStyle,
                    subtitleSize = smbSubtitleSize,
                    avoidanceObstacles = subtitleAvoidanceObstacles,
                    avoidanceProgress = subtitleAvoidanceProgress,
                ),
                arib = PlayerSubtitleMode.Arib(
                    caption = captions.caption.value,
                    superimpose = captions.superimpose.value,
                    captionVisible = state.isSubtitleEnabled && activeSmbSubtitleTrack == null,
                    avoidanceObstacles = subtitleAvoidanceObstacles,
                    avoidanceProgress = subtitleAvoidanceProgress,
                ),
            ),
            modifier = Modifier.fillMaxSize(),
        )
        activeSmbSubtitleTrack?.assData?.let { data ->
            com.beeregg2001.komorebi.ui.subtitle.AssSubtitleOverlay(
                data = data,
                player = player,
                shiftMs = smbSubtitleShiftMs,
                fontScale = smbSubtitleSize.fontSizeSp / 26f,
                style = smbSubtitleStyle,
                obstacles = subtitleAvoidanceObstacles,
                progress = subtitleAvoidanceProgress,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (assActive && state.isSubtitleEnabled && isEmbeddedSelected) {
            com.beeregg2001.komorebi.ui.subtitle.AssEmbeddedSubtitleOverlay(
                controller = assController, player = player, fontScale = smbSubtitleSize.fontSizeSp / 26f,
                style = smbSubtitleStyle,
                obstacles = subtitleAvoidanceObstacles,
                progress = subtitleAvoidanceProgress, modifier = Modifier.fillMaxSize(),
            )
        }
        if (mobile != null) {
            val chaptersVm: com.beeregg2001.komorebi.viewmodel.SmbViewModel = androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel()
            val server = com.beeregg2001.komorebi.ui.video.smb.SmbImageFetcher.findMatchingSmbServer(item.path, smbServers)
            val mobileChapters by androidx.compose.runtime.produceState(
                initialValue = emptyList<com.beeregg2001.komorebi.data.model.ChapterInfo>(),
                key1 = item.path, key2 = server, key3 = durationMs > 0L,
            ) {
                if (server != null && durationMs > 0L) value = chaptersVm.loadChaptersForSmbItem(item, server, durationMs / 1000.0)
            }
            val performSmbSeek: (Long) -> Unit = { target ->
                val clamped = smbSeekTarget(target, durationMs)
                captions.seek()
                positionMs = clamped
                player.seekTo(clamped)
            }
            mobile.watch.SmbFeed(
                item = item,
                title = displayMetadata.title,
                location = displayMetadata.location,
                sections = smbQuickSwitchSections,
                chapters = mobileChapters,
                onSeekToChapter = performSmbSeek,
                onNextEpisode = nextEpisodeItem?.let { playNextEpisodeNow },
            )
            val (audioOptions, currentAudioLabel) = moe.huggy.honorebi.ui.mobile.rememberMobileAudioTrackOptions(player)
            val subtitleOptions = buildList {
                if (allSmbSubtitleTracks.isNotEmpty()) {
                    add(
                        moe.huggy.honorebi.ui.mobile.MobileSettingsOption(
                            id = "smb_sub_off",
                            label = stringResource(R.string.player_sleep_timer_off),
                            selected = !state.isSubtitleEnabled,
                            onSelect = {
                                state.isSubtitleEnabled = false
                                settingsViewModel.updateSmbSubtitleEnabled(false)
                            },
                        ),
                    )
                }
                allSmbSubtitleTracks.forEach { track ->
                    add(
                        moe.huggy.honorebi.ui.mobile.MobileSettingsOption(
                            id = "smb_sub_${track.id}",
                            label = track.label,
                            selected = state.isSubtitleEnabled && selectedSmbSubtitleId == track.id,
                            onSelect = {
                                selectedSmbSubtitleId = track.id
                                state.isSubtitleEnabled = true
                                settingsViewModel.updateSmbSubtitleEnabled(true)
                            },
                        ),
                    )
                }
            }
            val activeSubtitleLabel = subtitleOptions.firstOrNull { it.selected }?.label
                ?: stringResource(R.string.player_sleep_timer_off)
            val isExternalSubActive = activeSmbSubtitleTrack != null &&
                activeSmbSubtitleTrack.sourceType != SmbSubtitleSourceType.EMBEDDED
            moe.huggy.honorebi.ui.mobile.MobilePlayerControls(
                mode = mobile, player = player, title = displayMetadata.title,
                buffering = buffering || sourceRequest is PlaybackSourceRequest.Pending,
                failure = (sourceRequest as? PlaybackSourceRequest.Failed)?.failure?.message,
                retry = retry@{
                    val failure = (sourceRequest as? PlaybackSourceRequest.Failed)?.failure ?: return@retry
                    if (!recoveryPolicy.beginManualRetry()) return@retry
                    positionMs = currentPositionMs(player, positionMs)
                    sourceRequest = PlaybackSourceRequest.Pending(failure)
                    buffering = true
                    player.seekTo(positionMs)
                    player.prepare()
                    player.playWhenReady = true
                },
                speed = state.currentSpeed,
                changeSpeed = { speed ->
                    state.currentSpeed = speed
                    player.setPlaybackSpeed(speed)
                    settingsViewModel.updateVideoPlaybackSpeed(speed)
                },
                subtitles = state.isSubtitleEnabled, toggleSubtitles = {
                    state.isSubtitleEnabled = !state.isSubtitleEnabled
                    settingsViewModel.updateSmbSubtitleEnabled(state.isSubtitleEnabled)
                },
                durationMs = durationMs, position = { currentPositionMs(player, positionMs) },
                seek = performSmbSeek,
                settings = moe.huggy.honorebi.ui.mobile.MobilePlayerSettingsConfig(
                    audioOptions = audioOptions,
                    currentAudioLabel = currentAudioLabel,
                    subtitleOptions = subtitleOptions,
                    currentSubtitleLabel = activeSubtitleLabel,
                    subtitleStyleLabel = stringResource(smbSubtitleStyle.label),
                    onSubtitleStyleCycle = {
                        val next = smbSubtitleStyle.next()
                        settingsViewModel.updateSmbSubtitleStyle(next.key)
                    },
                    subtitleSizeLabel = stringResource(smbSubtitleSize.label),
                    onSubtitleSizeCycle = {
                        val next = smbSubtitleSize.next()
                        settingsViewModel.updateSmbSubtitleSize(next.key)
                    },
                    subtitleShiftLabel = if (isExternalSubActive) formatSubtitleShift(smbSubtitleShiftMs) else null,
                    onSubtitleShiftDelta = if (isExternalSubActive) ({ delta -> smbSubtitleShiftMs += delta }) else null,
                    onSubtitleShiftReset = if (isExternalSubActive && smbSubtitleShiftMs != 0L) ({ smbSubtitleShiftMs = 0L }) else null,
                    crop = state.crop,
                    onPiP = onPiPRequested,
                    chapters = mobileChapters,
                    onSelectChapter = performSmbSeek,
                    onNextEpisode = nextEpisodeItem?.let { playNextEpisodeNow },
                ),
            )
            moe.huggy.honorebi.ui.mobile.MobileNextEpisodeBanner(
                visible = showNextEpisodeCountdown && !mobile.mini && !mobile.osPip,
                title = nextEpisodeTitle,
                progress = nextEpisodeCountdownProgress,
                onPlayNow = playNextEpisodeNow,
                onCancel = cancelNextEpisodeCountdown,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
            return@Box
        }
        SmbWallClock(
            timeFormat = timeFormat, clockMode = playerClockMode,
            showControls = showControls && !isSubtitleShiftHudOpen, isSubMenuOpen = isSubMenuOpen || isModernSettingsOpen || isSubtitlePanelOpen || isSubtitlePickerOpen,
            isProgramInfoOpen = isProgramInfoOpen, cropMode = state.crop.mode,
            isPiPMode = isPiPMode,
            positionMs = { currentPositionMs(player, positionMs) },
            durationMs = durationMs,
            speed = state.currentSpeed,
        )
        PlayerControls(
            mediaInfo = PlaybackMediaInfo.smb(displayMetadata),
            capabilities = PlaybackUiCapabilities.Smb,
            timeFormat = timeFormat,
            allComments = emptyList(),
            tiledThumbnailUrl = metadata.thumbnailUrl,
            isVisible = showControls && !isSubtitleShiftHudOpen && state.crop.mode == PlayerCropMode.HIDDEN,
            isSeekingPreviewVisible = false,
            isModernUi = isModern,
            isPlaying = state.isPlayerPlaying,
            playbackSpeed = state.currentSpeed,
            hasChapters = false,
            initialPositionMs = positionMs,
            totalDurationMs = durationMs,
            initialBufferedPositionMs = player.bufferedPosition.coerceAtLeast(positionMs),
            displayPositionMsProvider = { currentPositionMs(player, positionMs) },
            seekPreviewPositionMs = { state.directionalSeek.previewPositionMs },
            displayBufferedPositionMsProvider = { player.bufferedPosition.coerceAtLeast(currentPositionMs(player, positionMs)) },
            controlsFocusRequester = controlsFocusRequester,
            onSeekBarFocusChanged = { state.isSeekBarFocused = it },
            onPlayPauseToggle = { if (player.isPlaying) player.pause() else player.play() },
            onSeekBack = { captions.seek(); player.seekTo((currentPositionMs(player, positionMs) - 10_000L).coerceAtLeast(0L)) },
            onSeekForward = { captions.seek(); player.seekTo(smbSeekTarget(currentPositionMs(player, positionMs) + 30_000L, durationMs)) },
            onChapterListToggle = {},
            onInfoToggle = { isProgramInfoOpen = true; onSubMenuToggle(false) },
            onSettingsToggle = {
                if (isModern) isModernSettingsOpen = true else onSubMenuToggle(true)
            },
            onAvoidanceObstaclesChanged = { obstacles ->
                if (obstacles.isNotEmpty()) subtitleAvoidanceObstacles = obstacles
            },
        )
        VideoTopSubMenuUI(
            mediaInfo = PlaybackMediaInfo.smb(displayMetadata),
            currentProgram = null,
            seriesPrograms = emptyList(),
            quickPrograms = emptyList(),
            quickSwitchSections = smbQuickSwitchSections,
            quickSelectionSubtitle = stringResource(if (smbQuickSwitchSections.size > 1) R.string.smb_player_all_seasons else R.string.smb_player_folder_list),
            backendType = "",
            konomiIp = "",
            konomiPort = "",
            currentAudioMode = state.currentAudioMode,
            currentSpeed = state.currentSpeed,
            isSubtitleEnabled = state.isSubtitleEnabled,
            subtitleLanguages = subtitleLanguages,
            currentSubtitleLanguageId = subtitleLanguageId.toInt(),
            currentQuality = state.currentQuality,
            isCommentEnabled = false,
            isLCropEnabled = state.crop.isEnabled,
            cmSkipMode = CmSkipMode.OFF,
            hdrRenderMode = "",
            isHdrRenderModeSupported = false,
            isDataBroadcastingAvailable = false,
            isDataBroadcastingActive = false,
            availableQualities = emptyList(),
            focusRequester = subMenuFocusRequester,
            onAudioToggle = { toggleRecordedAudio(state, onShowToast) },
            onSpeedToggle = {
                cycleRecordedPlaybackSpeed(state, player, onShowToast)
                settingsViewModel.updateVideoPlaybackSpeed(state.currentSpeed)
            },
            onProgramInfo = {
                isProgramInfoOpen = true
                onSubMenuToggle(false)
            },
            onSubtitleToggle = {
                toggleRecordedSubtitle(state, onShowToast)
                settingsViewModel.updateSmbSubtitleEnabled(state.isSubtitleEnabled)
            },
            subtitleSummary = smbSubtitleSummary,
            onSubtitleSettingsClick = {
                onSubMenuToggle(false)
                isSubtitlePanelOpen = true
            },
            onSubtitleLanguageToggle = {
                val (id, message) = nextRecordedSubtitleLanguage(subtitleLanguageId.toInt(), subtitleLanguages)
                subtitleLanguageId = id.toLong()
                onShowToast(message)
            },
            onQualitySelect = {},
            onCommentToggle = {},
            onLCropToggle = {
                toggleRecordedLCrop(state) {
                    onSubMenuToggle(false)
                    onShowControlsChange(false)
                }
            },
            onCmSkipModeToggle = {},
            onHdrRenderModeToggle = {},
            onDataBroadcastingToggle = {},
            onVideoSelect = {},
            isVisible = isSubMenuOpen,
            onCloseMenu = { onSubMenuToggle(false) },
            onPiPRequested = onPiPRequested,
            onScreenOff = {
                onSubMenuToggle(false)
                isScreenOff = true
            },
            capabilities = PlaybackUiCapabilities.Smb,
        )
        AnimatedVisibility(
            visible = isModernSettingsOpen,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            ModernVideoSettingsOverlay(
                currentAudioMode = state.currentAudioMode,
                currentSpeed = state.currentSpeed,
                isSubtitleEnabled = state.isSubtitleEnabled,
                currentQuality = state.currentQuality,
                isCommentEnabled = false,
                isLCropEnabled = state.crop.isEnabled,
                cmSkipMode = CmSkipMode.OFF,
                availableQualities = emptyList(),
                onAudioToggle = { toggleRecordedAudio(state, onShowToast) },
                onSpeedToggle = {
                    cycleRecordedPlaybackSpeed(state, player, onShowToast)
                    settingsViewModel.updateVideoPlaybackSpeed(state.currentSpeed)
                },
                onSubtitleToggle = {
                    toggleRecordedSubtitle(state, onShowToast)
                    settingsViewModel.updateSmbSubtitleEnabled(state.isSubtitleEnabled)
                },
                subtitleSummary = smbSubtitleSummary,
                onSubtitleSettingsClick = {
                    isModernSettingsOpen = false
                    isSubtitlePanelOpen = true
                },
                onQualitySelect = {},
                onCommentToggle = {},
                onLCropToggle = {
                    toggleRecordedLCrop(state) {
                        isModernSettingsOpen = false
                        onShowControlsChange(false)
                    }
                },
                onCmSkipModeToggle = {},
                capabilities = PlaybackUiCapabilities.Smb,
                onClose = { isModernSettingsOpen = false },
            )
        }
        if (isSubtitlePanelOpen && !isSubtitlePickerOpen && !isSubtitleShiftHudOpen) {
            SmbSubtitlePanel(
                tracks = allSmbSubtitleTracks,
                selectedTrackId = selectedSmbSubtitleId,
                isSubtitleEnabled = state.isSubtitleEnabled,
                shiftMs = smbSubtitleShiftMs,
                subtitleStyle = smbSubtitleStyle,
                subtitleSize = smbSubtitleSize,
                onSelectOff = {
                    state.isSubtitleEnabled = false
                    settingsViewModel.updateSmbSubtitleEnabled(false)
                    onShowToast(appContext.getString(R.string.smb_player_subtitles_off))
                },
                onSelectTrack = { track ->
                    selectedSmbSubtitleId = track.id
                    state.isSubtitleEnabled = true
                    settingsViewModel.updateSmbSubtitleEnabled(true)
                    onShowToast(appContext.getString(R.string.smb_player_subtitle_selected, track.label))
                },
                onOpenFilePicker = {
                    isSubtitlePickerOpen = true
                },
                onOpenShiftHud = {
                    isSubtitlePanelOpen = false
                    onShowControlsChange(false)
                    isSubtitleShiftHudOpen = true
                },
                onCycleStyle = {
                    val next = smbSubtitleStyle.next()
                    settingsViewModel.updateSmbSubtitleStyle(next.key)
                    onShowToast(appContext.getString(com.beeregg2001.komorebi.R.string.video_subtitle_style_changed, appContext.getString(next.label)))
                },
                onCycleSize = {
                    val next = smbSubtitleSize.next()
                    settingsViewModel.updateSmbSubtitleSize(next.key)
                    onShowToast(appContext.getString(com.beeregg2001.komorebi.R.string.video_subtitle_size, appContext.getString(next.label)))
                },
                onClose = { isSubtitlePanelOpen = false },
            )
        }
        if (isSubtitlePickerOpen) {
            SmbSubtitlePickerDialog(
                initialDirectory = item.path.substringBeforeLast('/') + "/",
                servers = smbServers,
                onSubtitleLoaded = { loaded ->
                    val replaced = externalSmbSubtitles.filterNot { it.id == loaded.id } + loaded
                    externalSmbSubtitles = replaced
                    selectedSmbSubtitleId = loaded.id
                    state.isSubtitleEnabled = true
                    settingsViewModel.updateSmbSubtitleEnabled(true)
                    isSubtitlePickerOpen = false
                    onShowToast(appContext.getString(R.string.smb_player_subtitle_loaded, loaded.label))
                },
                onDismiss = { isSubtitlePickerOpen = false },
            )
        }
        if (isSubtitleShiftHudOpen) {
            SmbSubtitleShiftHud(
                shiftMs = smbSubtitleShiftMs,
                isPlaying = state.isPlayerPlaying,
                trackLabel = activeSmbSubtitleTrack?.label ?: stringResource(R.string.smb_player_external_subtitle),
                onShiftChange = { smbSubtitleShiftMs = it },
                onTogglePlayPause = {
                    if (player.isPlaying) player.pause() else player.play()
                },
                onClose = {
                    isSubtitleShiftHudOpen = false
                },
            )
        }
        SharedVideoPlayerChromeOverlays(
            state = state,
            isPiPMode = isPiPMode,
            isSubOverlayOpen = isSubOverlayOpen,
            showLoadingNotice = buffering && sourceRequest == PlaybackSourceRequest.Ready &&
                !isSubMenuOpen && !isModernSettingsOpen && !isProgramInfoOpen,
            nextEpisodeTitle = nextEpisodeTitle,
            showNextEpisodeCountdown = showNextEpisodeCountdown,
            nextEpisodeCountdownProgress = nextEpisodeCountdownProgress,
            onPlayNextEpisodeNow = playNextEpisodeNow,
            onCancelNextEpisodeCountdown = cancelNextEpisodeCountdown,
            isScreenOff = isScreenOff,
            onDismissScreenOff = { isScreenOff = false },
        )
        if (isProgramInfoOpen) {
            val presentation = PlayerProgramPresentation.smb(appContext, displayMetadata, "24h")
            BackHandler { isProgramInfoOpen = false }
            PlayerProgramPanel(
                channelName = presentation.channelName,
                logoUrl = presentation.logoUrl,
                shouldCropLogo = presentation.shouldCropLogo,
                title = presentation.title,
                description = presentation.description,
                detail = presentation.detail,
                metadata = presentation.metadata,
                scrollState = rememberScrollState(),
                feedback = {
                    Button(
                        onClick = { isProgramInfoOpen = false },
                        modifier = Modifier
                            .width(120.dp)
                            .focusRequester(programInfoCloseFocusRequester),
                    ) { Text(stringResource(R.string.video_text_f6c244f98893)) }
                },
            )
        }
        if (
            !isPiPMode && sourceRequest != PlaybackSourceRequest.Ready &&
            !isSubMenuOpen && !isModernSettingsOpen && !isProgramInfoOpen
        ) {
            PlaybackSourceFeedback(
                request = sourceRequest,
                modifier = Modifier.align(Alignment.Center),
                loadingText = stringResource(R.string.smb_player_loading),
                failureText = stringResource(R.string.smb_player_failed),
                onRetry = retry@{
                    val failure = (sourceRequest as? PlaybackSourceRequest.Failed)?.failure
                        ?: return@retry
                    if (!recoveryPolicy.beginManualRetry()) return@retry
                    positionMs = currentPositionMs(player, positionMs)
                    sourceRequest = PlaybackSourceRequest.Pending(failure)
                    buffering = true
                    player.seekTo(positionMs)
                    player.prepare()
                    player.playWhenReady = true
                },
                onBack = onBackPressed,
            )
        }
    }
}

private fun currentPositionMs(player: Player, fallback: Long): Long =
    player.currentPosition.takeUnless { it == C.TIME_UNSET || it < 0L } ?: fallback

private fun smbSeekTarget(targetMs: Long, durationMs: Long): Long =
    if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)

internal fun smbPlaybackFailure(context: android.content.Context, error: PlaybackException): UserFacingFailure {
    val message = context.getString(when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            R.string.smb_player_error_network
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
            R.string.smb_player_error_missing
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
            R.string.smb_player_error_permission
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
            R.string.smb_player_error_decode
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
            R.string.smb_player_error_format
        else -> R.string.smb_player_error_general
    })
    return UserFacingFailure(message, "SMB_${error.errorCodeName}")
}
