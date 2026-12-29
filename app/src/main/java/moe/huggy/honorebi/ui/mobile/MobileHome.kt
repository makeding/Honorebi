package moe.huggy.honorebi.ui.mobile

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.mapper.KonomiDataMapper
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.HonorebiMark
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.ui.live.logoUrlFor
import com.beeregg2001.komorebi.ui.main.playbackResumePositionMs
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.HomeViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun MobileHome(
    home: HomeViewModel,
    channels: ChannelViewModel,
    settings: SettingsViewModel,
    grouped: Map<String, List<Channel>>,
    history: List<KonomiHistoryProgram>,
    recent: List<RecordedProgram>,
    online: Boolean,
    allowRecordings: Boolean,
    onLive: (Channel) -> Unit,
    onRecording: (RecordedProgram) -> Unit,
    select: (MobileDestination) -> Unit,
) {
    val sections by home.homeSectionVisibility.collectAsStateWithLifecycle()
    val picks by home.genrePickupPrograms.collectAsStateWithLifecycle()
    val logos by channels.channelLogoUrls.collectAsStateWithLifecycle()
    val loading by channels.isLoading.collectAsStateWithLifecycle()
    val failed by channels.connectionError.collectAsStateWithLifecycle()
    val backend by settings.backendType.collectAsStateWithLifecycle()
    val ip by settings.konomiIp.collectAsStateWithLifecycle()
    val port by settings.konomiPort.collectAsStateWithLifecycle()
    val stations = remember(grouped) {
        grouped.values.flatten().distinctBy { it.id }.sortedByDescending { it.viewerCount ?: 0 }.take(12)
    }
    val resume = remember(history, recent) {
        history.asSequence().filter { it.smbPath == null && it.program.id.toIntOrNull() != null }
            .map { item -> recent.firstOrNull { it.id.toString() == item.program.id } ?: KonomiDataMapper.toDomainModel(item) }
            .filter { it.isPlayableForBrowse() && playbackResumePositionMs(it, history) > 0L }
            .distinctBy { it.id }.take(12).toList()
    }
    var detail by remember { mutableStateOf<EpgProgram?>(null) }
    DisposableEffect(channels) {
        channels.startPolling()
        onDispose { channels.stopPolling() }
    }
    LaunchedEffect(home, sections.showRecentRecordings, allowRecordings) {
        if (!allowRecordings) return@LaunchedEffect
        home.refreshHomeDataIfStale()
        if (sections.showRecentRecordings) channels.fetchRecentRecordings()
    }
    LaunchedEffect(stations.map { it.id }) { channels.prefetchChannelLogoUrls(stations) }
    fun refresh() {
        channels.fetchChannels()
        if (allowRecordings && sections.showRecentRecordings) channels.fetchRecentRecordings()
        if (allowRecordings) home.refreshHomeData()
    }
    @Composable
    fun RecordingStrip(programs: List<RecordedProgram>) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(programs, key = { it.id }) { program ->
                val image = program.directThumbnailUrl ?: program.apiThumbnailUrl ?:
                    UrlBuilder.getThumbnailUrl(backend, ip, port, program.id.toString())
                val position = playbackResumePositionMs(program, history)
                Column(Modifier.width(208.dp).clickable(enabled = program.isPlayableForBrowse()) { onRecording(program) }) {
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                            AsyncImage(program.recordedThumbnailModel(image), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            if (position > 0 && program.recordedVideo.duration > 0) {
                                LinearProgressIndicator(
                                    progress = { (position / (program.recordedVideo.duration * 1000)).toFloat().coerceIn(0f, 1f) },
                                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
                                )
                            }
                        }
                    }
                    Text(program.title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    program.channel?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                HonorebiMark(Modifier.size(36.dp))
                Text(stringResource(R.string.home_tab_home), Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = ::refresh, enabled = !loading) {
                    Icon(Icons.Outlined.Refresh, stringResource(R.string.appstrings_button_retry))
                }
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!online || failed) ListItem(
                headlineContent = { Text(stringResource(if (!online) R.string.mobile_offline else R.string.components_server_offline)) },
                trailingContent = { TextButton(onClick = ::refresh) { Text(stringResource(R.string.home_retry)) } },
            )
        }
        if (allowRecordings && sections.showHistory && resume.isNotEmpty()) item("resume") {
            SectionTitle(R.string.mobile_resume)
            RecordingStrip(resume)
        }
        if (sections.showHotChannels && stations.isNotEmpty()) item("live") {
            SectionTitle(R.string.home_tab_on_air) { select(MobileDestination.LIVE) }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(stations, key = { it.id }) { station ->
                    Surface(onClick = { onLive(station) }, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.width(232.dp).padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val logo = logos.logoUrlFor(station)
                                if (logo.isNotBlank()) AsyncImage(logo, null, Modifier.size(44.dp, 28.dp))
                                Text(station.name, Modifier.weight(1f).padding(horizontal = 6.dp), maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                                Icon(Icons.Default.PlayArrow, stringResource(R.string.video_play), tint = MaterialTheme.colorScheme.primary)
                            }
                            Text(station.programPresent?.title ?: stringResource(R.string.appstrings_program_info_none),
                                Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall,
                                minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (allowRecordings && sections.showRecentRecordings && recent.isNotEmpty()) item("recordings") {
            SectionTitle(R.string.home_section_4) { select(MobileDestination.RECORDINGS) }
            RecordingStrip(recent)
        }
        if (allowRecordings && sections.showPickup && picks.isNotEmpty()) {
            item { SectionTitle(R.string.mobile_picks) }
            items(picks) { (program, name) ->
                ListItem(
                    modifier = Modifier.clickable { detail = program },
                    overlineContent = { Text(name + "  ·  " + pickupTime(program)) },
                    headlineContent = { Text(program.title) },
                    supportingContent = { Text(program.description, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    leadingContent = program.gguideImageUrl?.let { url ->
                        @Composable { AsyncImage(url, null, Modifier.size(88.dp, 56.dp), contentScale = ContentScale.Crop) }
                    },
                )
            }
        }
    }
    detail?.let { program ->
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(program.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(pickupTime(program), color = MaterialTheme.colorScheme.primary)
                    Text(program.description)
                    program.detail?.forEach { (heading, description) ->
                        Text(heading, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
                        Text(description)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { detail = null }) { Text(stringResource(R.string.components_close)) } },
        )
    }
}

private fun pickupTime(program: EpgProgram): String =
    OffsetDateTime.parse(program.start_time).atZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("M/d HH:mm"))

@Composable
private fun SectionTitle(@StringRes title: Int, more: (() -> Unit)? = null) {
    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (more != null) TextButton(onClick = more) { Text(stringResource(R.string.home_ui_27)) }
    }
}
