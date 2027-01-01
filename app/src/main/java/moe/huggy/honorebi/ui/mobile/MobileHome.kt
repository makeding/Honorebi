package moe.huggy.honorebi.ui.mobile

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.mapper.KonomiDataMapper
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.ui.live.logoUrlFor
import com.beeregg2001.komorebi.ui.main.playbackResumePositionMs
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.HomeViewModel
import com.beeregg2001.komorebi.viewmodel.ReserveViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import moe.huggy.honorebi.ui.setting.LocalHonoLinkState
import moe.huggy.honorebi.ui.setting.HonoLinkDialog
import moe.huggy.honorebi.ui.setting.recoveryActionRes
import moe.huggy.honorebi.ui.setting.honoLinkFailureMessageRes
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
    canReserve: Boolean = false,
    onLive: (Channel) -> Unit,
    onRecording: (RecordedProgram) -> Unit,
    select: (MobileDestination) -> Unit,
    reservations: ReserveViewModel = hiltViewModel(),
) {
    val sections by home.homeSectionVisibility.collectAsStateWithLifecycle()
    val picks by home.genrePickupPrograms.collectAsStateWithLifecycle()
    val logos by channels.channelLogoUrls.collectAsStateWithLifecycle()
    val pinnedIds by channels.pinnedChannelIds.collectAsStateWithLifecycle()
    val loading by channels.isLoading.collectAsStateWithLifecycle()
    val failed by channels.connectionError.collectAsStateWithLifecycle()
    val linkState = LocalHonoLinkState.current
    val failureMessageRes = honoLinkFailureMessageRes(linkState, R.string.components_server_offline)
    val recovery = if (online) linkState.recoveryActionRes() else null
    var showLink by remember { mutableStateOf(false) }
    if (showLink) HonoLinkDialog(settings, tv = false, dismiss = { showLink = false })
    val backend by settings.backendType.collectAsStateWithLifecycle()
    val ip by settings.konomiIp.collectAsStateWithLifecycle()
    val port by settings.konomiPort.collectAsStateWithLifecycle()
    val allStations = remember(grouped) { grouped.values.flatten().distinctBy { it.id } }
    val stations = remember(allStations, pinnedIds) {
        val byId = allStations.associateBy { it.id }
        val pinned = pinnedIds.mapNotNull { byId[it] }
        val pinnedSet = pinned.mapTo(hashSetOf()) { it.id }
        val rest = allStations.filterNot { it.id in pinnedSet }.sortedByDescending { it.viewerCount ?: 0 }
        (pinned + rest).take(12)
    }
    val resume = remember(history, recent) {
        history.asSequence().filter { it.smbPath == null && it.program.id.toIntOrNull() != null }
            .map { item -> recent.firstOrNull { it.id.toString() == item.program.id } ?: KonomiDataMapper.toDomainModel(item) }
            .filter { it.isPlayableForBrowse() && playbackResumePositionMs(it, history) > 0L }
            .distinctBy { it.id }.take(12).toList()
    }
    var detail by remember { mutableStateOf<Pair<EpgProgram, String>?>(null) }
    DisposableEffect(channels) {
        channels.startPolling()
        onDispose { channels.stopPolling() }
    }
    LaunchedEffect(home, sections.showRecentRecordings, allowRecordings) {
        if (!allowRecordings) return@LaunchedEffect
        home.refreshHomeDataIfStale()
        if (sections.showRecentRecordings) channels.fetchRecentRecordings()
    }
    LaunchedEffect(channels) { channels.refreshPinnedChannels() }
    LaunchedEffect(canReserve) { if (canReserve) reservations.fetchReserves() }
    LaunchedEffect(stations.map { it.id }) { channels.prefetchChannelLogoUrls(stations) }
    fun refresh() {
        moe.huggy.honorebi.data.honolink.HonoLinkRoute.retryPermission()
        channels.fetchChannels()
        channels.refreshPinnedChannels()
        if (allowRecordings && sections.showRecentRecordings) channels.fetchRecentRecordings()
        if (allowRecordings) home.refreshHomeData()
    }
    RegisterMobileRefresh(enabled = !loading, onClick = ::refresh)
    @Composable
    fun RecordingStrip(programs: List<RecordedProgram>) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(programs, key = { it.id }) { program ->
                val image = program.directThumbnailUrl ?: program.apiThumbnailUrl ?:
                    UrlBuilder.getThumbnailUrl(backend, ip, port, program.id.toString())
                val position = playbackResumePositionMs(program, history)
                val durationMin = (program.recordedVideo.duration / 60.0).toInt()
                val ch = program.channel
                Column(Modifier.width(216.dp).clickable(enabled = program.isPlayableForBrowse()) { onRecording(program) }) {
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                            AsyncImage(program.recordedThumbnailModel(image), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            if (program.recordedVideo.status == "Recording") {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = Color(0xFFD32F2F).copy(alpha = 0.9f),
                                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                                ) {
                                    Text("追いかけ再生", fontSize = 10.sp, color = Color.White,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                }
                            } else if (program.isPartiallyRecorded) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = Color(0xFFE65100).copy(alpha = 0.9f),
                                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                                ) {
                                    Text("一部のみ録画", fontSize = 10.sp, color = Color.White,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                }
                            }
                            if (durationMin > 0) {
                                Box(
                                    Modifier.align(Alignment.BottomEnd).padding(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.Black.copy(alpha = 0.72f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text("${durationMin}分", fontSize = 10.sp, color = Color.White)
                                }
                            }
                            if (position > 0 && program.recordedVideo.duration > 0) {
                                LinearProgressIndicator(
                                    progress = { (position / (program.recordedVideo.duration * 1000)).toFloat().coerceIn(0f, 1f) },
                                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp),
                                )
                            }
                        }
                    }
                    DecoratedProgramText(program.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (ch != null) {
                            ChannelLogoBox(
                                logoUrl = logos[ch.id].orEmpty(),
                                isIptv = ch.type.equals("IPTV", ignoreCase = true),
                                fallbackText = ch.channelNumber,
                                width = 26.dp,
                                height = 15.dp,
                                cornerRadius = 2.dp,
                            )
                        }
                        val meta = listOfNotNull(
                            ch?.name?.takeIf { it.isNotBlank() },
                            mobileTime(program.startTime).takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        if (meta.isNotEmpty()) {
                            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            if (loading && recovery == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!online || failed) ListItem(
                headlineContent = { Text(stringResource(if (!online) R.string.mobile_offline else failureMessageRes)) },
                trailingContent = {
                    TextButton(onClick = { if (recovery != null) showLink = true else refresh() }) {
                        Text(stringResource(recovery ?: R.string.home_retry))
                    }
                },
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
                    LiveChannelCard(
                        channel = station,
                        logoUrl = logos.logoUrlFor(station),
                        modifier = Modifier.width(268.dp),
                        isPinned = station.id in pinnedIds,
                        onTogglePin = { channels.togglePinnedChannel(station.id) },
                        onClick = { onLive(station) },
                    )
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
                    modifier = Modifier.clickable { detail = program to name },
                    overlineContent = { Text(name + "  ·  " + pickupTime(program)) },
                    headlineContent = { DecoratedProgramText(program.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(program.description, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    leadingContent = program.gguideImageUrl?.let { url ->
                        @Composable {
                            AsyncImage(
                                url, null,
                                Modifier.size(88.dp, 50.dp).clip(RoundedCornerShape(6.dp)),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    },
                )
            }
        }
    }
    detail?.let { (program, channelName) ->
        ProgrammeDialog(
            program = program,
            channel = null,
            stations = allStations,
            logos = logos,
            canReserve = canReserve,
            reservations = reservations,
            play = onLive,
            chase = onRecording,
            channelName = channelName,
            close = { detail = null },
        )
    }
}

private fun pickupTime(program: EpgProgram): String =
    OffsetDateTime.parse(program.start_time).atZoneSameInstant(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("M/d HH:mm"))

@Composable
private fun SectionTitle(@StringRes title: Int, more: (() -> Unit)? = null) {
    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (more != null) TextButton(onClick = more) { Text(stringResource(R.string.home_ui_27)) }
    }
}
