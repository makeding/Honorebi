package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringArrayResource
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
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.OnAirSeries
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.viewmodel.OnAirLoadState
import com.beeregg2001.komorebi.viewmodel.OnAirViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import moe.huggy.honorebi.data.BackendCapabilities

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MobileOnAirScreen(
    caps: BackendCapabilities,
    settings: SettingsViewModel,
    stations: List<Channel>,
    logos: Map<String, String>,
    onProgram: (RecordedProgram) -> Unit,
    vm: OnAirViewModel = hiltViewModel(),
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val ip by settings.konomiIp.collectAsStateWithLifecycle()
    val port by settings.konomiPort.collectAsStateWithLifecycle()
    DisposableEffect(vm) { vm.onEnterPage(); onDispose { vm.onLeavePage() } }
    val expanded = state.expanded
    BackHandler(expanded != null) { vm.collapseSeries() }
    val isLoading = state.listStatus == OnAirLoadState.Loading
    RegisterMobileRefresh(enabled = !isLoading, onClick = vm::retryList)

    val seasonIndex = state.seasons.indexOfFirst { it.seasonId == state.selectedSeasonId }.coerceAtLeast(0)
    val currentSeasonLabel = state.seasons.getOrNull(seasonIndex)?.seasonLabel.orEmpty()
    val prevSeason = state.seasons.getOrNull(seasonIndex + 1)
    val nextSeason = state.seasons.getOrNull(seasonIndex - 1)
    val stationMap = remember(stations) { stations.associateBy { it.id } }
    val weekdays = stringArrayResource(R.array.onair_weekdays).toList()
    val seriesByWeekday = remember(state.series) {
        (0..6).map { dayIdx -> state.series.filter { it.weekday == dayIdx } }
    }
    val totalCount = state.series.size
    val completeCount = remember(state.series) {
        state.series.count { it.recordedEpisodesCount > 0 && it.missingEpisodesCount == 0 && it.partiallyRecordedEpisodesCount == 0 }
    }

    Column(Modifier.fillMaxSize()) {
        // Header matching Web Series/OnAir.vue (season switcher + total/complete stats)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.seasons.size > 1) {
                IconButton(
                    onClick = { prevSeason?.let { vm.selectSeason(it.seasonId) } },
                    enabled = prevSeason != null,
                    modifier = Modifier.size(34.dp),
                ) { Icon(Icons.Outlined.ChevronLeft, null) }
                Text(
                    currentSeasonLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                IconButton(
                    onClick = { nextSeason?.let { vm.selectSeason(it.seasonId) } },
                    enabled = nextSeason != null,
                    modifier = Modifier.size(34.dp),
                ) { Icon(Icons.Outlined.ChevronRight, null) }
            } else if (currentSeasonLabel.isNotBlank()) {
                Text(
                    currentSeasonLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            if (totalCount > 0) {
                Text(
                    "$totalCount 作品",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (completeCount > 0) {
                    Text(
                        " · $completeCount 完録",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        when (val status = state.listStatus) {
            is OnAirLoadState.Error -> MobileError(status.message, vm::retryList)
            OnAirLoadState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            else -> Unit
        }
        if (!isLoading && state.listStatus !is OnAirLoadState.Error && state.series.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.mobile_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }

        // 7-column weekly grid matching HonomiTV Web Series/OnAir.vue (.on-air-week)
        val horizontalScroll = rememberScrollState()
        val verticalScroll = rememberScrollState()
        Row(
            Modifier
                .fillMaxSize()
                .horizontalScroll(horizontalScroll)
                .verticalScroll(verticalScroll)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            weekdays.forEachIndexed { dayIndex, dayLabel ->
                val daySeries = seriesByWeekday.getOrElse(dayIndex) { emptyList() }
                val dayColor = com.beeregg2001.komorebi.ui.onair.OnAirWeekdayColors[dayIndex % com.beeregg2001.komorebi.ui.onair.OnAirWeekdayColors.size]
                Column(
                    Modifier.width(164.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = dayColor,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                dayLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                stringResource(R.string.onair_item_count, daySeries.size),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.95f),
                                modifier = Modifier
                                    .background(Color.Black.copy(alpha = 0.22f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    daySeries.forEach { series ->
                        OnAirWebStyleCard(
                            series = series,
                            isSelected = expanded?.seriesId == series.id,
                            caps = caps,
                            ip = ip,
                            port = port,
                            stationMap = stationMap,
                            logos = logos,
                            onClick = {
                                if (expanded?.seriesId == series.id) vm.collapseSeries() else vm.expandSeries(series.id)
                            },
                        )
                    }
                }
            }
        }
    }

    // Expanded episode list sheet matching Web SeriesEpisodeList
    if (expanded != null) {
        val selectedSeries = state.series.firstOrNull { it.id == expanded.seriesId }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val listState = rememberLazyListState()
        val sheetScrollConnection = rememberBottomSheetScrollConnection {
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
        ModalBottomSheet(
            onDismissRequest = { vm.collapseSeries() },
            sheetState = sheetState,
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
                if (selectedSeries != null) {
                    DecoratedProgramText(
                        text = selectedSeries.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                when (val status = expanded.programsStatus) {
                    is OnAirLoadState.Error -> MobileError(status.message, vm::retryPrograms)
                    OnAirLoadState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> Unit
                }
                if (expanded.programsStatus !is OnAirLoadState.Loading && expanded.programs.isEmpty()) {
                    Text(
                        stringResource(R.string.mobile_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.heightIn(max = 420.dp).nestedScroll(sheetScrollConnection),
                ) {
                    items(expanded.programs, key = { it.id }) { episode ->
                        val playable = episode.isPlayableForBrowse()
                        val epUrl = episode.directThumbnailUrl ?: episode.apiThumbnailUrl
                            ?: UrlBuilder.getThumbnailUrl(caps.backend, ip, port, episode.id.toString())
                        ListItem(
                            modifier = Modifier.clickable(enabled = playable) {
                                vm.collapseSeries()
                                onProgram(episode)
                            },
                            leadingContent = {
                                Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                    AsyncImage(
                                        model = episode.recordedThumbnailModel(epUrl),
                                        contentDescription = null,
                                        modifier = Modifier.size(92.dp, 52.dp).clip(RoundedCornerShape(6.dp)),
                                        contentScale = ContentScale.Crop,
                                    )
                                }
                            },
                            headlineContent = {
                                DecoratedProgramText(
                                    episode.subtitle?.takeIf { it.isNotBlank() } ?: episode.title,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            supportingContent = {
                                Text(mobileTime(episode.startTime), style = MaterialTheme.typography.bodySmall)
                            },
                            trailingContent = {
                                if (playable) Icon(Icons.Outlined.PlayArrow, null, tint = MaterialTheme.colorScheme.primary)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnAirWebStyleCard(
    series: OnAirSeries,
    isSelected: Boolean,
    caps: BackendCapabilities,
    ip: String,
    port: String,
    stationMap: Map<String, Channel>,
    logos: Map<String, String>,
    onClick: () -> Unit,
) {
    val thumbUrls = remember(series.thumbnailRecordedProgramIds, caps.backend, ip, port) {
        series.thumbnailRecordedProgramIds.take(4).map { id ->
            UrlBuilder.getThumbnailUrl(caps.backend, ip, port, id.toString())
        }
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 0.5.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
        ),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 11f)) {
            when (thumbUrls.size) {
                0 -> Unit
                1 -> AsyncImage(thumbUrls[0], null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                2, 3 -> Row(Modifier.fillMaxSize()) {
                    AsyncImage(thumbUrls[0], null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                    AsyncImage(thumbUrls[1], null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                }
                else -> Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        AsyncImage(thumbUrls[0], null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                        AsyncImage(thumbUrls[1], null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                    }
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        AsyncImage(thumbUrls[2], null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                        AsyncImage(thumbUrls[3], null, Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                    }
                }
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.84f)))
                )
            )
            // Top-right broadcast time matching Web .on-air-card__time
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = Color.Black.copy(alpha = 0.62f),
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            ) {
                Text(
                    series.broadcastTime,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
            // Bottom title + episode status + channel logos matching Web .on-air-card__body
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 7.dp, vertical = 6.dp)) {
                DecoratedProgramText(
                    text = series.title,
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val statusText = buildString {
                        append(if (series.recordedEpisodesCount > 0) "${series.recordedEpisodesCount}話" else "話数なし")
                        if (series.missingEpisodesCount > 0) append("・${series.missingEpisodesCount}未")
                        if (series.partiallyRecordedEpisodesCount > 0) append("・${series.partiallyRecordedEpisodesCount}部")
                    }
                    Text(
                        statusText,
                        fontSize = 9.5.sp,
                        color = if (series.missingEpisodesCount > 0 || series.partiallyRecordedEpisodesCount > 0) {
                            Color(0xFFFFB74D)
                        } else {
                            Color.White.copy(alpha = 0.86f)
                        },
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    series.channelIds.take(2).forEach { channelId ->
                        ChannelLogoBox(
                            logoUrl = logos[channelId].orEmpty(),
                            isIptv = stationMap[channelId]?.type.equals("IPTV", ignoreCase = true),
                            width = 30.dp,
                            height = 18.dp,
                            cornerRadius = 3.dp,
                        )
                    }
                }
            }
        }
    }
}
