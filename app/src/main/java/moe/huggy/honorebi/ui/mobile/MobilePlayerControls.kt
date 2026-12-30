package moe.huggy.honorebi.ui.mobile

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import com.beeregg2001.komorebi.ui.live.LiveProgramTimeline
import com.beeregg2001.komorebi.ui.video.player.PLAYBACK_SPEEDS
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Locale
import kotlin.math.abs

/** The playback scene owns transport; the mobile host owns presentation and panels. */
internal class MobilePlayerMode(
    val watch: MobileWatchState,
    val timeline: LiveProgramTimeline?,
    val fullScreen: Boolean,
    val mini: Boolean,
    val osPip: Boolean,
    val commentBasePx: Float,
    val cast: ((Long) -> Unit)?,
    val toggleFullScreen: () -> Unit,
    val minimize: () -> Unit,
    val expand: () -> Unit,
    val close: () -> Unit,
    val onDragProgress: (Float?) -> Unit = {},
)

internal val LocalMobilePlayer = compositionLocalOf<MobilePlayerMode?> { null }

/** Both the broadcast video plane and its ARIB overlays use this centered viewport. */
internal fun Modifier.mobileBroadcastViewport(): Modifier = wrapContentSize().aspectRatio(16f / 9f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MobilePlayerControls(
    mode: MobilePlayerMode,
    player: Player?,
    title: String,
    buffering: Boolean,
    failure: String?,
    retry: () -> Unit,
    qualities: List<StreamQuality> = emptyList(),
    quality: StreamQuality? = null,
    selectQuality: ((StreamQuality) -> Unit)? = null,
    subtitles: Boolean,
    toggleSubtitles: () -> Unit,
    comments: Boolean = false,
    toggleComments: (() -> Unit)? = null,
    logo: String = "",
    goLive: (() -> Unit)? = null,
    audio: AudioMode? = null,
    toggleAudio: (() -> Unit)? = null,
    speed: Float? = null,
    changeSpeed: ((Float) -> Unit)? = null,
    more: (@Composable (() -> Unit) -> Unit)? = null,
    previous: (() -> Unit)? = null,
    next: (() -> Unit)? = null,
    durationMs: Long = 0L,
    position: () -> Long = { 0L },
    seek: ((Long) -> Unit)? = null,
) {
    if (mode.osPip) return
    var playing by remember(player) { mutableStateOf(player?.playWhenReady == true) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playing = playWhenReady
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    fun toggle() {
        if (player != null) {
            if (player.playWhenReady) player.pause() else {
                if (player.playbackState == Player.STATE_ENDED) seek?.invoke(0L)
                player.play()
            }
        }
    }
    var visible by remember(player, mode.mini, mode.fullScreen) { mutableStateOf(true) }
    var menu by remember(mode.mini) { mutableStateOf(false) }
    var dragging by remember(player) { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    val canSeek = seek != null && durationMs > 0L
    var skipTarget by remember(player, mode.watch) { mutableStateOf<Long?>(null) }
    var skipSeconds by remember(player, mode.watch) { mutableIntStateOf(0) }
    fun skip(forward: Boolean) {
        if (canSeek) {
            val step = if (forward) 10 else -10
            val target = ((skipTarget ?: position()) + step * 1000L).coerceIn(0L, durationMs)
            skipTarget = target
            skipSeconds += step
            seek.invoke(target)
        } else if (forward) next?.invoke() else previous?.invoke()
        interaction++
    }
    LaunchedEffect(skipTarget, skipSeconds) {
        if (skipTarget != null) {
            delay(800)
            skipTarget = null
            skipSeconds = 0
        }
    }
    val skipNow by rememberUpdatedState<(Boolean) -> Unit>(::skip)
    val currentMode by rememberUpdatedState(mode)
    val currentSpeed by rememberUpdatedState(speed)
    val currentChangeSpeed by rememberUpdatedState(changeSpeed)
    var holdFastForward by remember(player, mode.mini) { mutableStateOf(false) }
    LaunchedEffect(visible, playing, buffering, dragging, menu, interaction, mode.mini, mode.fullScreen) {
        if (visible && playing && !buffering && !dragging && !menu) {
            delay(3000)
            visible = false
        }
    }
    val liveLabel = stringResource(R.string.mobile_go_live)
    val transport: @Composable RowScope.() -> Unit = {
        if (failure != null) {
            Text(failure, Modifier.weight(1f), color = Color.White, maxLines = if (mode.mini) 2 else 4,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = retry) { Text(stringResource(R.string.player_retry), color = Color.White) }
        } else {
            if (canSeek || previous != null) Control(
                if (canSeek) Icons.Default.Replay10 else Icons.Default.SkipPrevious,
                if (canSeek) R.string.mobile_rewind else R.string.mobile_previous,
                { skip(false) },
            )
            if (buffering) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = Color.White)
            } else Control(
                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                if (playing) R.string.video_pause else R.string.video_play,
                { toggle(); interaction++ },
            )
            if (canSeek || next != null) Control(
                if (canSeek) Icons.Default.Forward10 else Icons.Default.SkipNext,
                if (canSeek) R.string.mobile_forward else R.string.mobile_next,
                { skip(true) },
            )
        }
    }
    val liveButton: @Composable () -> Unit = {
        if (goLive != null) Text(
            "● LIVE", color = Color.White, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.semantics { contentDescription = liveLabel }
                .clickable { goLive(); interaction++ }.padding(horizontal = 10.dp, vertical = 14.dp),
        )
    }
    Box(Modifier.fillMaxSize().zIndex(8f)) {
        // A sibling behind the controls: drags starting on buttons or the slider are never swipes.
        Box(Modifier.matchParentSize()
            .pointerInput(player, mode.mini, mode.fullScreen, canSeek) {
                detectTapGestures(
                    onTap = { visible = !visible },
                    onDoubleTap = if (mode.mini) null else { point -> skipNow(point.x >= size.width / 2) },
                    onPress = {
                        val setter = currentChangeSpeed
                        val base = currentSpeed
                        if (!mode.mini && canSeek && setter != null && base != null) {
                            coroutineScope {
                                val boostJob = launch {
                                    delay(380L)
                                    holdFastForward = true
                                    setter(2.0f)
                                }
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    boostJob.cancel()
                                    if (holdFastForward) {
                                        holdFastForward = false
                                        setter(base)
                                    }
                                }
                            }
                        } else {
                            tryAwaitRelease()
                        }
                    },
                )
            }
            .pointerInput(mode.mini, mode.fullScreen) {
                if (mode.fullScreen) return@pointerInput
                val velocity = VelocityTracker()
                var distance = 0f
                val dragSpanPx = 260.dp.toPx()
                detectVerticalDragGestures(
                    onDragStart = { distance = 0f; velocity.resetTracking() },
                    onVerticalDrag = { change, delta ->
                        distance += delta
                        velocity.addPosition(change.uptimeMillis, change.position)
                        val fraction = if (currentMode.mini) {
                            (1f + distance / dragSpanPx).coerceIn(0f, 1f)
                        } else {
                            (distance / dragSpanPx).coerceIn(0f, 1f)
                        }
                        currentMode.onDragProgress(fraction)
                    },
                    onDragCancel = { currentMode.onDragProgress(null) },
                    onDragEnd = {
                        val speed = velocity.calculateVelocity().y
                        val threshold = if (mode.mini) 40.dp else 84.dp
                        val flick = abs(distance) >= 24.dp.toPx() && abs(speed) >= 380.dp.toPx() && speed * distance > 0
                        if (abs(distance) >= threshold.toPx() || flick) {
                            when {
                                mode.mini && distance < 0 -> currentMode.expand()
                                mode.mini -> currentMode.close()
                                distance > 0 -> currentMode.minimize()
                            }
                        }
                        currentMode.onDragProgress(null)
                    },
                )
            })
        if (holdFastForward) {
            Text(
                "2.0x ▶▶",
                Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = .72f))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (!visible && failure == null && !(mode.mini && !playing)) {
            if (buffering) CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = Color.White)
            if (skipSeconds != 0) SkipNotice(skipSeconds, Modifier.align(Alignment.Center))
            return@Box
        }
        Column(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = .46f)).displayCutoutPadding(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (mode.mini) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Control(Icons.Default.OpenInFull, R.string.mobile_expand, mode.expand)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (goLive != null) liveButton()
                        else Text(title, color = Color.White, style = MaterialTheme.typography.labelSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Control(Icons.Default.Close, R.string.components_close, mode.close)
                }
                Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
                    content = transport)
                PlaybackProgress(mode.timeline, durationMs, position)
                return@Column
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Control(Icons.Default.KeyboardArrowDown, R.string.mobile_minimize, mode.minimize)
                if (logo.isNotBlank()) ChannelLogoBox(
                    logoUrl = logo,
                    isIptv = false,
                    width = 44.dp,
                    height = 25.dp,
                    cornerRadius = 3.dp,
                    modifier = Modifier.padding(end = 8.dp),
                )
                DecoratedProgramText(title, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                mode.cast?.let { send -> Control(Icons.Default.Cast, R.string.mobile_send, { send(position()) }) }
                Control(Icons.Default.Close, R.string.components_close, mode.close)
            }
            Row(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                content = transport,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (canSeek) {
                    Spacer(Modifier.width(10.dp))
                    SeekBar(durationMs, position, seek, onDrag = { dragging = it; skipTarget = null; skipSeconds = 0 })
                } else {
                    liveButton()
                    Text(quality?.label.orEmpty(), Modifier.weight(1f), color = Color.White,
                        style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (toggleComments != null) Control(Icons.Default.ChatBubbleOutline, R.string.player_comments, {
                    toggleComments(); interaction++
                }, selected = comments)
                Control(Icons.Default.ClosedCaption, R.string.player_subtitles, {
                    toggleSubtitles(); interaction++
                }, selected = subtitles)
                Control(Icons.Default.Settings, R.string.player_settings, { menu = true })
                Control(
                    if (mode.fullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    if (mode.fullScreen) R.string.mobile_exit_fullscreen else R.string.mobile_fullscreen,
                    mode.toggleFullScreen,
                )
            }
            if (goLive != null) PlaybackProgress(mode.timeline, 0L, position)
        }
        if (skipSeconds != 0) SkipNotice(skipSeconds, Modifier.align(Alignment.Center).offset(y = (-32).dp))
    }
    if (menu) ModalBottomSheet(onDismissRequest = { menu = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.player_settings), style = MaterialTheme.typography.titleLarge)
            ToggleRow(stringResource(R.string.player_subtitles), subtitles) { toggleSubtitles() }
            if (toggleComments != null) ToggleRow(stringResource(R.string.player_comments), comments) { toggleComments() }
            if (audio != null && toggleAudio != null) {
                Row(Modifier.fillMaxWidth().clickable(onClick = toggleAudio).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.mobile_audio), Modifier.weight(1f))
                    Text(stringResource(if (audio == AudioMode.MAIN) R.string.live_menu_main_audio else R.string.live_menu_secondary_audio),
                        color = MaterialTheme.colorScheme.primary)
                }
            }
            if (speed != null && changeSpeed != null) MobileSpeedOptions(speed, changeSpeed, PLAYBACK_SPEEDS.sorted())
            if (selectQuality != null && qualities.isNotEmpty()) {
                Text(stringResource(R.string.live_menu_quality), style = MaterialTheme.typography.titleMedium)
                qualities.forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { menu = false; selectQuality(option) }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(option.label, Modifier.weight(1f))
                        if (quality?.value == option.value) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            more?.invoke { menu = false }
        }
    }
}

