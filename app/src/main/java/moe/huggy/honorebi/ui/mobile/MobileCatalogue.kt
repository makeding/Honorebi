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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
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
    val types = remember(grouped) { grouped.keys.toList() }
    var selectedTypeIndex by rememberSaveable { mutableIntStateOf(0) }
    val showAllTypes = types.size > 1
    val filterOptions = if (showAllTypes) listOf(stringResource(R.string.mobile_all)) + types else types
    val clampedIndex = selectedTypeIndex.coerceIn(0, (filterOptions.size - 1).coerceAtLeast(0))
    val stations = remember(grouped, clampedIndex, showAllTypes, types) {
        val list = if (showAllTypes && clampedIndex == 0) {
            grouped.values.flatten()
        } else {
            val key = types.getOrNull(if (showAllTypes) clampedIndex - 1 else clampedIndex)
            key?.let { grouped[it] }.orEmpty()
        }
        list.distinctBy { it.id }
    }
    val loading by (if (live) channels.isLoading else channels.isRecordingLoading).collectAsStateWithLifecycle()
    val failed by channels.connectionError.collectAsStateWithLifecycle()
    val logos by channels.channelLogoUrls.collectAsStateWithLifecycle()
    fun refresh() {
        if (live) channels.fetchChannels() else channels.fetchRecentRecordings()
    }
    RegisterMobileRefresh(enabled = !loading, onClick = ::refresh)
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
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (live && showAllTypes) {
            ChoiceStrip(filterOptions, clampedIndex) { selectedTypeIndex = it }
        }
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (live) {
                items(stations, key = { it.id }) { channel ->
                    LiveChannelCard(
                        channel = channel,
                        logoUrl = logos.logoUrlFor(channel),
                        showNext = true,
                        onClick = { onLive(channel) },
                    )
                }
            } else {
                items(recent, key = { it.id }) { program ->
                    val playable = program.isPlayableForBrowse()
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
