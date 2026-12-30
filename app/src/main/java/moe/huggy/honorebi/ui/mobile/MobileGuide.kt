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
import androidx.compose.material.icons.automirrored.outlined.List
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import com.beeregg2001.komorebi.data.util.deviceTvDayStart
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.Duration
import kotlinx.coroutines.launch

@Composable
internal fun MobileGuide(
    stations: List<Channel>, logos: Map<String, String>, pinnedIds: List<String>, canReserve: Boolean,
    play: (Channel) -> Unit, chase: (RecordedProgram) -> Unit,
    epg: EpgViewModel = hiltViewModel(), reservations: ReserveViewModel = hiltViewModel(),
) {
    val type by epg.selectedBroadcastingType.collectAsStateWithLifecycle()
    val query by epg.searchQuery.collectAsStateWithLifecycle()
    val active by epg.activeSearchQuery.collectAsStateWithLifecycle()
    val results by epg.searchResults.collectAsStateWithLifecycle()
    val busy by epg.isSearching.collectAsStateWithLifecycle()
    val reserved by reservations.reserves.collectAsStateWithLifecycle()
    var detail by remember { mutableStateOf<UiSearchResultItem?>(null) }
    var grid by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var day by rememberSaveable { mutableIntStateOf(0) }
    val start = remember { OffsetDateTime.now().deviceTvDayStart() }
    val target = start.plusDays(day.toLong())
    var jump by remember { mutableIntStateOf(0) }
    LaunchedEffect(epg) { epg.ensureInitialDataLoaded() }
    LaunchedEffect(canReserve) { if (canReserve) reservations.fetchReserves() }
    LaunchedEffect(target) { epg.updateTargetTime(target) }
    BackHandler(active.isNotEmpty()) { epg.clearSearch() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useGrid = grid ?: (maxWidth >= 600.dp)
        Column(Modifier.fillMaxSize()) {
            MobileSearch(query, epg::updateSearchQuery, { epg.executeSearch(it) }, epg::clearSearch)
            if (active.isNotEmpty() || busy) {
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (results.isEmpty()) MobileMessage(R.string.mobile_empty, R.string.mobile_back, epg::clearSearch)
                LazyColumn {
                    items(results) { row ->
                        GuideRow(row.program, row.channel.name, reserved.any { it.program.id == row.program.id }) { detail = row }
                    }
                }
            } else when (val ui = epg.uiState) {
                EpgUiState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                is EpgUiState.Error -> MobileError(ui.message) { epg.refreshEpgData() }
                is EpgUiState.Success -> {
                    val pinnedRows = remember(ui.data, pinnedIds) {
                        if (pinnedIds.isEmpty()) emptyList()
                        else {
                            val byId = ui.data.associateBy { it.channel.id }
                            pinnedIds.mapNotNull { byId[it] }
                        }
                    }
                    val hasPinned = pinnedRows.isNotEmpty()
                    val types = ui.data.map { it.channel.type }.distinct()
                    var showPinned by rememberSaveable { mutableStateOf(false) }
                    val tabLabels = if (hasPinned) listOf("ピン留め") + types else types
                    val selectedIndex = if (hasPinned && showPinned) 0 else {
                        val baseIdx = types.indexOf(type).coerceAtLeast(0)
                        if (hasPinned) baseIdx + 1 else baseIdx
                    }
                    val data = if (hasPinned && showPinned) pinnedRows
                    else ui.data.filter { it.channel.type == types.getOrNull(types.indexOf(type).coerceAtLeast(0)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            ChoiceStrip(tabLabels, selectedIndex) { idx ->
                                if (hasPinned && idx == 0) {
                                    showPinned = true
                                } else {
                                    showPinned = false
                                    val typeIdx = if (hasPinned) idx - 1 else idx
                                    types.getOrNull(typeIdx)?.let { epg.updateBroadcastingType(it) }
                                }
                            }
                        }
                        TextButton(onClick = { day = 0; jump++ }) { Text(stringResource(R.string.mobile_now)) }
                        IconButton(onClick = { grid = !useGrid }) {
                            Icon(if (useGrid) Icons.AutoMirrored.Outlined.List else Icons.Outlined.GridView,
                                stringResource(if (useGrid) R.string.mobile_list else R.string.mobile_grid))
                        }
                    }
                    ChoiceStrip((0..6).map { start.plusDays(it.toLong()).format(DateTimeFormatter.ofPattern("M/d E")) }, day) { day = it }
                    val ids = remember(reserved) { reserved.mapTo(hashSetOf()) { it.program.id } }
                    val open: (EpgChannelWrapper, EpgProgram) -> Unit = { ch, p -> detail = UiSearchResultItem(p, ch.channel, "") }
                    when {
                        data.isEmpty() -> MobileMessage(R.string.mobile_empty, R.string.home_retry) { epg.refreshEpgData() }
                        useGrid -> GuideGrid(data, logos, target, ids, jump, open)
                        else -> key(type) {
                            var station by rememberSaveable { mutableIntStateOf(0) }
                            val selected = station.coerceIn(data.indices)
                            ChoiceStrip(data.map { it.channel.name }, selected) { station = it }
                            val row = data[selected]
                            val list = rememberLazyListState()
                            LaunchedEffect(row.channel.id, ui.targetTime, jump) {
                                val now = OffsetDateTime.now()
                                val current = row.programs.indexOfFirst { OffsetDateTime.parse(it.end_time).isAfter(now) }
                                list.scrollToItem(current.coerceAtLeast(0))
                            }
                            LazyColumn(state = list) {
                                items(row.programs) { p -> GuideRow(p, null, p.id in ids) { open(row, p) } }
                            }
                        }
                    }
                }
            }
        }
    }
    detail?.let { item ->
        ProgrammeDialog(item.program, item.channel, stations, logos, canReserve, reservations, play, chase) { detail = null }
    }
}

