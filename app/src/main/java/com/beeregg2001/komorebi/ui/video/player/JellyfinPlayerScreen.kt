@file:OptIn(androidx.media3.common.util.UnstableApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.player

import android.net.Uri
import android.os.Build
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Palette
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.ui.SubtitleView
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleOverlay
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSize
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.media.LocalDeviceInteractive
import com.beeregg2001.komorebi.media.RemotePlaybackCapabilities
import com.beeregg2001.komorebi.media.SystemMediaSession
import com.beeregg2001.komorebi.ui.player.PlaybackLoadingNotice
import com.beeregg2001.komorebi.ui.player.PlaybackMediaInfo
import com.beeregg2001.komorebi.ui.player.PlaybackUiCapabilities
import com.beeregg2001.komorebi.ui.player.PlayerBufferProfile
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.ui.player.PlayerProfile
import com.beeregg2001.komorebi.ui.player.PlayerRuntime
import com.beeregg2001.komorebi.ui.player.PlayerScreenOffOverlay
import com.beeregg2001.komorebi.ui.player.PlayerSurface
import com.beeregg2001.komorebi.ui.player.PlayerWallClock
import com.beeregg2001.komorebi.ui.player.PlayerZoomOrigin
import com.beeregg2001.komorebi.ui.screensaver.TrackPlayerIdle
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.tnum
import com.beeregg2001.komorebi.ui.video.player.policy.NEXT_EPISODE_COUNTDOWN_WINDOW_MS
import com.beeregg2001.komorebi.util.playbackHttpDataSourceFactory
import com.beeregg2001.komorebi.viewmodel.JellyfinPlayerViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

private const val TAG = "JellyfinPlayerScreen"

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun JellyfinPlayerScreen(
    item: JellyfinVodItem,
    episodes: List<JellyfinVodItem> = emptyList(),
    initialPositionMs: Long = item.playbackPositionMs,
    showControls: Boolean,
    onShowControlsChange: (Boolean) -> Unit,
    isSubMenuOpen: Boolean,
    onSubMenuToggle: (Boolean) -> Unit,
    onBackPressed: () -> Unit,
    onShowToast: (String) -> Unit,
    isPiPMode: Boolean = false,
    onPiPRequested: () -> Unit = {},
    onItemChanged: (String) -> Unit = {},
    settingsViewModel: SettingsViewModel,
    jellyfinPlayerViewModel: JellyfinPlayerViewModel = hiltViewModel(),
) {
    var activeItem by remember(item.id) { mutableStateOf(item) }
    var activeInitialPositionMs by remember(item.id) { mutableLongStateOf(initialPositionMs) }

    key(activeItem.id) {
        val currentIdx = remember(activeItem.id, episodes) {
            episodes.indexOfFirst { it.id == activeItem.id }
        }
        val prevEpisode = remember(currentIdx, episodes) {
            if (currentIdx > 0) episodes[currentIdx - 1] else null
        }
        val nextEpisode = remember(currentIdx, episodes) {
            if (currentIdx >= 0 && currentIdx < episodes.lastIndex) episodes[currentIdx + 1] else null
        }

        JellyfinPlayerContent(
            item = activeItem,
            episodes = episodes,
            initialPositionMs = activeInitialPositionMs,
            prevEpisode = prevEpisode,
            nextEpisode = nextEpisode,
            onSwitchEpisode = { target, startFromZero ->
                activeItem = target
                activeInitialPositionMs = if (startFromZero) 0L else target.playbackPositionMs
                onItemChanged(target.id)
            },
            showControls = showControls,
            onShowControlsChange = onShowControlsChange,
            isSubMenuOpen = isSubMenuOpen,
            onSubMenuToggle = onSubMenuToggle,
            onBackPressed = onBackPressed,
            onShowToast = onShowToast,
            isPiPMode = isPiPMode,
            onPiPRequested = onPiPRequested,
            settingsViewModel = settingsViewModel,
            jellyfinPlayerViewModel = jellyfinPlayerViewModel,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
private fun JellyfinPlayerContent(
    item: JellyfinVodItem,
    episodes: List<JellyfinVodItem>,
    initialPositionMs: Long,
    prevEpisode: JellyfinVodItem?,
    nextEpisode: JellyfinVodItem?,
    onSwitchEpisode: (JellyfinVodItem, Boolean) -> Unit,
    showControls: Boolean,
    onShowControlsChange: (Boolean) -> Unit,
    isSubMenuOpen: Boolean,
    onSubMenuToggle: (Boolean) -> Unit,
    onBackPressed: () -> Unit,
    onShowToast: (String) -> Unit,
    isPiPMode: Boolean,
    onPiPRequested: () -> Unit,
    settingsViewModel: SettingsViewModel,
    jellyfinPlayerViewModel: JellyfinPlayerViewModel,
) {
    val context = LocalContext.current
    val colors = KomorebiTheme.colors
    val state = rememberVideoPlayerState()

    val timeFormat by settingsViewModel.timeFormat.collectAsState()
    val playerClockMode by settingsViewModel.playerClockMode.collectAsState()
    val playerUiMode by settingsViewModel.playerUiMode.collectAsState()
    val videoPlaybackSpeedStr by settingsViewModel.videoPlaybackSpeed.collectAsState()
    val smbSubtitleStyleStr by settingsViewModel.smbSubtitleStyle.collectAsState()
    val smbSubtitleSizeStr by settingsViewModel.smbSubtitleSize.collectAsState()
    val smbSubtitleStyle = remember(smbSubtitleStyleStr) { SmbSubtitleStyle.fromKey(smbSubtitleStyleStr) }
    val smbSubtitleSize = remember(smbSubtitleSizeStr) { SmbSubtitleSize.fromKey(smbSubtitleSizeStr) }
    val isModern = playerUiMode == "MODERN"

    var isScreenOff by remember { mutableStateOf(false) }
    val isDeviceInteractive = LocalDeviceInteractive.current
    LaunchedEffect(isDeviceInteractive, isPiPMode) {
        if (!isDeviceInteractive || isPiPMode) isScreenOff = false
    }

    val playbackInfo by jellyfinPlayerViewModel.playbackInfo.collectAsState()
    val serverConfig by jellyfinPlayerViewModel.serverConfig.collectAsState()
    val isResolving by jellyfinPlayerViewModel.isResolving.collectAsState()
    val resolveError by jellyfinPlayerViewModel.errorMessage.collectAsState()

    var playerError by remember(item.id) { mutableStateOf<String?>(null) }
    var isBuffering by remember(item.id) { mutableStateOf(true) }
    var isReady by remember(item.id) { mutableStateOf(false) }
    var hasReportedStart by remember(item.id) { mutableStateOf(false) }
    var durationMs by remember(item.id) { mutableLongStateOf(item.durationMs) }
    var positionMs by remember(item.id) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var livePlaybackPositionMs by remember(item.id) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var currentTracks by remember(item.id) { mutableStateOf(Tracks.EMPTY) }
    var subtitleCues by remember(item.id) { mutableStateOf(emptyList<Cue>()) }
    val useMedia3SubtitleView = state.isSubtitleEnabled && subtitleCues.any { it.bitmap != null }
    val subtitleCueTexts = if (state.isSubtitleEnabled && !useMedia3SubtitleView) {
        subtitleCues.mapNotNull { cue ->
            cue.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        }
    } else {
        emptyList()
    }
    var subtitleAvoidanceObstacles by remember { mutableStateOf(emptyList<Rect>()) }

    var isProgramInfoOpen by remember(item.id) { mutableStateOf(false) }
    var isModernSettingsOpen by remember(item.id) { mutableStateOf(false) }
    var isTrackPanelOpen by remember(item.id) { mutableStateOf(false) }
    val subtitleAvoidanceProgress by animateFloatAsState(
        targetValue = if (
            showControls && !isTrackPanelOpen && !isProgramInfoOpen &&
                isReady && !state.crop.isEnabled && subtitleAvoidanceObstacles.isNotEmpty()
        ) 1f else 0f,
        label = "jellyfinControlsSubtitleAvoidance",
    )
    var hasAutoStartedNextEpisode by remember(item.id) { mutableStateOf(false) }
    var isNextEpisodeCountdownCancelled by remember(item.id) { mutableStateOf(false) }

    val mainFocusRequester = remember { FocusRequester() }
    val subMenuFocusRequester = remember { FocusRequester() }
    val controlsFocusRequester = remember { FocusRequester() }
    val programInfoCloseFocusRequester = remember { FocusRequester() }
    val errorRetryFocusRequester = remember { FocusRequester() }

    val isSubOverlayOpen = isSubMenuOpen || isModernSettingsOpen || isProgramInfoOpen || isTrackPanelOpen
    val activeError = resolveError ?: playerError

    LaunchedEffect(item.id, initialPositionMs) {
        jellyfinPlayerViewModel.resolvePlayback(item, initialPositionMs)
    }

    val playerRuntime = remember(item.id, serverConfig.accessToken, serverConfig.deviceId) {
        val httpFactory = playbackHttpDataSourceFactory(context).apply {
            if (serverConfig.isReady) {
                setDefaultRequestProperties(
                    mapOf(JellyfinAuthHeader.HEADER_NAME to JellyfinAuthHeader.build(serverConfig)),
                )
            }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(httpFactory)
        PlayerRuntime(
            context = context,
            profile = PlayerProfile(
                buffer = PlayerBufferProfile(
                    minBufferMs = 15_000,
                    maxBufferMs = 50_000,
                    bufferForPlaybackMs = 1_500,
                    bufferForPlaybackAfterRebufferMs = 3_000,
                ),
            ),
            mediaSourceFactory = mediaSourceFactory,
        )
    }
    val player = playerRuntime.player
    EnforcePlaybackLifecycle(player)

    val audioGroups = remember(currentTracks) {
        currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    }
    val textGroups = remember(currentTracks) {
        currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    }
    val subtitleSummary = remember(state.isSubtitleEnabled, textGroups) {
        val selectedIdx = textGroups.indexOfFirst { it.isSelected }
        if (!state.isSubtitleEnabled || selectedIdx < 0) "OFF" else "Sub ${selectedIdx + 1}"
    }

    val toggleSubtitleTrack: () -> Unit = {
        val nextEnabled = !state.isSubtitleEnabled
        state.isSubtitleEnabled = nextEnabled
        if (!nextEnabled) {
            subtitleCues = emptyList()
        }
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !nextEnabled)
            .build()
        onShowToast(if (nextEnabled) "字幕: ON" else "字幕: OFF")
    }

    val cycleAudioTrack: () -> Unit = {
        if (audioGroups.size > 1) {
            val currentIdx = audioGroups.indexOfFirst { it.isSelected }.coerceAtLeast(0)
            val nextIdx = (currentIdx + 1) % audioGroups.size
            val nextGroup = audioGroups[nextIdx]
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(TrackSelectionOverride(nextGroup.mediaTrackGroup, 0))
                .build()
            val label = resolveAudioLabel(nextGroup, nextIdx, playbackInfo)
            onShowToast("音声: $label")
        } else {
            toggleRecordedAudio(state, onShowToast)
        }
    }

    DisposableEffect(playerRuntime, item.id) {
        val removeListener = playerRuntime.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    isReady = true
                    if (player.duration > 0L) durationMs = player.duration
                }
                if (playbackState == Player.STATE_ENDED) {
                    val target = nextEpisode
                    if (target != null && !hasAutoStartedNextEpisode && !isNextEpisodeCountdownCancelled) {
                        hasAutoStartedNextEpisode = true
                        onShowControlsChange(false)
                        onSwitchEpisode(target, true)
                    } else {
                        onShowControlsChange(true)
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                state.isPlayerPlaying = isPlaying
                val info = playbackInfo
                if (hasReportedStart && info != null) {
                    val pos = currentPositionMs(player, positionMs)
                    positionMs = pos
                    jellyfinPlayerViewModel.reportPlaybackProgress(
                        config = serverConfig,
                        info = info,
                        positionMs = pos,
                        isPaused = !isPlaying,
                    )
                }
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK && hasReportedStart) {
                    playbackInfo?.let { info ->
                        jellyfinPlayerViewModel.reportPlaybackProgress(serverConfig, info, newPosition.positionMs, !player.isPlaying)
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
                val textDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
                val hasSelectedText = tracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
                state.isSubtitleEnabled = !textDisabled && hasSelectedText
                if (!state.isSubtitleEnabled) {
                    subtitleCues = emptyList()
                }
            }

            override fun onCues(cueGroup: CueGroup) {
                subtitleCues = cueGroup.cues
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playerError = error.localizedMessage ?: "再生中にエラーが発生しました (${error.errorCodeName})"
                isProgramInfoOpen = false
                isModernSettingsOpen = false
                isTrackPanelOpen = false
                onSubMenuToggle(false)
                onShowControlsChange(true)
            }
        })
        onDispose {
            val pos = currentPositionMs(player, positionMs)
            val info = playbackInfo
            if (info != null) {
                jellyfinPlayerViewModel.reportPlaybackStopped(serverConfig, info, pos)
            }
            removeListener()
            playerRuntime.release()
        }
    }

    // Prepare media item once PlaybackInfo is resolved
    LaunchedEffect(playbackInfo?.streamUrl, item.id) {
        val info = playbackInfo ?: return@LaunchedEffect
        playerError = null
        val subtitleConfigs = info.subtitleStreams
            .filter { !it.externalUrl.isNullOrBlank() }
            .map { sub ->
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.externalUrl!!))
                    .setMimeType(subtitleMimeType(sub.codec, sub.externalUrl))
                    .setLanguage(sub.language)
                    .setLabel(sub.displayTitle)
                    .setSelectionFlags(if (sub.isDefault) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
        val mediaItem = MediaItem.Builder()
            .setUri(info.streamUrl)
            .setSubtitleConfigurations(subtitleConfigs)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.name).build())
            .build()
        playerRuntime.load(mediaItem, initialPositionMs.coerceAtLeast(0L), playWhenReady = true)
    }

    LaunchedEffect(playerRuntime, videoPlaybackSpeedStr) {
        val saved = videoPlaybackSpeedStr.toFloatOrNull()?.takeIf { it in PLAYBACK_SPEEDS } ?: 1.0f
        state.currentSpeed = saved
        player.setPlaybackSpeed(saved)
    }

    LaunchedEffect(isModern) {
        if (isModern) onSubMenuToggle(false) else isModernSettingsOpen = false
    }

    LaunchedEffect(player, isScreenOff) {
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, isScreenOff)
            .build()
    }

    // Report Sessions/Playing once ready, and Progress every 10s
    LaunchedEffect(isReady, playbackInfo?.playSessionId) {
        val info = playbackInfo ?: return@LaunchedEffect
        if (!isReady) return@LaunchedEffect
        if (!hasReportedStart) {
            hasReportedStart = true
            val startPos = currentPositionMs(player, initialPositionMs)
            jellyfinPlayerViewModel.reportPlaybackStarted(
                config = serverConfig,
                info = info,
                positionMs = startPos,
                isPaused = !player.isPlaying,
            )
        }
    }

    LaunchedEffect(isReady, state.isPlayerPlaying, playbackInfo?.playSessionId) {
        val info = playbackInfo ?: return@LaunchedEffect
        if (!isReady || !state.isPlayerPlaying) return@LaunchedEffect
        while (isActive) {
            delay(10_000L)
            val pos = currentPositionMs(player, positionMs)
            positionMs = pos
            jellyfinPlayerViewModel.reportPlaybackProgress(
                config = serverConfig,
                info = info,
                positionMs = pos,
                isPaused = false,
            )
        }
    }

    // Next-episode countdown tracking (mirrors SmbPlayerScreen)
    val nextEpisodeCountdownStartMs = remember(durationMs) {
        (durationMs - NEXT_EPISODE_COUNTDOWN_WINDOW_MS).coerceAtLeast(0L)
    }
    val nextEpisodeCountdownEndMs = durationMs.coerceAtLeast(nextEpisodeCountdownStartMs)
    val nextEpisodeCountdownRemainingMs =
        (nextEpisodeCountdownEndMs - livePlaybackPositionMs).coerceAtLeast(0L)
    val showNextEpisodeCountdown =
        nextEpisode != null &&
            !isPiPMode &&
            !hasAutoStartedNextEpisode &&
            !isNextEpisodeCountdownCancelled &&
            !state.directionalSeek.isHolding &&
            isReady &&
            activeError == null &&
            durationMs > NEXT_EPISODE_COUNTDOWN_WINDOW_MS &&
            livePlaybackPositionMs >= nextEpisodeCountdownStartMs
    val nextEpisodeCountdownProgress = recordedCountdownProgress(
        nextEpisodeCountdownStartMs,
        nextEpisodeCountdownEndMs,
        nextEpisodeCountdownRemainingMs,
    )

    LaunchedEffect(
        player,
        isReady,
        activeError,
        durationMs,
        nextEpisode?.id,
        state.isPlayerPlaying,
        hasAutoStartedNextEpisode,
        isNextEpisodeCountdownCancelled,
    ) {
        livePlaybackPositionMs = currentPositionMs(player, positionMs)
        if (
            !isReady ||
            activeError != null ||
            nextEpisode == null ||
            durationMs <= NEXT_EPISODE_COUNTDOWN_WINDOW_MS ||
            hasAutoStartedNextEpisode ||
            isNextEpisodeCountdownCancelled
        ) {
            return@LaunchedEffect
        }
        while (isActive) {
            val currentPos = currentPositionMs(player, positionMs)
            livePlaybackPositionMs = currentPos
            val delayMs = when {
                currentPos >= nextEpisodeCountdownStartMs -> 100L
                state.isPlayerPlaying -> 500L
                else -> 1_000L
            }
            delay(delayMs)
        }
    }

    LaunchedEffect(
        showNextEpisodeCountdown,
        nextEpisodeCountdownRemainingMs,
        nextEpisode?.id,
        isSubOverlayOpen,
    ) {
        val target = nextEpisode
        if (
            showNextEpisodeCountdown &&
            !isSubOverlayOpen &&
            nextEpisodeCountdownRemainingMs <= 500L &&
            !hasAutoStartedNextEpisode &&
            !isNextEpisodeCountdownCancelled &&
            target != null
        ) {
            hasAutoStartedNextEpisode = true
            onShowControlsChange(false)
            onSwitchEpisode(target, true)
        }
    }

    val playNextEpisodeNow: () -> Unit = {
        val target = nextEpisode
        if (target != null && !hasAutoStartedNextEpisode) {
            hasAutoStartedNextEpisode = true
            onShowControlsChange(false)
            onSwitchEpisode(target, true)
        }
    }
    val cancelNextEpisodeCountdown: () -> Unit = {
        isNextEpisodeCountdownCancelled = true
    }

    // Directional seek acceleration & auto-hide controls (mirrors SmbPlayerScreen)
    RunRecordedDirectionalSeek(
        state = state,
        playbackIdentity = player,
        enabled = !isPiPMode && !isSubOverlayOpen && !showNextEpisodeCountdown &&
            isReady && activeError == null && state.crop.mode == PlayerCropMode.HIDDEN,
        durationMs = durationMs,
    )
    LaunchedEffect(showControls) { if (!showControls) state.directionalSeek.cancel() }
    LaunchedEffect(
        showControls,
        isSubMenuOpen,
        isModernSettingsOpen,
        isProgramInfoOpen,
        isTrackPanelOpen,
        state.crop.mode,
        state.lastInteractionTime,
        state.isSeekBarFocused,
        state.directionalSeek.isHolding,
        state.isPlayerPlaying,
        isPiPMode,
    ) {
        if (!isPiPMode && showControls && state.isPlayerPlaying && !isSubMenuOpen &&
            !isModernSettingsOpen && !isProgramInfoOpen && !isTrackPanelOpen &&
            !state.isSeekBarFocused && !state.directionalSeek.isHolding &&
            state.crop.mode == PlayerCropMode.HIDDEN
        ) {
            delay(5_000L)
            onShowControlsChange(false)
        }
    }

    val displayTitle = remember(item) {
        buildString {
            if (!item.seriesName.isNullOrBlank() && item.seriesName != item.name) {
                append(item.seriesName).append(" ")
            }
            if (item.isEpisode && item.indexNumber != null) {
                append("第").append(item.indexNumber).append("話 ")
            }
            append(item.name)
        }
    }
    val mediaInfo = remember(item.id, displayTitle) {
        PlaybackMediaInfo.jellyfin(item = item, displayTitle = displayTitle)
    }
    val nextEpisodeTitle = remember(nextEpisode) {
        nextEpisode?.let { ep ->
            val epPrefix = ep.indexNumber?.let { "第${it}話 " } ?: ""
            "$epPrefix${ep.name}"
        }
    }

    TrackPlayerIdle(player, displayTitle, item.seriesName ?: "Jellyfin")

    SystemMediaSession(
        player = player,
        title = displayTitle,
        subtitle = item.seriesName ?: "Jellyfin",
        mediaType = MediaMetadata.MEDIA_TYPE_VIDEO,
        isLoading = isResolving || isBuffering,
        onPrevious = prevEpisode?.let { episode -> { onSwitchEpisode(episode, true) } },
        onNext = nextEpisode?.let { episode -> { onSwitchEpisode(episode, true) } },
        onSeekRelative = { delta ->
            val target = (currentPositionMs(player, positionMs) + delta).coerceAtLeast(0L)
            player.seekTo(if (durationMs > 0L) target.coerceAtMost(durationMs) else target)
        },
        onStop = onBackPressed,
        remoteCapabilities = RemotePlaybackCapabilities(
            seekTo = { targetMs -> player.seekTo(targetMs.coerceAtLeast(0L)) },
            cycleAudioTrack = cycleAudioTrack,
            toggleSubtitle = toggleSubtitleTrack,
            setPlaybackSpeed = { speed ->
                val clamped = PLAYBACK_SPEEDS.minByOrNull { kotlin.math.abs(it - speed) } ?: 1.0f
                state.currentSpeed = clamped
                player.setPlaybackSpeed(clamped)
                onShowToast("速度: ${clamped}x")
                settingsViewModel.updateVideoPlaybackSpeed(clamped)
            },
            cyclePlaybackSpeed = {
                cycleRecordedPlaybackSpeed(state, player, onShowToast)
                settingsViewModel.updateVideoPlaybackSpeed(state.currentSpeed)
            },
            toggleLCrop = {
                toggleRecordedLCrop(state) {
                    isModernSettingsOpen = false
                    onSubMenuToggle(false)
                    onShowControlsChange(false)
                }
            },
            audioMode = state.currentAudioMode.name,
            isSubtitleEnabled = state.isSubtitleEnabled,
            canChangeSpeed = true,
            isLCropEnabled = state.crop.isEnabled,
        ),
    )

    LaunchedEffect(
        showControls,
        isSubMenuOpen,
        isModernSettingsOpen,
        isProgramInfoOpen,
        isTrackPanelOpen,
        showNextEpisodeCountdown,
        isReady,
        activeError,
        state.crop.mode,
        isPiPMode,
    ) {
        if (isPiPMode || state.crop.mode != PlayerCropMode.HIDDEN || showNextEpisodeCountdown) return@LaunchedEffect
        withFrameNanos { }
        when {
            activeError != null -> errorRetryFocusRequester.safeRequestFocusWithRetry(
                tag = TAG,
                isCurrent = { activeError != null && !isPiPMode },
            )
            isProgramInfoOpen -> programInfoCloseFocusRequester.safeRequestFocusWithRetry(
                tag = TAG,
                isCurrent = { isProgramInfoOpen && !isPiPMode },
            )
            isSubMenuOpen -> subMenuFocusRequester.safeRequestFocusWithRetry(
                tag = TAG,
                isCurrent = { isSubMenuOpen && !isPiPMode },
            )
            !isModernSettingsOpen && !isTrackPanelOpen && showControls && isReady -> {
                controlsFocusRequester.safeRequestFocusWithRetry(
                    tag = TAG,
                    isCurrent = {
                        !isModernSettingsOpen && !isSubMenuOpen && !isProgramInfoOpen && !isTrackPanelOpen &&
                            !showNextEpisodeCountdown && isReady && activeError == null &&
                            showControls && state.crop.mode == PlayerCropMode.HIDDEN
                    },
                )
            }
            !isModernSettingsOpen && !isTrackPanelOpen -> {
                mainFocusRequester.safeRequestFocusWithRetry(
                    tag = TAG,
                    isCurrent = {
                        !isModernSettingsOpen && !isSubMenuOpen && !isProgramInfoOpen && !isTrackPanelOpen &&
                            !showNextEpisodeCountdown && activeError == null &&
                            (!showControls || !isReady) && state.crop.mode == PlayerCropMode.HIDDEN
                    },
                )
            }
        }
    }

    BackHandler(enabled = !isPiPMode) {
        when {
            state.crop.mode != PlayerCropMode.HIDDEN -> closeRecordedLCrop(state)
            isTrackPanelOpen -> isTrackPanelOpen = false
            isProgramInfoOpen -> isProgramInfoOpen = false
            isModernSettingsOpen -> isModernSettingsOpen = false
            isSubMenuOpen -> onSubMenuToggle(false)
            showNextEpisodeCountdown -> cancelNextEpisodeCountdown()
            showControls -> onShowControlsChange(false)
            else -> onBackPressed()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                val allowWhileLoading = !isReady && activeError == null && !isSubOverlayOpen &&
                    !showNextEpisodeCountdown && state.crop.mode == PlayerCropMode.HIDDEN &&
                    (event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP ||
                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK ||
                        event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ESCAPE)
                state.handleKeyEvent(
                    keyEvent = event,
                    isPiPMode = isPiPMode,
                    isModern = isModern,
                    showControls = showControls,
                    isSubOverlayOpen = isSubOverlayOpen || showNextEpisodeCountdown ||
                        (!isReady && !allowWhileLoading) || activeError != null || state.crop.mode != PlayerCropMode.HIDDEN,
                    chapters = emptyList(),
                    canOpenSceneSearch = false,
                    totalDurationMs = durationMs,
                    getCurrentPositionMs = { currentPositionMs(player, positionMs) },
                    performSeek = { target ->
                        val clamped = if (durationMs > 0L) target.coerceIn(0L, durationMs) else target.coerceAtLeast(0L)
                        positionMs = clamped
                        player.seekTo(clamped)
                    },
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
                    onSkipPreviousChapter = {
                        prevEpisode?.let { onSwitchEpisode(it, false) }
                    },
                    onSkipNextChapter = {
                        nextEpisode?.let { onSwitchEpisode(it, false) }
                    },
                    onSpeedUp = {
                        val idx = PLAYBACK_SPEEDS.indexOf(state.currentSpeed).coerceAtLeast(0)
                        val next = PLAYBACK_SPEEDS[(idx + 1).coerceAtMost(PLAYBACK_SPEEDS.lastIndex)]
                        state.currentSpeed = next
                        player.setPlaybackSpeed(next)
                        onShowToast("速度: ${next}x")
                        settingsViewModel.updateVideoPlaybackSpeed(next)
                    },
                    onSpeedDown = {
                        val idx = PLAYBACK_SPEEDS.indexOf(state.currentSpeed).coerceAtLeast(0)
                        val prev = PLAYBACK_SPEEDS[(idx - 1).coerceAtLeast(0)]
                        state.currentSpeed = prev
                        player.setPlaybackSpeed(prev)
                        onShowToast("速度: ${prev}x")
                        settingsViewModel.updateVideoPlaybackSpeed(prev)
                    },
                )
            },
    ) {
        PlayerSurface(
            player = player,
            onViewCreated = { view ->
                view.subtitleView?.visibility = View.GONE
            },
            onViewUpdated = { view ->
                if (view.subtitleView?.visibility != View.GONE) {
                    view.subtitleView?.visibility = View.GONE
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (state.crop.isEnabled) {
                        scaleX = state.crop.zoomPercent / 100f
                        scaleY = state.crop.zoomPercent / 100f
                        translationX = size.width * state.crop.xPercent / 100f
                        translationY = size.height * state.crop.yPercent / 100f
                        transformOrigin = when (state.crop.origin) {
                            PlayerZoomOrigin.TopLeft -> TransformOrigin(0f, 0f)
                            PlayerZoomOrigin.TopRight -> TransformOrigin(1f, 0f)
                            PlayerZoomOrigin.BottomLeft -> TransformOrigin(0f, 1f)
                            PlayerZoomOrigin.BottomRight -> TransformOrigin(1f, 1f)
                        }
                    }
                }
                .focusRequester(mainFocusRequester)
                .focusable(
                    !isPiPMode && !isSubOverlayOpen && activeError == null &&
                        state.crop.mode == PlayerCropMode.HIDDEN,
                ),
        )

        if (useMedia3SubtitleView) {
            AndroidView(
                factory = { ctx ->
                    SubtitleView(ctx).apply {
                        setUserDefaultStyle()
                        setUserDefaultTextSize()
                    }
                },
                update = { view ->
                    view.setCues(subtitleCues)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        SmbSubtitleOverlay(
            visible = state.isSubtitleEnabled && !useMedia3SubtitleView && subtitleCueTexts.isNotEmpty(),
            cues = emptyList(),
            positionMs = livePlaybackPositionMs,
            shiftMs = 0L,
            embeddedCueTexts = subtitleCueTexts,
            isEmbeddedSelected = true,
            subtitleStyle = smbSubtitleStyle,
            subtitleSize = smbSubtitleSize,
            avoidanceObstacles = subtitleAvoidanceObstacles,
            avoidanceProgress = subtitleAvoidanceProgress,
            modifier = Modifier.fillMaxSize(),
        )

        if (!isPiPMode && (isResolving || isBuffering) && activeError == null && !isSubOverlayOpen) {
            PlaybackLoadingNotice()
        }

        if (showControls && !isSubOverlayOpen && state.crop.mode == PlayerCropMode.HIDDEN && !isPiPMode && activeError == null) {
            val endTime = remember(timeFormat, player, positionMs, durationMs, state.currentSpeed) {
                { current: ZonedDateTime ->
                    recordedEndTimeLabel(
                        current,
                        timeFormat,
                        currentPositionMs(player, positionMs),
                        durationMs,
                        state.currentSpeed,
                    )
                }
            }
            PlayerWallClock(
                timeFormat = timeFormat,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(24.dp),
                showCurrentTime = playerClockMode.showsCurrentTime(null),
                secondaryText = endTime,
            )
            if (serverConfig.isReady) {
                val artTargetId = item.logoItemId ?: item.seriesId ?: item.id
                JellyfinCornerLogoBadge(
                    itemId = item.id,
                    contentDescription = item.seriesName ?: item.name,
                    logoUrl = jellyfinPlayerViewModel.getImageUrl(artTargetId, "Logo", 560, 140),
                    bannerUrl = jellyfinPlayerViewModel.getImageUrl(artTargetId, "Banner", 800, 160),
                    serverConfig = serverConfig,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(24.dp),
                )
            }
        }

        if (!isPiPMode && activeError == null) {
            PlayerControls(
                mediaInfo = mediaInfo,
                capabilities = PlaybackUiCapabilities.Smb,
                timeFormat = timeFormat,
                allComments = emptyList(),
                tiledThumbnailUrl = null,
                isVisible = showControls && !isTrackPanelOpen && !isProgramInfoOpen && state.crop.mode == PlayerCropMode.HIDDEN,
                isSeekingPreviewVisible = false,
                isModernUi = isModern,
                isPlaying = state.isPlayerPlaying,
                playbackSpeed = state.currentSpeed,
                hasChapters = prevEpisode != null || nextEpisode != null,
                initialPositionMs = positionMs,
                totalDurationMs = durationMs,
                initialBufferedPositionMs = player.bufferedPosition.coerceAtLeast(positionMs),
                displayPositionMsProvider = { currentPositionMs(player, positionMs) },
                seekPreviewPositionMs = { state.directionalSeek.previewPositionMs },
                displayBufferedPositionMsProvider = { player.bufferedPosition.coerceAtLeast(currentPositionMs(player, positionMs)) },
                controlsFocusRequester = controlsFocusRequester,
                onSeekBarFocusChanged = { state.isSeekBarFocused = it },
                onPlayPauseToggle = {
                    if (player.isPlaying) player.pause() else player.play()
                    state.lastInteractionTime = System.currentTimeMillis()
                },
                onSeekBack = {
                    val target = (currentPositionMs(player, positionMs) - 10_000L).coerceAtLeast(0L)
                    positionMs = target
                    player.seekTo(target)
                    state.lastInteractionTime = System.currentTimeMillis()
                },
                onSeekForward = {
                    val target = (currentPositionMs(player, positionMs) + 30_000L).let {
                        if (durationMs > 0L) it.coerceAtMost(durationMs) else it.coerceAtLeast(0L)
                    }
                    positionMs = target
                    player.seekTo(target)
                    state.lastInteractionTime = System.currentTimeMillis()
                },
                onSkipPreviousChapter = { prevEpisode?.let { onSwitchEpisode(it, false) } },
                onSkipNextChapter = { nextEpisode?.let { onSwitchEpisode(it, false) } },
                onChapterListToggle = {},
                onInfoToggle = {
                    isProgramInfoOpen = true
                    onSubMenuToggle(false)
                },
                onSettingsToggle = {
                    if (isModern) isModernSettingsOpen = true else onSubMenuToggle(true)
                },
                onAvoidanceObstaclesChanged = { obstacles ->
                    if (obstacles.isNotEmpty()) subtitleAvoidanceObstacles = obstacles
                },
            )
        }

        val quickSwitchSections = remember(episodes, item.id, serverConfig.isReady) {
            if (episodes.size <= 1) {
                emptyList()
            } else {
                val authHeaders = if (serverConfig.isReady) {
                    mapOf(JellyfinAuthHeader.HEADER_NAME to JellyfinAuthHeader.build(serverConfig))
                } else {
                    emptyMap()
                }
                val grouped = episodes.groupBy { it.parentIndexNumber ?: 1 }
                val hasMultipleSeasons = grouped.size > 1
                grouped.entries
                    .sortedBy { it.key }
                    .map { (seasonNum, seasonEpisodes) ->
                        QuickSwitchSection(
                            title = if (hasMultipleSeasons) "シーズン $seasonNum" else "シリーズ",
                            items = seasonEpisodes.map { ep ->
                                val epTitle = buildString {
                                    ep.indexNumber?.let { append("第").append(it).append("話 ") }
                                    append(ep.name)
                                }
                                QuickSwitchEpisodeItem(
                                    id = ep.id,
                                    title = epTitle,
                                    subtitle = if (ep.id == item.id) "再生中" else "",
                                    thumbnailUrl = if (serverConfig.isReady) {
                                        jellyfinPlayerViewModel.getImageUrl(ep.id, "Primary", 320, 180)
                                    } else {
                                        null
                                    },
                                    thumbnailHeaders = authHeaders,
                                    isCurrent = ep.id == item.id,
                                    onSelect = {
                                        if (ep.id != item.id) onSwitchEpisode(ep, false)
                                    },
                                )
                            },
                        )
                    }
            }
        }

        VideoTopSubMenuUI(
            mediaInfo = mediaInfo,
            currentProgram = null,
            seriesPrograms = emptyList(),
            quickPrograms = emptyList(),
            quickSwitchSections = quickSwitchSections,
            quickSelectionSubtitle = "シリーズ / 話数",
            backendType = "",
            konomiIp = "",
            konomiPort = "",
            currentAudioMode = state.currentAudioMode,
            currentSpeed = state.currentSpeed,
            isSubtitleEnabled = state.isSubtitleEnabled,
            subtitleLanguages = emptyList(),
            currentSubtitleLanguageId = 1,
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
            onAudioToggle = cycleAudioTrack,
            onSpeedToggle = {
                cycleRecordedPlaybackSpeed(state, player, onShowToast)
                settingsViewModel.updateVideoPlaybackSpeed(state.currentSpeed)
            },
            onProgramInfo = {
                isProgramInfoOpen = true
                onSubMenuToggle(false)
            },
            onSubtitleToggle = toggleSubtitleTrack,
            subtitleSummary = subtitleSummary,
            onSubtitleSettingsClick = {
                onSubMenuToggle(false)
                isTrackPanelOpen = true
            },
            onSubtitleLanguageToggle = {},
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
            isVisible = isSubMenuOpen && !isPiPMode,
            onCloseMenu = { onSubMenuToggle(false) },
            onPiPRequested = onPiPRequested,
            onScreenOff = {
                onSubMenuToggle(false)
                isScreenOff = true
            },
            capabilities = PlaybackUiCapabilities.Smb,
        )

        AnimatedVisibility(
            visible = isModernSettingsOpen && !isPiPMode,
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
                onAudioToggle = cycleAudioTrack,
                onSpeedToggle = {
                    cycleRecordedPlaybackSpeed(state, player, onShowToast)
                    settingsViewModel.updateVideoPlaybackSpeed(state.currentSpeed)
                },
                onSubtitleToggle = toggleSubtitleTrack,
                subtitleSummary = subtitleSummary,
                onSubtitleSettingsClick = {
                    isModernSettingsOpen = false
                    isTrackPanelOpen = true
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

        if (isTrackPanelOpen && !isPiPMode) {
            JellyfinTrackPanel(
                player = player,
                audioGroups = audioGroups,
                textGroups = textGroups,
                playbackInfo = playbackInfo,
                isSubtitleEnabled = state.isSubtitleEnabled,
                subtitleStyle = smbSubtitleStyle,
                subtitleSize = smbSubtitleSize,
                prevEpisode = prevEpisode,
                nextEpisode = nextEpisode,
                onSelectSubtitleOff = {
                    state.isSubtitleEnabled = false
                    subtitleCues = emptyList()
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    onShowToast("字幕: OFF")
                },
                onSelectSubtitleTrack = { group ->
                    subtitleCues = emptyList()
                    state.isSubtitleEnabled = true
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                        .build()
                },
                onSelectAudioTrack = { group ->
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                        .build()
                },
                onSwitchEpisode = { target ->
                    isTrackPanelOpen = false
                    onSwitchEpisode(target, false)
                },
                onCycleStyle = {
                    val next = smbSubtitleStyle.next()
                    settingsViewModel.updateSmbSubtitleStyle(next.key)
                    onShowToast("字幕スタイル: ${next.label}")
                },
                onCycleSize = {
                    val next = smbSubtitleSize.next()
                    settingsViewModel.updateSmbSubtitleSize(next.key)
                    onShowToast("文字サイズ: ${next.label}")
                },
                onClose = { isTrackPanelOpen = false },
            )
        }

        AnimatedVisibility(
            visible = !isPiPMode && state.crop.mode != PlayerCropMode.HIDDEN,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.zIndex(5f),
        ) {
            VideoLCropOverlay(
                state = state,
                onClose = { closeRecordedLCrop(state) },
            )
        }

        if (isProgramInfoOpen && !isPiPMode) {
            val artTargetId = item.logoItemId ?: item.seriesId ?: item.id
            JellyfinProgramInfoPanel(
                item = item,
                logoUrl = jellyfinPlayerViewModel.getImageUrl(artTargetId, "Logo", 560, 140),
                bannerUrl = jellyfinPlayerViewModel.getImageUrl(artTargetId, "Banner", 800, 160),
                serverConfig = serverConfig,
                closeFocusRequester = programInfoCloseFocusRequester,
                onClose = { isProgramInfoOpen = false },
            )
        }

        if (nextEpisodeTitle != null) {
            AnimatedVisibility(
                visible = showNextEpisodeCountdown && !isSubOverlayOpen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomEnd),
            ) {
                NextEpisodeCountdownOverlay(
                    title = nextEpisodeTitle,
                    progress = nextEpisodeCountdownProgress,
                    onPlayNow = playNextEpisodeNow,
                    onCancel = cancelNextEpisodeCountdown,
                )
            }
        }

        if (isScreenOff && !isPiPMode) {
            PlayerScreenOffOverlay(
                onDismiss = { isScreenOff = false },
            )
        }

        if (!isPiPMode && activeError != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.8f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = activeError,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                playerError = null
                                jellyfinPlayerViewModel.resolvePlayback(item, positionMs)
                            },
                            modifier = Modifier.focusRequester(errorRetryFocusRequester),
                            colors = ButtonDefaults.colors(
                                containerColor = colors.surface,
                                contentColor = colors.textPrimary,
                                focusedContainerColor = colors.textPrimary,
                                focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                            ),
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("再試行")
                        }
                        Button(
                            onClick = onBackPressed,
                            colors = ButtonDefaults.colors(
                                containerColor = colors.surface,
                                contentColor = colors.textPrimary,
                                focusedContainerColor = colors.textPrimary,
                                focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                            ),
                        ) {
                            Text("戻る")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JellyfinTrackPanel(
    player: Player,
    audioGroups: List<Tracks.Group>,
    textGroups: List<Tracks.Group>,
    playbackInfo: JellyfinVodPlaybackInfo?,
    isSubtitleEnabled: Boolean,
    subtitleStyle: SmbSubtitleStyle,
    subtitleSize: SmbSubtitleSize,
    prevEpisode: JellyfinVodItem?,
    nextEpisode: JellyfinVodItem?,
    onSelectSubtitleOff: () -> Unit,
    onSelectSubtitleTrack: (Tracks.Group) -> Unit,
    onSelectAudioTrack: (Tracks.Group) -> Unit,
    onSwitchEpisode: (JellyfinVodItem) -> Unit,
    onCycleStyle: () -> Unit,
    onCycleSize: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val initialFocusRequester = remember { FocusRequester() }
    val isTextDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
    val isSubtitleOff = !isSubtitleEnabled || isTextDisabled || textGroups.none { it.isSelected }

    BackHandler { onClose() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        initialFocusRequester.safeRequestFocusWithRetry(tag = TAG)
    }

    val panelShape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp)
    val panelBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.36f),
                Color.Black.copy(alpha = 0.58f),
            ),
        )
    }
    val selectedTint = if (colors.isDark) colors.accent else Color.White

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.10f))
            .zIndex(20f)
            .onPreviewKeyEvent {
                val code = it.nativeKeyEvent.keyCode
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                    if (it.type == KeyEventType.KeyDown) onClose()
                    true
                } else false
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(380.dp)
                .clip(panelShape)
                .background(panelBrush, panelShape)
                .border(1.dp, Color.White.copy(alpha = 0.16f), panelShape)
                .padding(horizontal = 24.dp, vertical = 28.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Subtitles, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "字幕・トラック設定",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
            Spacer(Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "字幕トラック",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f),
                )
                TrackPanelRow(
                    title = "オフ (OFF)",
                    selected = isSubtitleOff,
                    selectedTint = selectedTint,
                    onClick = onSelectSubtitleOff,
                    modifier = if (isSubtitleOff) Modifier.focusRequester(initialFocusRequester) else Modifier,
                )
                textGroups.forEachIndexed { idx, group ->
                    val format = group.getTrackFormat(0)
                    val label = format.label?.takeIf { it.isNotBlank() }
                        ?: playbackInfo?.subtitleStreams?.getOrNull(idx)?.displayTitle
                        ?: format.language?.let { "字幕 ($it)" }
                        ?: "字幕 ${idx + 1}"
                    val selected = !isSubtitleOff && group.isSelected
                    TrackPanelRow(
                        title = "Sub ${idx + 1} · $label",
                        selected = selected,
                        selectedTint = selectedTint,
                        onClick = { onSelectSubtitleTrack(group) },
                        modifier = if (selected) Modifier.focusRequester(initialFocusRequester) else Modifier,
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = "スタイル設定",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f),
                )
                TrackPanelActionRow(
                    title = "表示スタイル: ${subtitleStyle.label}",
                    subtitle = "押して切り替え",
                    icon = Icons.Default.Palette,
                    onClick = onCycleStyle,
                )
                TrackPanelActionRow(
                    title = "文字サイズ: ${subtitleSize.label}",
                    subtitle = "押して切り替え（小 / 標準 / 大）",
                    icon = Icons.Default.FormatSize,
                    onClick = onCycleSize,
                )

                if (audioGroups.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Audiotrack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = Color.White.copy(alpha = 0.72f),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "音声トラック",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    }
                    audioGroups.forEachIndexed { idx, group ->
                        val label = resolveAudioLabel(group, idx, playbackInfo)
                        TrackPanelRow(
                            title = label,
                            selected = group.isSelected,
                            selectedTint = selectedTint,
                            onClick = { onSelectAudioTrack(group) },
                        )
                    }
                }

                if (prevEpisode != null || nextEpisode != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "エピソード切替",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (prevEpisode != null) {
                            Button(
                                onClick = { onSwitchEpisode(prevEpisode) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.colors(
                                    containerColor = Color.White.copy(alpha = 0.14f),
                                    contentColor = Color.White,
                                    focusedContainerColor = Color.White,
                                    focusedContentColor = Color.Black,
                                ),
                            ) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("前の話", maxLines = 1)
                            }
                        }
                        if (nextEpisode != null) {
                            Button(
                                onClick = { onSwitchEpisode(nextEpisode) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.colors(
                                    containerColor = Color.White.copy(alpha = 0.14f),
                                    contentColor = Color.White,
                                    focusedContainerColor = Color.White,
                                    focusedContentColor = Color.Black,
                                ),
                            ) {
                                Text("次の話", maxLines = 1)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onClose,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.colors(
                    containerColor = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White,
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color.Black,
                ),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("閉じる")
            }
        }
    }
}

