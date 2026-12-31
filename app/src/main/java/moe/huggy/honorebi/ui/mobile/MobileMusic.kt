package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

@OptIn(ExperimentalMaterial3Api::class)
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
    val label = stringResource(if (playing) R.string.video_pause else R.string.video_play)
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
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
    Box(Modifier.fillMaxSize()) {
        JellyfinAudioBackdrop(track.id, artwork, serverConfig)
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .32f)))
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { playback.enterMiniPlayer() }) {
                        Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.mobile_minimize), Modifier.size(30.dp))
                    }
                    Text(track.albumName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.video_playing),
                        Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = .8f))
                    IconButton(onClick = { playback.leavePlayback() }) {
                        Icon(Icons.Outlined.Close, stringResource(R.string.components_close))
                    }
                }
                if (error != null) Surface { MobileError(error, retry) }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val wide = maxWidth > maxHeight
                    val pane: @Composable () -> Unit = {
                        if (karaoke) {
                            MobileLyrics(track, lyrics, lyricsLoading, duration, position, offset, artistLogoUrl, serverConfig, seek)
                        } else {
                            Box(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                                MusicCover(image, Modifier.sizeIn(maxWidth = 460.dp, maxHeight = 460.dp)
                                    .aspectRatio(1f).clip(RoundedCornerShape(16.dp))
                                    .clickable(onClickLabel = stringResource(R.string.mobile_lyrics), onClick = toggleKaraoke))
                            }
                        }
                    }
                    val controls: @Composable () -> Unit = {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(track.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (track.displayArtist.isNotBlank()) Text(track.displayArtist, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = .72f))
                                }
                                IconButton(onClick = toggleFavorite) {
                                    Icon(if (favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        stringResource(R.string.mobile_favorite), Modifier.size(26.dp))
                                }
                            }
                            MusicSeekBar(track.id, position, duration, seek)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                IconButton(onClick = toggleShuffle) {
                                    Icon(Icons.Outlined.Shuffle, stringResource(R.string.mobile_shuffle), tint = Color.White.copy(alpha = if (shuffle) 1f else .55f))
                                }
                                IconButton(onClick = previous) { Icon(Icons.Filled.SkipPrevious, stringResource(R.string.mobile_prev_track), Modifier.size(34.dp)) }
                                FilledIconButton(onClick = toggle, modifier = Modifier.size(66.dp),
                                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White, contentColor = Color.Black)) {
                                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, label, Modifier.size(36.dp))
                                }
                                IconButton(onClick = next) { Icon(Icons.Filled.SkipNext, stringResource(R.string.mobile_next_track), Modifier.size(34.dp)) }
                                IconButton(onClick = cycleRepeat) {
                                    Icon(if (repeat == "ONE") Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                                        stringResource(R.string.mobile_repeat), tint = Color.White.copy(alpha = if (repeat == "OFF") .55f else 1f))
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                MusicAction(Icons.Outlined.Lyrics, stringResource(R.string.mobile_lyrics), karaoke, toggleKaraoke)
                                if (karaoke) {
                                    LyricTiming(lyrics, offset, changeOffset)
                                    if (toggleVariant != null) IconButton(onClick = toggleVariant) {
                                        Icon(Icons.Outlined.Mic, stringResource(R.string.mobile_instrumental))
                                    }
                                }
                                MusicAction(Icons.Outlined.QueueMusic, stringResource(R.string.mobile_queue), false) { showQueue = true }
                            }
                        }
                    }
                    if (wide) Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).fillMaxHeight()) { pane() }
                        Box(Modifier.weight(1f)) { controls() }
                    } else Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f)) { pane() }
                        controls()
                    }
                }
            }
        }
    }
    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.mobile_queue), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.video_tracks_count, queue.size), style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { saving = true }) { Icon(Icons.Outlined.PlaylistAdd, stringResource(R.string.mobile_save_queue)) }
            }
            val queueState = rememberLazyListState()
            LaunchedEffect(index) { queueState.scrollToItem((index - 1).coerceAtLeast(0)) }
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), state = queueState, contentPadding = PaddingValues(vertical = 12.dp)) {
                items(queue.size) { i ->
                    val item = queue[i]
                    val current = i == index
                    Row(
                        Modifier.fillMaxWidth().background(if (current) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                            .clickable { select(i) }.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (current) Icon(Icons.Outlined.GraphicEq, stringResource(R.string.video_playing), Modifier.width(32.dp))
                        else Text((i + 1).toString(), Modifier.width(32.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.displayArtist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (item.durationMs > 0) Text(formatPlayerDurationMillis(item.durationMs), style = MaterialTheme.typography.labelMedium)
                    }
                }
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
private fun MusicAction(icon: ImageVector, label: String, selected: Boolean, click: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = if (selected) .22f else .08f))
            .clickable(onClick = click).heightIn(min = 44.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusicSeekBar(id: String, position: Long, duration: Long, seek: (Long) -> Unit) {
    var preview by remember(id) { mutableStateOf<Float?>(null) }
    val fraction = preview ?: (position.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f)
    Column {
        Slider(
            value = fraction, onValueChange = { preview = it }, enabled = duration > 0,
            onValueChangeFinished = { preview?.let { seek((duration * it).toLong()) }; preview = null },
            thumb = { Box(Modifier.size(if (preview == null) 10.dp else 16.dp).background(Color.White, CircleShape)) },
            track = {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = .24f))) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Color.White))
                }
            },
        )
        Row(Modifier.fillMaxWidth().offset(y = (-8).dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatPlayerDurationMillis(preview?.let { (duration * it).toLong() } ?: position), style = MaterialTheme.typography.labelMedium)
            Text(formatPlayerDurationMillis(duration.coerceAtLeast(0L)), style = MaterialTheme.typography.labelMedium)
        }
    }
}
