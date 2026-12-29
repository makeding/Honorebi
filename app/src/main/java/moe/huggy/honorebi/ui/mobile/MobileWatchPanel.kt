package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.Program
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.live.logoUrlFor
import com.beeregg2001.komorebi.ui.video.player.formatBroadcastTime
import com.beeregg2001.komorebi.viewmodel.ReserveViewModel
import moe.huggy.honorebi.ui.player.PlayerPresentationState

internal class MobilePanelState {
    var selected by mutableIntStateOf(0)
    var group by mutableStateOf<String?>(null)
    val channels = LazyListState()
    val series = LazyListState()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MobileWatchPanel(
    modifier: Modifier,
    panel: MobilePanelState,
    watch: MobileWatchState,
    target: PlaybackTarget,
    channel: Channel?,
    grouped: Map<String, List<Channel>>,
    logos: Map<String, String>,
    timeFormat: String,
    canReserve: Boolean,
    playback: PlayerPresentationState,
    onRecording: (RecordedProgram) -> Unit,
) {
    val recorded = (target as? PlaybackTarget.Recorded)?.program
    val jellyfin = target as? PlaybackTarget.Jellyfin
    val current = jellyfin?.let { show ->
        show.episodes.find { it.id == playback.returnState.lastPlayedJellyfinItemId } ?: show.item
    }
    val tabs = buildList {
        add(R.string.mobile_program_info)
        if (channel != null) add(R.string.video_info_channel)
        if (recorded != null || !jellyfin?.episodes.isNullOrEmpty()) add(R.string.home_series)
        if (channel != null || recorded != null) add(R.string.guide_comments)
    }
    val selected = panel.selected.coerceAtMost(tabs.lastIndex)
    Column(modifier) {
        if (tabs.size > 1) PrimaryTabRow(selectedTabIndex = selected) {
            tabs.forEachIndexed { index, label ->
                Tab(selected == index, onClick = { panel.selected = index }, text = { Text(stringResource(label)) })
            }
        }
        when (tabs[selected]) {
            R.string.video_info_channel -> {
                val groups = grouped.keys.toList()
                val group = panel.group?.takeIf { it in grouped }
                    ?: groups.find { key -> grouped[key].orEmpty().any { it.id == channel?.id } }
                if (groups.size > 1) ChoiceStrip(groups, groups.indexOf(group)) { index ->
                    panel.group = groups[index]
                    panel.channels.requestScrollToItem(0)
                }
                LazyColumn(state = panel.channels) {
                    items(grouped[group].orEmpty(), key = { it.id }) { station ->
                        val logo = logos.logoUrlFor(station)
                        val active = station.id == channel?.id
                        val present = station.programPresent
                        ListItem(
                            modifier = Modifier.clickable(enabled = !active) { playback.enterLive(station) },
                            leadingContent = {
                                ChannelLogoBox(
                                    logoUrl = logo,
                                    isIptv = station.type.equals("IPTV", ignoreCase = true),
                                    fallbackText = station.channelNumber,
                                    width = 54.dp,
                                    height = 31.dp,
                                    cornerRadius = 4.dp,
                                )
                            },
                            overlineContent = { Text(station.name) },
                            headlineContent = {
                                Text(
                                    present?.let { com.beeregg2001.komorebi.data.model.decorateLiveProgramTitle(it.title, it, station.hasPaidProgram) }
                                        ?: stringResource(R.string.appstrings_program_info_none)
                                )
                            },
                            supportingContent = {
                                val range = present?.let { mobileProgramTimeRange(it.startTime, it.endTime) }.orEmpty()
                                val next = station.programFollowing?.let { stringResource(R.string.home_ui_14) + " · " + it.title }
                                val line = listOfNotNull(range.takeIf { it.isNotEmpty() }, next).joinToString("  ")
                                if (line.isNotEmpty()) Text(line)
                            },
                            colors = ListItemDefaults.colors(containerColor = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                        )
                    }
                }
            }
            R.string.home_series -> LazyColumn(state = panel.series) {
                if (recorded != null) {
                    items(watch.series, key = { it.id }) { episode ->
                        val active = episode.id == recorded.id
                        ListItem(
                            headlineContent = { Text(episode.subtitle?.takeIf { it.isNotBlank() } ?: episode.title) },
                            supportingContent = { formatBroadcastTime(episode.startTime, episode.endTime, timeFormat)?.let { Text(it) } },
                            colors = ListItemDefaults.colors(containerColor = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface),
                            modifier = Modifier.clickable(enabled = !active && episode.isPlayableForBrowse()) { onRecording(episode) },
                        )
                    }
                } else if (jellyfin != null) {
                    items(jellyfin.episodes) { episode ->
                        ListItem(headlineContent = { Text(episode.name) },
                            modifier = Modifier.clickable(enabled = episode.id != current?.id) {
                                playback.enterJellyfin(episode, jellyfin.episodes)
                            })
                    }
                }
            }
            R.string.guide_comments -> MobileCommentPanel(watch, recorded != null)
            else -> LazyColumn(
                state = watch.details, contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (channel != null) {
                    val now = channel.programPresent
                    item { Text(channel.name, color = MaterialTheme.colorScheme.primary) }
                    if (now != null) {
                        programme(now.title, now.startTime, now.endTime, timeFormat, now.description, now.detail) {
                            if (canReserve && now.source != "Jellyfin" && (channel.capabilities?.recording == true || now.source == "Broadcast")) {
                                WatchReservation(now)
                            }
                        }
                    } else item { Text(stringResource(R.string.appstrings_program_info_none)) }
                    channel.programFollowing?.let { following ->
                        item {
                            HorizontalDivider()
                            Text(stringResource(R.string.home_ui_14), Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.primary)
                            Text(following.title, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                } else if (recorded != null) {
                    recorded.channel?.let { item { Text(it.name, color = MaterialTheme.colorScheme.primary) } }
                    programme(recorded.title, recorded.startTime, recorded.endTime, timeFormat, recorded.description, recorded.detail, recorded.subtitle)
                } else if (current != null) {
                    item { Text(current.name, style = MaterialTheme.typography.titleLarge) }
                    item { Text(current.overview) }
                } else if (target is PlaybackTarget.Smb) {
                    item { Text(target.item.name, style = MaterialTheme.typography.titleLarge) }
                }
            }
        }
    }
}

private fun LazyListScope.programme(
    title: String, start: String, end: String, format: String, description: String,
    details: Map<String, String>?, subtitle: String? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    item {
        Text(title, style = MaterialTheme.typography.titleLarge)
        subtitle?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        formatBroadcastTime(start, end, format)?.let {
            Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (actions != null) item { actions() }
    if (description.isNotBlank()) item { Text(description) }
    details?.forEach { (heading, body) ->
        item {
            Text(heading, style = MaterialTheme.typography.titleSmall)
            Text(body)
        }
    }
}

@Composable
private fun WatchReservation(program: Program, vm: ReserveViewModel = hiltViewModel()) {
    val reservations by vm.reserves.collectAsStateWithLifecycle()
    val item = reservations.find { it.program.id == program.id }
    var editing by remember(program.id) { mutableStateOf(false) }
    LaunchedEffect(program.id) { vm.fetchReserves() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (item?.isRecordingInProgress == true) Text(stringResource(R.string.live_recording), color = MaterialTheme.colorScheme.primary)
        OutlinedButton(onClick = { editing = true }) {
            Text(stringResource(if (item == null) R.string.mobile_record else R.string.mobile_edit))
        }
    }
    if (editing) MobileDialog(program.title, { editing = false }) {
        SingleEditor(program.id, item, vm) { editing = false }
    }
}
