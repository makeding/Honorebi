@file:OptIn(
    androidx.media3.common.util.UnstableApi::class,
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package com.beeregg2001.komorebi.ui.video.player

import moe.huggy.honorebi.media.session.OnDemandPlaybackSession
import moe.huggy.honorebi.media.session.PlaybackSessionController

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.media.LocalDeviceInteractive
import com.beeregg2001.komorebi.media.RemotePlaybackCapabilities
import com.beeregg2001.komorebi.media.SystemMediaSession
import com.beeregg2001.komorebi.ui.player.PlayerScreenOffOverlay
import com.beeregg2001.komorebi.ui.player.formatPlayerDurationMillis
import com.beeregg2001.komorebi.ui.screensaver.TrackPlayerIdle
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleListRow
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusListRow
import com.beeregg2001.komorebi.ui.theme.tvCardMarquee
import com.beeregg2001.komorebi.ui.theme.tnum
import com.beeregg2001.komorebi.util.playbackHttpDataSourceFactory
import com.beeregg2001.komorebi.viewmodel.JellyfinAudioPlayerViewModel
import com.beeregg2001.komorebi.viewmodel.formatAudioSpecBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val AUDIO_PREVIOUS_RESTART_THRESHOLD_MS = 3_000L

enum class JellyfinAudioRepeatMode {
    OFF,
    ALL,
    ONE;

    companion object {
        fun fromName(name: String): JellyfinAudioRepeatMode =
            entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) } ?: OFF
    }
}

enum class AudioSidePanelTab {
    LYRICS,
    QUEUE,
}

