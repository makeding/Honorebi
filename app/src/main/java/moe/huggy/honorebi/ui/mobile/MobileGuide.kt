package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.data.util.deviceTvDayStart
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import com.beeregg2001.komorebi.viewmodel.*
import java.time.Duration
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// REGZA-style timetable genre highlight & background colors matching HonomiTV Web (App.vue + SettingsStore.ts).
private data class TimetableGenreStyle(val highlight: Color, val lightBg: Color)

private fun timetableGenreStyle(genres: List<EpgGenre>?): TimetableGenreStyle {
    val major = genres?.firstOrNull()?.major.orEmpty()
    return when {
        major.contains("ドキュメンタリー") -> TimetableGenreStyle(Color(0xFF4E7AC1), Color(0xFFEFF3FB)) // Blue
        major.contains("スポーツ") -> TimetableGenreStyle(Color(0xFF03A9F4), Color(0xFFE1F5FE)) // Cyan
        major.contains("ドラマ") -> TimetableGenreStyle(Color(0xFFF50094), Color(0xFFF6EAEF)) // Pink
        major.contains("アニメ") -> TimetableGenreStyle(Color(0xFFFFEB3B), Color(0xFFFFFDE7)) // Yellow
        major.contains("バラエティ") -> TimetableGenreStyle(Color(0xFF8BC34A), Color(0xFFF1F8E9)) // Lime
        major.contains("音楽") -> TimetableGenreStyle(Color(0xFFFF9800), Color(0xFFFFF3E0)) // Orange
        major.contains("映画") -> TimetableGenreStyle(Color(0xFFA3421F), Color(0xFFFFF2EB)) // Brown
        major.contains("劇場") -> TimetableGenreStyle(Color(0xFFC59A2F), Color(0xFFFDF5E2)) // Ochre
        major.contains("趣味") -> TimetableGenreStyle(Color(0xFF009688), Color(0xFFE0F2F1)) // Teal
        else -> TimetableGenreStyle(Color(0xFFFFFFFF), Color(0xFFF8F8F8)) // White (ニュース/情報/福祉/その他)
    }
}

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
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var day by rememberSaveable { mutableIntStateOf(0) }
    var targetHour by rememberSaveable { mutableStateOf<Int?>(null) }
    var jump by remember { mutableIntStateOf(0) }
    val start = remember { OffsetDateTime.now().deviceTvDayStart() }
    val target = start.plusDays(day.toLong())

    RegisterMobileSearch(active = searchOpen || active.isNotEmpty()) {
        if (searchOpen || active.isNotEmpty()) {
            searchOpen = false
            epg.clearSearch()
        } else {
            searchOpen = true
        }
    }
    RegisterMobileRefresh(enabled = epg.uiState !is EpgUiState.Loading) {
        epg.refreshEpgData()
        if (canReserve) reservations.fetchReserves()
    }

    LaunchedEffect(epg) { epg.ensureInitialDataLoaded() }
    LaunchedEffect(canReserve) { if (canReserve) reservations.fetchReserves() }
    LaunchedEffect(target) { epg.updateTargetTime(target) }
    BackHandler(active.isNotEmpty() || searchOpen) {
        searchOpen = false
        epg.clearSearch()
    }

    Column(Modifier.fillMaxSize()) {
        if (searchOpen || active.isNotEmpty()) {
            MobileSearch(query, epg::updateSearchQuery, { epg.executeSearch(it) }) {
                epg.clearSearch()
                searchOpen = false
            }
        }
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
                val typeOptions = if (hasPinned) listOf("ピン留め") + types else types
                val currentTypeLabel = if (hasPinned && showPinned) "ピン留め"
                else types.getOrNull(types.indexOf(type).coerceAtLeast(0)).orEmpty()
                val data = if (hasPinned && showPinned) pinnedRows
                else ui.data.filter { it.channel.type == types.getOrNull(types.indexOf(type).coerceAtLeast(0)) }

                val dayLabels = remember(start) {
                    (0..6).map { start.plusDays(it.toLong()).format(DateTimeFormatter.ofPattern("M/d(E)")) }
                }
                val timeSlots = listOf(null to "現在時刻", 4 to "04:00", 8 to "08:00", 12 to "12:00", 16 to "16:00", 20 to "20:00", 0 to "00:00")

                // Compact single-row mobile control bar matching HonomiTV Web TimeTable.vue
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TimetableDropdownPill(
                        label = currentTypeLabel,
                        options = typeOptions,
                        modifier = Modifier.weight(1f),
                    ) { idx ->
                        if (hasPinned && idx == 0) {
                            showPinned = true
                        } else {
                            showPinned = false
                            val typeIdx = if (hasPinned) idx - 1 else idx
                            types.getOrNull(typeIdx)?.let { epg.updateBroadcastingType(it) }
                        }
                    }
                    TimetableDropdownPill(
                        label = dayLabels.getOrElse(day) { dayLabels.first() },
                        options = dayLabels,
                        modifier = Modifier.weight(1.1f),
                    ) { idx ->
                        day = idx
                    }
                    TimetableDropdownPill(
                        label = timeSlots.firstOrNull { it.first == targetHour }?.second ?: "現在時刻",
                        options = timeSlots.map { it.second },
                        modifier = Modifier.weight(1f),
                    ) { idx ->
                        targetHour = timeSlots[idx].first
                        jump++
                    }
                    FilledTonalIconButton(
                        onClick = { day = 0; targetHour = null; jump++ },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Outlined.Schedule, stringResource(R.string.mobile_now), modifier = Modifier.size(18.dp))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                val ids = remember(reserved) { reserved.mapTo(hashSetOf()) { it.program.id } }
                val open: (EpgChannelWrapper, EpgProgram) -> Unit = { ch, p -> detail = UiSearchResultItem(p, ch.channel, "") }
                if (data.isEmpty()) {
                    MobileMessage(R.string.mobile_empty, R.string.home_retry) { epg.refreshEpgData() }
                } else {
                    GuideGrid(data, logos, target, ids, targetHour, jump, open)
                }
            }
        }
    }
    detail?.let { item ->
        ProgrammeDialog(item.program, item.channel, stations, logos, canReserve, reservations, play, chase) { detail = null }
    }
}

