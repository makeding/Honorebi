package moe.huggy.honorebi.ui.mobile

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.StreamQuality
import kotlinx.coroutines.delay
import java.util.Locale

/** Geometry and navigation only. Transport actions come from the current playback scene. */
internal class MobilePlayerMode(
    val fullScreen: Boolean,
    val mini: Boolean,
    val osPip: Boolean,
    val commentBasePx: Float,
    val cast: ((Long) -> Unit)?,
    val toggleFullScreen: () -> Unit,
    val minimize: () -> Unit,
    val expand: () -> Unit,
    val close: () -> Unit,
)

internal val LocalMobilePlayer = compositionLocalOf<MobilePlayerMode?> { null }

/** Both the broadcast video plane and its ARIB overlays use this centered viewport. */
internal fun Modifier.mobileBroadcastViewport(): Modifier = wrapContentSize().aspectRatio(16f / 9f)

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
    more: (@Composable () -> Unit)? = null,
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
    var visible by remember(player, mode.mini) { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var dragging by remember(player) { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    val canSeek = seek != null && durationMs > 0L
    fun skip(forward: Boolean) {
        if (canSeek) {
            seek.invoke((position() + if (forward) 10_000L else -10_000L).coerceIn(0L, durationMs))
        } else if (forward) next?.invoke() else previous?.invoke()
        interaction++
    }
    val skipNow by rememberUpdatedState<(Boolean) -> Unit>(::skip)
    LaunchedEffect(visible, playing, dragging, menu, interaction, mode.mini) {
        if (visible && playing && !dragging && !menu && !mode.mini) {
            delay(3500)
            visible = false
        }
    }
    Box(
        Modifier.fillMaxSize().zIndex(8f).pointerInput(mode.mini) {
            detectTapGestures(
                onTap = { if (mode.mini) mode.expand() else visible = !visible },
                onDoubleTap = { if (mode.mini) mode.expand() else skipNow(it.x >= size.width / 2) },
            )
        },
    ) {
        if (mode.mini) {
            Row(Modifier.align(Alignment.TopEnd).background(Color.Black.copy(alpha = .55f))) {
                Control(Icons.Default.OpenInFull, R.string.mobile_expand, mode.expand)
                Control(Icons.Default.Close, R.string.components_close, mode.close)
            }
            return@Box
        }
        if (buffering && failure == null) CircularProgressIndicator(
            Modifier.align(Alignment.Center).size(32.dp), color = Color.White,
        )
        if (!visible && failure == null) return@Box
        Column(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = .48f)).displayCutoutPadding(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Control(Icons.Default.KeyboardArrowDown, R.string.mobile_minimize, mode.minimize)
                Text(title, Modifier.weight(1f), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Control(Icons.Default.ClosedCaption, R.string.player_subtitles, {
                    toggleSubtitles(); interaction++
                }, selected = subtitles)
                if (toggleComments != null) Control(Icons.Default.ChatBubbleOutline, R.string.player_comments, {
                    toggleComments(); interaction++
                }, selected = comments)
                more?.invoke()
                if (selectQuality != null && qualities.isNotEmpty()) Box {
                    Control(Icons.Default.HighQuality, R.string.live_menu_quality, { menu = true })
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        qualities.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                trailingIcon = { if (quality?.value == option.value) Icon(Icons.Default.Check, null) },
                                onClick = { menu = false; selectQuality(option) },
                            )
                        }
                    }
                }
                Control(Icons.Default.Close, R.string.components_close, mode.close)
            }
            Row(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (failure != null) {
                    Text(failure, Modifier.weight(1f), color = Color.White)
                    Button(onClick = retry) { Text(stringResource(R.string.player_retry)) }
                } else {
                    if (canSeek || previous != null) Control(
                        if (canSeek) Icons.Default.Replay10 else Icons.Default.SkipPrevious,
                        if (canSeek) R.string.mobile_rewind else R.string.mobile_previous,
                        { skip(false) },
                    )
                    Spacer(Modifier.width(20.dp))
                    if (buffering) Spacer(Modifier.size(48.dp)) else Control(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (playing) R.string.video_pause else R.string.video_play,
                        { toggle(); interaction++ },
                    )
                    Spacer(Modifier.width(20.dp))
                    if (canSeek || next != null) Control(
                        if (canSeek) Icons.Default.Forward10 else Icons.Default.SkipNext,
                        if (canSeek) R.string.mobile_forward else R.string.mobile_next,
                        { skip(true) },
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (canSeek) {
                    SeekBar(durationMs, position, seek, onDrag = { dragging = it })
                } else {
                    Text(quality?.label.orEmpty(), Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                mode.cast?.let { send ->
                    Control(Icons.Default.Cast, R.string.mobile_send, { send(position()) })
                }
                Control(
                    if (mode.fullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    if (mode.fullScreen) R.string.mobile_exit_fullscreen else R.string.mobile_fullscreen,
                    mode.toggleFullScreen,
                )
            }
        }
    }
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

private fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000L
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
