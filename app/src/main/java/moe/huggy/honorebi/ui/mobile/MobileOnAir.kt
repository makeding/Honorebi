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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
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
import com.beeregg2001.komorebi.ui.onair.OnAirWarningColor
import com.beeregg2001.komorebi.ui.onair.OnAirWeekdayColors
import com.beeregg2001.komorebi.ui.onair.isOnAirSeriesInAttentionWindow
import com.beeregg2001.komorebi.viewmodel.OnAirLoadState
import com.beeregg2001.komorebi.viewmodel.OnAirViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import moe.huggy.honorebi.data.honolink.LinkState
import moe.huggy.honorebi.ui.setting.LocalHonoLinkState
import kotlinx.coroutines.delay
import moe.huggy.honorebi.data.BackendCapabilities
import java.time.ZoneId
import java.time.ZonedDateTime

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

    val linkState = LocalHonoLinkState.current
    val showSkeleton = state.series.isEmpty() && (isLoading || linkState is LinkState.Connecting)

    Column(Modifier.fillMaxSize()) {
        // Header matching Web Series/OnAir.vue (season switcher + total/complete stats)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(horizontal = 10.dp, vertical = 4.dp),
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
            } else if (showSkeleton) {
                MobileSkeletonBox(
                    modifier = Modifier.padding(start = 4.dp).size(104.dp, 16.dp),
                    shape = RoundedCornerShape(4.dp),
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
            } else if (showSkeleton) {
                MobileSkeletonBox(
                    modifier = Modifier.size(86.dp, 13.dp),
                    shape = RoundedCornerShape(4.dp),
                )
            }
        }
        if (showSkeleton) {
            MobileOnAirSkeleton()
            return@Column
        }
        val listError = state.listStatus as? OnAirLoadState.Error
        if (listError != null) {
            MobileError(listError.message, vm::retryList)
        }
        if (!isLoading && state.listStatus !is OnAirLoadState.Error && state.series.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.mobile_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }

        // 7-column weekly grid matching HonomiTV Web Series/OnAir.vue (.on-air-week):
        // rows of 7 weekday cards, with the clicked series expanding inline below its row.
        val horizontalScroll = rememberScrollState()
        val verticalScroll = rememberScrollState()
        val density = LocalDensity.current
        val jst = remember { ZoneId.of("Asia/Tokyo") }
        var nowJst by remember { mutableStateOf(ZonedDateTime.now(jst)) }
        LaunchedEffect(Unit) {
            while (true) {
                delay(60_000L)
                nowJst = ZonedDateTime.now(jst)
            }
        }
        val currentSeason = state.selectedSeasonId == state.currentSeasonId
        var rememberedDetailsHeight by remember { mutableStateOf(0.dp) }
        val maxRows = remember(seriesByWeekday) { seriesByWeekday.maxOfOrNull { it.size } ?: 0 }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val panelWidth = (maxWidth - 16.dp).coerceIn(280.dp, 520.dp)
            val defaultFooterHeight = if (maxWidth < 600.dp) maxHeight * 0.70f else (maxHeight * 0.52f).coerceIn(440.dp, 620.dp)
            val footerHeight = maxOf(defaultFooterHeight, rememberedDetailsHeight)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScroll)
                    .horizontalScroll(horizontalScroll)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    weekdays.forEachIndexed { dayIndex, dayLabel ->
                        val daySeries = seriesByWeekday.getOrElse(dayIndex) { emptyList() }
                        val dayColor = OnAirWeekdayColors[dayIndex % OnAirWeekdayColors.size]
                        Surface(
                            modifier = Modifier.width(164.dp),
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
                    }
                }
                for (rowIndex in 0 until maxRows) {
                    val rowSeries = List(weekdays.size) { dayIndex ->
                        seriesByWeekday.getOrElse(dayIndex) { emptyList() }.getOrNull(rowIndex)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowSeries.forEach { series ->
                            if (series != null) {
                                Box(Modifier.width(164.dp)) {
                                    OnAirWebStyleCard(
                                        series = series,
                                        isSelected = expanded?.seriesId == series.id,
                                        isAttention = currentSeason && isOnAirSeriesInAttentionWindow(series, nowJst),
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
                            } else {
                                Spacer(Modifier.width(164.dp))
                            }
                        }
                    }
                    val expandedInRow = expanded?.takeIf { exp -> rowSeries.any { it?.id == exp.seriesId } }
                    if (expandedInRow != null) {
                        val selectedSeries = rowSeries.firstOrNull { it?.id == expandedInRow.seriesId }
                        Surface(
                            modifier = Modifier
                                .offset { IntOffset(horizontalScroll.value, 0) }
                                .width(panelWidth)
                                .heightIn(min = rememberedDetailsHeight.coerceAtLeast(320.dp))
                                .onGloballyPositioned { coords ->
                                    val measured = with(density) { coords.size.height.toDp() }
                                    if (measured > rememberedDetailsHeight) rememberedDetailsHeight = measured
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    DecoratedProgramText(
                                        text = selectedSeries?.title ?: expandedInRow.summary?.title.orEmpty(),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = vm::collapseSeries, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Outlined.Close, stringResource(R.string.components_close), Modifier.size(18.dp))
                                    }
                                }
                                val desc = expandedInRow.summary?.description.orEmpty()
                                if (desc.isNotBlank()) {
                                    Text(
                                        desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                                    )
                                }
                                when (val status = expandedInRow.programsStatus) {
                                    is OnAirLoadState.Error -> MobileError(status.message, vm::retryPrograms)
                                    OnAirLoadState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 14.dp))
                                    else -> Unit
                                }
                                if (expandedInRow.programsStatus !is OnAirLoadState.Loading && expandedInRow.programs.isEmpty()) {
                                    Text(
                                        stringResource(R.string.mobile_empty),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                                expandedInRow.programs.forEach { episode ->
                                    val playable = episode.isPlayableForBrowse()
                                    val epUrl = episode.directThumbnailUrl ?: episode.apiThumbnailUrl
                                        ?: UrlBuilder.getThumbnailUrl(caps.backend, ip, port, episode.id.toString())
                                    ListItem(
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        modifier = Modifier.clickable(enabled = playable) { onProgram(episode) },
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
                // Match Web .on-air-details-footer: preserve scroll extent when collapsing/switching panels.
                Spacer(Modifier.height(footerHeight))
            }
        }
    }
}

@Composable
private fun OnAirWebStyleCard(
    series: OnAirSeries,
    isSelected: Boolean,
    isAttention: Boolean,
    caps: BackendCapabilities,
    ip: String,
    port: String,
    stationMap: Map<String, Channel>,
    logos: Map<String, String>,
    onClick: () -> Unit,
) {
    val thumbUrls = remember(series.thumbnailRecordedProgramIds, caps.backend, ip, port) {
        series.thumbnailRecordedProgramIds.take(3).map { id ->
            UrlBuilder.getThumbnailUrl(caps.backend, ip, port, id.toString())
        }
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = if (isSelected || isAttention) 2.dp else 0.5.dp,
            color = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isAttention -> MaterialTheme.colorScheme.primary.copy(alpha = 0.78f)
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            },
        ),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f)) {
            // Layered stacked thumbnails matching Web .on-air-card__thumbnails (--1 / --2 / --3)
            when (thumbUrls.size) {
                0 -> Unit
                1 -> AsyncImage(thumbUrls[0], null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else -> {
                    if (thumbUrls.size >= 3) {
                        AsyncImage(
                            thumbUrls[2], null,
                            Modifier.fillMaxSize(0.94f).align(Alignment.TopStart).offset(x = (-4).dp).clip(RoundedCornerShape(7.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    AsyncImage(
                        thumbUrls[1], null,
                        Modifier.fillMaxSize(0.94f).align(Alignment.TopStart).offset(x = 3.dp, y = 3.dp).clip(RoundedCornerShape(7.dp)),
                        contentScale = ContentScale.Crop,
                    )
                    AsyncImage(
                        thumbUrls[0], null,
                        Modifier.fillMaxSize(0.94f).align(Alignment.BottomEnd).clip(RoundedCornerShape(7.dp)),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.88f)))
                )
            )
            if (isAttention) {
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            // Top-right broadcast time matching Web .on-air-card__time
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (isAttention) MaterialTheme.colorScheme.primary.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.58f),
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            ) {
                Text(
                    series.broadcastTime,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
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
                    val hasWarning = series.missingEpisodesCount > 0 || series.partiallyRecordedEpisodesCount > 0
                    val statusText = buildString {
                        append(if (series.recordedEpisodesCount > 0) "${series.recordedEpisodesCount}話" else "話数情報なし")
                        if (series.missingEpisodesCount > 0) append("・${series.missingEpisodesCount}話未録画")
                        if (series.partiallyRecordedEpisodesCount > 0) append("・${series.partiallyRecordedEpisodesCount}話部分録画")
                    }
                    Text(
                        statusText,
                        fontSize = 9.5.sp,
                        fontWeight = if (hasWarning) FontWeight.Bold else FontWeight.Normal,
                        color = if (hasWarning) OnAirWarningColor else Color.White.copy(alpha = 0.86f),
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