@Composable
private fun TimetableDropdownPill(
    label: String,
    options: List<String>,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        ) {
            Row(
                Modifier.fillMaxWidth().height(34.dp).padding(start = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(Icons.Outlined.ArrowDropDown, null, modifier = Modifier.size(16.dp))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEachIndexed { idx, option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = { expanded = false; onSelect(idx) },
                )
            }
        }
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
    rows: List<EpgChannelWrapper>,
    logos: Map<String, String>,
    start: OffsetDateTime,
    reserved: Set<String>,
    targetHour: Int?,
    jump: Int,
    open: (EpgChannelWrapper, EpgProgram) -> Unit,
) {
    val scroll = rememberScrollState()
    val hour = 160.dp
    val headerHeight = 46.dp
    val density = LocalDensity.current
    val now = remember(start, jump) { OffsetDateTime.now() }
    val elapsed = Duration.between(start, now).toMinutes()
    val zone = remember { ZoneId.systemDefault() }

    LaunchedEffect(start, targetHour, jump) {
        val targetMinutes = if (targetHour != null) {
            val startHour = start.atZoneSameInstant(zone).hour
            val diffHours = (targetHour - startHour + 24) % 24
            diffHours * 60L
        } else if (elapsed in 0L..1439L) {
            (elapsed - 15).coerceAtLeast(0L)
        } else {
            0L
        }
        scroll.scrollTo(with(density) { (hour * (targetMinutes / 60f)).roundToPx() })
    }

    Row(Modifier.fillMaxSize().verticalScroll(scroll)) {
        // Left fixed time scale matching Web TimeTableTimeScale.vue
        Column(
            Modifier
                .width(34.dp)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(top = headerHeight),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            repeat(24) { hourIndex ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(hour),
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    Text(
                        start.plusHours(hourIndex.toLong()).format(DateTimeFormatter.ofPattern("HH")),
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        LazyRow(Modifier.weight(1f).height(hour * 24 + headerHeight)) {
            items(rows, key = { it.channel.id }) { row ->
                val isIptv = row.channel.type.equals("IPTV", ignoreCase = true)
                Box(Modifier.width(156.dp).fillMaxHeight()) {
                    row.programs.forEach { p ->
                        val startDt = runCatching { OffsetDateTime.parse(p.start_time) }.getOrNull() ?: return@forEach
                        val endDt = runCatching { OffsetDateTime.parse(p.end_time) }.getOrNull() ?: return@forEach
                        val from = Duration.between(start, startDt).seconds.coerceIn(0L, 86400L)
                        val until = Duration.between(start, endDt).seconds.coerceIn(0L, 86400L)
                        if (until > from) {
                            val cellHeight = hour * ((until - from) / 3600f)
                            val isReserved = p.id in reserved
                            val minuteLabel = startDt.atZoneSameInstant(zone).format(DateTimeFormatter.ofPattern("mm"))
                            val genreStyle = timetableGenreStyle(p.genres)
                            val isDark = com.beeregg2001.komorebi.ui.theme.KomorebiTheme.colors.isDark
                            val cellBg = when {
                                isReserved -> MaterialTheme.colorScheme.secondaryContainer
                                isDark -> MaterialTheme.colorScheme.surfaceContainer
                                else -> genreStyle.lightBg
                            }
                            val darkOverlay = if (!isReserved && isDark && genreStyle.highlight != Color.White) {
                                genreStyle.highlight.copy(alpha = 0.14f)
                            } else {
                                Color.Transparent
                            }
                            val leftBarColor = if (isReserved) Color(0xFFEF5350) else genreStyle.highlight
                            Surface(
                                onClick = { open(row, p) },
                                modifier = Modifier
                                    .offset(y = headerHeight + hour * (from / 3600f))
                                    .height(cellHeight)
                                    .fillMaxWidth()
                                    .padding(0.5.dp),
                                shape = RoundedCornerShape(3.dp),
                                color = cellBg,
                                border = BorderStroke(
                                    width = if (isReserved) 1.5.dp else 0.5.dp,
                                    color = if (isReserved) Color(0xFFEF5350) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                ),
                            ) {
                                Box(Modifier.fillMaxSize().background(darkOverlay)) {
                                    if (isReserved || genreStyle.highlight != Color.White) {
                                        Box(
                                            Modifier.align(Alignment.CenterStart).fillMaxHeight().width(3.dp)
                                                .background(leftBarColor)
                                        )
                                    }
                                    Column(Modifier.padding(start = 6.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)) {
                                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                minuteLabel,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            DecoratedProgramText(
                                                text = p.title,
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                overflow = TextOverflow.Ellipsis,
                                                maxLines = if (cellHeight >= 56.dp) 3 else 1,
                                            )
                                        }
                                        if (cellHeight >= 68.dp && p.description.isNotBlank()) {
                                            Text(
                                                p.description,
                                                modifier = Modifier.padding(top = 2.dp),
                                                fontSize = 10.sp,
                                                lineHeight = 13.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (elapsed in 0L..1439L) {
                        HorizontalDivider(
                            Modifier.offset(y = headerHeight + hour * (elapsed / 60f)).zIndex(0.5f),
                            thickness = 2.dp,
                            color = Color(0xFFEF5350),
                        )
                    }
                    // Sticky channel header matching Web TimeTableChannelHeader.vue
                    Row(
                        Modifier
                            .offset { IntOffset(0, scroll.value) }
                            .zIndex(1f)
                            .fillMaxWidth()
                            .height(headerHeight)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ChannelLogoBox(
                            logoUrl = logos[row.channel.id].orEmpty(),
                            isIptv = isIptv,
                            fallbackText = row.channel.channel_number,
                            width = 38.dp,
                            height = 22.dp,
                            cornerRadius = 3.dp,
                        )
                        Column(Modifier.weight(1f)) {
                            if (!isIptv && row.channel.channel_number.isNotBlank()) {
                                Text(
                                    row.channel.channel_number,
                                    fontSize = 9.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            Text(
                                row.channel.name,
                                fontSize = 11.sp,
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
}
