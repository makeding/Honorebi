package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.player.formatPlayerDurationMillis
import com.beeregg2001.komorebi.ui.video.player.*
import kotlinx.coroutines.launch
import moe.huggy.honorebi.ui.player.PlayerPresentationState

internal val LocalMobileMusic = compositionLocalOf<PlayerPresentationState?> { null }
internal val MusicBarHeight = 72.dp
internal val MobileNavigationHeight = 58.dp

@Composable
internal fun MobileMusicLayout(playback: PlayerPresentationState, player: @Composable () -> Unit) {
    val mini = playback.isMiniPlayerMode
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        val bounds = if (mini) {
            Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(bottom = if (maxWidth < 600.dp) MobileNavigationHeight + 1.dp else 0.dp)
                .fillMaxWidth().height(MusicBarHeight)
        } else Modifier.fillMaxSize()
        Box(bounds) {
            CompositionLocalProvider(LocalMobileMusic provides playback) { player() }
        }
    }
}

@Composable
internal fun MobileMusic(
    playback: PlayerPresentationState, queue: List<JellyfinVodItem>, index: Int, playing: Boolean,
    position: Long, duration: Long, artwork: String, headers: Map<String, String>,
    serverConfig: JellyfinServerConfig, artistLogoUrl: String?, lyricsLoading: Boolean,
    offset: Long, changeOffset: (Long) -> Unit,
    lyrics: List<JellyfinLyricLine>, favorite: Boolean, shuffle: Boolean, repeat: String,
    karaoke: Boolean, toggleKaraoke: () -> Unit, toggleVariant: (() -> Unit)?,
    toggle: () -> Unit, previous: () -> Unit, next: () -> Unit, seek: (Long) -> Unit,
    select: (Int) -> Unit, cycleRepeat: () -> Unit, toggleShuffle: () -> Unit, toggleFavorite: () -> Unit,
    save: suspend (String) -> Result<Unit>, error: String?, retry: () -> Unit,
) {
    val track = queue[index]
    val context = LocalContext.current
    val image = remember(artwork, headers) {
        ImageRequest.Builder(context).data(artwork).apply { headers.forEach { (name, value) -> addHeader(name, value) } }.build()
    }
    var tab by rememberSaveable { mutableStateOf<AudioSidePanelTab?>(null) }
    val showQueue = resolveDefaultSidePanelTab(lyricsLoading, lyrics, tab) == AudioSidePanelTab.QUEUE
    val queueState = rememberLazyListState()
    val lyricState = rememberLazyListState()
    val mini = playback.isMiniPlayerMode
    BackHandler(!mini) { if (karaoke) toggleKaraoke() else playback.enterMiniPlayer() }
    if (mini) {
        Surface(Modifier.fillMaxSize().clickable { playback.exitMiniPlayer() }, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Box {
                Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    MusicCover(image, Modifier.size(48.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(track.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                        Text(error ?: track.displayArtist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = if (error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                    }
                    if (error == null) MusicPlayPause(playing, toggle)
                    else IconButton(onClick = retry) { Icon(Icons.Outlined.Refresh, stringResource(R.string.player_retry)) }
                    IconButton(onClick = next) { Icon(Icons.Outlined.SkipNext, stringResource(R.string.mobile_next_track)) }
                    IconButton(onClick = { playback.leavePlayback() }) { Icon(Icons.Outlined.Close, stringResource(R.string.components_close)) }
                }
                if (duration > 0) LinearProgressIndicator(
                    progress = { (position.toFloat() / duration).coerceIn(0f, 1f) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp),
                )
            }
        }
        return
    }
    if (karaoke) {
        MobileFullscreenLyrics(
            track, image, artwork, artistLogoUrl, serverConfig, lyrics, lyricsLoading, offset, changeOffset,
            playing, position, duration, toggle, previous, next, seek, toggleVariant, toggleKaraoke,
            onQueue = { tab = AudioSidePanelTab.QUEUE; toggleKaraoke() }, error = error, retry = retry,
        )
        return
    }
    var saving by remember { mutableStateOf(false) }
    val active = findActiveLyricLineIndex(lyrics, adjustLyricPositionMs(position, offset))
    LaunchedEffect(index, showQueue) {
        if (showQueue) queueState.scrollToItem((index - 1).coerceAtLeast(0))
    }
    LaunchedEffect(active, showQueue, track.id) {
        if (!showQueue && active >= 0) lyricState.animateScrollToItem((active - 1).coerceAtLeast(0))
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { playback.enterMiniPlayer() }) { Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.mobile_minimize)) }
                Column(Modifier.weight(1f)) {
                    Text(track.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.displayArtist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = toggleFavorite) { Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, stringResource(R.string.mobile_favorite)) }
                IconButton(onClick = { playback.leavePlayback() }) { Icon(Icons.Outlined.Close, stringResource(R.string.components_close)) }
            }
            if (error != null) MobileError(error, retry)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val availableHeight = maxHeight
                val wide = maxWidth > availableHeight
                val controls: @Composable ColumnScope.() -> Unit = {
                    if (wide) Spacer(Modifier.weight(1f))
                    MusicCover(image, Modifier.align(Alignment.CenterHorizontally)
                        .size(if (wide) (availableHeight - 124.dp).coerceIn(48.dp, 256.dp) else (availableHeight * .25f).coerceAtMost(200.dp))
                        .clickable(onClick = toggleKaraoke))
                    track.albumName?.takeIf { it.isNotBlank() }?.let {
                        Text(it, Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                    if (wide) Spacer(Modifier.weight(1f))
                }
                val list: @Composable ColumnScope.() -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            WebTabStrip(listOf(stringResource(R.string.mobile_queue), stringResource(R.string.mobile_lyrics)),
                                if (showQueue) 0 else 1) { tab = if (it == 0) AudioSidePanelTab.QUEUE else AudioSidePanelTab.LYRICS }
                        }
                        IconButton(onClick = { saving = true }) { Icon(Icons.Outlined.PlaylistAdd, stringResource(R.string.mobile_save_queue)) }
                        IconButton(onClick = toggleKaraoke) { Icon(Icons.Outlined.Fullscreen, stringResource(R.string.mobile_fullscreen_lyrics)) }
                    }
                    if (showQueue) {
                        LazyColumn(Modifier.weight(1f), state = queueState) {
                            items(queue.size) { i ->
                                ListItem(
                                    headlineContent = { Text(queue[i].name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    supportingContent = { Text(queue[i].displayArtist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    leadingContent = { Text((i + 1).toString()) },
                                    colors = ListItemDefaults.colors(containerColor = if (i == index) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                                    modifier = Modifier.clickable { select(i) },
                                )
                            }
                        }
                    } else {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = lyricState, contentPadding = PaddingValues(16.dp)) {
                            if (lyricsLoading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                            else if (lyrics.isEmpty()) item { Text(stringResource(R.string.video_control_b32dda861371)) }
                            items(lyrics.size) { i ->
                                val line = lyrics[i]
                                RubyLyricText(line.text, line.ruby, 17.sp, 25.sp,
                                    if (i == active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    Modifier.fillMaxWidth().clickable(enabled = line.startMs != null) {
                                        line.startMs?.let { seek((it + offset).coerceAtLeast(0L)) }
                                    }.padding(vertical = 8.dp))
                            }
                        }
                    }
                }
                val transport: @Composable () -> Unit = {
                    MusicSeekBar(track.id, position, duration, seek)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        IconToggleButton(shuffle, { toggleShuffle() }) { Icon(Icons.Outlined.Shuffle, stringResource(R.string.mobile_shuffle)) }
                        IconButton(onClick = previous) { Icon(Icons.Outlined.SkipPrevious, stringResource(R.string.mobile_prev_track)) }
                        MusicPlayPause(playing, toggle)
                        IconButton(onClick = next) { Icon(Icons.Outlined.SkipNext, stringResource(R.string.mobile_next_track)) }
                        IconToggleButton(repeat != "OFF", { cycleRepeat() }) {
                            Icon(if (repeat == "ONE") Icons.Outlined.RepeatOne else Icons.Outlined.Repeat, stringResource(R.string.mobile_repeat))
                        }
                    }
                }
                if (wide) Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxHeight()) { controls(); transport() }
                    Column(Modifier.weight(1f).fillMaxHeight(), content = list)
                } else Column(Modifier.fillMaxSize()) { controls(); list(); transport() }
            }
        }
    }
    if (saving) {
        var name by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()
        MobileDialog(stringResource(R.string.mobile_save_queue), { saving = false }) {
            MobileField(name, stringResource(R.string.mobile_name)) { name = it }
            failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(enabled = !busy && name.isNotBlank(), onClick = { scope.launch {
                busy = true
                save(name.trim()).onSuccess { saving = false }.onFailure { failure = it.message }
                busy = false
            } }) { Text(stringResource(R.string.components_save)) }
        }
    }
}


@Composable
internal fun MusicCover(image: ImageRequest, modifier: Modifier) {
    AsyncImage(image, null, modifier.clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
}

@Composable
internal fun MusicPlayPause(playing: Boolean, toggle: () -> Unit) {
    IconButton(onClick = toggle) {
        Icon(if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
            stringResource(if (playing) R.string.video_pause else R.string.video_play))
    }
}

@Composable
internal fun MusicSeekBar(id: String, position: Long, duration: Long, seek: (Long) -> Unit, onInteract: () -> Unit = {}) {
    var preview by remember(id) { mutableStateOf<Float?>(null) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(formatPlayerDurationMillis(preview?.let { (duration * it).toLong() } ?: position), style = MaterialTheme.typography.labelSmall)
        Slider(
            value = preview ?: (position.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f),
            onValueChange = { preview = it; onInteract() }, enabled = duration > 0,
            onValueChangeFinished = { preview?.let { seek((duration * it).toLong()) }; preview = null },
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Text(formatPlayerDurationMillis(duration.coerceAtLeast(0L)), style = MaterialTheme.typography.labelSmall)
    }
}
