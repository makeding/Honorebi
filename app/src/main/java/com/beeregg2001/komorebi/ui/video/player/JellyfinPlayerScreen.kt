@file:OptIn(androidx.media3.common.util.UnstableApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.player

import moe.huggy.honorebi.media.session.OnDemandPlaybackSession
import moe.huggy.honorebi.media.session.PlaybackSessionController

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import com.beeregg2001.komorebi.ui.subtitle.AssTrackRenderer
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
import com.beeregg2001.komorebi.ui.player.PlayerProgramPanel
import com.beeregg2001.komorebi.ui.player.PlayerShellSubtitleLayer
import com.beeregg2001.komorebi.ui.player.PlayerSubtitleMode
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitlePanel
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSize
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSourceType
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleTrack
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.beeregg2001.komorebi.ui.player.PlayerControlsAutoHideEffect
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.ui.player.PlayerDirectionalSeekCancelEffect
import com.beeregg2001.komorebi.ui.player.PlayerPlaybackSpeedEffect
import com.beeregg2001.komorebi.ui.player.PlayerScreenOffOverlay
import com.beeregg2001.komorebi.ui.player.PlayerScreenOffVideoTrackEffect
import com.beeregg2001.komorebi.ui.player.PlayerSurface
import com.beeregg2001.komorebi.ui.player.PlayerWallClock
import com.beeregg2001.komorebi.ui.player.PlayerZoomOrigin
import com.beeregg2001.komorebi.ui.player.rememberPlayerScreenOffState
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
    controller: PlaybackSessionController,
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
    val loadedSeriesEpisodes by jellyfinPlayerViewModel.seriesEpisodes.collectAsStateWithLifecycle()
    val seriesId = activeItem.seriesId?.takeIf { it.isNotBlank() }
    val shouldLoadSeriesEpisodes = episodes.size <= 1 && activeItem.isEpisode && seriesId != null

    LaunchedEffect(shouldLoadSeriesEpisodes, seriesId) {
        if (shouldLoadSeriesEpisodes) {
            jellyfinPlayerViewModel.ensureSeriesEpisodes(seriesId)
        }
    }

    val effectiveEpisodes = remember(episodes, loadedSeriesEpisodes, activeItem.isEpisode, seriesId) {
        when {
            episodes.size > 1 -> episodes
            activeItem.isEpisode && seriesId != null && loadedSeriesEpisodes?.first == seriesId -> {
                loadedSeriesEpisodes?.second.orEmpty().ifEmpty { episodes }
            }
            else -> episodes
        }
    }

    key(activeItem.id) {
        val currentIdx = remember(activeItem.id, effectiveEpisodes) {
            effectiveEpisodes.indexOfFirst { it.id == activeItem.id }
        }
        val prevEpisode = remember(currentIdx, effectiveEpisodes) {
            if (currentIdx > 0) effectiveEpisodes[currentIdx - 1] else null
        }
        val nextEpisode = remember(currentIdx, effectiveEpisodes) {
            if (currentIdx >= 0 && currentIdx < effectiveEpisodes.lastIndex) effectiveEpisodes[currentIdx + 1] else null
        }

        JellyfinPlayerContent(
            item = activeItem,
            episodes = effectiveEpisodes,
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
            controller = controller,
            settingsViewModel = settingsViewModel,
            jellyfinPlayerViewModel = jellyfinPlayerViewModel,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
private fun JellyfinPlayerContent(
    controller: PlaybackSessionController,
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
    val mobile = moe.huggy.honorebi.ui.mobile.LocalMobilePlayer.current
    val state = rememberVideoPlayerState()

    val timeFormat by settingsViewModel.timeFormat.collectAsStateWithLifecycle()
    val playerClockMode by settingsViewModel.playerClockMode.collectAsStateWithLifecycle()
    val playerUiMode by settingsViewModel.playerUiMode.collectAsStateWithLifecycle()
    val videoPlaybackSpeedStr by settingsViewModel.videoPlaybackSpeed.collectAsStateWithLifecycle()
    val smbSubtitleStyleStr by settingsViewModel.smbSubtitleStyle.collectAsStateWithLifecycle()
    val smbSubtitleSizeStr by settingsViewModel.smbSubtitleSize.collectAsStateWithLifecycle()
    val smbSubtitleStyle = remember(smbSubtitleStyleStr) { SmbSubtitleStyle.fromKey(smbSubtitleStyleStr) }
    val smbSubtitleSize = remember(smbSubtitleSizeStr) { SmbSubtitleSize.fromKey(smbSubtitleSizeStr) }
    val isModern = playerUiMode == "MODERN"

    var isScreenOff by rememberPlayerScreenOffState(isPiPMode)

    val playbackInfo by jellyfinPlayerViewModel.playbackInfo.collectAsStateWithLifecycle()
    val serverConfig by jellyfinPlayerViewModel.serverConfig.collectAsStateWithLifecycle()
    val isResolving by jellyfinPlayerViewModel.isResolving.collectAsStateWithLifecycle()
    val resolveError by jellyfinPlayerViewModel.errorMessage.collectAsStateWithLifecycle()

    var playerError by remember(item.id) { mutableStateOf<String?>(null) }
    var isBuffering by remember(item.id) { mutableStateOf(true) }
    var isReady by remember(item.id) { mutableStateOf(false) }
    var hasReportedStart by remember(item.id) { mutableStateOf(false) }
    var durationMs by remember(item.id) { mutableLongStateOf(item.durationMs) }
    var positionMs by remember(item.id) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var livePlaybackPositionMs by remember(item.id) { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }
    var currentTracks by remember(item.id) { mutableStateOf(Tracks.EMPTY) }
    var subtitleCues by remember(item.id) { mutableStateOf(emptyList<Cue>()) }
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

    val assController = remember(item.id, serverConfig.accessToken, serverConfig.deviceId) {
        com.beeregg2001.komorebi.ui.subtitle.AssTrackController(context)
    }
    val assActive by assController.active.collectAsStateWithLifecycle()
    val playbackSession = remember(item.id, serverConfig.accessToken, serverConfig.deviceId) {
        val httpFactory = playbackHttpDataSourceFactory(context).apply {
            if (serverConfig.isReady) {
                setDefaultRequestProperties(
                    mapOf(JellyfinAuthHeader.HEADER_NAME to JellyfinAuthHeader.build(serverConfig)),
                )
            }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(httpFactory,
            com.beeregg2001.komorebi.ui.subtitle.AssExtractorsFactory(assController))
            .experimentalParseSubtitlesDuringExtraction(false)
        OnDemandPlaybackSession.jellyfin(
            context, mediaSourceFactory, music = false, subtitleRenderer = { AssTrackRenderer(assController) },
        )
    }
    val playerRuntime = playbackSession.runtime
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
        onShowToast(context.getString(if (nextEnabled) R.string.video_subtitle_on else R.string.video_subtitle_off))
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
            val label = resolveAudioLabel(context, nextGroup, nextIdx, playbackInfo)
            onShowToast(context.getString(R.string.video_audio_label, label))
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
                playerError = error.localizedMessage ?: context.getString(R.string.video_playback_error, error.errorCodeName)
                isProgramInfoOpen = false
                isModernSettingsOpen = false
                isTrackPanelOpen = false
                onSubMenuToggle(false)
                onShowControlsChange(true)
            }
        })
        onDispose(playbackSession.bind(controller, afterRelease = assController::close) {
            val pos = runCatching { currentPositionMs(player, positionMs) }.getOrDefault(positionMs)
            positionMs = pos
            val info = playbackInfo
            if (info != null) {
                jellyfinPlayerViewModel.reportPlaybackStopped(serverConfig, info, pos)
            }
            removeListener()
        })
    }

    // Prepare media item once PlaybackInfo is resolved
    LaunchedEffect(playbackInfo?.streamUrl, item.id) {
        val info = playbackInfo ?: return@LaunchedEffect
        playerError = null
        val externalSubs = info.subtitleStreams.filter { !it.externalUrl.isNullOrBlank() }
        val hasExplicitDefaultSub = externalSubs.any { it.isDefault }
        val subtitleConfigs = externalSubs.mapIndexed { index, sub ->
            // External sidecar subtitles (e.g. "未定義 - ASS - 外部") often lack a default flag
            // or language tag, so promote the first one to DEFAULT when none is explicitly marked.
            val shouldDefault = sub.isDefault || (!hasExplicitDefaultSub && index == 0)
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.externalUrl!!))
                .setMimeType(subtitleMimeType(sub.codec, sub.externalUrl))
                .setLanguage(sub.language)
                .setLabel(sub.displayTitle)
                .setSelectionFlags(if (shouldDefault) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        val mediaItem = MediaItem.Builder()
            .setUri(info.streamUrl)
            .setSubtitleConfigurations(subtitleConfigs)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.name).build())
            .build()
        playerRuntime.load(mediaItem, initialPositionMs.coerceAtLeast(0L), playWhenReady = true)
    }

    PlayerPlaybackSpeedEffect(
        player = player,
        savedSpeedStr = videoPlaybackSpeedStr,
        playbackSpeeds = PLAYBACK_SPEEDS,
        onSpeedApplied = { state.currentSpeed = it },
        key = playerRuntime,
    )

    LaunchedEffect(isModern) {
        if (isModern) onSubMenuToggle(false) else isModernSettingsOpen = false
    }

    PlayerScreenOffVideoTrackEffect(player = player, isScreenOff = isScreenOff)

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
    PlayerDirectionalSeekCancelEffect(showControls = showControls, onCancel = state.directionalSeek::cancel)
    PlayerControlsAutoHideEffect(
        isLoading = isResolving || isBuffering || !isReady,
        enabled = !isPiPMode && showControls && state.isPlayerPlaying && !isSubMenuOpen &&
            !isModernSettingsOpen && !isProgramInfoOpen && !isTrackPanelOpen &&
            !state.isSeekBarFocused && !state.directionalSeek.isHolding &&
            state.crop.mode == PlayerCropMode.HIDDEN,
        delayMs = 5_000L,
        lastInteractionTime = state.lastInteractionTime,
        onAutoHide = { onShowControlsChange(false) },
    )

    val displayTitle = remember(item) {
        buildString {
            if (!item.seriesName.isNullOrBlank() && item.seriesName != item.name) {
                append(item.seriesName).append(" ")
            }
            if (item.isEpisode && item.indexNumber != null) {
                append(context.getString(R.string.video_episode_number, item.indexNumber)).append(" ")
            }
            append(item.name)
        }
    }
    val mediaInfo = remember(item.id, displayTitle) {
        PlaybackMediaInfo.jellyfin(item = item, displayTitle = displayTitle)
    }
    val nextEpisodeTitle = remember(nextEpisode) {
        nextEpisode?.let { ep ->
            val epPrefix = ep.indexNumber?.let { context.getString(R.string.video_episode_number, it) + " " } ?: ""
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
                onShowToast(context.getString(R.string.video_speed_changed, clamped))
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
            canChangeSpeed = true,
            isLCropEnabled = state.crop.isEnabled,
            isScreenOff = isScreenOff,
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
        if (mobile != null || isPiPMode || state.crop.mode != PlayerCropMode.HIDDEN || showNextEpisodeCountdown) return@LaunchedEffect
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

    BackHandler(enabled = mobile == null && !isPiPMode) {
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
                if (mobile != null) return@onPreviewKeyEvent false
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
            canFocus = !isPiPMode && !isSubOverlayOpen && activeError == null &&
                state.crop.mode == PlayerCropMode.HIDDEN,
        )

        PlayerShellSubtitleLayer(
            mode = PlayerSubtitleMode.Standard(
                visible = state.isSubtitleEnabled && !assActive,
                embeddedCues = subtitleCues,
                isEmbeddedSelected = true,
                positionMs = livePlaybackPositionMs,
                subtitleStyle = smbSubtitleStyle,
                subtitleSize = smbSubtitleSize,
                avoidanceObstacles = subtitleAvoidanceObstacles,
                avoidanceProgress = subtitleAvoidanceProgress,
            ),
            modifier = Modifier.fillMaxSize(),
        )
        if (assActive && state.isSubtitleEnabled) {
            com.beeregg2001.komorebi.ui.subtitle.AssEmbeddedSubtitleOverlay(
                controller = assController, player = player, fontScale = smbSubtitleSize.fontSizeSp / 26f,
                style = smbSubtitleStyle,
                obstacles = subtitleAvoidanceObstacles,
                progress = subtitleAvoidanceProgress, modifier = Modifier.fillMaxSize(),
            )
        }

        if (mobile != null) {
            mobile.watch.JellyfinFeed(
                item = item,
                episodes = episodes,
                serverConfig = serverConfig,
                imageUrl = jellyfinPlayerViewModel::getImageUrl,
                onSelectEpisode = { target -> onSwitchEpisode(target, false) },
                onNextEpisode = nextEpisode?.let { playNextEpisodeNow },
            )
            val audioOptions = audioGroups.mapIndexed { index, group ->
                val label = resolveAudioLabel(context, group, index, playbackInfo)
                moe.huggy.honorebi.ui.mobile.MobileSettingsOption(
                    id = "jf_audio_$index",
                    label = label,
                    selected = group.isSelected,
                    onSelect = {
                        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
                    },
                )
            }
            val currentAudioLabel = audioOptions.firstOrNull { it.selected }?.label ?: audioOptions.firstOrNull()?.label
            val subtitleOptions = buildList {
                if (textGroups.isNotEmpty()) {
                    add(
                        moe.huggy.honorebi.ui.mobile.MobileSettingsOption(
                            id = "jf_sub_off",
                            label = stringResource(R.string.player_sleep_timer_off),
                            selected = !state.isSubtitleEnabled,
                            onSelect = {
                                state.isSubtitleEnabled = false
                                subtitleCues = emptyList()
                                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
                            },
                        ),
                    )
                }
                textGroups.forEachIndexed { index, group ->
                    val format = group.mediaTrackGroup.getFormat(0)
                    val label = format.label?.takeIf { it.isNotBlank() }
                        ?: playbackInfo?.subtitleStreams?.getOrNull(index)?.displayTitle
                        ?: format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
                        ?: context.getString(R.string.smb_player_embedded_subtitle, index + 1)
                    add(
                        moe.huggy.honorebi.ui.mobile.MobileSettingsOption(
                            id = "jf_sub_$index",
                            label = label,
                            selected = state.isSubtitleEnabled && group.isSelected,
                            onSelect = {
                                subtitleCues = emptyList()
                                state.isSubtitleEnabled = true
                                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
                            },
                        ),
                    )
                }
            }
            val activeSubtitleLabel = subtitleOptions.firstOrNull { it.selected }?.label
                ?: stringResource(R.string.player_sleep_timer_off)
            moe.huggy.honorebi.ui.mobile.MobilePlayerControls(
                mode = mobile, player = player, title = displayTitle, buffering = isResolving || isBuffering,
                failure = activeError, retry = {
                    playerError = null
                    jellyfinPlayerViewModel.resolvePlayback(item, positionMs)
                },
                speed = state.currentSpeed,
                changeSpeed = { speed ->
                    state.currentSpeed = speed
                    player.setPlaybackSpeed(speed)
                    settingsViewModel.updateVideoPlaybackSpeed(speed)
                },
                subtitles = state.isSubtitleEnabled, toggleSubtitles = toggleSubtitleTrack,
                durationMs = durationMs, position = { currentPositionMs(player, positionMs) },
                seek = { target ->
                    val clamped = if (durationMs > 0L) target.coerceIn(0L, durationMs) else target.coerceAtLeast(0L)
                    positionMs = clamped
                    player.seekTo(clamped)
                },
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
                    crop = state.crop,
                    onPiP = onPiPRequested,
                    onNextEpisode = nextEpisode?.let { playNextEpisodeNow },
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

        if (showControls && !isSubOverlayOpen && state.crop.mode == PlayerCropMode.HIDDEN && !isPiPMode && activeError == null) {
            val endTime = remember(timeFormat, player, positionMs, durationMs, state.currentSpeed) {
                { current: ZonedDateTime ->
                    recordedEndTimeLabel(
                        context,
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
                            title = if (hasMultipleSeasons) context.getString(R.string.video_season_spaced, seasonNum) else context.getString(R.string.video_category_series_short),
                            items = seasonEpisodes.map { ep ->
                                val epTitle = buildString {
                                    ep.indexNumber?.let { append(context.getString(R.string.video_episode_number, it)).append(" ") }
                                    append(ep.name)
                                }
                                QuickSwitchEpisodeItem(
                                    id = ep.id,
                                    title = epTitle,
                                    subtitle = if (ep.id == item.id) context.getString(R.string.video_playing) else "",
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
            quickSelectionSubtitle = stringResource(R.string.video_ui_10171479f9ef),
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
                onSelectSubtitleOff = {
                    state.isSubtitleEnabled = false
                    subtitleCues = emptyList()
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    onShowToast(context.getString(R.string.video_subtitle_off))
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
                onCycleStyle = {
                    val next = smbSubtitleStyle.next()
                    settingsViewModel.updateSmbSubtitleStyle(next.key)
                    onShowToast(context.getString(R.string.video_subtitle_style_changed, context.getString(next.label)))
                },
                onCycleSize = {
                    val next = smbSubtitleSize.next()
                    settingsViewModel.updateSmbSubtitleSize(next.key)
                    onShowToast(context.getString(R.string.video_subtitle_size, context.getString(next.label)))
                },
                onClose = { isTrackPanelOpen = false },
            )
        }

        SharedVideoPlayerChromeOverlays(
            state = state,
            isPiPMode = isPiPMode,
            isSubOverlayOpen = isSubOverlayOpen,
            showLoadingNotice = !isPiPMode && (isResolving || isBuffering) && activeError == null && !isSubOverlayOpen,
            nextEpisodeTitle = nextEpisodeTitle,
            showNextEpisodeCountdown = showNextEpisodeCountdown,
            nextEpisodeCountdownProgress = nextEpisodeCountdownProgress,
            onPlayNextEpisodeNow = playNextEpisodeNow,
            onCancelNextEpisodeCountdown = cancelNextEpisodeCountdown,
            isScreenOff = isScreenOff,
            onDismissScreenOff = { isScreenOff = false },
        )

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
                            Text(stringResource(R.string.video_text_fb6cc190949d))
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
                            Text(stringResource(R.string.video_text_8fc7f899161b))
                        }
                    }
                }
            }
        }
    }
}

private fun currentPositionMs(player: Player, fallback: Long): Long =
    player.currentPosition.takeUnless { it == C.TIME_UNSET || it < 0L } ?: fallback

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