fun resolveDefaultSidePanelTab(
    isLyricsLoading: Boolean,
    lyrics: List<JellyfinLyricLine>,
    userSelection: AudioSidePanelTab?,
): AudioSidePanelTab {
    if (userSelection != null) return userSelection
    if (isLyricsLoading) return AudioSidePanelTab.LYRICS
    return if (lyrics.any { it.text.isNotBlank() }) {
        AudioSidePanelTab.LYRICS
    } else {
        AudioSidePanelTab.QUEUE
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun JellyfinAudioPlayerScreen(
    controller: PlaybackSessionController,
    queue: List<JellyfinVodItem>,
    unshuffledQueue: List<JellyfinVodItem>,
    currentIndex: Int,
    isShuffled: Boolean = false,
    repeatModeName: String = "OFF",
    initialPositionMs: Long = 0L,
    reloadSerial: Long = 0L,
    isMiniPlayerMode: Boolean = false,
    onEnterMiniPlayer: () -> Unit = {},
    onSelectTrackIndex: (Int) -> Unit = {},
    onSwitchVariant: (JellyfinVodItem, Long) -> Unit = { _, _ -> },
    onNextTrack: () -> Unit = {},
    onPreviousTrack: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onShuffleQueueAndPlay: () -> Unit = {},
    jellyfinConnections: kotlinx.coroutines.flow.Flow<Unit>,
    onCycleRepeat: () -> Unit = {},
    onTrackEnded: () -> Unit = {},
    onBackPressed: () -> Unit,
    onShowToast: (String) -> Unit = {},
    onRegisterAudioTransportActions: ((togglePlayPause: () -> Unit, previous: () -> Unit, next: () -> Unit) -> Unit)? = null,
    viewModel: JellyfinAudioPlayerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val colors = KomorebiTheme.colors
    val repeatMode = remember(repeatModeName) { JellyfinAudioRepeatMode.fromName(repeatModeName) }
    val safeIndex = if (queue.isEmpty()) -1 else currentIndex.coerceIn(0, queue.lastIndex)
    val currentTrack = queue.getOrNull(safeIndex)

    if (currentTrack == null) {
        BackHandler(enabled = !isMiniPlayerMode) { onBackPressed() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0C12))
                .focusProperties { canFocus = !isMiniPlayerMode }
                .onPreviewKeyEvent { event ->
                    if (isMiniPlayerMode) return@onPreviewKeyEvent false
                    if (isBackOrEscapeKey(event)) {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            onBackPressed()
                        }
                        true
                    } else {
                        false
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.video_ui_3938a15367d6),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onBackPressed,
                    enabled = !isMiniPlayerMode,
                    colors = ButtonDefaults.colors(
                        containerColor = Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black,
                    ),
                ) {
                    Text(stringResource(R.string.video_text_8fc7f899161b))
                }
            }
        }
        return
    }

    val playbackInfo by viewModel.playbackInfo.collectAsStateWithLifecycle()
    val serverConfig by viewModel.serverConfig.collectAsStateWithLifecycle()
    val isResolving by viewModel.isResolving.collectAsStateWithLifecycle()
    val resolveError by viewModel.errorMessage.collectAsStateWithLifecycle()
    val lyrics by viewModel.lyrics.collectAsStateWithLifecycle()
    val isLyricsLoading by viewModel.isLyricsLoading.collectAsStateWithLifecycle()
    val activeTrackId by viewModel.activeTrackId.collectAsStateWithLifecycle()
    val favoriteOverrides by viewModel.favoriteOverrides.collectAsStateWithLifecycle()

    val isCurrentFavorite = favoriteOverrides[currentTrack.id] ?: currentTrack.isFavorite
    val isTrackLyricsSynced = activeTrackId == currentTrack.id
    val effectiveLyrics = if (isTrackLyricsSynced) lyrics else emptyList()
    val effectiveLyricsLoading = if (isTrackLyricsSynced) isLyricsLoading else true
    var audioVariant by remember(currentTrack.id) { mutableStateOf<com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAudioVariant?>(null) }
    LaunchedEffect(currentTrack.id) {
        audioVariant = viewModel.getAudioVariant(currentTrack)
    }
    var artistLogoUrl by remember(currentTrack.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(currentTrack.id) {
        artistLogoUrl = viewModel.getArtistLogoUrl(currentTrack)
    }

    var isKaraokeMode by remember { mutableStateOf(false) }
    var autoKaraokeDoneForSession by remember { mutableStateOf(false) }
    val settingsRepository = remember(context) { com.beeregg2001.komorebi.data.resolveSettingsRepository(context) }
    val autoKaraokeMode by settingsRepository.jellyfinAudioAutoKaraokeMode.collectAsStateWithLifecycle(
        initialValue = com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode.OFF,
    )
    var focusQueueOnEntry by remember { mutableStateOf(false) }
    var isKaraokeDrawerOpen by remember { mutableStateOf(false) }
    var isScreenOff by remember { mutableStateOf(false) }
    var showSaveQueueDialog by remember { mutableStateOf(false) }
    val lyricOffsetsByTrack = remember { mutableStateMapOf<String, Long>() }
    val currentLyricOffsetMs = lyricOffsetsByTrack[currentTrack.id] ?: 0L
    LaunchedEffect(isKaraokeMode, isScreenOff) {
        if (!isKaraokeMode || isScreenOff) {
            isKaraokeDrawerOpen = false
        }
    }
    var userSelectedTabForTrack by remember(currentTrack.id) { mutableStateOf<AudioSidePanelTab?>(null) }
    val activeTab = remember(
        effectiveLyricsLoading,
        effectiveLyrics,
        userSelectedTabForTrack,
    ) {
        resolveDefaultSidePanelTab(
            isLyricsLoading = effectiveLyricsLoading,
            lyrics = effectiveLyrics,
            userSelection = userSelectedTabForTrack,
        )
    }

    var playerError by remember { mutableStateOf<String?>(null) }
    var isBuffering by remember { mutableStateOf(true) }
    var isReady by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var playWhenReady by remember { mutableStateOf(true) }
    var variantPlayWhenReady by remember { mutableStateOf<Boolean?>(null) }
    var hasReportedStart by remember(currentTrack.id, safeIndex) { mutableStateOf(false) }
    var hasHandledEndForTrack by remember { mutableStateOf(false) }
    var durationMs by remember { mutableLongStateOf(currentTrack.durationMs) }
    var positionMs by remember { mutableLongStateOf(initialPositionMs.coerceAtLeast(0L)) }

    val isDeviceInteractive = LocalDeviceInteractive.current
    LaunchedEffect(isDeviceInteractive, isMiniPlayerMode) {
        if (!isDeviceInteractive || isMiniPlayerMode) {
            isScreenOff = false
        }
    }

    val activeError = resolveError ?: playerError

    // Single owned PlayerRuntime reused across all track switches in the session.
    val httpFactory = remember { playbackHttpDataSourceFactory(context) }
    val playbackSession = remember {
        val mediaSourceFactory = DefaultMediaSourceFactory(httpFactory)
        OnDemandPlaybackSession.jellyfin(
            context, mediaSourceFactory, music = true,
        )
    }
    val playerRuntime = playbackSession.runtime
    val player = playerRuntime.player
    SideEffect { viewModel.setPlaybackQueue(queue, safeIndex) }
    LaunchedEffect(viewModel) { viewModel.resumeFailures.collect { onShowToast(it) } }
    LaunchedEffect(queue, safeIndex, repeatModeName, isShuffled, isReady) {
        if (isReady && playbackInfo?.itemId == currentTrack.id) viewModel.saveResume(serverConfig, queue, unshuffledQueue, safeIndex, currentAudioPositionMs(player, positionMs), repeatModeName, isShuffled)
    }
    LaunchedEffect(queue, safeIndex) {
        val info = playbackInfo
        if (hasReportedStart && info != null && info.itemId == currentTrack.id) {
            viewModel.reportPlaybackProgress(serverConfig, info, currentAudioPositionMs(player, positionMs), !player.isPlaying)
            viewModel.syncSessionQueue(serverConfig)
        }
    }
    EnforcePlaybackLifecycle(player)

    val latestTrack by rememberUpdatedState(currentTrack)
    val latestPlaybackInfo by rememberUpdatedState(playbackInfo)
    val latestServerConfig by rememberUpdatedState(serverConfig)
    val latestRepeatMode by rememberUpdatedState(repeatMode)
    val latestOnTrackEnded by rememberUpdatedState(onTrackEnded)
    val latestOnNextTrack by rememberUpdatedState(onNextTrack)
    val latestOnPreviousTrack by rememberUpdatedState(onPreviousTrack)
    val latestHasReportedStart by rememberUpdatedState(hasReportedStart)
    val latestQueue by rememberUpdatedState(queue)
    val latestOriginalQueue by rememberUpdatedState(unshuffledQueue)
    val latestIndex by rememberUpdatedState(safeIndex)
    val latestRepeatName by rememberUpdatedState(repeatModeName)
    val latestShuffled by rememberUpdatedState(isShuffled)

    LaunchedEffect(jellyfinConnections, player) {
        jellyfinConnections.collect {
            val info = latestPlaybackInfo
            if (latestHasReportedStart && info != null && info.itemId == latestTrack.id) {
                viewModel.reportPlaybackStarted(
                    latestServerConfig, info, currentAudioPositionMs(player, positionMs), !player.isPlaying,
                )
            }
        }
    }

    val seekToMs: (Long) -> Unit = { targetMs ->
        val clamped = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
        positionMs = clamped
        player.seekTo(clamped)
    }

    val seekRelativeMs: (Long) -> Unit = { deltaMs ->
        val base = currentAudioPositionMs(player, positionMs)
        seekToMs(base + deltaMs)
    }

    val togglePlayPause: () -> Unit = {
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
        }
    }

    val handlePreviousTrack: () -> Unit = {
        val currentPos = currentAudioPositionMs(player, positionMs)
        if (currentPos > AUDIO_PREVIOUS_RESTART_THRESHOLD_MS) {
            seekToMs(0L)
        } else {
            latestOnPreviousTrack()
        }
    }

    val handleNextTrack: () -> Unit = {
        latestOnNextTrack()
    }

    LaunchedEffect(playerRuntime, onRegisterAudioTransportActions) {
        onRegisterAudioTransportActions?.invoke(
            togglePlayPause,
            handlePreviousTrack,
            handleNextTrack,
        )
    }

    // Load stream + lyrics whenever track changes
    LaunchedEffect(currentTrack.id, safeIndex, initialPositionMs, reloadSerial) {
        playerError = null
        isBuffering = true
        isReady = false
        hasReportedStart = false
        hasHandledEndForTrack = false
        durationMs = currentTrack.durationMs
        positionMs = initialPositionMs.coerceAtLeast(0L)
        viewModel.loadTrack(currentTrack, initialPositionMs)
    }


    // Report stopped for the outgoing track when switching tracks or disposing
    DisposableEffect(currentTrack.id, safeIndex, reloadSerial) {
        val trackId = currentTrack.id
        onDispose {
            if (playbackSession.isClosed) return@onDispose
            val info = latestPlaybackInfo
            if (latestHasReportedStart && info != null && info.itemId == trackId) {
                val pos = runCatching { currentAudioPositionMs(player, positionMs) }.getOrDefault(positionMs)
                viewModel.reportPlaybackStopped(latestServerConfig, info, pos)
                viewModel.saveResume(latestServerConfig, queue, unshuffledQueue, safeIndex, pos, repeatModeName, isShuffled)
            }
        }
    }

    // Track switches keep the same runtime and listener.
    DisposableEffect(playerRuntime) {
        val removeListener = playerRuntime.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    isReady = true
                    if (player.duration > 0L) {
                        durationMs = player.duration
                    }
                }
                if (playbackState == Player.STATE_ENDED && isReady) {
                    if (latestRepeatMode == JellyfinAudioRepeatMode.ONE) {
                        positionMs = 0L
                        player.seekTo(0L)
                        player.play()
                    } else if (!hasHandledEndForTrack) {
                        hasHandledEndForTrack = true
                        latestOnTrackEnded()
                    }
                }
            }

            override fun onIsPlayingChanged(nowPlaying: Boolean) {
                isPlaying = nowPlaying
                val info = latestPlaybackInfo
                if (latestHasReportedStart && info != null && info.itemId == latestTrack.id) {
                    val pos = currentAudioPositionMs(player, positionMs)
                    positionMs = pos
                    viewModel.reportPlaybackProgress(
                        config = latestServerConfig,
                        info = info,
                        positionMs = pos,
                        isPaused = !nowPlaying,
                    )
                    viewModel.saveResume(latestServerConfig, latestQueue, latestOriginalQueue, latestIndex, pos, latestRepeatName, latestShuffled)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReadyValue: Boolean, reason: Int) {
                playWhenReady = playWhenReadyValue
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK && latestHasReportedStart) {
                    latestPlaybackInfo?.let { info ->
                        viewModel.reportPlaybackProgress(latestServerConfig, info, newPosition.positionMs, !player.isPlaying)
                        viewModel.saveResume(latestServerConfig, latestQueue, latestOriginalQueue, latestIndex, newPosition.positionMs, latestRepeatName, latestShuffled)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playerError = error.localizedMessage ?: context.getString(R.string.video_playback_error, error.errorCodeName)
            }
        })
        onDispose(playbackSession.bind(controller) {
            val pos = runCatching { currentAudioPositionMs(player, positionMs) }.getOrDefault(positionMs)
            positionMs = pos
            val info = latestPlaybackInfo
            if (latestHasReportedStart && info != null && info.itemId == latestTrack.id) {
                viewModel.reportPlaybackStopped(latestServerConfig, info, pos)
                viewModel.saveResume(
                    latestServerConfig,
                    latestQueue,
                    latestOriginalQueue,
                    latestIndex,
                    pos,
                    latestRepeatName,
                    latestShuffled,
                )
            }
            removeListener()
        })
    }

    // Prepare ExoPlayer media item once resolved for current track
    LaunchedEffect(playbackInfo?.streamUrl, playbackInfo?.itemId, currentTrack.id, safeIndex) {
        val info = playbackInfo ?: return@LaunchedEffect
        if (info.itemId != currentTrack.id || viewModel.playbackInfo.value != info) return@LaunchedEffect
        playerError = null
        if (serverConfig.isReady) {
            httpFactory.setDefaultRequestProperties(
                mapOf(JellyfinAuthHeader.HEADER_NAME to JellyfinAuthHeader.build(serverConfig)),
            )
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(currentTrack.name)
            .setArtist(currentTrack.displayArtist.takeIf { it.isNotBlank() })
            .setAlbumTitle(currentTrack.albumName?.takeIf { it.isNotBlank() })
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build()
        val mediaItem = MediaItem.Builder()
            .setUri(info.streamUrl)
            .setMediaMetadata(metadata)
            .build()
        playerRuntime.load(mediaItem, initialPositionMs.coerceAtLeast(0L), playWhenReady = variantPlayWhenReady ?: true)
        variantPlayWhenReady = null
    }

    // Report Jellyfin playback start
    LaunchedEffect(isReady, playbackInfo?.playSessionId, currentTrack.id) {
        val info = playbackInfo ?: return@LaunchedEffect
        if (!isReady || info.itemId != currentTrack.id || hasReportedStart) return@LaunchedEffect
        hasReportedStart = true
        val startPos = currentAudioPositionMs(player, initialPositionMs)
        viewModel.reportPlaybackStarted(
            config = serverConfig,
            info = info,
            positionMs = startPos,
            isPaused = !player.isPlaying,
        )
    }

    // Report Jellyfin progress every 10s while playing
    LaunchedEffect(isReady, isPlaying, playbackInfo?.playSessionId, currentTrack.id) {
        val info = playbackInfo ?: return@LaunchedEffect
        if (!isReady || !isPlaying || info.itemId != currentTrack.id) return@LaunchedEffect
        while (isActive) {
            delay(10_000L)
            val pos = currentAudioPositionMs(player, positionMs)
            positionMs = pos
            viewModel.reportPlaybackProgress(
                config = serverConfig,
                info = info,
                positionMs = pos,
                isPaused = false,
            )
            viewModel.saveResume(serverConfig, queue, unshuffledQueue, safeIndex, pos, repeatModeName, isShuffled)
        }
    }

    // Position ticker (100ms in Karaoke mode matching KaraFin; 250ms in standard split mode)
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LaunchedEffect(playerRuntime, isPlaying, isKaraokeMode, isMiniPlayerMode, currentTrack.id, lifecycleState, isDeviceInteractive, isScreenOff) {
        if (!shouldSampleAudioDisplay(lifecycleState, isDeviceInteractive, isScreenOff)) return@LaunchedEffect
        while (isActive) {
            positionMs = currentAudioPositionMs(player, positionMs)
            if (player.duration > 0L) {
                durationMs = player.duration
            }
            val intervalMs = when {
                isMiniPlayerMode -> 500L
                isKaraokeMode && isPlaying -> 100L
                isPlaying -> 250L
                else -> 500L
            }
            delay(intervalMs)
        }
    }

    val artworkUrl = remember(currentTrack.effectiveArtworkItemId, serverConfig.normalizedUrl) {
        viewModel.getArtworkUrl(currentTrack, maxWidth = 720, maxHeight = 720)
    }
    val trackSubtitle = remember(currentTrack.displayArtist, currentTrack.albumName) {
        listOfNotNull(
            currentTrack.displayArtist.takeIf { it.isNotBlank() },
            currentTrack.albumName?.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { "Jellyfin Music" }
    }

    TrackPlayerIdle(player, currentTrack.name, trackSubtitle)

    val artworkHeaders = remember(serverConfig) {
        if (serverConfig.isReady) {
            mapOf(JellyfinAuthHeader.HEADER_NAME to JellyfinAuthHeader.build(serverConfig))
        } else {
            emptyMap()
        }
    }

    LaunchedEffect(autoKaraokeMode, isMiniPlayerMode, isScreenOff, isKaraokeMode, playerError, autoKaraokeDoneForSession) {
        if (autoKaraokeDoneForSession || isMiniPlayerMode || isScreenOff || isKaraokeMode || playerError != null) {
            return@LaunchedEffect
        }
        when (autoKaraokeMode) {
            com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode.OFF -> Unit
            com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode.IMMEDIATE -> {
                isKaraokeMode = true
                autoKaraokeDoneForSession = true
            }
            com.beeregg2001.komorebi.data.JellyfinAudioAutoKaraokeMode.AFTER_5S -> {
                delay(5_000L)
                if (!autoKaraokeDoneForSession && !isMiniPlayerMode && !isScreenOff && playerError == null) {
                    isKaraokeMode = true
                    autoKaraokeDoneForSession = true
                }
            }
        }
    }

    SystemMediaSession(
        player = player,
        title = currentTrack.name,
        subtitle = trackSubtitle,
        albumTitle = currentTrack.albumName,
        artworkUrl = artworkUrl.takeIf { it.isNotBlank() },
        artworkHeaders = artworkHeaders,
        mediaType = MediaMetadata.MEDIA_TYPE_MUSIC,
        isLoading = isResolving || isBuffering,
        onPrevious = handlePreviousTrack,
        onNext = handleNextTrack,
        onSeekRelative = seekRelativeMs,
        onStop = onBackPressed,
        remoteCapabilities = RemotePlaybackCapabilities(
            seekTo = seekToMs,
            toggleKaraoke = {
                autoKaraokeDoneForSession = true
                isKaraokeMode = !isKaraokeMode
            },
            toggleScreenOff = {
                isScreenOff = !isScreenOff
            },
            canChangeSpeed = false,
            isKaraokeEnabled = isKaraokeMode,
            isScreenOff = isScreenOff,
        ),
    )

    val backdropUrl = remember(currentTrack.id, currentTrack.albumId, artworkUrl, serverConfig.normalizedUrl) {
        artworkUrl.ifBlank {
            currentTrack.albumId?.takeIf { it.isNotBlank() }?.let { albumId ->
                viewModel.getImageUrl(albumId, maxWidth = 720, maxHeight = 720)
            }.orEmpty()
        }
    }
    val mobile = moe.huggy.honorebi.ui.mobile.LocalMobileMusic.current
    if (mobile != null) {
        moe.huggy.honorebi.ui.mobile.MobileMusic(
            playback = mobile, queue = queue, index = safeIndex, playing = isPlaying,
            position = positionMs, duration = durationMs, artwork = backdropUrl, headers = artworkHeaders,
            serverConfig = serverConfig, artistLogoUrl = artistLogoUrl, lyricsLoading = effectiveLyricsLoading,
            offset = currentLyricOffsetMs, changeOffset = { lyricOffsetsByTrack[currentTrack.id] = it },
            lyrics = effectiveLyrics, favorite = isCurrentFavorite, shuffle = isShuffled, repeat = repeatModeName,
            karaoke = isKaraokeMode, toggleKaraoke = {
                autoKaraokeDoneForSession = true
                isKaraokeMode = !isKaraokeMode
            },
            toggleVariant = audioVariant?.item?.let { variant ->
                {
                    variantPlayWhenReady = player.playWhenReady
                    onSwitchVariant(variant, currentAudioPositionMs(player, positionMs))
                }
            },
            toggle = togglePlayPause, previous = handlePreviousTrack, next = handleNextTrack, seek = seekToMs,
            select = onSelectTrackIndex, cycleRepeat = onCycleRepeat, toggleShuffle = onToggleShuffle,
            toggleFavorite = { viewModel.toggleFavorite(currentTrack, onShowToast) },
            save = { name -> viewModel.saveQueueAsPlaylist(name, queue) },
            error = activeError, retry = { playerError = null; viewModel.loadTrack(currentTrack, positionMs) },
        )
        return
    }
    val handleAudioBack: () -> Unit = {
        when {
            isScreenOff -> isScreenOff = false
            isKaraokeMode -> isKaraokeMode = false
            else -> onEnterMiniPlayer()
        }
    }

    BackHandler(enabled = !isMiniPlayerMode) {
        handleAudioBack()
    }


    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusProperties { canFocus = !isMiniPlayerMode }
            .onPreviewKeyEvent { event ->
                if (isMiniPlayerMode) return@onPreviewKeyEvent false
                val isBackOrEscape = isBackOrEscapeKey(event)
                if (isScreenOff) {
                    if (isBackOrEscape) {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            isScreenOff = false
                        }
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (isBackOrEscape && !isKaraokeDrawerOpen) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        handleAudioBack()
                    }
                    return@onPreviewKeyEvent true
                }
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.MediaPlayPause -> {
                            togglePlayPause()
                            true
                        }
                        Key.MediaPlay -> {
                            player.play()
                            true
                        }
                        Key.MediaPause -> {
                            player.pause()
                            true
                        }
                        Key.MediaNext -> {
                            handleNextTrack()
                            true
                        }
                        Key.MediaPrevious -> {
                            handlePreviousTrack()
                            true
                        }
                        Key.MediaFastForward -> {
                            seekRelativeMs(10_000L)
                            true
                        }
                        Key.MediaRewind -> {
                            seekRelativeMs(-10_000L)
                            true
                        }
                        Key.MediaStop -> {
                            onBackPressed()
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
    ) {
        JellyfinAudioBackdrop(currentTrack.id, backdropUrl, serverConfig)

        if (isKaraokeMode) {
            val canGoPreviousTrack = queue.size > 1 || positionMs > AUDIO_PREVIOUS_RESTART_THRESHOLD_MS
            val canGoNextTrack = queue.size > 1 &&
                (safeIndex < queue.lastIndex || repeatMode != JellyfinAudioRepeatMode.OFF)
            val manualNextTrack = when {
                safeIndex < queue.lastIndex -> queue.getOrNull(safeIndex + 1)
                canGoNextTrack -> queue.firstOrNull()
                else -> null
            }
            val automaticNextTrack = if (repeatMode == JellyfinAudioRepeatMode.ONE) currentTrack else manualNextTrack
            JellyfinAudioKaraokeStage(
                track = currentTrack,
                artworkUrl = backdropUrl,
                artistLogoUrl = artistLogoUrl,
                serverConfig = serverConfig,
                lyrics = effectiveLyrics,
                isLyricsLoading = effectiveLyricsLoading,
                isPlaying = isPlaying,
                isPaused = isReady && !playWhenReady,
                positionMsProvider = { positionMs },
                durationMs = durationMs,
                isMiniPlayerMode = isMiniPlayerMode,
                isScreenOff = isScreenOff,
                hasError = activeError != null,
                canGoPrevious = canGoPreviousTrack,
                canGoNext = canGoNextTrack,
                canShuffleQueue = queue.size > 1,
                manualNextTrack = manualNextTrack,
                automaticNextTrack = automaticNextTrack,
                repeatMode = repeatMode,
                isFavorite = isCurrentFavorite,
                onToggleFavorite = { viewModel.toggleFavorite(currentTrack, onShowToast) },
                onCycleRepeat = onCycleRepeat,
                onShuffleQueueAndPlay = onShuffleQueueAndPlay,
                variantAvailable = audioVariant?.item != null,
                isInstrumental = audioVariant?.instrumental == true,
                onToggleVariant = {
                    audioVariant?.item?.let { variant ->
                        variantPlayWhenReady = player.playWhenReady
                        onSwitchVariant(variant, currentAudioPositionMs(player, positionMs))
                    }
                },
                lyricOffsetMs = currentLyricOffsetMs,
                onLyricOffsetChange = { newOffset ->
                    lyricOffsetsByTrack[currentTrack.id] = newOffset
                },
                onDrawerOpenChange = { isKaraokeDrawerOpen = it },
                onExitKaraoke = { isKaraokeMode = false },
                onShowQueue = {
                    userSelectedTabForTrack = AudioSidePanelTab.QUEUE
                    focusQueueOnEntry = true
                    isKaraokeMode = false
                },
                onScreenOff = { isScreenOff = true },
                onPlayPauseToggle = togglePlayPause,
                onPreviousTrack = handlePreviousTrack,
                onNextTrack = handleNextTrack,
                onSeekToMs = seekToMs,
                onSeekRelativeMs = seekRelativeMs,
            )
        } else {
            StandardAudioSplitContent(
                track = currentTrack,
                artistLogoUrl = artistLogoUrl,
                queue = queue,
                currentIndex = safeIndex,
                artworkUrl = artworkUrl,
                serverConfig = serverConfig,
                specBadge = remember(currentTrack, playbackInfo) {
                    formatAudioSpecBadge(currentTrack, playbackInfo)
                },
                isFavorite = isCurrentFavorite,
                isShuffled = isShuffled,
                repeatMode = repeatMode,
                isPlaying = isPlaying,
                positionMs = positionMs,
                positionMsProvider = { positionMs },
                durationMs = durationMs,
                lyrics = effectiveLyrics,
                lyricOffsetMs = currentLyricOffsetMs,
                isLyricsLoading = effectiveLyricsLoading,
                activeTab = activeTab,
                focusQueueOnEntry = focusQueueOnEntry,
                onQueueFocusConsumed = { focusQueueOnEntry = false },
                isMiniPlayerMode = isMiniPlayerMode,
                isKaraokeMode = isKaraokeMode,
                isScreenOff = isScreenOff,
                hasError = activeError != null,
                onTabChange = { userSelectedTabForTrack = it },
                onSaveQueue = { showSaveQueueDialog = true },
                onBackPressed = onBackPressed,
                onEnterMiniPlayer = onEnterMiniPlayer,
                onEnterKaraoke = { isKaraokeMode = true },
                onScreenOff = { isScreenOff = true },
                onToggleFavorite = { viewModel.toggleFavorite(currentTrack, onShowToast) },
                onToggleShuffle = onToggleShuffle,
                onPreviousTrack = handlePreviousTrack,
                onPlayPauseToggle = togglePlayPause,
                onNextTrack = handleNextTrack,
                onCycleRepeat = onCycleRepeat,
                onSeekToMs = seekToMs,
                onSeekRelativeMs = seekRelativeMs,
                onSelectTrackIndex = onSelectTrackIndex,
                getTrackArtworkUrl = { item -> viewModel.getArtworkUrl(item, maxWidth = 140, maxHeight = 140) },
            )
        }

        if (activeError != null && !isMiniPlayerMode) {
            AudioErrorOverlay(
                errorMessage = activeError,
                onRetry = {
                    playerError = null
                    viewModel.loadTrack(currentTrack, positionMs)
                },
                onBack = onBackPressed,
            )
        }

        if (isScreenOff && !isMiniPlayerMode) {
            PlayerScreenOffOverlay(
                onDismiss = { isScreenOff = false },
            )
        }
        if (showSaveQueueDialog && !isMiniPlayerMode) {
            SaveQueueDialog(
                onSave = { name -> viewModel.saveQueueAsPlaylist(name, queue) },
                onDismiss = { showSaveQueueDialog = false },
                onSaved = { showSaveQueueDialog = false; onShowToast(context.getString(R.string.video_playlist_saved)) },
            )
        }
    }
}

internal fun shouldSampleAudioDisplay(lifecycleState: Lifecycle.State, interactive: Boolean, screenOff: Boolean): Boolean =
    lifecycleState.isAtLeast(Lifecycle.State.STARTED) && interactive && !screenOff

@Composable
private fun StandardAudioSplitContent(
    track: JellyfinVodItem,
    artistLogoUrl: String?,
    queue: List<JellyfinVodItem>,
    currentIndex: Int,
    artworkUrl: String,
    serverConfig: JellyfinServerConfig,
    specBadge: String,
    isFavorite: Boolean,
    isShuffled: Boolean,
    repeatMode: JellyfinAudioRepeatMode,
    isPlaying: Boolean,
    positionMs: Long,
    positionMsProvider: () -> Long,
    durationMs: Long,
    lyrics: List<JellyfinLyricLine>,
    lyricOffsetMs: Long = 0L,
    isLyricsLoading: Boolean,
    activeTab: AudioSidePanelTab,
    focusQueueOnEntry: Boolean,
    onQueueFocusConsumed: () -> Unit,
    isMiniPlayerMode: Boolean,
    isKaraokeMode: Boolean,
    isScreenOff: Boolean,
    hasError: Boolean,
    onTabChange: (AudioSidePanelTab) -> Unit,
    onSaveQueue: () -> Unit,
    onBackPressed: () -> Unit,
    onEnterMiniPlayer: () -> Unit,
    onEnterKaraoke: () -> Unit,
    onScreenOff: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleShuffle: () -> Unit,
    onPreviousTrack: () -> Unit,
    onPlayPauseToggle: () -> Unit,
    onNextTrack: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onSeekRelativeMs: (Long) -> Unit,
    onSelectTrackIndex: (Int) -> Unit,
    getTrackArtworkUrl: (JellyfinVodItem) -> String,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current

    val backBtnRequester = remember { FocusRequester() }
    val stopBtnRequester = remember { FocusRequester() }
    val karaokeBtnRequester = remember { FocusRequester() }
    val screenOffBtnRequester = remember { FocusRequester() }
    val favoriteRequester = remember { FocusRequester() }
    val seekBarRequester = remember { FocusRequester() }
    val shuffleRequester = remember { FocusRequester() }
    val prevRequester = remember { FocusRequester() }
    val playPauseRequester = remember { FocusRequester() }
    val nextRequester = remember { FocusRequester() }
    val repeatRequester = remember { FocusRequester() }
    val lyricsTabRequester = remember { FocusRequester() }
    val queueTabRequester = remember { FocusRequester() }
    val saveQueueRequester = remember { FocusRequester() }
    val queueItemRequester = remember { FocusRequester() }

    LaunchedEffect(isMiniPlayerMode, isKaraokeMode, isScreenOff, hasError) {
        if (!isMiniPlayerMode && !isKaraokeMode && !isScreenOff && !hasError) {
            withFrameNanos { }
            (if (focusQueueOnEntry) queueTabRequester else playPauseRequester).safeRequestFocusWithRetry(
                tag = "AudioPlayerInitialFocus",
                isCurrent = { !isMiniPlayerMode && !isKaraokeMode && !isScreenOff && !hasError },
            )
            if (focusQueueOnEntry) onQueueFocusConsumed()
        }
    }

    val albumFallbackUrl = remember(track.albumId, serverConfig.normalizedUrl) {
        track.albumId?.takeIf { it.isNotBlank() }?.let { albumId ->
            getTrackArtworkUrl(track.copy(id = albumId, hasPrimaryImage = true))
        }.orEmpty()
    }
    var useFallbackCover by remember(track.id, artworkUrl) { mutableStateOf(false) }
    var coverLoadFailed by remember(track.id, artworkUrl, useFallbackCover) { mutableStateOf(false) }
    val effectiveCoverUrl = when {
        useFallbackCover && albumFallbackUrl.isNotBlank() -> albumFallbackUrl
        artworkUrl.isNotBlank() -> artworkUrl
        else -> albumFallbackUrl
    }
    val coverRequest = remember(effectiveCoverUrl, serverConfig) {
        if (effectiveCoverUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(effectiveCoverUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .size(640, 640)
                .build()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 20.dp),
    ) {
        // Main Split Row: Left 42% Artwork + Metadata + Controls | Right 58% Lyrics / Queue
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            // Left Column (~42%)
            Column(
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                // Album Cover + Audio Spec Badge
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .heightIn(max = 196.dp)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (coverRequest != null && !coverLoadFailed) {
                            key(track.id, effectiveCoverUrl) {
                                AsyncImage(
                                    model = coverRequest,
                                    contentDescription = track.albumName ?: track.name,
                                    contentScale = ContentScale.Crop,
                                    onError = {
                                        if (!useFallbackCover && albumFallbackUrl.isNotBlank() && albumFallbackUrl != effectiveCoverUrl) {
                                            useFallbackCover = true
                                        } else {
                                            coverLoadFailed = true
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        } else {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.45f),
                                modifier = Modifier.size(64.dp),
                            )
                        }
                    }

                    if (specBadge.isNotBlank() || artistLogoUrl != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                          if (specBadge.isNotBlank()) Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.10f))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = specBadge,
                                style = MaterialTheme.typography.labelSmall.tnum,
                                color = Color.White.copy(alpha = 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                          ArtistLyricsLogo(artistLogoUrl, serverConfig)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Track Metadata + Favorite Heart
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.tvCardMarquee(true),
                        )
                        val artistAlbum = listOfNotNull(
                            track.displayArtist.takeIf { it.isNotBlank() },
                            track.albumName?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        Text(
                            text = artistAlbum.ifBlank { stringResource(R.string.video_unknown_artist) },
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    AudioTransportIconButton(
                        icon = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        label = stringResource(if (isFavorite) R.string.video_favorite_remove else R.string.video_favorite_add),
                        isActive = isFavorite,
                        activeTint = Color(0xFFFF5C8A),
                        enabled = !isMiniPlayerMode,
                        buttonSize = 42.dp,
                        iconSize = 20.dp,
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .focusRequester(favoriteRequester)
                            .focusProperties {
                                up = FocusRequester.Cancel
                                down = seekBarRequester
                                right = lyricsTabRequester
                            },
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Interactive Progress Seekbar
                AudioInteractiveSeekBar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    isMiniPlayerMode = isMiniPlayerMode,
                    seekBarRequester = seekBarRequester,
                    upTarget = favoriteRequester,
                    downTarget = playPauseRequester,
                    onSeekRelativeMs = onSeekRelativeMs,
                    onPlayPauseToggle = onPlayPauseToggle,
                )

                Spacer(Modifier.height(12.dp))

                // Transport Control Row: [Shuffle] [Prev] [Play/Pause] [Next] [Repeat]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AudioTransportIconButton(
                        icon = Icons.Default.Shuffle,
                        label = stringResource(if (isShuffled) R.string.video_shuffle_on else R.string.video_shuffle_off),
                        isActive = isShuffled,
                        enabled = !isMiniPlayerMode,
                        buttonSize = 42.dp,
                        iconSize = 20.dp,
                        onClick = onToggleShuffle,
                        modifier = Modifier
                            .focusRequester(shuffleRequester)
                            .focusProperties {
                                up = seekBarRequester
                                down = backBtnRequester
                                right = prevRequester
                            },
                    )

                    AudioTransportIconButton(
                        icon = Icons.Default.SkipPrevious,
                        label = stringResource(R.string.video_ui_a704506e16b7),
                        enabled = !isMiniPlayerMode,
                        buttonSize = 44.dp,
                        iconSize = 22.dp,
                        onClick = onPreviousTrack,
                        modifier = Modifier
                            .focusRequester(prevRequester)
                            .focusProperties {
                                up = seekBarRequester
                                down = karaokeBtnRequester
                                left = shuffleRequester
                                right = playPauseRequester
                            },
                    )

                    AudioTransportIconButton(
                        icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        label = stringResource(if (isPlaying) R.string.video_pause else R.string.video_play),
                        isPrimary = true,
                        enabled = !isMiniPlayerMode,
                        buttonSize = 54.dp,
                        iconSize = 28.dp,
                        onClick = onPlayPauseToggle,
                        modifier = Modifier
                            .focusRequester(playPauseRequester)
                            .focusProperties {
                                up = seekBarRequester
                                down = karaokeBtnRequester
                                left = prevRequester
                                right = nextRequester
                            },
                    )

                    AudioTransportIconButton(
                        icon = Icons.Default.SkipNext,
                        label = stringResource(R.string.video_ui_3f3632470ff1),
                        enabled = !isMiniPlayerMode,
                        buttonSize = 44.dp,
                        iconSize = 22.dp,
                        onClick = onNextTrack,
                        modifier = Modifier
                            .focusRequester(nextRequester)
                            .focusProperties {
                                up = seekBarRequester
                                down = screenOffBtnRequester
                                left = playPauseRequester
                                right = repeatRequester
                            },
                    )

                    AudioTransportIconButton(
                        icon = if (repeatMode == JellyfinAudioRepeatMode.ONE) {
                            Icons.Default.RepeatOne
                        } else {
                            Icons.Default.Repeat
                        },
                        label = stringResource(when (repeatMode) {
                            JellyfinAudioRepeatMode.OFF -> R.string.video_repeat_off_label
                            JellyfinAudioRepeatMode.ALL -> R.string.video_repeat_all_label
                            JellyfinAudioRepeatMode.ONE -> R.string.video_repeat_one_label
                        }),
                        isActive = repeatMode != JellyfinAudioRepeatMode.OFF,
                        badgeText = when (repeatMode) {
                            JellyfinAudioRepeatMode.ONE -> "1"
                            JellyfinAudioRepeatMode.ALL -> "ALL"
                            JellyfinAudioRepeatMode.OFF -> null
                        },
                        enabled = !isMiniPlayerMode,
                        buttonSize = 42.dp,
                        iconSize = 20.dp,
                        onClick = onCycleRepeat,
                        modifier = Modifier
                            .focusRequester(repeatRequester)
                            .focusProperties {
                                up = seekBarRequester
                                down = stopBtnRequester
                                left = nextRequester
                            },
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Quick utility actions directly beneath transport controls
                Row(
                    modifier = Modifier.fillMaxWidth().focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.Start),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AudioTransportIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        label = stringResource(R.string.video_ui_8fc7f899161b),
                        enabled = !isMiniPlayerMode,
                        buttonSize = 36.dp,
                        iconSize = 20.dp,
                        onClick = onEnterMiniPlayer,
                        modifier = Modifier.focusRequester(backBtnRequester).focusProperties {
                            up = shuffleRequester
                            down = FocusRequester.Cancel
                            right = screenOffBtnRequester
                        },
                    )
                    Spacer(Modifier.width(5.dp))
                    AudioTransportIconButton(
                        icon = Icons.Default.PowerSettingsNew,
                        label = stringResource(R.string.video_ui_a0bfcbd19033),
                        enabled = !isMiniPlayerMode,
                        buttonSize = 36.dp,
                        iconSize = 20.dp,
                        showLabelOnFocus = true,
                        onClick = onScreenOff,
                        modifier = Modifier.focusRequester(screenOffBtnRequester).focusProperties {
                            up = nextRequester
                            down = FocusRequester.Cancel
                            left = backBtnRequester
                            right = stopBtnRequester
                        },
                    )
                    AudioTransportIconButton(
                        icon = Icons.Default.Stop,
                        label = stringResource(R.string.video_ui_2c13f438de3a),
                        enabled = !isMiniPlayerMode,
                        buttonSize = 36.dp,
                        iconSize = 20.dp,
                        showLabelOnFocus = true,
                        onClick = onBackPressed,
                        modifier = Modifier.focusRequester(stopBtnRequester).focusProperties {
                            up = repeatRequester
                            down = FocusRequester.Cancel
                            left = screenOffBtnRequester
                            right = karaokeBtnRequester
                        },
                    )
                    AudioTransportIconButton(
                        icon = Icons.Default.Lyrics,
                        label = stringResource(R.string.video_ui_0044d43e62f6),
                        enabled = !isMiniPlayerMode,
                        buttonSize = 36.dp,
                        iconSize = 20.dp,
                        onClick = onEnterKaraoke,
                        modifier = Modifier.focusRequester(karaokeBtnRequester).focusProperties {
                            up = playPauseRequester
                            down = FocusRequester.Cancel
                            left = stopBtnRequester
                            right = lyricsTabRequester
                        },
                    )
                    Row(
                        modifier = Modifier.clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(3.dp).focusGroup(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                    SidePanelTabButton(
                        icon = Icons.Default.Lyrics,
                        label = stringResource(R.string.video_ui_1ec50a4025f2),
                        selected = activeTab == AudioSidePanelTab.LYRICS,
                        enabled = !isMiniPlayerMode,
                        onClick = { onTabChange(AudioSidePanelTab.LYRICS) },
                        modifier = Modifier.focusRequester(lyricsTabRequester).focusProperties {
                            left = karaokeBtnRequester
                            right = queueTabRequester
                            if (activeTab == AudioSidePanelTab.QUEUE && queue.isNotEmpty()) up = queueItemRequester
                        },
                    )
                    SidePanelTabButton(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        label = stringResource(R.string.video_queue_count, queue.size),
                        selected = activeTab == AudioSidePanelTab.QUEUE,
                        enabled = !isMiniPlayerMode,
                        onClick = { onTabChange(AudioSidePanelTab.QUEUE) },
                        modifier = Modifier.focusRequester(queueTabRequester).focusProperties {
                            left = lyricsTabRequester
                            if (activeTab == AudioSidePanelTab.QUEUE) right = saveQueueRequester
                            if (activeTab == AudioSidePanelTab.QUEUE && queue.isNotEmpty()) up = queueItemRequester
                        },
                    )
                    }
                }
            }

            // Right Panel (~58%): [歌詞 | 再生キュー]
            Column(
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.38f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                        .focusGroup(),
                ) {
                    when (activeTab) {
                        AudioSidePanelTab.LYRICS -> {
                            val dummySideRequester = remember { FocusRequester() }
                            SplitModeLyricsPanel(
                                lyrics = lyrics,
                                isLoading = isLyricsLoading,
                                positionMsProvider = positionMsProvider,
                                isMiniPlayerMode = isMiniPlayerMode,
                                onSeekToMs = onSeekToMs,
                                firstItemFocusRequester = dummySideRequester,
                                bottomFocusTarget = lyricsTabRequester,
                                leftFocusTarget = repeatRequester,
                                lyricOffsetMs = lyricOffsetMs,
                            )
                        }

                        AudioSidePanelTab.QUEUE -> {
                          Column(Modifier.fillMaxSize()) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                                AudioTransportIconButton(
                                    icon = Icons.Default.PlaylistAdd,
                                    label = stringResource(R.string.video_ui_5cbb7d0698e3),
                                    enabled = !isMiniPlayerMode && queue.isNotEmpty(),
                                    buttonSize = 36.dp,
                                    iconSize = 20.dp,
                                    onClick = onSaveQueue,
                                    modifier = Modifier.focusRequester(saveQueueRequester).focusProperties {
                                        left = queueTabRequester
                                        if (queue.isNotEmpty()) down = queueItemRequester
                                    },
                                )
                            }
                            Box(Modifier.weight(1f)) { AudioQueuePanel(
                                queue = queue,
                                currentIndex = currentIndex,
                                isPlaying = isPlaying,
                                serverConfig = serverConfig,
                                isMiniPlayerMode = isMiniPlayerMode,
                                onSelectTrackIndex = onSelectTrackIndex,
                                firstItemFocusRequester = queueItemRequester,
                                bottomFocusTarget = queueTabRequester,
                                leftFocusTarget = repeatRequester,
                                getTrackArtworkUrl = getTrackArtworkUrl,
                            ) }
                          }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioInteractiveSeekBar(
    positionMs: Long,
    durationMs: Long,
    isMiniPlayerMode: Boolean,
    seekBarRequester: FocusRequester,
    upTarget: FocusRequester,
    downTarget: FocusRequester,
    onSeekRelativeMs: (Long) -> Unit,
    onPlayPauseToggle: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    val trackHeight by animateDpAsState(if (isFocused) 8.dp else 5.dp, label = "audioSeekTrackHeight")
    val thumbSize by animateDpAsState(if (isFocused) 15.dp else 10.dp, label = "audioSeekThumbSize")
    val fraction = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .focusRequester(seekBarRequester)
                .focusProperties {
                    canFocus = !isMiniPlayerMode
                    up = upTarget
                    down = downTarget
                }
                .onFocusChanged { isFocused = it.isFocused }
                .focusable(!isMiniPlayerMode)
                .onPreviewKeyEvent { event ->
                    if (!isFocused || isMiniPlayerMode) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> {
                            if (event.type == KeyEventType.KeyDown) {
                                val step = if (event.nativeKeyEvent.repeatCount >= 4) 30_000L else 10_000L
                                onSeekRelativeMs(-step)
                            }
                            true
                        }
                        Key.DirectionRight -> {
                            if (event.type == KeyEventType.KeyDown) {
                                val step = if (event.nativeKeyEvent.repeatCount >= 4) 30_000L else 10_000L
                                onSeekRelativeMs(step)
                            }
                            true
                        }
                        Key.DirectionCenter, Key.Enter -> {
                            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                                onPlayPauseToggle()
                            }
                            true
                        }
                        else -> false
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White.copy(alpha = 0.24f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .background(if (isFocused) colors.accent else Color.White.copy(alpha = 0.9f)),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight(),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = thumbSize / 2)
                        .size(thumbSize)
                        .clip(CircleShape)
                        .background(if (isFocused) colors.accent else Color.White)
                        .then(
                            if (isFocused) {
                                Modifier.border(2.dp, Color.White, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatPlayerDurationMillis(positionMs),
                style = MaterialTheme.typography.labelMedium.tnum,
                color = Color.White.copy(alpha = 0.84f),
            )
            Text(
                text = formatPlayerDurationMillis(durationMs),
                style = MaterialTheme.typography.labelMedium.tnum,
                color = Color.White.copy(alpha = 0.84f),
            )
        }
    }
}

@Composable
private fun AudioQueuePanel(
    queue: List<JellyfinVodItem>,
    currentIndex: Int,
    isPlaying: Boolean,
    serverConfig: JellyfinServerConfig,
    isMiniPlayerMode: Boolean,
    onSelectTrackIndex: (Int) -> Unit,
    firstItemFocusRequester: FocusRequester,
    bottomFocusTarget: FocusRequester,
    leftFocusTarget: FocusRequester,
    getTrackArtworkUrl: (JellyfinVodItem) -> String,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val listState = rememberLazyListState()

    LaunchedEffect(currentIndex) {
        if (currentIndex in queue.indices) {
            listState.animateScrollToItem((currentIndex - 2).coerceAtLeast(0))
        }
    }

    if (queue.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.video_ui_8d65aed46118),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.65f),
            )
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        itemsIndexed(
            items = queue,
            key = { idx, item -> "${idx}_${item.id}" },
        ) { index, item ->
            val isCurrent = index == currentIndex
            val artUrl = remember(item.effectiveArtworkItemId, serverConfig.normalizedUrl) {
                getTrackArtworkUrl(item)
            }
            val artRequest = remember(artUrl, serverConfig) {
                if (artUrl.isBlank()) {
                    null
                } else {
                    ImageRequest.Builder(context)
                        .data(artUrl)
                        .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                        .size(120, 120)
                        .crossfade(true)
                        .build()
                }
            }

            Surface(
                onClick = { onSelectTrackIndex(index) },
                enabled = !isMiniPlayerMode,
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(TvCardRadiusListRow)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isCurrent) {
                        colors.accent.copy(alpha = 0.16f)
                    } else {
                        Color.White.copy(alpha = 0.04f)
                    },
                    focusedContainerColor = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White,
                    focusedContentColor = Color.White,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = if (isCurrent) {
                        Border(
                            border = BorderStroke(1.dp, colors.accent.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(TvCardRadiusListRow),
                        )
                    } else {
                        Border.None
                    },
                    focusedBorder = Border(
                        border = BorderStroke(TvCardFocusBorderWidth, colors.accent),
                        shape = RoundedCornerShape(TvCardRadiusListRow),
                    ),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (index == currentIndex.coerceIn(queue.indices)) Modifier.focusRequester(firstItemFocusRequester) else Modifier)
                    .focusProperties {
                        canFocus = !isMiniPlayerMode
                        left = leftFocusTarget
                        right = bottomFocusTarget
                        if (index == queue.lastIndex) down = bottomFocusTarget
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier.width(28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isCurrent) {
                            AnimatedEqualizerIndicator(
                                isPlaying = isPlaying,
                                barColor = colors.accent,
                            )
                        } else {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelMedium.tnum,
                                color = Color.White.copy(alpha = 0.55f),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.08f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (artRequest != null) {
                            AsyncImage(
                                model = artRequest,
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.45f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            color = if (isCurrent) Color.White else Color.White.copy(alpha = 0.9f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val artist = item.displayArtist
                        if (artist.isNotBlank()) {
                            Text(
                                text = artist,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (item.durationMs > 0L) {
                        Text(
                            text = formatPlayerDurationMillis(item.durationMs),
                            style = MaterialTheme.typography.labelSmall.tnum,
                            color = Color.White.copy(alpha = 0.62f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedEqualizerIndicator(
    isPlaying: Boolean,
    barColor: Color,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "queueEq")
    val bar1 by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq1",
    )
    val bar2 by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq2",
    )
    val bar3 by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(360, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq3",
    )

    val heights = if (isPlaying) {
        listOf(bar1, bar2, bar3)
    } else {
        listOf(0.45f, 0.7f, 0.35f)
    }

    Row(
        modifier = modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        heights.forEach { ratio ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(ratio)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(barColor),
            )
        }
    }
}

@Composable
private fun SidePanelTabButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Color.White.copy(alpha = 0.86f),
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(
                BorderStroke(TvCardFocusBorderWidth, colors.accent),
                shape = RoundedCornerShape(999.dp),
            ),
        ),
        modifier = modifier.onFocusChanged { isFocused = it.isFocused },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isFocused -> Color.Black.copy(alpha = 0.72f)
                                else -> colors.accent
                            },
                        ),
                )
            }
        }
    }
}

@Composable
internal fun AudioTransportIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    isPrimary: Boolean = false,
    isActive: Boolean = false,
    activeTint: Color? = null,
    badgeText: String? = null,
    enabled: Boolean = true,
    showLabelOnFocus: Boolean = false,
) {
    val colors = KomorebiTheme.colors
    val shape = CircleShape
    val resolvedActiveTint = activeTint ?: colors.accent
    var isFocused by remember { mutableStateOf(false) }

    Box(modifier = modifier.size(buttonSize)) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = when {
                isPrimary -> Color.White.copy(alpha = 0.12f)
                isActive -> resolvedActiveTint.copy(alpha = 0.22f)
                else -> Color.White.copy(alpha = 0.12f)
            },
            focusedContainerColor = if (isPrimary) Color.White else Color(0xFF2E3244),
            contentColor = when {
                !enabled -> Color.White.copy(alpha = 0.35f)
                isPrimary -> Color.White
                isActive -> resolvedActiveTint
                else -> Color.White
            },
            focusedContentColor = if (isPrimary) Color.Black else Color.White,
        ),
        border = ClickableSurfaceDefaults.border(
            border = if (isActive && !isPrimary) {
                Border(BorderStroke(1.dp, resolvedActiveTint.copy(alpha = 0.65f)), shape = shape)
            } else {
                Border.None
            },
            focusedBorder = Border(
                BorderStroke(TvCardFocusBorderWidth, colors.accent),
                shape = shape,
            ),
        ),
        modifier = Modifier.fillMaxSize().onFocusChanged { isFocused = it.isFocused },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(iconSize),
            )
            if (badgeText != null) {
                Text(
                    text = badgeText,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 2.dp),
                )
            }
        }
    }
    if (showLabelOnFocus && isFocused) {
        val offset = with(LocalDensity.current) { -32.dp.roundToPx() }
        Popup(alignment = Alignment.TopCenter, offset = IntOffset(0, offset), properties = PopupProperties(focusable = false)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF2E3244)).padding(horizontal = 8.dp, vertical = 5.dp),
            )
        }
    }
    }
}