@Composable
private fun TrackPanelActionRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = ButtonDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LocalContentColor.current.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun JellyfinCornerLogoBadge(
    itemId: String,
    contentDescription: String,
    logoUrl: String,
    bannerUrl: String,
    serverConfig: JellyfinServerConfig,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var imageTier by remember(itemId, logoUrl, bannerUrl) { mutableIntStateOf(0) }
    var imageLoaded by remember(itemId, logoUrl, bannerUrl) { mutableStateOf(false) }

    val currentArtUrl = when (imageTier) {
        0 -> logoUrl
        1 -> bannerUrl
        else -> ""
    }
    if (currentArtUrl.isBlank()) return

    val imageRequest = remember(currentArtUrl, serverConfig) {
        ImageRequest.Builder(context)
            .data(currentArtUrl)
            .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
            .crossfade(false)
            .build()
    }

    AsyncImage(
        model = imageRequest,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .heightIn(max = 52.dp)
            .widthIn(max = 260.dp)
            .alpha(if (imageLoaded) 1f else 0f)
            .then(if (imageTier == 1) Modifier.clip(RoundedCornerShape(6.dp)) else Modifier),
        onSuccess = { imageLoaded = true },
        onError = {
            imageLoaded = false
            imageTier += 1
        },
    )
}

