package moe.huggy.honorebi.ui.mobile

import com.beeregg2001.komorebi.ui.components.isRecordingInProgress

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CellTower
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.Program
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.decorateLiveProgramTitle
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.ui.live.logoUrlFor
import com.beeregg2001.komorebi.ui.video.player.formatBroadcastTime
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.RecordViewModel
import com.beeregg2001.komorebi.viewmodel.ReserveViewModel
import java.time.Instant
import java.time.OffsetDateTime
import moe.huggy.honorebi.ui.player.PlayerPresentationState
import moe.huggy.honorebi.data.offline.OfflineGenerationStore

internal class MobilePanelState {
    var selected by mutableIntStateOf(0)
    var group by mutableStateOf<String?>(null)
    val channels = LazyListState()
    val series = LazyListState()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MobileWatchPanel(
    modifier: Modifier,
    panel: MobilePanelState,
    watch: MobileWatchState,
    target: PlaybackTarget,
    channel: Channel?,
    grouped: Map<String, List<Channel>>,
    logos: Map<String, String>,
    channels: ChannelViewModel,
    timeFormat: String,
    canReserve: Boolean,
    playback: PlayerPresentationState,
    onRecording: (RecordedProgram) -> Unit,
    bottomInset: Dp = 0.dp,
    imeVisible: Boolean = false,
) {
    val recorded = (target as? PlaybackTarget.Recorded)?.program
    val local = (target as? PlaybackTarget.LocalFile)?.recording
    val offlineItems = LocalOfflinePlaybackItems.current
    val playOffline = LocalPlayOffline.current
    val context = LocalContext.current
    val currentOffline = offlineItems.firstOrNull { local?.uri?.path == OfflineGenerationStore(context).directory(it.generation).resolve("playlist.m3u8").path }
    val event = local?.program?.collectAsStateWithLifecycle()?.value
    val jellyfin = target as? PlaybackTarget.Jellyfin
    val jellyfinEpisodes = remember(jellyfin?.episodes, watch.jellyfinEpisodes) {
        watch.jellyfinEpisodes.ifEmpty { jellyfin?.episodes.orEmpty() }
    }
    val current = jellyfin?.let { show ->
        watch.jellyfinItem
            ?: jellyfinEpisodes.find { it.id == playback.returnState.lastPlayedJellyfinItemId }
            ?: show.item
    }
    val activeSmb = if (target is PlaybackTarget.Smb) watch.smbItem ?: target.item else null
    val hasSmbSeries = target is PlaybackTarget.Smb && watch.smbSections.sumOf { it.items.size } > 1
    val hasSmbChapters = target is PlaybackTarget.Smb && watch.smbChapters.isNotEmpty()
    var recordedLogoUrl by remember(recorded?.channel?.id) {
        mutableStateOf(recorded?.channel?.id?.let { logos[it] }.orEmpty())
    }
    LaunchedEffect(recorded?.channel?.id, logos) {
        val id = recorded?.channel?.id ?: return@LaunchedEffect
        val cached = logos[id]
        if (!cached.isNullOrBlank()) {
            recordedLogoUrl = cached
        } else {
            recordedLogoUrl = runCatching { channels.getChannelLogoUrl(id) }.getOrDefault("")
        }
    }
    val tabs = buildList {
        add(R.string.mobile_program_info)
        if (channel != null) add(R.string.video_info_channel)
        if (recorded != null || jellyfinEpisodes.size > 1 || hasSmbSeries) add(R.string.home_series)
        if (hasSmbChapters) add(R.string.mobile_chapters)
        if (recorded != null || local?.offlineProgram != null) add(R.string.mobile_offline_completed)
        if (channel != null || recorded != null) add(R.string.guide_comments)
    }
    val selected = panel.selected.coerceAtMost(tabs.lastIndex)
    val pagerState = rememberSyncedPagerState(tabs.size, selected) { panel.selected = it }
    Column(modifier) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = false,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) { page ->
            Column(Modifier.fillMaxSize()) {
        when (tabs[page]) {
            R.string.mobile_offline_completed -> {
                if (offlineItems.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.mobile_offline_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(offlineItems, key = { it.id }) { item ->
                            val active = item.id == currentOffline?.id
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                                    .clickable(enabled = !active && playOffline != null) { playOffline?.invoke(item) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AsyncImage(
                                    model = OfflineGenerationStore(context).directory(item.generation).resolve("thumbnail.webp"),
                                    contentDescription = null,
                                    modifier = Modifier.size(96.dp, 54.dp).clip(RoundedCornerShape(6.dp)),
                                    contentScale = ContentScale.Crop,
                                )
                                Column(Modifier.padding(start = 12.dp)) {
                                    DecoratedProgramText(item.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(stringResource(R.string.mobile_offline_completed), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
                        }
                    }
                }
            }
            R.string.video_info_channel -> {
                val groups = grouped.keys.toList()
                val group = panel.group?.takeIf { it in grouped }
                    ?: groups.find { key -> grouped[key].orEmpty().any { it.id == channel?.id } }
                    ?: groups.firstOrNull()
                val groupIndex = groups.indexOf(group).coerceAtLeast(0)
                if (groups.size > 1) {
                    val groupPager = rememberSyncedPagerState(groups.size, groupIndex) { idx ->
                        groups.getOrNull(idx)?.let { panel.group = it }
                    }
                    WebTabStrip(groups, groupPager.currentPage) { index ->
                        groups.getOrNull(index)?.let { panel.group = it }
                    }
                    HorizontalPager(
                        state = groupPager,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) { gIdx ->
                        val gKey = groups.getOrNull(gIdx)
                        val groupStations = grouped[gKey].orEmpty()
                        val groupListState = rememberLazyListState()
                        LaunchedEffect(gKey, channel?.id) {
                            val activeIdx = groupStations.indexOfFirst { it.id == channel?.id }
                            if (activeIdx > 1) groupListState.scrollToItem((activeIdx - 1).coerceAtLeast(0))
                        }
                        LazyColumn(state = groupListState, modifier = Modifier.fillMaxSize()) {
                            items(groupStations, key = { it.id }) { station ->
                                WatchChannelRow(
                                    station = station,
                                    logoUrl = logos.logoUrlFor(station),
                                    active = station.id == channel?.id,
                                    onClick = { playback.enterLive(station) },
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
                            }
                        }
                    }
                } else {
                    val singleStations = grouped[group].orEmpty()
                    LaunchedEffect(group, channel?.id) {
                        val activeIdx = singleStations.indexOfFirst { it.id == channel?.id }
                        if (activeIdx > 1) panel.channels.scrollToItem((activeIdx - 1).coerceAtLeast(0))
                    }
                    LazyColumn(state = panel.channels) {
                        items(singleStations, key = { it.id }) { station ->
                            WatchChannelRow(
                                station = station,
                                logoUrl = logos.logoUrlFor(station),
                                active = station.id == channel?.id,
                                onClick = { playback.enterLive(station) },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
                        }
                    }
                }
            }
            R.string.home_series -> {
                if (recorded != null) {
                    var relaxedMode by remember(recorded.id) { mutableStateOf(false) }
                    var includeOtherChannels by remember(recorded.id) { mutableStateOf(true) }
                    val baseList = remember(recorded.id, watch.series, watch.related, relaxedMode) {
                        val merged = if (relaxedMode) {
                            (watch.series + watch.related).distinctBy { it.id }
                        } else {
                            val sid = recorded.seriesId
                            val strict = if (sid != null) {
                                watch.series.filter { it.seriesId == sid || it.id == recorded.id }
                            } else {
                                watch.series
                            }
                            strict.ifEmpty { watch.series }
                        }
                        if (merged.any { it.id == recorded.id }) merged else listOf(recorded) + merged
                    }
                    val filteredSeries = remember(baseList, recorded.channel?.id, includeOtherChannels) {
                        val chId = recorded.channel?.id
                        if (includeOtherChannels || chId == null) baseList
                        else baseList.filter { it.channel?.id == chId || it.id == recorded.id }
                    }
                    Column(Modifier.fillMaxSize()) {
                        // Filter bar aligned with HonomiTV Web Watch/Panel/Series.vue
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = !relaxedMode,
                                onClick = { relaxedMode = false },
                                label = { Text("同シリーズ", fontSize = 12.sp) },
                            )
                            FilterChip(
                                selected = relaxedMode,
                                onClick = { relaxedMode = true },
                                label = { Text("関連番組", fontSize = 12.sp) },
                            )
                            Spacer(Modifier.weight(1f))
                            FilterChip(
                                selected = includeOtherChannels,
                                onClick = { includeOtherChannels = !includeOtherChannels },
                                label = { Text("他CH含む", fontSize = 12.sp) },
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
                        LazyColumn(state = panel.series, modifier = Modifier.weight(1f).fillMaxWidth()) {
                            items(filteredSeries, key = { it.id }) { episode ->
                                WatchSeriesRow(
                                    episode = episode,
                                    active = episode.id == recorded.id,
                                    timeFormat = timeFormat,
                                    onClick = { onRecording(episode) },
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
                            }
                        }
                    }
                } else if (jellyfin != null) {
                    val seasonNumbers = remember(jellyfinEpisodes) {
                        jellyfinEpisodes.mapNotNull { it.parentIndexNumber }.distinct().sorted()
                    }
                    var selectedSeason by remember(current?.id, seasonNumbers) {
                        mutableStateOf(current?.parentIndexNumber ?: seasonNumbers.firstOrNull())
                    }
                    val visibleEpisodes = remember(jellyfinEpisodes, selectedSeason, seasonNumbers) {
                        if (seasonNumbers.size <= 1 || selectedSeason == null) jellyfinEpisodes
                        else jellyfinEpisodes.filter { it.parentIndexNumber == selectedSeason }
                    }
                    LaunchedEffect(current?.id, visibleEpisodes) {
                        val activeIdx = visibleEpisodes.indexOfFirst { it.id == current?.id }
                        if (activeIdx > 1) panel.series.scrollToItem((activeIdx - 1).coerceAtLeast(0))
                    }
                    Column(Modifier.fillMaxSize()) {
                        if (seasonNumbers.size > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                seasonNumbers.forEach { seasonNum ->
                                    FilterChip(
                                        selected = selectedSeason == seasonNum,
                                        onClick = { selectedSeason = seasonNum },
                                        label = {
                                            Text(
                                                stringResource(R.string.video_season_spaced, seasonNum),
                                                fontSize = 12.sp,
                                            )
                                        },
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
                        }
                        LazyColumn(state = panel.series, modifier = Modifier.weight(1f).fillMaxWidth()) {
                            items(visibleEpisodes, key = { it.id }) { episode ->
                                WatchJellyfinEpisodeRow(
                                    episode = episode,
                                    active = episode.id == current?.id,
                                    serverConfig = watch.jellyfinServerConfig,
                                    imageUrl = watch.jellyfinImageUrl,
                                    onClick = {
                                        watch.onSelectJellyfinEpisode?.invoke(episode)
                                            ?: playback.enterJellyfin(episode, jellyfinEpisodes)
                                    },
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
                            }
                        }
                    }
                } else if (hasSmbSeries) {
                    val sections = watch.smbSections
                    val defaultSectionIdx = remember(sections) {
                        sections.indexOfFirst { sec -> sec.items.any { it.isCurrent } }.coerceAtLeast(0)
                    }
                    var selectedSectionIdx by remember(sections, defaultSectionIdx) {
                        mutableIntStateOf(defaultSectionIdx)
                    }
                    val activeSection = sections.getOrNull(selectedSectionIdx) ?: sections.firstOrNull()
                    val visibleItems = activeSection?.items.orEmpty()
                    LaunchedEffect(activeSection?.title, visibleItems) {
                        val activeIdx = visibleItems.indexOfFirst { it.isCurrent }
                        if (activeIdx > 1) panel.series.scrollToItem((activeIdx - 1).coerceAtLeast(0))
                    }
                    Column(Modifier.fillMaxSize()) {
                        if (sections.size > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                sections.forEachIndexed { idx, section ->
                                    FilterChip(
                                        selected = selectedSectionIdx == idx,
                                        onClick = { selectedSectionIdx = idx },
                                        label = { Text(section.title, fontSize = 12.sp) },
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
                        }
                        LazyColumn(state = panel.series, modifier = Modifier.weight(1f).fillMaxWidth()) {
                            items(visibleItems, key = { it.id }) { ep ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (ep.isCurrent) MaterialTheme.colorScheme.secondaryContainer
                                            else MaterialTheme.colorScheme.surface,
                                        )
                                        .clickable(enabled = !ep.isCurrent, onClick = ep.onSelect)
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.Movie,
                                        contentDescription = null,
                                        tint = if (ep.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = ep.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (ep.isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (ep.subtitle.isNotBlank()) {
                                            Text(
                                                text = ep.subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
                            }
                        }
                    }
                }
            }
            R.string.mobile_chapters -> {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(watch.smbChapters, key = { "${it.startTimeMs}_${it.label}" }) { chapter ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { watch.smbSeekToChapter?.invoke(chapter.startTimeMs) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    text = DateUtils.formatElapsedTime(chapter.startTimeMs / 1000L),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            Text(
                                text = chapter.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f))
                    }
                }
            }
            R.string.guide_comments -> MobileCommentPanel(watch, recorded != null)
            else -> QuickSearchSelectionContainer {
                LazyColumn(
                    state = watch.details,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 14.dp,
                        bottom = 14.dp + if (tabs.size <= 1) bottomInset else 0.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                if (channel != null) {
                    val now = channel.programPresent
                    val isIptv = channel.type.equals("IPTV", ignoreCase = true)
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ChannelLogoBox(
                                logoUrl = logos.logoUrlFor(channel),
                                isIptv = isIptv,
                                fallbackText = channel.channelNumber,
                                width = 48.dp,
                                height = 28.dp,
                                cornerRadius = 3.dp,
                            )
                            if (!isIptv && channel.channelNumber.isNotBlank()) {
                                Text(
                                    "Ch: ${channel.channelNumber}",
                                    Modifier.padding(start = 10.dp),
                                    fontSize = 13.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                channel.name,
                                Modifier.padding(start = if (!isIptv && channel.channelNumber.isNotBlank()) 6.dp else 10.dp),
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (now != null) {
                        programmeDetails(
                            title = decorateLiveProgramTitle(now.title, now, channel.hasPaidProgram),
                            timeText = formatBroadcastTime(now.startTime, now.endTime, timeFormat),
                            description = now.description,
                            genres = now.genres?.map { "${it.major} / ${it.middle}" }.orEmpty(),
                            details = now.detail,
                            middleContent = {
                                channel.programFollowing?.let { following ->
                                    Column(Modifier.padding(top = 6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Surface(
                                                shape = RoundedCornerShape(3.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                            ) {
                                                Text(
                                                    "NEXT",
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            formatBroadcastTime(following.startTime, following.endTime, timeFormat)?.let { nextTime ->
                                                Text(
                                                    nextTime,
                                                    Modifier.padding(start = 8.dp),
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        DecoratedProgramText(
                                            decorateLiveProgramTitle(following.title, following, channel.hasPaidProgram),
                                            Modifier.padding(top = 3.dp),
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                                Row(
                                    Modifier.padding(top = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    channel.jikkyoForce?.let { force ->
                                        Text(
                                            "勢い: $force コメ/分",
                                            fontSize = 12.5.sp,
                                            fontWeight = if (force >= 200) FontWeight.SemiBold else FontWeight.Normal,
                                            color = jikkyoForceColor(force, MaterialTheme.colorScheme.onSurfaceVariant),
                                        )
                                    }
                                    channel.viewerCount?.let { viewers ->
                                        Text(
                                            "視聴数: $viewers",
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (canReserve && now.source != "Jellyfin" && (channel.capabilities.recording || now.source == "Broadcast")) {
                                    DisableSelection {
                                        Box(Modifier.padding(top = 8.dp)) { WatchReservation(now) }
                                    }
                                }
                            },
                        )
                    } else item { Text(stringResource(R.string.appstrings_program_info_none)) }
                } else if (recorded != null) {
                    val recChannel = recorded.channel
                    val isIptv = recChannel?.type.equals("IPTV", ignoreCase = true)
                    val timeText = formatBroadcastTime(recorded.startTime, recorded.endTime, timeFormat)
                    programmeDetails(
                        title = recorded.title,
                        subtitle = recorded.subtitle,
                        headerAfterTitle = {
                            Row(
                                Modifier.padding(top = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ChannelLogoBox(
                                    logoUrl = recordedLogoUrl,
                                    isIptv = isIptv,
                                    fallbackText = recChannel?.channelNumber.orEmpty(),
                                    width = 44.dp,
                                    height = 36.dp,
                                    cornerRadius = 3.dp,
                                )
                                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                    if (recChannel != null) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (!isIptv && recChannel.channelNumber.isNotBlank()) {
                                                Text(
                                                    "Ch: ${recChannel.channelNumber}",
                                                    fontSize = 13.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Spacer(Modifier.width(5.dp))
                                            }
                                            Text(
                                                recChannel.name,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    timeText?.let {
                                        Text(
                                            it,
                                            Modifier.padding(top = 2.dp),
                                            fontSize = 12.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        },
                        timeText = null,
                        description = recorded.description,
                        genres = recorded.genres?.map { "${it.major} / ${it.middle}" }.orEmpty(),
                        middleContent = {
                            val records: RecordViewModel = hiltViewModel()
                            val mylistEntries by records.mylistEntries.collectAsStateWithLifecycle()
                            val inMylist = mylistEntries.any { it.id == recorded.id && it.type == "RecordedProgram" }
                            val download = LocalOfflineDownload.current
                            Column(
                                Modifier.padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                val recStart = recorded.recordedVideo.recordingStartTime
                                val recEnd = recorded.recordedVideo.recordingEndTime
                                if (!recStart.isNullOrBlank() && !recEnd.isNullOrBlank()) {
                                    val recPeriod = formatBroadcastTime(recStart, recEnd, timeFormat)
                                    if (!recPeriod.isNullOrBlank()) {
                                        val partialNote = if (recorded.isPartiallyRecorded) " (一部のみ録画)" else ""
                                        Text(
                                            "録画期間$partialNote: $recPeriod",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    "コメント数: ${if (watch.archive.isNotEmpty()) watch.archive.size else "--"}",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                DisableSelection {
                                    FlowRow(
                                        modifier = Modifier.padding(top = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                    val actionShape = RoundedCornerShape(8.dp)
                                    val actionPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                                    FilledTonalButton(
                                        onClick = { records.toggleMylist(recorded) {} },
                                        modifier = Modifier.height(36.dp),
                                        shape = actionShape,
                                        contentPadding = actionPadding,
                                    ) {
                                        Icon(
                                            if (inMylist) Icons.Outlined.Check else Icons.Outlined.Add,
                                            contentDescription = null,
                                            tint = if (inMylist) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            if (inMylist) "マイリストに追加済み" else "マイリストに追加",
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                        )
                                    }
                                    if (download != null && !recorded.isRecordingInProgress()) {
                                        val offlineState = offlineStatus(LocalOfflineItems.current, recorded.id)
                                        val label = when (offlineState) {
                                            moe.huggy.honorebi.data.offline.OfflineDownloadState.WAITING -> R.string.mobile_offline_waiting
                                            moe.huggy.honorebi.data.offline.OfflineDownloadState.DOWNLOADING -> R.string.mobile_offline_downloading
                                            moe.huggy.honorebi.data.offline.OfflineDownloadState.FINALIZING -> R.string.mobile_offline_finalizing
                                            moe.huggy.honorebi.data.offline.OfflineDownloadState.PAUSED_METERED -> R.string.mobile_offline_paused
                                            moe.huggy.honorebi.data.offline.OfflineDownloadState.PAUSED -> R.string.mobile_offline_paused_manual
                                            moe.huggy.honorebi.data.offline.OfflineDownloadState.COMPLETED -> R.string.mobile_offline_completed
                                            else -> R.string.mobile_offline_download
                                        }
                                        val isCompleted = offlineState == moe.huggy.honorebi.data.offline.OfflineDownloadState.COMPLETED
                                        FilledTonalButton(
                                            onClick = { download(recorded) },
                                            modifier = Modifier.height(36.dp),
                                            shape = actionShape,
                                            contentPadding = actionPadding,
                                        ) {
                                            Icon(
                                                if (isCompleted) Icons.Outlined.Check else Icons.Outlined.Download,
                                                contentDescription = null,
                                                tint = if (isCompleted) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(stringResource(label), fontSize = 12.5.sp, maxLines = 1)
                                        }
                                    }
                                    }
                                }
                            }
                        },
                        details = recorded.detail,
                    )
                } else if (local?.offlineProgram != null) {
                    val offline = local.offlineProgram
                    programmeDetails(
                        title = offline.title,
                        subtitle = offline.subtitle,
                        headerAfterTitle = {
                            offline.channel?.let { station ->
                                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    val logo = currentOffline?.let { "${it.server}/api/channels/${station.displayChannelId}/logo" }.orEmpty()
                                    ChannelLogoBox(logo, station.type.equals("IPTV", ignoreCase = true), station.channelNumber, 44.dp, 36.dp, 3.dp)
                                    Text(station.name, Modifier.padding(start = 12.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Text(stringResource(R.string.mobile_offline_completed), Modifier.padding(top = 8.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        },
                        timeText = formatBroadcastTime(offline.startTime, offline.endTime, timeFormat),
                        description = offline.description,
                        genres = offline.genres?.map { "${it.major} / ${it.middle}" }.orEmpty(),
                        details = offline.detail,
                    )
                } else if (current != null) {
                    val seriesMeta = buildList {
                        current.seriesName?.takeIf { it.isNotBlank() && it != current.name }?.let(::add)
                        val epCode = buildString {
                            current.parentIndexNumber?.let { append("S$it") }
                            current.indexNumber?.let {
                                if (isNotEmpty()) append(" ")
                                append("E$it")
                            }
                        }
                        if (epCode.isNotEmpty()) add(epCode)
                        (current.durationMs / 60_000L).takeIf { it > 0L }?.let { add("${it}分") }
                        current.productionYear?.let { add(it.toString()) }
                        current.communityRating?.takeIf { it > 0f }?.let { add(String.format("★ %.1f", it)) }
                    }.joinToString(" · ")
                    programmeDetails(
                        title = current.name,
                        subtitle = seriesMeta.ifBlank { null },
                        timeText = null,
                        description = current.overview,
                        genres = emptyList(),
                        details = null,
                        middleContent = watch.onNextJellyfinEpisode?.let { nextAction ->
                            {
                                DisableSelection {
                                    FilledTonalButton(
                                        onClick = nextAction,
                                        modifier = Modifier.padding(top = 6.dp).height(36.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    ) {
                                        Icon(Icons.Outlined.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.home_ui_14), fontSize = 12.5.sp)
                                    }
                                }
                            }
                        },
                    )
                } else if (local != null) {
                    programmeDetails(
                        title = event?.title?.takeIf { it.isNotBlank() } ?: local.name,
                        timeText = event?.let { moe.huggy.honorebi.ui.player.localBroadcastTime(it) },
                        description = event?.description.orEmpty(),
                        genres = emptyList(),
                        details = null,
                        subtitle = local.name.takeIf { !event?.title.isNullOrBlank() },
                    )
                } else if (activeSmb != null) {
                    val smbTitle = watch.smbTitle.ifBlank { activeSmb.name }
                    val smbMeta = buildList {
                        watch.smbLocation.takeIf { it.isNotBlank() }?.let(::add)
                        activeSmb.size.takeIf { it > 0L }?.let { add(Formatter.formatShortFileSize(context, it)) }
                    }.joinToString(" · ")
                    programmeDetails(
                        title = smbTitle,
                        subtitle = activeSmb.name.takeIf { it != smbTitle },
                        timeText = smbMeta.ifBlank { null },
                        description = "",
                        genres = emptyList(),
                        details = null,
                        middleContent = watch.onNextSmbEpisode?.let { nextAction ->
                            {
                                DisableSelection {
                                    FilledTonalButton(
                                        onClick = nextAction,
                                        modifier = Modifier.padding(top = 6.dp).height(36.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    ) {
                                        Icon(Icons.Outlined.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.home_ui_14), fontSize = 12.5.sp)
                                    }
                                }
                            }
                        },
                    )
                }
            }
            }
        }
            }
        }
        if (tabs.size > 1 && !imeVisible) {
            WatchPanelBottomNavigation(
                tabs = tabs,
                selectedIndex = pagerState.currentPage.coerceAtMost(tabs.lastIndex),
                bottomInset = bottomInset,
                onSelect = { panel.selected = it },
            )
        }
    }
}

/**
 * Mirrors HonomiTV Web `Watch/Panel.vue` `.watch-panel__navigation` bottom icon+label bar.
 */
@Composable
private fun WatchChannelRow(
    station: Channel,
    logoUrl: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val present = station.programPresent
    val containerColor = if (active) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val progress = remember(present?.startTime, present?.endTime) {
        if (present == null) null
        else runCatching {
            val start = OffsetDateTime.parse(present.startTime).toInstant().toEpochMilli()
            val end = OffsetDateTime.parse(present.endTime).toInstant().toEpochMilli()
            val span = (end - start).coerceAtLeast(1L)
            ((Instant.now().toEpochMilli() - start).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        }.getOrNull()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(containerColor)
            .clickable(enabled = !active, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelLogoBox(
                logoUrl = logoUrl,
                isIptv = station.type.equals("IPTV", ignoreCase = true),
                fallbackText = station.channelNumber,
                width = 56.dp,
                height = 32.dp,
                cornerRadius = 4.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = station.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                DecoratedProgramText(
                    text = present?.let { decorateLiveProgramTitle(it.title, it, station.hasPaidProgram) }
                        ?: stringResource(R.string.appstrings_program_info_none),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    preserveTrailingBadges = true,
                )
                val range = present?.let { mobileProgramTimeRange(it.startTime, it.endTime) }.orEmpty()
                val next = station.programFollowing?.let { stringResource(R.string.home_ui_14) + " · " + it.title }
                val line = listOfNotNull(range.takeIf { it.isNotEmpty() }, next).joinToString("  ")
                if (line.isNotEmpty()) {
                    DecoratedProgramText(
                        text = line,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        preserveTrailingBadges = true,
                    )
                }
            }
        }
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = if (active) 0.9f else 0.55f),
                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.18f),
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
private fun WatchJellyfinEpisodeRow(
    episode: JellyfinVodItem,
    active: Boolean,
    serverConfig: JellyfinServerConfig?,
    imageUrl: ((itemId: String, imageType: String, maxWidth: Int, maxHeight: Int) -> String)?,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val durationMin = (episode.durationMs / 60_000L).toInt()
    val containerColor = if (active) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val thumbRequest = remember(episode.id, serverConfig, imageUrl) {
        if (serverConfig?.isReady == true && imageUrl != null) {
            ImageRequest.Builder(context)
                .data(imageUrl(episode.id, "Primary", 320, 180))
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .build()
        } else null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(containerColor)
            .clickable(enabled = !active, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (thumbRequest != null) {
            Box(
                Modifier
                    .size(96.dp, 54.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Movie,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(20.dp),
                )
                AsyncImage(
                    model = thumbRequest,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                if (durationMin > 0) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    ) {
                        Text("${durationMin}分", fontSize = 10.sp, color = Color.White)
                    }
                }
                episode.progressFraction?.takeIf { it > 0f }?.let { fraction ->
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(fraction)
                            .height(3.dp)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            val titleText = buildString {
                episode.indexNumber?.let { append("#$it ") }
                append(episode.name)
            }
            Text(
                text = titleText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                if (active) stringResource(R.string.video_playing) else null,
                if (durationMin > 0 && thumbRequest == null) "${durationMin}分" else null,
                episode.overview.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun WatchSeriesRow(
    episode: RecordedProgram,
    active: Boolean,
    timeFormat: String,
    onClick: () -> Unit,
) {
    val thumbUrl = episode.directThumbnailUrl ?: episode.apiThumbnailUrl
    val durationMin = (episode.recordedVideo.duration / 60.0).toInt()
    val containerColor = if (active) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(containerColor)
            .clickable(enabled = !active && episode.isPlayableForBrowse(), onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (thumbUrl != null) {
            Box(
                Modifier
                    .size(96.dp, 54.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                AsyncImage(
                    model = episode.recordedThumbnailModel(thumbUrl),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                if (episode.isRecordingInProgress()) {
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0xFFD32F2F))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    ) {
                        Text("録画中", fontSize = 9.5.sp, color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
                if (durationMin > 0) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    ) {
                        Text("${durationMin}分", fontSize = 10.sp, color = Color.White)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            DecoratedProgramText(
                text = episode.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                preserveTrailingBadges = true,
            )
            val meta = listOfNotNull(
                episode.channel?.name?.takeIf { it.isNotBlank() },
                formatBroadcastTime(episode.startTime, episode.endTime, timeFormat),
            ).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun WatchPanelBottomNavigation(
    tabs: List<Int>,
    selectedIndex: Int,
    bottomInset: Dp,
    onSelect: (Int) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = bottomInset)) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, labelRes ->
                    val active = index == selectedIndex
                    val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    val icon = when (labelRes) {
                        R.string.mobile_program_info -> if (active) Icons.Filled.Info else Icons.Outlined.Info
                        R.string.video_info_channel -> Icons.Outlined.CellTower
                        R.string.home_series -> Icons.Outlined.VideoLibrary
                        R.string.mobile_chapters -> Icons.Outlined.FormatListNumbered
                        R.string.mobile_offline_completed -> Icons.Outlined.Download
                        R.string.guide_comments -> if (active) Icons.Filled.ChatBubble else Icons.Outlined.ChatBubbleOutline
                        else -> Icons.Outlined.Info
                    }
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .semantics { this.selected = active }
                            .clickable(
                                interactionSource = interaction,
                                indication = ripple(bounded = false, radius = 32.dp),
                                role = Role.Tab,
                                onClick = { onSelect(index) },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            modifier = Modifier.size(23.dp),
                            tint = tint,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            stringResource(labelRes),
                            fontSize = 10.5.sp,
                            lineHeight = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = tint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun LazyListScope.programmeDetails(
    title: String,
    timeText: String?,
    description: String,
    genres: List<String>,
    details: Map<String, String>?,
    subtitle: String? = null,
    headerAfterTitle: (@Composable () -> Unit)? = null,
    middleContent: (@Composable () -> Unit)? = null,
) {
    item {
        DecoratedProgramText(
            title,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 27.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
        subtitle?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                Modifier.padding(top = 4.dp),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        headerAfterTitle?.invoke()
        timeText?.let {
            Text(
                it,
                Modifier.padding(top = 6.dp),
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (description.isNotBlank()) {
        item {
            LinkedText(
                text = description,
                fontSize = 13.sp,
                lineHeight = 21.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (genres.isNotEmpty()) {
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                genres.forEach { genre ->
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            genre,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    if (middleContent != null) {
        item { middleContent() }
    }
    details?.forEach { (heading, body) ->
        item {
            Column(Modifier.padding(top = 6.dp)) {
                Text(
                    heading,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LinkedText(
                    text = body,
                    modifier = Modifier.padding(top = 6.dp),
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
