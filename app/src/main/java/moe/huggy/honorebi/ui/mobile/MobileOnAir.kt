package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.viewmodel.OnAirLoadState
import com.beeregg2001.komorebi.viewmodel.OnAirViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import moe.huggy.honorebi.data.BackendCapabilities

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

    Column(Modifier.fillMaxSize()) {
        if (state.seasons.size > 1 || state.visibleSeries.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.seasons.size > 1) {
                    IconButton(
                        onClick = { prevSeason?.let { vm.selectSeason(it.seasonId) } },
                        enabled = prevSeason != null,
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
                    ) { Icon(Icons.Outlined.ChevronRight, null) }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "${state.visibleSeries.size} 作品",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
        ChoiceStrip(stringArrayResource(R.array.onair_weekdays).toList(), state.selectedWeekday) {
            vm.selectWeekday(it)
        }
        when (val status = state.listStatus) {
            is OnAirLoadState.Error -> MobileError(status.message, vm::retryList)
            OnAirLoadState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            else -> Unit
        }
        if (!isLoading && state.listStatus !is OnAirLoadState.Error && state.visibleSeries.isEmpty()) {
            Text(stringResource(R.string.mobile_empty), Modifier.padding(20.dp))
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(state.visibleSeries, key = { it.id }) { series ->
                val isExpanded = expanded?.seriesId == series.id
                val thumbId = series.thumbnailRecordedProgramIds.firstOrNull()
                val thumbUrl = thumbId?.let { UrlBuilder.getThumbnailUrl(caps.backend, ip, port, it.toString()) }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isExpanded) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    ),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 7f)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable {
                                    if (isExpanded) vm.collapseSeries() else vm.expandSeries(series.id)
                                },
                        ) {
                            if (thumbUrl != null) {
                                AsyncImage(
                                    model = thumbUrl,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                            Box(
                                Modifier.fillMaxSize().background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.78f))
                                    )
                                )
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color.Black.copy(alpha = 0.65f),
                                modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                            ) {
                                Text(
                                    series.broadcastTime,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            Icon(
                                if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                            )
                            Column(
                                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp),
                            ) {
                                Text(
                                    series.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    Modifier.fillMaxWidth().padding(top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val statusText = buildString {
                                        append(if (series.recordedEpisodesCount > 0) "${series.recordedEpisodesCount}話" else "話数情報なし")
                                        if (series.missingEpisodesCount > 0) append(" · ${series.missingEpisodesCount}話未録画")
                                        if (series.partiallyRecordedEpisodesCount > 0) append(" · ${series.partiallyRecordedEpisodesCount}話部分録画")
                                    }
                                    Text(
                                        statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (series.missingEpisodesCount > 0 || series.partiallyRecordedEpisodesCount > 0) {
                                            Color(0xFFFFB74D)
                                        } else {
                                            Color.White.copy(alpha = 0.85f)
                                        },
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    series.channelIds.take(2).forEach { channelId ->
                                        val logo = logos[channelId].orEmpty()
                                        val isIptv = stationMap[channelId]?.type.equals("IPTV", ignoreCase = true)
                                        ChannelLogoBox(
                                            logoUrl = logo,
                                            isIptv = isIptv,
                                            width = 42.dp,
                                            height = 24.dp,
                                            cornerRadius = 3.dp,
                                        )
                                    }
                                }
                            }
                        }
                        if (isExpanded) {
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
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                            expanded.programs.forEachIndexed { idx, episode ->
                                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                val playable = episode.isPlayableForBrowse()
                                val epUrl = episode.directThumbnailUrl ?: episode.apiThumbnailUrl ?:
                                    UrlBuilder.getThumbnailUrl(caps.backend, ip, port, episode.id.toString())
                                ListItem(
                                    modifier = Modifier.clickable(enabled = playable) { onProgram(episode) },
                                    leadingContent = {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant,
                                        ) {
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
                                        Text(
                                            mobileTime(episode.startTime),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    },
                                    trailingContent = {
                                        if (playable) Icon(Icons.Outlined.PlayArrow, null, tint = MaterialTheme.colorScheme.primary)
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
