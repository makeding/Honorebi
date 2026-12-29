package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import com.beeregg2001.komorebi.ui.live.LiveProgramTimeline
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import moe.huggy.honorebi.ui.player.PlayerPresentationState
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun MobilePlaybackLayout(
    playback: PlayerPresentationState,
    channels: ChannelViewModel,
    grouped: Map<String, List<Channel>>,
    recent: List<RecordedProgram>,
    osPip: Boolean,
    onRecording: (RecordedProgram) -> Unit,
    cast: ((Long) -> Unit)?,
    player: @Composable () -> Unit,
) {
    val stations = remember(grouped) { grouped.values.flatten().distinctBy { it.id } }
    val target = playback.session.renderPlaybackTarget
    val live = (target as? PlaybackTarget.Live)?.channel
    val channel = stations.firstOrNull { it.id == live?.id } ?: live
    val program = (target as? PlaybackTarget.Recorded)?.program
    val view = LocalView.current
    val window = LocalActivity.current?.window
    val layoutDirection = LocalLayoutDirection.current
    val audio = target is PlaybackTarget.JellyfinAudio
    val mini = playback.isMiniPlayerMode && !osPip
    val list = rememberLazyListState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscapePhone = maxWidth > maxHeight && maxHeight < 600.dp
        var expanded by remember(landscapePhone) { mutableStateOf(landscapePhone) }
        val full = !mini && (audio || expanded || osPip)
        val split = !full && !mini && maxWidth >= 840.dp
        val inset = WindowInsets.safeDrawing.asPaddingValues()
        val top = inset.calculateTopPadding()
        val bottom = inset.calculateBottomPadding()
        val bodyWidth = maxWidth - inset.calculateLeftPadding(layoutDirection) - inset.calculateRightPadding(layoutDirection)
        val bodyHeight = maxHeight - top - bottom
        val width = when {
            audio -> bodyWidth
            full -> maxWidth
            mini -> minOf(232.dp, bodyWidth * .55f)
            split -> bodyWidth * .60f
            else -> bodyWidth
        }
        val height = if (audio && mini) 76.dp else if (full) maxHeight else minOf(width * 9 / 16, bodyHeight * if (split) .85f else .56f)
        val videoHeight = minOf(height, width * 9 / 16)
        val fontSize = (videoHeight * .065f).coerceIn(7.dp, 26.dp)
        val mode = MobilePlayerMode(
            commentBasePx = with(LocalDensity.current) { fontSize.toPx() },
            cast = cast,
            fullScreen = full, mini = mini, osPip = osPip,
            toggleFullScreen = { expanded = !expanded },
            minimize = { playback.enterMiniPlayer() },
            expand = playback::exitMiniPlayer,
            close = { playback.leavePlayback() },
        )
        BackHandler(!osPip) {
            when {
                mini -> mode.close()
                full && !audio -> expanded = false
                else -> mode.minimize()
            }
        }
        DisposableEffect(view, window, full, audio, osPip) {
            val bars = window?.let { WindowCompat.getInsetsController(it, view) }
            val previous = bars?.systemBarsBehavior
            if (full && !audio && !osPip) {
                bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars?.hide(WindowInsetsCompat.Type.systemBars())
            }
            onDispose {
                if (full && !audio && !osPip) {
                    bars?.show(WindowInsetsCompat.Type.systemBars())
                    if (previous != null) bars.systemBarsBehavior = previous
                }
            }
        }
        if (!mini) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        if (!full && !mini) {
            val panel = Modifier.fillMaxSize().padding(inset).padding(
                start = if (split) width else 0.dp,
                top = if (split) 0.dp else height,
            )
            LazyColumn(panel, state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (channel != null) {
                    val now = channel.programPresent
                    item {
                        Text(channel.name, color = MaterialTheme.colorScheme.primary)
                        Text(now?.title ?: stringResource(R.string.appstrings_program_info_none), style = MaterialTheme.typography.titleLarge)
                        LiveProgramTimeline.from(now)?.let { timeline ->
                            val format = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
                            Text(format.format(timeline.start) + " – " + format.format(timeline.end), style = MaterialTheme.typography.labelLarge)
                        }
                        now?.description?.takeIf { it.isNotBlank() }?.let { Text(it) }
                    }
                    channel.programFollowing?.let { following ->
                        item {
                            Text(stringResource(R.string.home_ui_14), color = MaterialTheme.colorScheme.primary)
                            Text(following.title, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    item { Text(stringResource(R.string.video_info_channel), style = MaterialTheme.typography.titleMedium) }
                    items(stations, key = { it.id }) { station ->
                        ListItem(
                            modifier = Modifier.clickable(enabled = station.id != channel.id) { playback.enterLive(station) },
                            headlineContent = { Text(station.name) },
                            supportingContent = { station.programPresent?.let { Text(it.title) } },
                            leadingContent = { Text(station.channelNumber) },
                            colors = ListItemDefaults.colors(
                                containerColor = if (station.id == channel.id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                            ),
                        )
                    }
                } else if (program != null) {
                    item {
                        program.channel?.let { Text(it.name, color = MaterialTheme.colorScheme.primary) }
                        Text(program.title, style = MaterialTheme.typography.titleLarge)
                        program.subtitle?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
                        Text(program.description)
                    }
                    item { Text(stringResource(R.string.home_section_4), style = MaterialTheme.typography.titleMedium) }
                    items(recent.filterNot { it.id == program.id }, key = { it.id }) { recording ->
                        ListItem(
                            headlineContent = { Text(recording.title) },
                            supportingContent = { recording.channel?.let { Text(it.name) } },
                            modifier = Modifier.clickable(enabled = recording.isPlayableForBrowse()) { onRecording(recording) },
                        )
                    }
                } else if (target is PlaybackTarget.Jellyfin) {
                    val current = target.episodes.find { it.id == playback.returnState.lastPlayedJellyfinItemId } ?: target.item
                    item {
                        Text(current.name, style = MaterialTheme.typography.titleLarge)
                        current.overview?.let { Text(it) }
                    }
                    items(target.episodes) { episode ->
                        ListItem(headlineContent = { Text(episode.name) },
                            modifier = Modifier.clickable(enabled = episode.id != current.id) {
                                playback.enterJellyfin(episode, target.episodes)
                            })
                    }
                } else if (target is PlaybackTarget.Smb) {
                    item { Text(target.item.name, style = MaterialTheme.typography.titleLarge) }
                }
            }
        }
        // Always one composition site for the media host, even during rotation and PiP.
        val placement = when {
            audio && mini -> Modifier.align(Alignment.BottomCenter).padding(inset).padding(bottom = if (maxWidth < 600.dp) 80.dp else 0.dp)
            audio -> Modifier.fillMaxSize().padding(inset)
            full -> Modifier.fillMaxSize()
            mini -> Modifier.align(Alignment.BottomEnd).padding(inset).padding(end = 12.dp, bottom = 92.dp)
            split -> Modifier.align(Alignment.CenterStart).padding(inset)
            else -> Modifier.align(Alignment.TopStart).padding(inset)
        }
        Box(placement.size(width, height).background(Color.Black)
            .then(if (full && !audio) Modifier else Modifier.consumeWindowInsets(inset))) {
            CompositionLocalProvider(LocalMobilePlayer provides mode) { player() }
        }
    }
    if (channel != null) {
        DisposableEffect(channels) {
            channels.setLiveOverlayPollingActive(true)
            onDispose { channels.setLiveOverlayPollingActive(false) }
        }
    }
}
