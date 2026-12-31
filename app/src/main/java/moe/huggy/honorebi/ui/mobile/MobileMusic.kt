package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.viewmodel.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.text.style.TextOverflow
import coil.request.ImageRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.video.player.findActiveLyricLineIndex
import kotlinx.coroutines.launch

@Composable
internal fun MobileMusic(
    mode: MobilePlayerMode, queue: List<JellyfinVodItem>, index: Int, playing: Boolean,
    position: Long, duration: Long, artwork: String, headers: Map<String, String>,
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
    val playIcon = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow
    val label = stringResource(if (playing) R.string.video_pause else R.string.video_play)
    if (mode.mini) {
        Surface(Modifier.fillMaxSize().clickable { mode.expand() }, color = MaterialTheme.colorScheme.surfaceVariant) {
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(image, null, Modifier.size(48.dp))
                Text(track.name, Modifier.weight(1f).padding(start = 8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = toggle) { Icon(playIcon, label) }
                IconButton(onClick = next) { Icon(Icons.Outlined.SkipNext, stringResource(R.string.mobile_next_track)) }
                IconButton(onClick = mode.close) { Icon(Icons.Outlined.Close, stringResource(R.string.components_close)) }
            }
        }
        return
    }
    BackHandler(karaoke) { toggleKaraoke() }
    var showQueue by rememberSaveable { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var preview by remember(track.id) { mutableStateOf<Float?>(null) }
    val active = findActiveLyricLineIndex(lyrics, position)
    val lyricScroll = rememberLazyListState()
    LaunchedEffect(active, karaoke, showQueue) {
        if ((karaoke || !showQueue) && active >= 0) lyricScroll.animateScrollToItem((active - 1).coerceAtLeast(0))
    }
    if (karaoke) {
        val window = LocalActivity.current?.window
        val view = LocalView.current
        DisposableEffect(window, view) {
            val bars = window?.let { WindowCompat.getInsetsController(it, view) }
            val previous = bars?.systemBarsBehavior
            bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars?.hide(WindowInsetsCompat.Type.systemBars())
            onDispose {
                bars?.show(WindowInsetsCompat.Type.systemBars())
                if (previous != null) bars.systemBarsBehavior = previous
            }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = toggleKaraoke) { Icon(Icons.Outlined.ArrowBack, stringResource(R.string.mobile_back)) }
                    Text(track.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (toggleVariant != null) TextButton(onClick = toggleVariant) { Text(stringResource(R.string.mobile_instrumental)) }
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = lyricScroll, contentPadding = PaddingValues(horizontal = 24.dp, vertical = 32.dp)) {
                    if (lyrics.isEmpty()) item { Text(stringResource(R.string.mobile_empty)) }
                    items(lyrics.size) { i ->
                        val line = lyrics[i]
                        Text(line.text, Modifier.fillMaxWidth().clickable(enabled = line.startMs != null) { line.startMs?.let(seek) }.padding(vertical = 12.dp),
                            style = MaterialTheme.typography.headlineMedium,
                            color = if (i == active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Slider(value = preview ?: (position.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f),
                    onValueChange = { preview = it }, enabled = duration > 0,
                    onValueChangeFinished = { preview?.let { seek((duration * it).toLong()) }; preview = null },
                    modifier = Modifier.padding(horizontal = 16.dp))
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    IconButton(onClick = previous) { Icon(Icons.Outlined.SkipPrevious, stringResource(R.string.mobile_prev_track)) }
                    IconButton(onClick = toggle) { Icon(playIcon, label) }
                    IconButton(onClick = next) { Icon(Icons.Outlined.SkipNext, stringResource(R.string.mobile_next_track)) }
                }
            }
        }
        return
    }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = mode.minimize) { Icon(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.mobile_minimize)) }
                Text(track.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = toggleFavorite) { Icon(if (favorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, stringResource(R.string.mobile_favorite)) }
                IconButton(onClick = mode.close) { Icon(Icons.Outlined.Close, stringResource(R.string.components_close)) }
            }
            if (error != null) MobileError(error, retry)
            if (!karaoke) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(image, null, Modifier.size(64.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(track.displayArtist, maxLines = 1)
                        Text(track.albumName.orEmpty(), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    }
                    IconButton(onClick = { saving = true }) { Icon(Icons.Outlined.PlaylistAdd, stringResource(R.string.mobile_save_queue)) }
                }
                ChoiceStrip(listOf(stringResource(R.string.mobile_queue), stringResource(R.string.mobile_lyrics), stringResource(R.string.mobile_karaoke)),
                    if (showQueue) 0 else 1) { if (it == 2) toggleKaraoke() else showQueue = it == 0 }
            }
            if (!karaoke && showQueue) {
                LazyColumn(Modifier.weight(1f)) {
                    items(queue.size) { i ->
                        ListItem(
                            headlineContent = { Text(queue[i].name) }, supportingContent = { Text(queue[i].displayArtist) },
                            leadingContent = { Text((i + 1).toString()) },
                            colors = ListItemDefaults.colors(containerColor = if (i == index) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                            modifier = Modifier.clickable { select(i) },
                        )
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = lyricScroll, contentPadding = PaddingValues(20.dp)) {
                    if (lyrics.isEmpty()) item { Text(stringResource(R.string.mobile_empty)) }
                    items(lyrics.size) { i ->
                        val line = lyrics[i]
                        Text(line.text, Modifier.fillMaxWidth().clickable(enabled = line.startMs != null) { line.startMs?.let(seek) }.padding(vertical = 8.dp),
                            style = if (karaoke) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                            color = if (i == active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (karaoke) Row {
                    TextButton(onClick = toggleKaraoke) { Text(stringResource(R.string.mobile_back)) }
                    if (toggleVariant != null) TextButton(onClick = toggleVariant) { Text(stringResource(R.string.mobile_instrumental)) }
                }
            }
            Slider(
                value = preview ?: (position.toFloat() / duration.coerceAtLeast(1L)).coerceIn(0f, 1f),
                onValueChange = { preview = it }, enabled = duration > 0,
                onValueChangeFinished = { preview?.let { seek((duration * it).toLong()) }; preview = null },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconToggleButton(shuffle, { toggleShuffle() }) { Icon(Icons.Outlined.Shuffle, stringResource(R.string.mobile_shuffle)) }
                IconButton(onClick = previous) { Icon(Icons.Outlined.SkipPrevious, stringResource(R.string.mobile_prev_track)) }
                IconButton(onClick = toggle) { Icon(playIcon, label) }
                IconButton(onClick = next) { Icon(Icons.Outlined.SkipNext, stringResource(R.string.mobile_next_track)) }
                IconToggleButton(repeat != "OFF", { cycleRepeat() }) {
                    Icon(if (repeat == "ONE") Icons.Outlined.RepeatOne else Icons.Outlined.Repeat, stringResource(R.string.mobile_repeat))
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