@Composable
private fun TrackPanelRow(
    title: String,
    selected: Boolean,
    selectedTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = ButtonDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Icon(
            imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected && LocalContentColor.current == Color.White) selectedTint else LocalContentColor.current,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun JellyfinProgramInfoPanel(
    item: JellyfinVodItem,
    logoUrl: String,
    bannerUrl: String,
    serverConfig: JellyfinServerConfig,
    closeFocusRequester: FocusRequester,
    onClose: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    var imageTier by remember(item.id, logoUrl, bannerUrl) { mutableIntStateOf(0) }
    var imageLoaded by remember(item.id, logoUrl, bannerUrl) { mutableStateOf(false) }

    val currentArtUrl = when (imageTier) {
        0 -> logoUrl
        1 -> bannerUrl
        else -> ""
    }
    val imageRequest = remember(currentArtUrl, serverConfig) {
        if (currentArtUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(currentArtUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .crossfade(false)
                .build()
        }
    }

    val titleText = remember(item, imageLoaded) {
        if (imageLoaded && item.isEpisode && !item.seriesName.isNullOrBlank()) {
            val epPrefix = item.indexNumber?.let { "第${it}話 " } ?: ""
            "$epPrefix${item.name}"
        } else {
            buildString {
                if (!item.seriesName.isNullOrBlank() && item.seriesName != item.name) {
                    append(item.seriesName).append(" ")
                }
                if (item.isEpisode && item.indexNumber != null) {
                    append("第").append(item.indexNumber).append("話 ")
                }
                append(item.name)
            }
        }
    }

    val metaLine = remember(item) {
        val durationMin = (item.durationMs / 60_000L).toInt()
        listOfNotNull(
            item.parentIndexNumber?.let { "シーズン$it" },
            item.productionYear?.let { "${it}年" },
            durationMin.takeIf { it > 0 }?.let { "${it}分" },
        ).joinToString(" · ")
    }

    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(15f)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionDown -> {
                            scope.launch {
                                scrollState.animateScrollTo((scrollState.value + 160).coerceAtMost(scrollState.maxValue))
                            }
                            true
                        }
                        Key.DirectionUp -> {
                            scope.launch {
                                scrollState.animateScrollTo((scrollState.value - 160).coerceAtLeast(0))
                            }
                            true
                        }
                        else -> false
                    }
                } else false
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(420.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.88f),
                            Color.Black.copy(alpha = 0.96f),
                        ),
                    ),
                )
                .padding(horizontal = 64.dp, vertical = 28.dp),
        ) {
            // Fixed-height Logo / Banner slot (stays empty placeholder when absent)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.seriesName ?: item.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .heightIn(max = 52.dp)
                            .widthIn(max = 320.dp)
                            .then(if (imageTier == 1) Modifier.clip(RoundedCornerShape(6.dp)) else Modifier),
                        onSuccess = { imageLoaded = true },
                        onError = {
                            imageLoaded = false
                            imageTier += 1
                        },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = titleText,
                color = Color.White,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                lineHeight = 32.sp,
                overflow = TextOverflow.Ellipsis,
            )

            if (metaLine.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelLarge.tnum,
                    color = colors.accent,
                    maxLines = 1,
                )
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState),
            ) {
                Text(
                    text = item.overview.takeIf { it.isNotBlank() } ?: "概要情報はありません。",
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodyLarge,
                    lineHeight = 24.sp,
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Button(
                    onClick = onClose,
                    modifier = Modifier
                        .width(120.dp)
                        .focusRequester(closeFocusRequester),
                    colors = ButtonDefaults.colors(
                        containerColor = Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black,
                    ),
                ) {
                    Text("閉じる")
                }
                Text(
                    text = "上下キーでスクロール · 戻るで閉じる",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.6f),
                )
            }
        }
    }
}