@Composable
private fun AudioErrorOverlay(
    errorMessage: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val retryRequester = remember { FocusRequester() }
    LaunchedEffect(errorMessage) {
        retryRequester.safeRequestFocusWithRetry("AudioErrorOverlay")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .onPreviewKeyEvent { event ->
                if (isBackOrEscapeKey(event)) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        onBack()
                    }
                    true
                } else {
                    false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 48.dp),
        ) {
            Text(
                text = errorMessage,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier.focusRequester(retryRequester),
                    colors = ButtonDefaults.colors(
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black,
                    ),
                ) {
                    Text(stringResource(R.string.video_text_fb6cc190949d))
                }
                Button(
                    onClick = onBack,
                    colors = ButtonDefaults.colors(
                        containerColor = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black,
                    ),
                ) {
                    Text(stringResource(R.string.video_text_8fc7f899161b))
                }
            }
        }
    }
}

private fun currentAudioPositionMs(player: Player, fallback: Long): Long =
    player.currentPosition.takeUnless { it == C.TIME_UNSET || it < 0L } ?: fallback

/**
 * Extracts a rich ambient theme color from album artwork while rejecting washed-out whites
 * and capping luminance so white karaoke lyrics remain high-contrast.
 */
private suspend fun extractCoverThemeColor(bitmap: Bitmap): Color = withContext(Dispatchers.Default) {
    if (bitmap.width <= 0 || bitmap.height <= 0) return@withContext Color(0xFF0E1320)
    val grid = 16
    val pixels = ArrayList<Int>(grid * grid)
    for (y in 0 until grid) {
        for (x in 0 until grid) {
            val px = (bitmap.width * (x + 0.5f) / grid).toInt().coerceIn(0, bitmap.width - 1)
            val py = (bitmap.height * (y + 0.5f) / grid).toInt().coerceIn(0, bitmap.height - 1)
            pixels += bitmap.getPixel(px, py)
        }
    }
    val hsv = FloatArray(3)
    val vividNonWhite = pixels.filter { pixel ->
        android.graphics.Color.colorToHSV(pixel, hsv)
        hsv[1] >= 0.18f && hsv[2] in 0.12f..0.88f
    }
    val nonWhite = pixels.filter { pixel ->
        android.graphics.Color.colorToHSV(pixel, hsv)
        !(hsv[2] > 0.84f && hsv[1] < 0.22f)
    }
    val selected = when {
        vividNonWhite.size >= pixels.size / 10 -> vividNonWhite
        nonWhite.size >= pixels.size / 10 -> nonWhite
        else -> return@withContext Color(0xFF141926)
    }
    var weightTotal = 0f
    var red = 0f
    var green = 0f
    var blue = 0f
    selected.forEach { pixel ->
        android.graphics.Color.colorToHSV(pixel, hsv)
        val weight = 0.35f + hsv[1] * 1.45f + hsv[2] * 0.20f
        weightTotal += weight
        red += android.graphics.Color.red(pixel) * weight
        green += android.graphics.Color.green(pixel) * weight
        blue += android.graphics.Color.blue(pixel) * weight
    }
    if (weightTotal <= 0f) return@withContext Color(0xFF141926)
    val avgRgb = android.graphics.Color.rgb(
        (red / weightTotal).toInt().coerceIn(0, 255),
        (green / weightTotal).toInt().coerceIn(0, 255),
        (blue / weightTotal).toInt().coerceIn(0, 255),
    )
    android.graphics.Color.colorToHSV(avgRgb, hsv)
    // Keep color vivid enough to tint the stage while clamping brightness away from white.
    hsv[1] = hsv[1].coerceIn(0.20f, 0.85f)
    hsv[2] = (hsv[2] * 0.65f).coerceIn(0.12f, 0.38f)
    Color(android.graphics.Color.HSVToColor(hsv))
}

