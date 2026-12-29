package moe.huggy.honorebi.ui.mobile

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.HonorebiMark
import com.beeregg2001.komorebi.ui.live.logoUrlFor
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel

@Composable
internal fun MobileCatalogue(
    page: MobileDestination,
    channels: ChannelViewModel,
    grouped: Map<String, List<Channel>>,
    recent: List<RecordedProgram>,
    onLive: (Channel) -> Unit,
    onRecording: (RecordedProgram) -> Unit,
) {
    val live = page == MobileDestination.LIVE
    val stations = remember(grouped) { grouped.values.flatten().distinctBy { it.id } }
    val loading by (if (live) channels.isLoading else channels.isRecordingLoading).collectAsStateWithLifecycle()
    val failed by channels.connectionError.collectAsStateWithLifecycle()
    val logos by channels.channelLogoUrls.collectAsStateWithLifecycle()
    fun refresh() {
        if (live) channels.fetchChannels() else channels.fetchRecentRecordings()
    }
    if (live) {
        DisposableEffect(channels) {
            channels.startPolling()
            onDispose { channels.stopPolling() }
        }
        LaunchedEffect(stations.map { it.id }) { channels.prefetchChannelLogoUrls(stations) }
    } else {
        LaunchedEffect(channels) { channels.fetchRecentRecordings() }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HonorebiMark(Modifier.size(32.dp))
            Text(
                stringResource(if (live) R.string.home_tab_on_air else R.string.home_section_4),
                Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
            )
            IconButton(onClick = ::refresh, enabled = !loading) {
                Icon(Icons.Outlined.Refresh, stringResource(R.string.appstrings_button_retry))
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (if (live) stations.isEmpty() else recent.isEmpty()) {
            if (!loading) MobileMessage(
                when {
                    failed -> R.string.components_server_offline
                    live -> R.string.home_ui_13
                    else -> R.string.onair_no_recordings
                },
                R.string.appstrings_button_retry,
                ::refresh,
            )
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(320.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (live) {
                items(stations, key = { it.id }) { channel ->
                    val logo = logos.logoUrlFor(channel)
                    ListItem(
                        modifier = Modifier.clickable { onLive(channel) },
                        overlineContent = { Text(channel.name) },
                        headlineContent = { Text(channel.programPresent?.title ?: stringResource(R.string.appstrings_program_info_none)) },
                        leadingContent = {
                            if (logo.isNotEmpty()) AsyncImage(logo, null, Modifier.size(48.dp))
                            else Text(channel.channelNumber, color = MaterialTheme.colorScheme.primary)
                        },
                        trailingContent = { Icon(Icons.Outlined.PlayArrow, null) },
                    )
                }
            } else {
                items(recent, key = { it.id }) { program ->
                    val playable = program.isRecording || program.recordedVideo.status == "Recording" ||
                        program.recordedVideo.hasKeyFrames != false
                    ListItem(
                        modifier = Modifier.clickable(enabled = playable) { onRecording(program) },
                        headlineContent = { Text(program.title) },
                        overlineContent = { program.channel?.let { Text(it.name) } },
                        supportingContent = { program.subtitle?.let { Text(it) } },
                        trailingContent = { if (playable) Icon(Icons.Outlined.PlayArrow, null) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun MobileMessage(@StringRes message: Int, @StringRes action: Int, onClick: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(message))
            Button(onClick = onClick) { Text(stringResource(action)) }
        }
    }
}