private fun currentPositionMs(player: Player, fallback: Long): Long =
    player.currentPosition.takeUnless { it == C.TIME_UNSET || it < 0L } ?: fallback

private fun resolveAudioLabel(
    group: Tracks.Group,
    index: Int,
    playbackInfo: JellyfinVodPlaybackInfo?,
): String {
    val format = group.getTrackFormat(0)
    return format.label?.takeIf { it.isNotBlank() }
        ?: playbackInfo?.audioStreams?.getOrNull(index)?.displayTitle
        ?: format.language?.let { "音声 ($it)" }
        ?: "音声 ${index + 1}"
}

private fun subtitleMimeType(codec: String?, url: String?): String {
    val lowerCodec = codec?.lowercase().orEmpty()
    val lowerUrl = url?.lowercase().orEmpty()
    return when {
        lowerCodec == "vtt" || lowerCodec == "webvtt" || lowerUrl.contains(".vtt") -> MimeTypes.TEXT_VTT
        lowerCodec == "srt" || lowerCodec == "subrip" || lowerUrl.contains(".srt") -> MimeTypes.APPLICATION_SUBRIP
        lowerCodec == "ass" || lowerCodec == "ssa" || lowerUrl.contains(".ass") || lowerUrl.contains(".ssa") -> MimeTypes.TEXT_SSA
        else -> MimeTypes.TEXT_VTT
    }
}