@Composable
private fun GuideRow(program: EpgProgram, station: String?, reserved: Boolean, open: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = open),
        overlineContent = { Text(listOfNotNull(station, mobileTime(program.start_time)).joinToString(" · ")) },
        headlineContent = { DecoratedProgramText(program.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(program.description, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        leadingContent = program.gguideImageUrl?.let { url ->
            @Composable {
                Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                    AsyncImage(url, null, Modifier.size(88.dp, 50.dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
                }
            }
        },
        trailingContent = {
            if (reserved) Icon(Icons.Outlined.EventAvailable, stringResource(R.string.mobile_schedule), tint = MaterialTheme.colorScheme.primary)
        },
    )
}

@Composable
private fun GuideGrid(
    rows: List<EpgChannelWrapper>, logos: Map<String, String>, start: OffsetDateTime, reserved: Set<String>, jump: Int,
    open: (EpgChannelWrapper, EpgProgram) -> Unit,
) {
    val scroll = rememberScrollState()
    val hour = 160.dp
    val density = LocalDensity.current
    val now = remember(start, jump) { OffsetDateTime.now() }
    val elapsed = Duration.between(start, now).toMinutes()
    LaunchedEffect(start, jump) {
        val minutes = if (elapsed in 0L..1439L) (elapsed - 15).coerceAtLeast(0) else 0
        scroll.scrollTo(with(density) { (hour * (minutes / 60f)).roundToPx() })
    }
    Row(Modifier.fillMaxSize().verticalScroll(scroll)) {
        Column(Modifier.padding(top = 48.dp)) {
            repeat(24) { hourIndex ->
                Text(start.plusHours(hourIndex.toLong()).format(DateTimeFormatter.ofPattern("HH")),
                    Modifier.height(hour).padding(6.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        LazyRow(Modifier.weight(1f).height(hour * 24 + 48.dp)) {
            items(rows, key = { it.channel.id }) { row ->
                Box(Modifier.width(182.dp).fillMaxHeight()) {
                    row.programs.forEach { p ->
                        val from = Duration.between(start, OffsetDateTime.parse(p.start_time)).seconds.coerceIn(0L, 86400L)
                        val until = Duration.between(start, OffsetDateTime.parse(p.end_time)).seconds.coerceIn(0L, 86400L)
                        if (until > from) Surface(
                            onClick = { open(row, p) },
                            modifier = Modifier.offset(y = 48.dp + hour * (from / 3600f))
                                .height(hour * ((until - from) / 3600f)).fillMaxWidth().padding(1.dp),
                            shape = RoundedCornerShape(4.dp),
                            color = if (p.id in reserved) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        ) {
                            DecoratedProgramText(mobileTime(p.start_time).substringAfter(' ') + "  " + p.title, Modifier.padding(4.dp),
                                style = MaterialTheme.typography.bodySmall, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (elapsed in 0L..1439L) HorizontalDivider(Modifier.offset(y = 48.dp + hour * (elapsed / 60f)),
                        thickness = 2.dp, color = MaterialTheme.colorScheme.primary)
                    Row(
                        Modifier.offset { androidx.compose.ui.unit.IntOffset(0, scroll.value) }
                            .zIndex(1f)
                            .fillMaxWidth()
                            .height(48.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ChannelLogoBox(
                            logoUrl = logos[row.channel.id].orEmpty(),
                            isIptv = row.channel.type.equals("IPTV", ignoreCase = true),
                            fallbackText = row.channel.channel_number,
                            width = 40.dp,
                            height = 23.dp,
                            cornerRadius = 3.dp,
                        )
                        Text(
                            row.channel.name,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
