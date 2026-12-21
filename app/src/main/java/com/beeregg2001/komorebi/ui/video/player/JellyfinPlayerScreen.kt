@file:OptIn(androidx.media3.common.util.UnstableApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.player

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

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
    val loadedSeriesEpisodes by jellyfinPlayerViewModel.seriesEpisodes.collectAsState()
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
    val assActive by assController.active.collectAsState()
    val playerRuntime = remember(item.id, serverConfig.accessToken, serverConfig.deviceId) {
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
        PlayerRuntime(
            context = context,
            profile = PlayerProfile(
                buffer = PlayerBufferProfile(
                    minBufferMs = 15_000,
                    maxBufferMs = 50_000,
                    bufferForPlaybackMs = 1_500,
                    bufferForPlaybackAfterRebufferMs = 3_000,
                ),
                assController = assController,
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
        onDispose {
            val pos = currentPositionMs(player, positionMs)
            val info = playbackInfo
            if (info != null) {
                jellyfinPlayerViewModel.reportPlaybackStopped(serverConfig, info, pos)
            }
            removeListener()
            playerRuntime.release()
            assController.close()
        }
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
                prevEpisode = prevEpisode,
                nextEpisode = nextEpisode,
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
                onSwitchEpisode = { target ->
                    isTrackPanelOpen = false
                    onSwitchEpisode(target, false)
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
    val context = LocalContext.current
    val isTextDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
    val isSubtitleOff = !isSubtitleEnabled || isTextDisabled || textGroups.none { it.isSelected }
    val selectedTint = if (colors.isDark) colors.accent else Color.White
    val subtitleTracks = remember(textGroups, playbackInfo) {
        textGroups.mapIndexed { idx, group ->
            val format = group.getTrackFormat(0)
            val label = format.label?.takeIf { it.isNotBlank() }
                ?: playbackInfo?.subtitleStreams?.getOrNull(idx)?.displayTitle
                ?: format.language?.let { context.getString(R.string.video_subtitle_with_language, it) }
                ?: context.getString(R.string.video_subtitle_number, idx + 1)
            SmbSubtitleTrack(
                id = "jf:$idx",
                label = label,
                sourceType = SmbSubtitleSourceType.EMBEDDED,
                embeddedGroupIndex = idx,
            )
        }
    }
    val selectedTrackId = if (isSubtitleOff) null else textGroups.indexOfFirst { it.isSelected }.takeIf { it >= 0 }?.let { "jf:$it" }

    SmbSubtitlePanel(
        tracks = subtitleTracks,
        selectedTrackId = selectedTrackId,
        isSubtitleEnabled = !isSubtitleOff,
        subtitleStyle = subtitleStyle,
        subtitleSize = subtitleSize,
        title = stringResource(R.string.video_ui_a18ef0dc08d6),
        showExternalPicker = false,
        showShiftControl = false,
        onSelectOff = onSelectSubtitleOff,
        onSelectTrack = { track ->
            textGroups.getOrNull(track.embeddedGroupIndex)?.let(onSelectSubtitleTrack)
        },
        onCycleStyle = onCycleStyle,
        onCycleSize = onCycleSize,
        audioSection = if (audioGroups.isNotEmpty()) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Audiotrack,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = Color.White.copy(alpha = 0.72f),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.video_ui_a1e9a7cfd669),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
                audioGroups.forEachIndexed { idx, group ->
                    val label = resolveAudioLabel(context, group, idx, playbackInfo)
                    TrackPanelRow(
                        title = label,
                        selected = group.isSelected,
                        selectedTint = selectedTint,
                        onClick = { onSelectAudioTrack(group) },
                    )
                }
            }
        } else null,
        episodeSection = if (prevEpisode != null || nextEpisode != null) {
            {
                Text(
                    text = stringResource(R.string.video_ui_f6a03c887aac),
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
                            Text(stringResource(R.string.video_text_ead269ebf3aa), maxLines = 1)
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
                            Text(stringResource(R.string.video_text_836809e0dca9), maxLines = 1)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        } else null,
        onClose = onClose,
    )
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

    val localeConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val titleText = remember(item, imageLoaded, localeConfig) {
        if (imageLoaded && item.isEpisode && !item.seriesName.isNullOrBlank()) {
            val epPrefix = item.indexNumber?.let { context.getString(R.string.video_episode_number, it) + " " } ?: ""
            "$epPrefix${item.name}"
        } else {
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
    }

    val metaLine = remember(item, localeConfig) {
        val durationMin = (item.durationMs / 60_000L).toInt()
        listOfNotNull(
            item.parentIndexNumber?.let { context.getString(R.string.video_season, it) },
            item.productionYear?.let { context.getString(R.string.video_year, it) },
            durationMin.takeIf { it > 0 }?.let { context.getString(R.string.video_minutes, it) },
        ).joinToString(" · ")
    }

    val metadataRows = remember(item, localeConfig) {
        val durationMin = (item.durationMs / 60_000L).toInt()
        buildList {
            item.seriesName?.takeIf { it.isNotBlank() }?.let { add(context.getString(R.string.video_category_series_short) to it) }
            val epLabel = when {
                item.parentIndexNumber != null && item.indexNumber != null ->
                    "S${item.parentIndexNumber} E${item.indexNumber}"
                item.indexNumber != null -> context.getString(R.string.video_episode_number, item.indexNumber)
                else -> null
            }
            epLabel?.let { add(context.getString(R.string.video_info_episode) to it) }
            item.productionYear?.let { add(context.getString(R.string.video_info_release_year) to context.getString(R.string.video_year, it)) }
            durationMin.takeIf { it > 0 }?.let { add(context.getString(R.string.video_info_play_duration) to context.getString(R.string.video_minutes, it)) }
            item.communityRating?.takeIf { it > 0f }?.let { add(context.getString(R.string.video_info_rating) to "★ %.1f".format(it)) }
            add(context.getString(R.string.video_info_source) to "Jellyfin")
        }
    }

    BackHandler { onClose() }

    PlayerProgramPanel(
        channelName = item.seriesName?.takeIf { it.isNotBlank() } ?: "Jellyfin",
        logoUrl = "",
        shouldCropLogo = false,
        title = titleText,
        description = item.overview,
        detail = null,
        metadata = metadataRows,
        scrollState = scrollState,
        emptyDescriptionText = stringResource(R.string.video_no_overview),
        emptyDetailText = null,
        modifier = Modifier
            .zIndex(30f)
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
                        Key.Back, Key.Escape -> {
                            onClose()
                            true
                        }
                        else -> false
                    }
                } else false
            },
        header = if (imageRequest != null && imageTier == 0) {
            {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(45.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.seriesName ?: item.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .heightIn(max = 45.dp)
                            .widthIn(max = 320.dp),
                        onSuccess = { imageLoaded = true },
                        onError = {
                            imageLoaded = false
                            imageTier += 1
                        },
                    )
                }
            }
        } else null,
        feedback = {
            Text(
                text = stringResource(R.string.video_ui_a1ac3e00dc18),
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.weight(1f),
            )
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
                Text(stringResource(R.string.video_text_f6c244f98893))
            }
        },
    )
}

private fun currentPositionMs(player: Player, fallback: Long): Long =
    player.currentPosition.takeUnless { it == C.TIME_UNSET || it < 0L } ?: fallback

private fun resolveAudioLabel(
    context: android.content.Context,
    group: Tracks.Group,
    index: Int,
    playbackInfo: JellyfinVodPlaybackInfo?,
): String {
    val format = group.getTrackFormat(0)
    return format.label?.takeIf { it.isNotBlank() }
        ?: playbackInfo?.audioStreams?.getOrNull(index)?.displayTitle
        ?: format.language?.let { context.getString(R.string.video_audio_with_language, it) }
        ?: context.getString(R.string.video_audio_number, index + 1)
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
