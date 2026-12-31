package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.request.ImageRequest
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.video.player.*
import kotlinx.coroutines.delay

@Composable
internal fun MobileFullscreenLyrics(
    track: JellyfinVodItem, cover: ImageRequest, artwork: String, artistLogoUrl: String?,
    serverConfig: JellyfinServerConfig, lyrics: List<JellyfinLyricLine>, loading: Boolean,
    offset: Long, changeOffset: (Long) -> Unit,
    playing: Boolean, position: Long, duration: Long, toggle: () -> Unit,
    previous: () -> Unit, next: () -> Unit, seek: (Long) -> Unit,
    toggleVariant: (() -> Unit)?, exit: () -> Unit, onQueue: () -> Unit, error: String?, retry: () -> Unit,
) {
    val window = LocalActivity.current?.window
    val view = LocalView.current
    DisposableEffect(window, view) {
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousBehavior = bars?.systemBarsBehavior
        val previousKeepScreenOn = view.keepScreenOn
        view.keepScreenOn = true
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            view.keepScreenOn = previousKeepScreenOn
            bars?.show(WindowInsetsCompat.Type.systemBars())
            if (previousBehavior != null) bars.systemBarsBehavior = previousBehavior
        }
    }

    val mode = remember(lyrics) { resolveLyricsPresentationMode(lyrics) }
    val timeline = remember(lyrics, duration, loading) {
        if (loading || mode != LyricsPresentationMode.SYNCED) null else buildKaraokeTimeline(lyrics, duration)
    }
    var adjusting by remember(track.id) { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    fun reveal() {
        controls = true
        interaction++
    }
    BackHandler(adjusting) { adjusting = false }
    LaunchedEffect(playing, controls, adjusting, interaction, error) {
        if (playing && controls && !adjusting && error == null) {
            delay(4_000)
            controls = false
        }
    }
    Box(Modifier.fillMaxSize()) {
        JellyfinAudioBackdrop(track.id, artwork, serverConfig)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .28f)))
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = exit) { Icon(Icons.Outlined.FullscreenExit, stringResource(R.string.mobile_exit_fullscreen)) }
                    MusicCover(cover, Modifier.size(40.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(track.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(track.displayArtist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .72f))
                    }
                    IconButton(onClick = onQueue) { Icon(Icons.Outlined.QueueMusic, stringResource(R.string.mobile_queue)) }
                    IconButton(onClick = { adjusting = false; if (controls) controls = false else reveal() }) {
                        Icon(if (controls) Icons.Outlined.ExpandLess else Icons.Outlined.Tune, stringResource(R.string.mobile_music_controls))
                    }
                }
                if (error != null) Surface { MobileError(error, retry) }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val compact = maxHeight < 360.dp
                    key(track.id) {
                        KaraokeLyricsViewport(
                            lyrics, loading, mode, timeline,
                            adjustLyricPositionMs(position, offset, duration.takeIf { it > 0L }), duration,
                            artistLogoUrl, serverConfig, Modifier.fillMaxSize().padding(horizontal = 16.dp),
                            onLineSeek = { start ->
                                seek((start + offset).coerceIn(0L, duration.takeIf { it > 0L } ?: Long.MAX_VALUE))
                                reveal()
                            },
                        )
                    }
                    if (controls || !playing) {
                        Surface(
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                            color = Color.Black.copy(alpha = .82f), contentColor = Color.White,
                        ) {
                            Column {
                                if (adjusting) {
                                    val step = if (mode == LyricsPresentationMode.PLAIN) PLAIN_LYRIC_OFFSET_STEP_MS else LYRIC_OFFSET_STEP_MS
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                                        TextButton(onClick = { changeOffset(adjustLyricOffsetDelayMs(offset, -step)) }) { Text(formatLyricOffsetSeconds(-step), color = Color.White) }
                                        Text(stringResource(R.string.video_lyrics_offset, formatLyricOffsetSeconds(offset)))
                                        TextButton(onClick = { changeOffset(adjustLyricOffsetDelayMs(offset, step)) }) { Text(formatLyricOffsetSeconds(step), color = Color.White) }
                                        IconButton(onClick = { changeOffset(0L) }) { Icon(Icons.Outlined.RestartAlt, stringResource(R.string.player_crop_reset)) }
                                        IconButton(onClick = { adjusting = false; reveal() }) { Icon(Icons.Outlined.Done, stringResource(R.string.components_save)) }
                                    }
                                } else {
                                    if (!compact) MusicSeekBar(track.id, position, duration, seek, onInteract = ::reveal)
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                                        IconButton(onClick = { adjusting = true }, enabled = mode != LyricsPresentationMode.EMPTY) {
                                            Icon(Icons.Outlined.Timer, stringResource(R.string.video_lyrics_offset, formatLyricOffsetSeconds(offset)))
                                        }
                                        IconButton(onClick = { previous(); reveal() }) { Icon(Icons.Outlined.SkipPrevious, stringResource(R.string.mobile_prev_track)) }
                                        MusicPlayPause(playing) { toggle(); reveal() }
                                        IconButton(onClick = { next(); reveal() }) { Icon(Icons.Outlined.SkipNext, stringResource(R.string.mobile_next_track)) }
                                        if (compact) Box(Modifier.weight(1f)) { MusicSeekBar(track.id, position, duration, seek, onInteract = ::reveal) }
                                        if (toggleVariant != null) IconButton(onClick = { toggleVariant(); reveal() }) {
                                            Icon(Icons.Outlined.Mic, stringResource(R.string.mobile_instrumental))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
