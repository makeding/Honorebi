@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.huggy.honorebi.ui.player

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.UserFacingFailure
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.media.SystemMediaSession
import com.beeregg2001.komorebi.media.session.PlayerErrorRecovery
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.player.*
import com.beeregg2001.komorebi.ui.screensaver.TrackPlayerIdle
import com.beeregg2001.komorebi.ui.subtitle.UpdateRecordedCaptionState
import com.beeregg2001.komorebi.ui.subtitle.rememberRecordedCaptionState
import com.beeregg2001.komorebi.ui.video.player.*
import com.beeregg2001.komorebi.util.mmts.B60EventInfo
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.huggy.honorebi.media.local.LocalRecording
import moe.huggy.honorebi.ui.input.RemoteDialog
import moe.huggy.honorebi.ui.input.isConfirmOrNumpadEnter
import com.beeregg2001.komorebi.ui.player.PlayerPlaybackSpeedEffect
import com.beeregg2001.komorebi.ui.video.player.PLAYBACK_SPEEDS
import com.beeregg2001.komorebi.ui.video.player.playerCropTransform
import moe.huggy.honorebi.ui.mobile.LocalMobilePlayer
import moe.huggy.honorebi.ui.mobile.MobilePlayerControls
import moe.huggy.honorebi.ui.mobile.MobilePlayerSettingsConfig
import moe.huggy.honorebi.ui.mobile.rememberMobileAudioTrackOptions

