package moe.huggy.honorebi.ui.mobile

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.live.logoUrlFor
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import moe.huggy.honorebi.data.honolink.LinkState
import moe.huggy.honorebi.ui.setting.LocalHonoLinkState
import moe.huggy.honorebi.ui.setting.honoLinkFailureMessageRes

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
    val pinnedIds by channels.pinnedChannelIds.collectAsStateWithLifecycle()
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val searchInput = rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val searchQuery = searchInput.value.text
    if (live) {
        RegisterMobileSearch(
            active = searchOpen,
            field = searchInput,
            onSubmit = {},
            onOpen = { searchOpen = true },
            onClose = {
                searchOpen = false
                searchInput.value = TextFieldValue()
            },
        )
    }
    val allStations = remember(grouped) { grouped.values.flatten().distinctBy { it.id } }
    val pinnedStations = remember(allStations, pinnedIds) {
        if (pinnedIds.isEmpty()) emptyList()
        else {
            val byId = allStations.associateBy { it.id }
            pinnedIds.mapNotNull { byId[it] }
        }
    }
    val hasPinnedTab = live && pinnedStations.isNotEmpty()
    val types = remember(grouped) { grouped.keys.toList() }
    var selectedTypeIndex by rememberSaveable { mutableIntStateOf(0) }
    val filterOptions = buildList {
        if (hasPinnedTab) add("ピン留め")
        addAll(types)
    }
    val clampedIndex = selectedTypeIndex.coerceIn(0, (filterOptions.size - 1).coerceAtLeast(0))
    fun stationsFor(index: Int): List<Channel> {
        val offset = if (hasPinnedTab) 1 else 0
        val base = when {
            hasPinnedTab && index == 0 -> pinnedStations
            else -> {
                val key = types.getOrNull(index - offset)
                key?.let { grouped[it] }.orEmpty().distinctBy { it.id }
            }
        }
        val q = searchQuery.trim()
        return if (q.isEmpty()) base else base.filter { ch ->
            ch.name.contains(q, ignoreCase = true) ||
                ch.channelNumber.contains(q, ignoreCase = true) ||
                ch.programPresent?.title?.contains(q, ignoreCase = true) == true ||
                ch.programFollowing?.title?.contains(q, ignoreCase = true) == true
        }
    }
    val stations = remember(grouped, pinnedStations, clampedIndex, hasPinnedTab, types, searchQuery) {
        stationsFor(clampedIndex)
    }
    val loading by (if (live) channels.isLoading else channels.isRecordingLoading).collectAsStateWithLifecycle()
    val failed by channels.connectionError.collectAsStateWithLifecycle()
    val linkState = LocalHonoLinkState.current
    val showSkeleton = loading || linkState is LinkState.Connecting
    val failureMessageRes = honoLinkFailureMessageRes(linkState, R.string.components_server_offline)
    val logos by channels.channelLogoUrls.collectAsStateWithLifecycle()
    fun refresh() {
        moe.huggy.honorebi.data.honolink.HonoLinkRoute.retryPermission()
        if (live) {
            channels.fetchChannels()
            channels.refreshPinnedChannels()
        } else {
            channels.fetchRecentRecordings()
        }
    }
    RegisterMobileRefresh(enabled = !loading, onClick = ::refresh)
    if (live) {
        DisposableEffect(channels) {
            channels.startPolling()
            onDispose { channels.stopPolling() }
        }
        LaunchedEffect(channels) { channels.refreshPinnedChannels() }
        LaunchedEffect(stations.map { it.id }) { channels.prefetchChannelLogoUrls(stations) }
    } else {
        LaunchedEffect(channels) { channels.fetchRecentRecordings() }
    }
    Column(Modifier.fillMaxSize()) {
        if (live && filterOptions.size > 1) {
            val pagerState = rememberSyncedPagerState(filterOptions.size, clampedIndex) { selectedTypeIndex = it }
            WebTabStrip(filterOptions, pagerState.currentPage) { selectedTypeIndex = it }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) { pageIndex ->
                val mergedStations = remember(grouped, pinnedStations, pageIndex, hasPinnedTab, types, searchQuery) {
                    buildMergedLiveChannels(stationsFor(pageIndex))
                }
                if (mergedStations.isEmpty()) {
                    if (showSkeleton) {
                        MobileLiveCatalogueSkeleton(includeTabStrip = false)
                    } else {
                        MobileMessage(
                            if (failed) failureMessageRes else R.string.home_ui_13,
                            R.string.appstrings_button_retry,
                            ::refresh,
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(320.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(mergedStations, key = { it.key }) { merged ->
                            val channel = merged.representative
                            val pinnedAny = merged.channels.any { it.id in pinnedIds }
                            LiveChannelCard(
                                channel = channel,
                                logoUrl = logos.logoUrlFor(channel),
                                showNext = true,
                                isPinned = pinnedAny,
                                displayJikkyoForce = merged.jikkyoForce,
                                displayViewerCount = merged.viewerCount,
                                alternateChannels = merged.alternateChannels,
                                logoUrlFor = { logos.logoUrlFor(it) },
                                onAlternateClick = onLive,
                                onTogglePin = {
                                    if (pinnedAny) {
                                        merged.channels.filter { it.id in pinnedIds }.forEach { channels.togglePinnedChannel(it.id) }
                                    } else {
                                        channels.togglePinnedChannel(channel.id)
                                    }
                                },
                                onClick = { onLive(channel) },
                            )
                        }
                    }
                }
            }
            return@Column
        }
        if (if (live) stations.isEmpty() else recent.isEmpty()) {
            if (showSkeleton) {
                if (live) MobileLiveCatalogueSkeleton(includeTabStrip = true)
                else MobileRecordingsSkeleton(list = true)
            } else {
                MobileMessage(
                    when {
                        failed -> failureMessageRes
                        live -> R.string.home_ui_13
                        else -> R.string.onair_no_recordings
                    },
                    R.string.appstrings_button_retry,
                    ::refresh,
                )
            }
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(320.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (live) {
                val mergedStations = buildMergedLiveChannels(stations)
                items(mergedStations, key = { it.key }) { merged ->
                    val channel = merged.representative
                    val pinnedAny = merged.channels.any { it.id in pinnedIds }
                    LiveChannelCard(
                        channel = channel,
                        logoUrl = logos.logoUrlFor(channel),
                        showNext = true,
                        isPinned = pinnedAny,
                        displayJikkyoForce = merged.jikkyoForce,
                        displayViewerCount = merged.viewerCount,
                        alternateChannels = merged.alternateChannels,
                        logoUrlFor = { logos.logoUrlFor(it) },
                        onAlternateClick = onLive,
                        onTogglePin = {
                            if (pinnedAny) {
                                merged.channels.filter { it.id in pinnedIds }.forEach { channels.togglePinnedChannel(it.id) }
                            } else {
                                channels.togglePinnedChannel(channel.id)
                            }
                        },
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
