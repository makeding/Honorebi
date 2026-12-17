@file:OptIn(androidx.media3.common.util.UnstableApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.player

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.media.SystemMediaSession
import com.beeregg2001.komorebi.ui.player.PlaybackMediaInfo
import com.beeregg2001.komorebi.ui.player.PlaybackUiCapabilities
import com.beeregg2001.komorebi.ui.player.PlayerBufferProfile
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.ui.player.PlayerProfile
import com.beeregg2001.komorebi.ui.player.PlayerRuntime
import com.beeregg2001.komorebi.ui.player.PlayerSurface
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.util.playbackHttpDataSourceFactory
import com.beeregg2001.komorebi.viewmodel.JellyfinPlayerViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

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
            initialPositionMs = activeInitialPositionMs,
            prevEpisode = prevEpisode,
            nextEpisode = nextEpisode,
            onSwitchEpisode = { target ->
                activeItem = target
                activeInitialPositionMs = target.playbackPositionMs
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
    initialPositionMs: Long,
    prevEpisode: JellyfinVodItem?,
    nextEpisode: JellyfinVodItem?,
    onSwitchEpisode: (JellyfinVodItem) -> Unit,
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
    val playerUiMode by settingsViewModel.playerUiMode.collectAsState()
    val videoPlaybackSpeedStr by settingsViewModel.videoPlaybackSpeed.collectAsState()
    val isModern = playerUiMode == "MODERN"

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
    var currentTracks by remember(item.id) { mutableStateOf(Tracks.EMPTY) }
    var isInfoOpen by remember(item.id) { mutableStateOf(false) }
    var isTrackMenuOpen by remember(item.id) { mutableStateOf(false) }

    val rootFocusRequester = remember { FocusRequester() }
    val controlsFocusRequester = remember { FocusRequester() }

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

    DisposableEffect(playerRuntime, item.id) {
        val removeListener = playerRuntime.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    isReady = true
                    if (player.duration > 0L) durationMs = player.duration
                }
                if (playbackState == Player.STATE_ENDED) {
                    if (nextEpisode != null) {
                        onSwitchEpisode(nextEpisode)
                    } else {
                        onShowControlsChange(true)
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                state.isPlayerPlaying = isPlaying
                val info = playbackInfo
                if (hasReportedStart && info != null) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    positionMs = pos
                    jellyfinPlayerViewModel.reportPlaybackProgress(
                        config = serverConfig,
                        info = info,
                        positionMs = pos,
                        isPaused = !isPlaying,
                    )
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playerError = error.localizedMessage ?: "再生中にエラーが発生しました (${error.errorCodeName})"
                onShowControlsChange(true)
            }
        })
        onDispose {
            val pos = runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(positionMs)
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

    // Saved playback speed
    LaunchedEffect(playerRuntime, videoPlaybackSpeedStr) {
        val saved = videoPlaybackSpeedStr.toFloatOrNull()?.takeIf { it in PLAYBACK_SPEEDS } ?: 1.0f
        state.currentSpeed = saved
        player.setPlaybackSpeed(saved)
    }

    // Report Sessions/Playing once ready, and Progress every 10s
    LaunchedEffect(isReady, playbackInfo?.playSessionId) {
        val info = playbackInfo ?: return@LaunchedEffect
        if (!isReady) return@LaunchedEffect
        if (!hasReportedStart) {
            hasReportedStart = true
            val startPos = player.currentPosition.coerceAtLeast(initialPositionMs)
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
            val pos = player.currentPosition.coerceAtLeast(0L)
            positionMs = pos
            jellyfinPlayerViewModel.reportPlaybackProgress(
                config = serverConfig,
                info = info,
                positionMs = pos,
                isPaused = false,
            )
        }
    }

    // Auto-hide controls while playing
    LaunchedEffect(showControls, state.isPlayerPlaying, state.lastInteractionTime, isTrackMenuOpen, isInfoOpen, isPiPMode) {
        if (isPiPMode || isTrackMenuOpen || isInfoOpen) return@LaunchedEffect
        if (showControls && state.isPlayerPlaying) {
            delay(4_500L)
            onShowControlsChange(false)
        }
    }

    // Keep system media session synced for PiP & remote transport
    SystemMediaSession(
        player = player,
        title = item.name,
        subtitle = item.seriesName ?: "Jellyfin",
    )

    val isAnySubOverlayOpen = isSubMenuOpen || isTrackMenuOpen || isInfoOpen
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
        PlaybackMediaInfo(
            stableId = "jellyfin:${item.id}",
            title = displayTitle,
        )
    }

    BackHandler(enabled = !isPiPMode) {
        when {
            isTrackMenuOpen -> isTrackMenuOpen = false
            isInfoOpen -> isInfoOpen = false
            isSubMenuOpen -> onSubMenuToggle(false)
            showControls -> onShowControlsChange(false)
            else -> onBackPressed()
        }
    }

    LaunchedEffect(isPiPMode, isAnySubOverlayOpen) {
        if (!isPiPMode && !isAnySubOverlayOpen) {
            withFrameNanos { }
            rootFocusRequester.safeRequestFocus(TAG)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                state.handleKeyEvent(
                    keyEvent = event,
                    isPiPMode = isPiPMode,
                    isModern = isModern,
                    showControls = showControls,
                    isSubOverlayOpen = isAnySubOverlayOpen || !isReady || state.crop.mode != PlayerCropMode.HIDDEN,
                    chapters = emptyList(),
                    canOpenSceneSearch = false,
                    totalDurationMs = durationMs,
                    getCurrentPositionMs = { player.currentPosition.coerceAtLeast(positionMs) },
                    performSeek = { target ->
                        val clamped = target.coerceIn(0L, durationMs.coerceAtLeast(target))
                        positionMs = clamped
                        player.seekTo(clamped)
                    },
                    triggerSeekingPreview = {},
                    onShowControlsChange = onShowControlsChange,
                    onPiPRequested = onPiPRequested,
                    onBackPressed = onBackPressed,
                    onSceneSearchToggle = {},
                    onSettingsMenuToggle = { isTrackMenuOpen = true },
                    onChapterListToggle = {},
                    onSubMenuToggle = onSubMenuToggle,
                    exoPlayerIsPlaying = player.isPlaying,
                    onPause = player::pause,
                    onPlay = player::play,
                    onSkipPreviousChapter = {
                        prevEpisode?.let(onSwitchEpisode)
                    },
                    onSkipNextChapter = {
                        nextEpisode?.let(onSwitchEpisode)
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
            modifier = Modifier.fillMaxSize(),
        )

        if (!isPiPMode && (isResolving || isBuffering) && resolveError == null && playerError == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = colors.accent)
            }
        }

        val activeError = resolveError ?: playerError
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
                        Button(onClick = {
                            playerError = null
                            jellyfinPlayerViewModel.resolvePlayback(item, positionMs)
                        }) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("再試行")
                        }
                        Button(onClick = onBackPressed) {
                            Text("戻る")
                        }
                    }
                }
            }
        }

        if (!isPiPMode && activeError == null) {
            PlayerControls(
                mediaInfo = mediaInfo,
                capabilities = PlaybackUiCapabilities.Smb,
                timeFormat = timeFormat,
                allComments = emptyList(),
                tiledThumbnailUrl = null,
                isVisible = showControls && !isTrackMenuOpen && !isInfoOpen,
                isSeekingPreviewVisible = false,
                isModernUi = isModern,
                isPlaying = state.isPlayerPlaying,
                playbackSpeed = state.currentSpeed,
                hasChapters = prevEpisode != null || nextEpisode != null,
                initialPositionMs = positionMs,
                totalDurationMs = durationMs,
                initialBufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
                displayPositionMsProvider = { player.currentPosition.coerceAtLeast(0L) },
                displayBufferedPositionMsProvider = { player.bufferedPosition.coerceAtLeast(0L) },
                controlsFocusRequester = controlsFocusRequester,
                onSeekBarFocusChanged = { state.isSeekBarFocused = it },
                onPlayPauseToggle = {
                    if (player.isPlaying) player.pause() else player.play()
                    state.lastInteractionTime = System.currentTimeMillis()
                },
                onSeekBack = {
                    val target = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                    player.seekTo(target)
                    state.lastInteractionTime = System.currentTimeMillis()
                },
                onSeekForward = {
                    val target = (player.currentPosition + 30_000L).coerceAtMost(durationMs.coerceAtLeast(0L))
                    player.seekTo(target)
                    state.lastInteractionTime = System.currentTimeMillis()
                },
                onSkipPreviousChapter = { prevEpisode?.let(onSwitchEpisode) },
                onSkipNextChapter = { nextEpisode?.let(onSwitchEpisode) },
                onChapterListToggle = {},
                onInfoToggle = { isInfoOpen = !isInfoOpen },
                onSettingsToggle = { isTrackMenuOpen = true },
            )
        }

        AnimatedVisibility(
            visible = !isPiPMode && isTrackMenuOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.zIndex(20f),
        ) {
            JellyfinTrackAndEpisodeMenu(
                player = player,
                tracks = currentTracks,
                playbackInfo = playbackInfo,
                currentSpeed = state.currentSpeed,
                prevEpisode = prevEpisode,
                nextEpisode = nextEpisode,
                onSelectSpeed = { speed ->
                    state.currentSpeed = speed
                    player.setPlaybackSpeed(speed)
                    settingsViewModel.updateVideoPlaybackSpeed(speed)
                },
                onSwitchEpisode = { target ->
                    isTrackMenuOpen = false
                    onSwitchEpisode(target)
                },
                onDismiss = { isTrackMenuOpen = false },
            )
        }

        AnimatedVisibility(
            visible = !isPiPMode && isInfoOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.zIndex(20f),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    onClick = { isInfoOpen = false },
                    modifier = Modifier.width(520.dp),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = colors.surface,
                        contentColor = colors.textPrimary,
                    ),
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = colors.textPrimary,
                        )
                        Spacer(Modifier.height(10.dp))
                        playbackInfo?.let { info ->
                            Text(
                                text = "再生方式: ${info.playMethod.apiValue}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.accent,
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        if (item.overview.isNotBlank()) {
                            Text(
                                text = item.overview,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                            )
                            Spacer(Modifier.height(16.dp))
                        }
                        Button(
                            onClick = { isInfoOpen = false },
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text("閉じる")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JellyfinTrackAndEpisodeMenu(
    player: Player,
    tracks: Tracks,
    playbackInfo: JellyfinVodPlaybackInfo?,
    currentSpeed: Float,
    prevEpisode: JellyfinVodItem?,
    nextEpisode: JellyfinVodItem?,
    onSelectSpeed: (Float) -> Unit,
    onSwitchEpisode: (JellyfinVodItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val firstItemRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        firstItemRequester.safeRequestFocus(TAG)
    }

    val audioGroups = remember(tracks) {
        tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    }
    val textGroups = remember(tracks) {
        tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    }
    val isTextDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f)),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Surface(
            onClick = {},
            modifier = Modifier
                .width(420.dp)
                .fillMaxSize()
                .padding(16.dp),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = colors.surface,
                contentColor = colors.textPrimary,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, colors.borderSubtle)),
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "再生設定",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                )

                if (prevEpisode != null || nextEpisode != null) {
                    Text(
                        text = "エピソード切替",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.accent,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (prevEpisode != null) {
                            Button(
                                onClick = { onSwitchEpisode(prevEpisode) },
                                modifier = Modifier.weight(1f).focusRequester(firstItemRequester),
                            ) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("前の話", maxLines = 1)
                            }
                        }
                        if (nextEpisode != null) {
                            Button(
                                onClick = { onSwitchEpisode(nextEpisode) },
                                modifier = Modifier
                                    .weight(1f)
                                    .then(if (prevEpisode == null) Modifier.focusRequester(firstItemRequester) else Modifier),
                            ) {
                                Text("次の話", maxLines = 1)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Default.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // Audio tracks
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Audiotrack, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.accent)
                    Spacer(Modifier.width(6.dp))
                    Text("音声トラック", style = MaterialTheme.typography.labelLarge, color = colors.accent)
                }
                if (audioGroups.isEmpty()) {
                    Text("利用可能な音声トラックがありません", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                } else {
                    audioGroups.forEachIndexed { gIdx, group ->
                        val format = group.getTrackFormat(0)
                        val label = format.label?.takeIf { it.isNotBlank() }
                            ?: playbackInfo?.audioStreams?.getOrNull(gIdx)?.displayTitle
                            ?: format.language?.let { "音声 ($it)" }
                            ?: "音声 ${gIdx + 1}"
                        val selected = group.isSelected
                        val reqMod = if (prevEpisode == null && nextEpisode == null && gIdx == 0) {
                            Modifier.focusRequester(firstItemRequester)
                        } else {
                            Modifier
                        }
                        TrackOptionRow(
                            label = label,
                            selected = selected,
                            modifier = reqMod,
                            onClick = {
                                player.trackSelectionParameters = player.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                                    .build()
                            },
                        )
                    }
                }

                // Subtitle tracks
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ClosedCaption, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.accent)
                    Spacer(Modifier.width(6.dp))
                    Text("字幕トラック", style = MaterialTheme.typography.labelLarge, color = colors.accent)
                }
                TrackOptionRow(
                    label = "字幕オフ",
                    selected = isTextDisabled || textGroups.none { it.isSelected },
                    onClick = {
                        player.trackSelectionParameters = player.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                    },
                )
                textGroups.forEachIndexed { tIdx, group ->
                    val format = group.getTrackFormat(0)
                    val label = format.label?.takeIf { it.isNotBlank() }
                        ?: playbackInfo?.subtitleStreams?.getOrNull(tIdx)?.displayTitle
                        ?: format.language?.let { "字幕 ($it)" }
                        ?: "字幕 ${tIdx + 1}"
                    val selected = !isTextDisabled && group.isSelected
                    TrackOptionRow(
                        label = label,
                        selected = selected,
                        onClick = {
                            player.trackSelectionParameters = player.trackSelectionParameters
                                .buildUpon()
                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                                .build()
                        },
                    )
                }

                // Playback speed
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.accent)
                    Spacer(Modifier.width(6.dp))
                    Text("再生速度", style = MaterialTheme.typography.labelLarge, color = colors.accent)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                        val isSel = kotlin.math.abs(currentSpeed - spd) < 0.01f
                        Surface(
                            onClick = { onSelectSpeed(spd) },
                            modifier = Modifier.weight(1f),
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (isSel) colors.accent.copy(alpha = 0.25f) else colors.background.copy(alpha = 0.5f),
                                contentColor = colors.textPrimary,
                                focusedContainerColor = colors.textPrimary,
                                focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                            ),
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("${spd}x", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("閉じる")
                }
            }
        }
    }
}

@Composable
private fun TrackOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) colors.accent.copy(alpha = 0.2f) else colors.background.copy(alpha = 0.45f),
            contentColor = colors.textPrimary,
            focusedContainerColor = colors.textPrimary,
            focusedContentColor = if (colors.isDark) Color.Black else Color.White,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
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