@Composable
internal fun JellyfinAudioBackdrop(
    trackId: String,
    backdropUrl: String,
    serverConfig: JellyfinServerConfig,
) {
    val context = LocalContext.current
    var extractedThemeColor by remember(backdropUrl) { mutableStateOf(Color(0xFF0E1320)) }
    val animatedBackdropColor by animateColorAsState(
        targetValue = extractedThemeColor,
        animationSpec = tween(durationMillis = 480),
        label = "audioBackdropColor",
    )
    val coroutineScope = rememberCoroutineScope()
    val backdropRequest = remember(backdropUrl, serverConfig) {
        if (backdropUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(backdropUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .size(480, 480)
                .allowHardware(false)
                .build()
        }
    }

    Box(Modifier.fillMaxSize().background(animatedBackdropColor)) {
        // Ambient cover-tinted blurred artwork backdrop with KaraFin-style color extraction + vignette
        if (backdropRequest != null) {
            key(trackId, backdropUrl) {
                AsyncImage(
                    model = backdropRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { success ->
                        val bitmap = (success.result.drawable as? BitmapDrawable)?.bitmap
                        if (bitmap != null) {
                            val urlKey = backdropUrl
                            coroutineScope.launch {
                                val sampled = extractCoverThemeColor(bitmap)
                                if (urlKey == backdropUrl) {
                                    extractedThemeColor = sampled
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(48.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.58f),
                        0.48f to animatedBackdropColor.copy(alpha = 0.50f),
                        1f to Color.Black.copy(alpha = 0.82f),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0f to Color.Black.copy(alpha = 0.34f),
                        0.5f to animatedBackdropColor.copy(alpha = 0.14f),
                        1f to Color.Black.copy(alpha = 0.44f),
                    ),
                ),
        )
    }
}