internal fun localBroadcastTime(event: B60EventInfo): String? {
    val start = event.startTimeUnixMilliseconds?.let(Instant::ofEpochMilli)?.atZone(ZoneId.systemDefault()) ?: return null
    val end = event.durationSeconds?.let(start::plusSeconds)
    return start.format(DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")) +
        (end?.format(DateTimeFormatter.ofPattern(" – HH:mm")) ?: "")
}

@Composable
internal fun LocalRecordingScreen(
    recording: LocalRecording,
    playback: PlayerPresentationState,
    settings: SettingsViewModel,
    timeFormat: String,
    suppressChrome: Boolean,
) {
    val mobile = LocalMobilePlayer.current
    val scope = rememberCoroutineScope()
    val state = rememberVideoPlayerState()
    val captions = rememberRecordedCaptionState(recording)
    val fence = remember(recording) { RecordedPlaybackFence(null, { true }, recording) }
    val event by recording.program.collectAsStateWithLifecycle()
    val exclusions by settings.nhkExclusionState.collectAsStateWithLifecycle()
    LaunchedEffect(event, exclusions) {
        val current = event ?: return@LaunchedEffect
        if (settings.nhkExclusionRepository.isExcludedService(current.originalNetworkId, current.serviceId)) {
            playback.leavePlayback()
        }
    }
    val title = event?.title?.takeIf { it.isNotBlank() } ?: recording.name
    val broadcastTime = remember(event) { event?.let(::localBroadcastTime) }
    val subtitleDefault by settings.videoSubtitleDefault.collectAsStateWithLifecycle()
    val videoPlaybackSpeedStr by settings.videoPlaybackSpeed.collectAsStateWithLifecycle()
    LaunchedEffect(subtitleDefault) { state.isSubtitleEnabled = subtitleDefault == "ON" }
    var duration by remember { mutableLongStateOf(0L) }
    var buffering by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf<UserFacingFailure?>(null) }
    val failureText = stringResource(R.string.local_bs4k_play_error)
    val player = rememberManagedExoPlayer(
        controller = playback.session.controller, program = null, localRecording = recording,
        recordedPlaybackFence = fence, isLiveStream = false, vs = state, scope = scope,
        onSubtitleCue = { captions.timeline.offer(captions.timeline.generation, it) },
        subtitleLanguageId = 1, subtitleResetSerial = captions.resetSerial,
        onSubtitleLanguagesChanged = {}, onVideoSizeChanged = { _, _, _ -> },
        onBufferingChanged = { buffering = it },
        onDurationChanged = { duration = it.coerceAtLeast(0) },
        onPlaybackEnded = { playback.showPlayerControls = true },
        dataBroadcastingCallback = recording.events,
        onPlayerErrorRecovery = { _, error ->
            buffering = false
            failure = UserFacingFailure(failureText, error.errorCodeName)
            PlayerErrorRecovery.Handled
        },
        onStopOrDispose = {}, settingsViewModel = settings,
    )
    var playing by remember(player) { mutableStateOf(player.isPlaying) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    LaunchedEffect(player) {
        player.setMediaItem(MediaItem.fromUri(recording.uri))
        val initialPositionMs = playback.session.initialPlaybackPositionMs
        if (initialPositionMs > 0L) player.seekTo(initialPositionMs)
        player.prepare()
        player.play()
    }
    PlayerPlaybackSpeedEffect(
        player = player,
        savedSpeedStr = videoPlaybackSpeedStr,
        playbackSpeeds = PLAYBACK_SPEEDS,
        onSpeedApplied = { state.currentSpeed = it },
    )
    val scheduler = remember(player) { RawMmtsSeekScheduler() }
    var activeSeek by remember(player) { mutableStateOf<Long?>(null) }
    fun scheduleSeek() = scheduler.scheduleCommit(scope, { activeSeek = it }) {
        captions.seek()
        player.seekTo(it)
    }
    if (!recording.isOfflineHls) {
        RecordedRawMmtsSeekEffects(player, recording, activeSeek, scheduler, state, { activeSeek = it }, ::scheduleSeek, {})
    }
    fun seek(ms: Long) {
        if (!player.isCurrentMediaItemSeekable || duration <= 0L) return
        val target = ms.coerceIn(0L, duration)
        if (recording.isOfflineHls) {
            player.seekTo(target)
            return
        }
        state.pendingSeekPositionMs = target
        scheduler.request(target)
        scheduleSeek()
    }
    fun position() = state.pendingSeekPositionMs ?: player.currentPosition
    fun toggle() {
        if (player.playbackState == Player.STATE_ENDED) {
            player.seekTo(0)
            player.play()
        } else if (player.playWhenReady) player.pause() else player.play()
    }
    fun retry() {
        failure = null
        buffering = true
        player.prepare()
        player.play()
    }
    UpdateRecordedCaptionState(captions, state.isSubtitleEnabled, 1, player) { player.currentPosition }
    TrackPlayerIdle(player, title, broadcastTime ?: recording.name)
    SystemMediaSession(
        player, title, subtitle = broadcastTime, isLoading = buffering,
        onSeekRelative = if (duration > 0L) ({ offset -> seek(position() + offset) }) else null,
        onStop = { playback.leavePlayback() },
    )
    val visible = !suppressChrome && !playback.isMiniPlayerMode && playback.showPlayerControls
    var info by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }
    val controlsFocus = remember { FocusRequester() }
    if (mobile == null && !playback.isMiniPlayerMode && !suppressChrome) {
        BackHandler { playback.handleBack() }
        LaunchedEffect(visible, info, settingsOpen, failure) {
            if (!info && !settingsOpen && failure == null) {
                withFrameNanos { }
                (if (visible) controlsFocus else rootFocus).safeRequestFocus()
            }
        }
        LaunchedEffect(visible, playing, interaction, info, settingsOpen) {
            if (visible && playing && !info && !settingsOpen) {
                delay(5_000)
                playback.showPlayerControls = false
            }
        }
    }
    val remote = if (mobile != null || playback.isMiniPlayerMode || suppressChrome) Modifier else Modifier
        .onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            if (key.action != KeyEvent.ACTION_DOWN || failure != null) return@onPreviewKeyEvent false
            interaction++
            when (key.keyCode) {
                KeyEvent.KEYCODE_INFO -> if (key.repeatCount == 0) info = true
                KeyEvent.KEYCODE_MENU -> if (key.repeatCount == 0) settingsOpen = true
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (key.repeatCount == 0) toggle()
                KeyEvent.KEYCODE_MEDIA_PLAY -> player.play()
                KeyEvent.KEYCODE_MEDIA_PAUSE -> player.pause()
                KeyEvent.KEYCODE_MEDIA_REWIND -> seek(position() - 10_000)
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> seek(position() + 30_000)
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (visible) return@onPreviewKeyEvent false
                    seek(position() + if (key.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -10_000 else 30_000)
                }
                else -> {
                    if (visible || !isConfirmOrNumpadEnter(key.keyCode)) return@onPreviewKeyEvent false
                    if (key.repeatCount == 0) playback.showPlayerControls = true
                }
            }
            true
        }
        .focusRequester(rootFocus).focusable()
    Box(Modifier.fillMaxSize().background(Color.Black).then(remote), contentAlignment = Alignment.Center) {
        PlayerSurface(player, Modifier.fillMaxSize().playerCropTransform(state.crop))
        PlayerShellSubtitleLayer(PlayerSubtitleMode.Arib(captions.caption.value, captions.superimpose.value, state.isSubtitleEnabled))
        if (mobile != null) {
            val (audioOptions, currentAudioLabel) = rememberMobileAudioTrackOptions(player)
            MobilePlayerControls(
                mode = mobile, player = player, title = title, buffering = buffering,
                failure = failure?.message, retry = ::retry, subtitles = state.isSubtitleEnabled,
                toggleSubtitles = { state.isSubtitleEnabled = !state.isSubtitleEnabled },
                speed = state.currentSpeed,
                changeSpeed = { speed ->
                    state.currentSpeed = speed
                    player.setPlaybackSpeed(speed)
                    settings.updateVideoPlaybackSpeed(speed)
                },
                durationMs = duration, position = ::position, seek = ::seek,
                settings = MobilePlayerSettingsConfig(
                    audioOptions = audioOptions,
                    currentAudioLabel = currentAudioLabel,
                    crop = state.crop,
                    onPiP = { playback.enterMiniPlayer() },
                ),
            )
        } else if (!suppressChrome && !playback.isMiniPlayerMode) {
            if (failure != null) {
                PlaybackSourceFeedback(PlaybackSourceRequest.Failed(requireNotNull(failure)),
                    onRetry = ::retry, onBack = { playback.leavePlayback() })
            } else {
                if (buffering) PlaybackSourceFeedback(PlaybackSourceRequest.Pending(), onRetry = ::retry)
                if (visible) PlayerControls(
                    mediaInfo = PlaybackMediaInfo(recording.name, title),
                    capabilities = PlaybackUiCapabilities.Smb, timeFormat = timeFormat,
                    allComments = emptyList(), tiledThumbnailUrl = null, isVisible = true,
                    isSeekingPreviewVisible = false, isModernUi = true, isPlaying = playing,
                    hasChapters = false, initialPositionMs = position(), totalDurationMs = duration,
                    initialBufferedPositionMs = player.bufferedPosition, displayPositionMsProvider = ::position,
                    displayBufferedPositionMsProvider = { player.bufferedPosition },
                    controlsFocusRequester = controlsFocus, onSeekBarFocusChanged = {},
                    onPlayPauseToggle = ::toggle, onSeekBack = { seek(position() - 10_000) },
                    onSeekForward = { seek(position() + 30_000) }, onChapterListToggle = {},
                    onInfoToggle = { info = true }, onSettingsToggle = { settingsOpen = true },
                )
            }
            if (info || settingsOpen) {
                val close = { info = false; settingsOpen = false }
                val focus = remember { FocusRequester() }
                RemoteDialog(onDismissRequest = close) {
                    LaunchedEffect(Unit) { focus.safeRequestFocus() }
                    val scroll = rememberScrollState()
                    ThemedDialogSurface(width = 580.dp, modifier = Modifier.onPreviewKeyEvent {
                        val key = it.nativeKeyEvent
                        if (!info || key.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                        val delta = when (key.keyCode) {
                            KeyEvent.KEYCODE_DPAD_UP -> -scroll.viewportSize / 2f
                            KeyEvent.KEYCODE_DPAD_DOWN -> scroll.viewportSize / 2f
                            else -> return@onPreviewKeyEvent false
                        }
                        scope.launch { scroll.animateScrollBy(delta) }
                        true
                    }) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(title)
                                if (info) {
                                    broadcastTime?.let { Text(it) }
                                    event?.description?.takeIf { it.isNotBlank() }?.let { Text(it) }
                                    if (title != recording.name) Text(recording.name)
                                } else {
                                    Button(onClick = { state.isSubtitleEnabled = !state.isSubtitleEnabled }) {
                                        Text(stringResource(R.string.player_subtitles) + if (state.isSubtitleEnabled) " ✓" else "")
                                    }
                                }
                            }
                            Button(onClick = close, modifier = Modifier.focusRequester(focus)) {
                                Text(stringResource(R.string.components_close))
                            }
                        }
                    }
                }
            }
        }
    }
}