@Composable
private fun SkipNotice(seconds: Int, modifier: Modifier) {
    Text(
        (if (seconds > 0) "+" else "") + seconds + " s",
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = .72f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        color = Color.White,
        style = MaterialTheme.typography.labelLarge,
    )
}

@Composable
private fun PlaybackProgress(timeline: LiveProgramTimeline?, duration: Long, position: () -> Long) {
    if (timeline == null && duration <= 0L) return
    val latestPosition by rememberUpdatedState(position)
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(timeline, duration) {
        while (true) {
            progress = if (timeline != null) timeline.positionMs(Instant.now()).toFloat() / timeline.durationMs
                else (latestPosition().toFloat() / duration).coerceIn(0f, 1f)
            delay(if (timeline != null) 5000L else 500L)
        }
    }
    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(3.dp),
        trackColor = Color.White.copy(alpha = .32f))
}

@Composable
private fun Control(icon: ImageVector, @StringRes label: Int, action: () -> Unit, selected: Boolean = false) {
    IconButton(onClick = action) {
        Icon(icon, stringResource(label), tint = if (selected) MaterialTheme.colorScheme.primary else Color.White)
    }
}

@Composable
private fun RowScope.SeekBar(duration: Long, position: () -> Long, seek: (Long) -> Unit, onDrag: (Boolean) -> Unit) {
    val latest by rememberUpdatedState(position)
    var current by remember { mutableLongStateOf(position()) }
    var preview by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            current = latest()
            delay(500L)
        }
    }
    Text(clock(preview ?: current), color = Color.White, style = MaterialTheme.typography.labelSmall)
    Slider(
        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
        value = ((preview ?: current).toFloat() / duration).coerceIn(0f, 1f),
        onValueChange = { preview = (it * duration).toLong().coerceIn(0L, duration); onDrag(true) },
        onValueChangeFinished = {
            preview?.let { current = it; seek(it) }
            preview = null
            onDrag(false)
        },
    )
    Text(clock(duration), color = Color.White, style = MaterialTheme.typography.labelSmall)
}

internal fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000L
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
