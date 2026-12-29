@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.home

import moe.huggy.honorebi.ui.home.HomeJellyfinActionTarget
import com.beeregg2001.komorebi.ui.components.CardActionDialog
import com.beeregg2001.komorebi.ui.components.CardActionItem
import com.beeregg2001.komorebi.ui.components.CardActionRole
import com.beeregg2001.komorebi.ui.video.jellyfin.JellyfinItemActionDialog
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.*
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.HomeQuickShortcut
import com.beeregg2001.komorebi.data.HomeQuickShortcuts
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.data.util.toDeviceTime
import com.beeregg2001.komorebi.data.watchnext.WatchProgressPolicy
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.ui.components.ProvideVerticalFocusScrollSpec
import com.beeregg2001.komorebi.ui.focus.LocalVerticalRows
import com.beeregg2001.komorebi.ui.focus.rememberVerticalRows
import com.beeregg2001.komorebi.ui.home.components.*
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvContentPaddingEnd
import com.beeregg2001.komorebi.ui.theme.TvContentPaddingStart
import com.beeregg2001.komorebi.viewmodel.HomeViewModel
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryEntry
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryMode
import com.beeregg2001.komorebi.viewmodel.RecordViewModel
import java.time.OffsetDateTime

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun HomeContents(
    lastWatchedChannels: List<Channel>,
    watchHistory: List<KonomiHistoryProgram>,
    recentRecordings: List<RecordedProgram>,
    launcherApps: List<LauncherApp>,
    channelViewModel: ChannelViewModel,
    reserves: List<ReserveItem>,
    groupedChannels: Map<String, List<Channel>>,
    getLogoUrl: suspend (String) -> String,
    shouldCropLogo: Boolean,
    onChannelClick: (Channel) -> Unit,
    onHistoryClick: (KonomiHistoryProgram) -> Unit,
    onRecordedClick: (RecordedProgram) -> Unit = {},
    onReserveClick: (ReserveItem) -> Unit,
    onProgramClick: (EpgProgram) -> Unit,
    onNavigateToTab: (String) -> Unit,
    konomiIp: String, konomiPort: String,
    mirakurunIp: String, mirakurunPort: String,
    backendType: String = "KONOMITV",
    tabFocusRequester: FocusRequester,
    externalFocusRequester: FocusRequester,
    onUiReady: () -> Unit = {},
    modifier: Modifier = Modifier,
    lastFocusedChannelId: String? = null,
    lastFocusedProgramId: String? = null,
    isTopNavFocused: Boolean = false,
    homeViewModel: HomeViewModel,
    recordViewModel: RecordViewModel = hiltViewModel(),
    timeFormat: String,
    focusMemory: FocusMemory,
    tabIndex: Int = 0,
    topBarFocusRequester: FocusRequester? = null,
    onShowAllRecordings: () -> Unit = {},
    onShowSeriesList: () -> Unit = {},
    onShowSmbLibrary: () -> Unit = {},
    onOpenJellyfinEntry: (JellyfinLibraryEntry) -> Unit = {},
    onJellyfinClick: (JellyfinVodItem) -> Unit = {},
    onPlayAudioQueue: (tracks: List<JellyfinVodItem>, startIndex: Int, shuffle: Boolean, origin: String) -> Unit = { _, _, _, _ -> },
    onOpenEpgAt: (channelId: String, broadcastType: String?, startTimeIso: String?) -> Unit = { _, _, _ -> onNavigateToTab("番組表") },
    onShowOnAir: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    showInputSource: Boolean = false,
    onOpenInputSource: () -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    onTriggerScreensaver: () -> Unit = {},
    hideAppsTab: Boolean = false,
    onScrolledChanged: (Boolean) -> Unit = {},
    onNextTab: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val liveRows by channelViewModel.liveRows.collectAsStateWithLifecycle()
    val hotChannels = remember(liveRows) { homeViewModel.getHotChannels(liveRows) }
    val upcomingReserves = remember(reserves) { homeViewModel.getUpcomingReserves(reserves) }
    val genrePickup by homeViewModel.genrePickupPrograms.collectAsStateWithLifecycle()
    val pickupGenreName by homeViewModel.pickupGenreLabel.collectAsStateWithLifecycle()
    val pickupTimeSlot by homeViewModel.genrePickupTimeSlot.collectAsStateWithLifecycle()
    val groupedSeries by recordViewModel.groupedSeries.collectAsStateWithLifecycle()
    val mylistEntries by recordViewModel.mylistEntries.collectAsStateWithLifecycle()
    val mylistProgramIds = remember(mylistEntries) {
        mylistEntries.filter { it.type == "RecordedProgram" }.map { it.id }.toSet()
    }
    LaunchedEffect(recordViewModel) {
        recordViewModel.fetchRecentRecordings()
    }
    val colors = KomorebiTheme.colors
    val showToast = LocalShowToast.current
    var actionMenuHistory by remember { mutableStateOf<KonomiHistoryProgram?>(null) }
    var actionMenuHistoryFromHero by remember { mutableStateOf(false) }
    var actionMenuRecording by remember { mutableStateOf<RecordedProgram?>(null) }
    var reanalyzeChannelPicker by remember {
        mutableStateOf<Pair<RecordedProgram, List<com.beeregg2001.komorebi.data.model.VideoAvailableChannel>>?>(null)
    }
    var actionMenuJellyfin by remember { mutableStateOf<HomeJellyfinActionTarget?>(null) }
    var actionMenuLastWatchedChannel by remember { mutableStateOf<Channel?>(null) }
    var actionMenuLastWatchedFromHero by remember { mutableStateOf(false) }
    var actionMenuHotChannel by remember { mutableStateOf<UiChannelState?>(null) }
    var actionMenuPickup by remember { mutableStateOf<Pair<EpgProgram, String>?>(null) }
    var actionMenuReserve by remember { mutableStateOf<ReserveItem?>(null) }
    var editingShortcutSlot by remember { mutableStateOf<Int?>(null) }
    var selectingChannelSlot by remember { mutableStateOf<Int?>(null) }
    var lastEditedShortcutSlot by remember { mutableStateOf<Int?>(null) }
    val rawShortcutsJson by homeViewModel.homeQuickShortcutsJson.collectAsStateWithLifecycle()
    val shortcutChannelIds = remember(rawShortcutsJson) { HomeQuickShortcuts.channelIds(rawShortcutsJson) }
    val shortcutChannels = remember(groupedChannels) {
        groupedChannels.values.flatten().distinctBy { it.id }
    }
    val isTifBackend = backendType == "TIF"
    val shortcutSlots = remember(rawShortcutsJson, isTifBackend, hideAppsTab, showInputSource) {
        HomeQuickShortcuts.resolveSlots(
            rawJson = rawShortcutsJson,
            isTif = isTifBackend,
            hideAppsTab = hideAppsTab,
            showInputSource = showInputSource,
        )
    }
    val availableShortcuts = remember(isTifBackend, hideAppsTab, showInputSource) {
        HomeQuickShortcuts.availableShortcuts(
            isTif = isTifBackend,
            hideAppsTab = hideAppsTab,
            showInputSource = showInputSource,
        )
    }
    val continueWatchHistory = remember(watchHistory, recentRecordings) {
        WatchProgressPolicy.filterInProgressHistory(watchHistory, recentRecordings)
    }
    val isJellyfinReady by homeViewModel.isJellyfinReady.collectAsStateWithLifecycle()
    val jellyfinResumeItems by homeViewModel.jellyfinResumeItems.collectAsStateWithLifecycle()
    val jellyfinLatestItems by homeViewModel.jellyfinLatestItems.collectAsStateWithLifecycle()
    val jellyfinRecentAudio by homeViewModel.jellyfinRecentAudio.collectAsStateWithLifecycle()
    val sectionVisibility by homeViewModel.homeSectionVisibility.collectAsStateWithLifecycle()
    val continueWatchEntries = remember(continueWatchHistory, isJellyfinReady, jellyfinResumeItems) {
        val historyEntries = continueWatchHistory.map { ContinueWatchingEntry.History(it) }
        val jellyfinEntries = if (isJellyfinReady) {
            jellyfinResumeItems.map { ContinueWatchingEntry.Jellyfin(it) }
        } else {
            emptyList()
        }
        (historyEntries + jellyfinEntries).sortedByDescending { it.sortEpochMs }
    }
    val jellyfinHomeItems = remember(isJellyfinReady, jellyfinResumeItems, jellyfinLatestItems) {
        if (!isJellyfinReady) emptyList()
        else (jellyfinResumeItems + jellyfinLatestItems).distinctBy { it.id }.take(20)
    }
    val jellyfinAudioHomeItems = remember(isJellyfinReady, jellyfinRecentAudio) {
        if (!isJellyfinReady) emptyList() else jellyfinRecentAudio.take(20)
    }

    val quickApps = remember(launcherApps) {
        launcherApps.filterNot { homeViewModel.isPinnedSystemApp(it) }.take(5)
    }
    val showQuickApps = !hideAppsTab && quickApps.isNotEmpty()
    val topBarTarget = topBarFocusRequester ?: tabFocusRequester

    val showHistorySection = sectionVisibility.showHistory && continueWatchEntries.isNotEmpty()
    val showRecentRecordingsSection = sectionVisibility.showRecentRecordings && recentRecordings.isNotEmpty()
    val showJellyfinSection = sectionVisibility.showJellyfinVideos && jellyfinHomeItems.isNotEmpty()
    val showJellyfinAudioSection = sectionVisibility.showJellyfinAudio && jellyfinAudioHomeItems.isNotEmpty()
    val showLastWatchedSection = sectionVisibility.showLastWatched && lastWatchedChannels.isNotEmpty()
    val showHotSection = sectionVisibility.showHotChannels && hotChannels.isNotEmpty()
    val showPickupSection = sectionVisibility.showPickup && genrePickup.isNotEmpty()
    val showUpcomingSection = sectionVisibility.showUpcomingReserves && upcomingReserves.isNotEmpty()

    val availableSections =
        remember(
            showHistorySection,
            showRecentRecordingsSection,
            showJellyfinSection,
            showJellyfinAudioSection,
            showLastWatchedSection,
            showHotSection,
            showPickupSection,
            showUpcomingSection,
        ) {
            buildList {
                if (showHistorySection) add("history")
                if (showRecentRecordingsSection) add("recentRecordings")
                if (showJellyfinSection) add("jellyfin")
                if (showJellyfinAudioSection) add("jellyfinAudio")
                if (showLastWatchedSection) add("lastWatched")
                if (showHotSection) add("hot")
                if (showPickupSection) add("pickup")
                if (showUpcomingSection) add("upcoming")
            }
        }
    val lastSectionId = availableSections.lastOrNull()
    val headerCount = 1 + (if (showQuickApps) 1 else 0)

    val initialListIndex = remember(focusMemory.requestId, availableSections, headerCount) {
        val request = focusMemory.request
        if (request != null && request.tab == tabIndex && !request.contentTop) {
            val section = request.section
            val idx = if (section != null && section != "shortcuts") availableSections.indexOf(section) else -1
            if (idx >= 0) headerCount + idx else 0
        } else {
            0
        }
    }
    val lazyListState = rememberLazyListState(initialFirstVisibleItemIndex = initialListIndex)
    val verticalRows = rememberVerticalRows(lazyListState, remember(availableSections, showQuickApps) {
        buildList {
            if (showQuickApps) add("apps" to 1)
            availableSections.forEachIndexed { index, section ->
                add(section to headerCount + index)
                if (section == "pickup" || section == "upcoming") {
                    add("$section/link" to headerCount + index)
                }
            }
        }
    })
    val isScrolled by remember {
        derivedStateOf { lazyListState.firstVisibleItemIndex > 0 || lazyListState.firstVisibleItemScrollOffset > 24 }
    }
    LaunchedEffect(isScrolled) { onScrolledChanged(isScrolled) }

    val tile0Requester = remember { FocusRequester() }
    val tile1Requester = remember { FocusRequester() }
    val tile2Requester = remember { FocusRequester() }
    val tile3Requester = remember { FocusRequester() }
    val quickAppsFirstRequester = remember { FocusRequester() }

    val isFirstItemRendered =
        remember { derivedStateOf { lazyListState.layoutInfo.visibleItemsInfo.isNotEmpty() } }

    LaunchedEffect(isFirstItemRendered.value) {
        if (isFirstItemRendered.value) onUiReady()
    }

    LaunchedEffect(isTopNavFocused) {
        if (isTopNavFocused) {
            lazyListState.scrollToItem(0)
        }
    }

    fun clearLastClickedSection() {
        homeViewModel.lastClickedSection = null
        homeViewModel.lastClickedItemId = null
    }

    fun openSeriesJump(target: SeriesJumpTarget) {
        when (target) {
            is SeriesJumpTarget.BySeriesId -> {
                recordViewModel.openSeriesRecordings(target.seriesId, target.displayTitle)
            }
            is SeriesJumpTarget.ByKeyword -> {
                recordViewModel.searchRecordings(target.query)
            }
        }
        onShowAllRecordings()
    }

    fun openChannelRecordings(channelId: String) {
        recordViewModel.updateChannel(channelId)
        onShowAllRecordings()
    }

    fun handleShortcutClick(slotIndex: Int, shortcut: HomeQuickShortcut) {
        val slotId = "slot_$slotIndex"
        when (shortcut) {
            HomeQuickShortcut.CHANNEL -> {
                val channel = shortcutChannels.firstOrNull { it.id == shortcutChannelIds[slotIndex] }
                if (channel != null) {
                    homeViewModel.lastClickedSection = "shortcuts"
                    homeViewModel.lastClickedItemId = slotId
                    onChannelClick(channel)
                } else {
                    selectingChannelSlot = slotIndex
                }
            }
            HomeQuickShortcut.LIVE -> {
                clearLastClickedSection()
                onNavigateToTab("ライブ")
            }
            HomeQuickShortcut.ON_AIR -> {
                homeViewModel.lastClickedSection = "shortcuts"
                homeViewModel.lastClickedItemId = slotId
                onShowOnAir()
            }
            HomeQuickShortcut.RECORDINGS -> {
                homeViewModel.lastClickedSection = "shortcuts"
                homeViewModel.lastClickedItemId = slotId
                onShowAllRecordings()
            }
            HomeQuickShortcut.EPG -> {
                clearLastClickedSection()
                onNavigateToTab("番組表")
            }
            HomeQuickShortcut.RESERVE -> {
                clearLastClickedSection()
                onNavigateToTab("録画予約")
            }
            HomeQuickShortcut.SERIES -> {
                homeViewModel.lastClickedSection = "shortcuts"
                homeViewModel.lastClickedItemId = slotId
                onShowSeriesList()
            }
            HomeQuickShortcut.VIDEO -> {
                clearLastClickedSection()
                onNavigateToTab("ビデオ")
            }
            HomeQuickShortcut.SMB_LIBRARY -> {
                homeViewModel.lastClickedSection = "shortcuts"
                homeViewModel.lastClickedItemId = slotId
                onShowSmbLibrary()
            }
            HomeQuickShortcut.JELLYFIN_LIBRARY -> {
                homeViewModel.lastClickedSection = "shortcuts"
                homeViewModel.lastClickedItemId = slotId
                onOpenJellyfinEntry(JellyfinLibraryEntry.Root(JellyfinLibraryMode.VIDEO))
            }
            HomeQuickShortcut.APPS -> {
                clearLastClickedSection()
                onNavigateToTab("アプリ")
            }
            HomeQuickShortcut.TV_INPUTS -> {
                homeViewModel.lastClickedSection = "shortcuts"
                homeViewModel.lastClickedItemId = slotId
                onOpenInputSource()
            }
            HomeQuickShortcut.NOTIFICATIONS -> {
                homeViewModel.lastClickedSection = "shortcuts"
                homeViewModel.lastClickedItemId = slotId
                onOpenNotifications()
            }
            HomeQuickShortcut.SCREENSAVER -> {
                homeViewModel.lastClickedSection = "shortcuts"
                homeViewModel.lastClickedItemId = slotId
                onTriggerScreensaver()
            }
            HomeQuickShortcut.SETTINGS -> {
                homeViewModel.lastClickedSection = "shortcuts"
                homeViewModel.lastClickedItemId = slotId
                onOpenSettings()
            }
        }
    }

    LaunchedEffect(editingShortcutSlot) {
        if (editingShortcutSlot == null) {
            val slotToRestore = lastEditedShortcutSlot ?: return@LaunchedEffect
            lastEditedShortcutSlot = null
            androidx.compose.runtime.withFrameNanos { }
            val requester = when (slotToRestore) {
                0 -> tile0Requester
                1 -> tile1Requester
                2 -> tile2Requester
                3 -> tile3Requester
                else -> externalFocusRequester
            }
            requester.safeRequestFocusWithRetry("HomeShortcutEditDismiss_$slotToRestore")
        }
    }

    LaunchedEffect(focusMemory.requestId, availableSections, headerCount) {
        val request = focusMemory.request ?: return@LaunchedEffect
        if (request.tab != tabIndex) return@LaunchedEffect
        if (request.contentTop) {
            if (lazyListState.firstVisibleItemIndex > 0 || lazyListState.firstVisibleItemScrollOffset > 0) {
                lazyListState.scrollToItem(0)
            }
            return@LaunchedEffect
        }
        val section = request.section ?: return@LaunchedEffect
        if (section == "shortcuts") {
            if (lazyListState.firstVisibleItemIndex > 0 || lazyListState.firstVisibleItemScrollOffset > 0) {
                lazyListState.scrollToItem(0)
                androidx.compose.runtime.withFrameNanos { }
            }
            val targetRequester = when (request.itemId) {
                "slot_0", "live" -> tile0Requester
                "slot_1", "onair" -> tile1Requester
                "slot_2", "recordings" -> tile2Requester
                "slot_3", "reserves" -> tile3Requester
                else -> externalFocusRequester
            }
            if (targetRequester.safeRequestFocusWithRetry("HomeRestore_Shortcut_${request.itemId}")) {
                focusMemory.consume(request.id)
            }
            return@LaunchedEffect
        }
        val index = availableSections.indexOf(section)
        if (index < 0) {
            if (lazyListState.firstVisibleItemIndex > 0 || lazyListState.firstVisibleItemScrollOffset > 0) {
                lazyListState.scrollToItem(0)
                androidx.compose.runtime.withFrameNanos { }
            }
            if (externalFocusRequester.safeRequestFocusWithRetry("HomeRestore_MissingSection")) {
                focusMemory.consume(request.id)
            }
        } else {
            val targetIdx = headerCount + index
            if (lazyListState.layoutInfo.visibleItemsInfo.none { it.index == targetIdx }) {
                lazyListState.scrollToItem(targetIdx)
                androidx.compose.runtime.withFrameNanos { }
            }
            focusMemory.prepare(request.id)
        }
    }

    ProvideVerticalFocusScrollSpec(
        isAtTop = {
            lazyListState.firstVisibleItemIndex == 0 &&
                lazyListState.firstVisibleItemScrollOffset == 0
        },
        topSafeInset = 76.dp,
        bottomSafeInset = 64.dp,
    ) {
        CompositionLocalProvider(LocalVerticalRows provides verticalRows) {
        LazyColumn(
            state = lazyListState,
            modifier = modifier
                .fillMaxSize()
                .simpleListVerticalScrollbar(
                    state = lazyListState,
                    color = colors.textPrimary,
                ),
            contentPadding = PaddingValues(top = 76.dp, bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
        // Zone 1: Quick Resume Hero (58%) + 2x2 Quick Shortcuts Grid (42%)
        item(key = "dashboard_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .padding(start = TvContentPaddingStart, end = TvContentPaddingEnd),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val isHomeLoading by homeViewModel.isLoading.collectAsStateWithLifecycle()
                val isWatchHistoryReady by homeViewModel.isWatchHistoryReady.collectAsStateWithLifecycle()
                QuickResumeHeroCard(
                    watchHistory = continueWatchHistory,
                    recentRecordings = recentRecordings,
                    lastWatchedChannels = lastWatchedChannels,
                    hotChannels = hotChannels,
                    groupedChannels = groupedChannels,
                    timeFormat = timeFormat,
                    isLoading = isHomeLoading,
                    isWatchHistoryReady = isWatchHistoryReady,
                    continueWatchEntries = continueWatchEntries,
                    onHistoryClick = {
                        clearLastClickedSection()
                        onHistoryClick(it)
                    },
                    onJellyfinClick = {
                        clearLastClickedSection()
                        onJellyfinClick(it)
                    },
                    onChannelClick = {
                        clearLastClickedSection()
                        onChannelClick(it)
                    },
                    onNavigateToTab = {
                        clearLastClickedSection()
                        onNavigateToTab(it)
                    },
                    onHistoryLongClick = {
                        actionMenuHistoryFromHero = true
                        actionMenuHistory = it
                    },
                    onJellyfinLongClick = {
                        actionMenuJellyfin = HomeJellyfinActionTarget(it, section = null)
                    },
                    onChannelLongClick = { ch ->
                        actionMenuLastWatchedFromHero = true
                        actionMenuLastWatchedChannel = resolveMatchingChannel(ch.id, groupedChannels) ?: ch
                    },
                    modifier = Modifier
                        .weight(0.58f)
                        .focusRequester(externalFocusRequester)
                        .focusProperties {
                            left = tabFocusRequester
                            right = tile0Requester
                            up = topBarTarget
                            down = when {
                                showQuickApps -> quickAppsFirstRequester
                                availableSections.isEmpty() -> FocusRequester.Cancel
                                else -> FocusRequester.Default
                            }
                        }
                        .bottomBoundaryDown(
                            isBottom = !showQuickApps && availableSections.isEmpty(),
                            onNextTab = onNextTab,
                        ),
                )

                QuickShortcutsGrid(
                    slots = shortcutSlots,
                    channelNames = shortcutChannelIds.map { id -> shortcutChannels.firstOrNull { it.id == id }?.name },
                    lastWatchedChannelName = lastWatchedChannels.firstOrNull()?.name,
                    recentRecordingsCount = recentRecordings.size,
                    upcomingReserves = upcomingReserves,
                    timeFormat = timeFormat,
                    heroRequester = externalFocusRequester,
                    topBarRequester = topBarTarget,
                    tile0Requester = tile0Requester,
                    tile1Requester = tile1Requester,
                    tile2Requester = tile2Requester,
                    tile3Requester = tile3Requester,
                    onSlotClick = ::handleShortcutClick,
                    onSlotEdit = { slotIndex ->
                        lastEditedShortcutSlot = slotIndex
                        editingShortcutSlot = slotIndex
                    },
                    modifier = Modifier.weight(0.42f),
                    isBottomRow = !showQuickApps && availableSections.isEmpty(),
                    onNextTab = onNextTab,
                )
            }
        }

        // Zone 2: Quick Apps Strip (hidden if hideAppsTab or no apps)
        if (showQuickApps) {
            item(key = "dashboard_apps") {
                HomeQuickAppsStrip(
                    modifier = verticalRows.row("apps") { quickAppsFirstRequester.requestFocus() },
                    apps = quickApps,
                    onAppClick = {
                        clearLastClickedSection()
                        homeViewModel.launchApp(it)
                    },
                    onOpenAllApps = {
                        clearLastClickedSection()
                        onNavigateToTab("アプリ")
                    },
                    firstItemRequester = quickAppsFirstRequester,
                    leftEdgeFocusRequester = tabFocusRequester,
                    isLastSection = availableSections.isEmpty(),
                    onNextTab = onNextTab,
                )
            }
        }

        // Zone 3+: Scrollable content rows
        if (showHistorySection) {
            item(key = "section_history") {
                WatchHistorySection(
                    entries = continueWatchEntries,
                    recentRecordings = recentRecordings,
                    konomiIp = konomiIp,
                    konomiPort = konomiPort,
                    backendType = backendType,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onHistoryClick = onHistoryClick,
                    onEntryLongClick = { entry ->
                        when (entry) {
                            is ContinueWatchingEntry.History -> {
                                actionMenuHistoryFromHero = false
                                actionMenuHistory = entry.item
                            }
                            is ContinueWatchingEntry.Jellyfin ->
                                actionMenuJellyfin = HomeJellyfinActionTarget(entry.item, "history", entry.stableId)
                        }
                    },
                    onJellyfinClick = onJellyfinClick,
                    getJellyfinImageUrl = { item ->
                        homeViewModel.getJellyfinImageUrl(
                            itemId = item.effectiveArtworkItemId,
                            imageType = "Primary",
                            maxWidth = 480,
                            maxHeight = 270,
                        )
                    },
                    onEntryFocused = { section, id ->
                        homeViewModel.lastClickedSection = section
                        homeViewModel.lastClickedItemId = id
                    },
                    sectionId = "history",
                    focusMemory = focusMemory,
                    timeFormat = timeFormat,
                    isLastSection = lastSectionId == "history",
                    onNextTab = onNextTab,
                )
            }
        }

        if (showRecentRecordingsSection) {
            item(key = "section_recent_recordings") {
                RecentRecordingsSection(
                    recentRecordings = recentRecordings,
                    watchHistory = watchHistory,
                    konomiIp = konomiIp,
                    konomiPort = konomiPort,
                    backendType = backendType,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onRecordedClick = onRecordedClick,
                    onRecordedLongClick = { actionMenuRecording = it },
                    homeViewModel = homeViewModel,
                    sectionId = "recentRecordings",
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "recentRecordings",
                    timeFormat = timeFormat,
                    onNextTab = onNextTab,
                )
            }
        }

        if (showJellyfinSection) {
            item(key = "section_jellyfin") {
                JellyfinHomeSection(
                    items = jellyfinHomeItems,
                    getImageUrl = { item ->
                        val isSquare = item.isAudio || item.isMusicAlbum || item.isMusicArtist || item.isPlaylist
                        homeViewModel.getJellyfinImageUrl(
                            itemId = item.effectiveArtworkItemId,
                            maxWidth = 480,
                            maxHeight = if (isSquare) 480 else 270,
                        )
                    },
                    leftEdgeFocusRequester = tabFocusRequester,
                    onItemClick = { item ->
                        when {
                            item.isSeries -> onOpenJellyfinEntry(JellyfinLibraryEntry.Series(item))
                            item.isAudio -> onPlayAudioQueue(listOf(item), 0, false, "HOME_RECENT_AUDIO")
                            item.isMusicAlbum || item.isMusicArtist || item.isPlaylist -> {
                                JellyfinLibraryEntry.forItem(item)?.let(onOpenJellyfinEntry)
                            }
                            else -> onJellyfinClick(item)
                        }
                    },
                    onItemLongClick = {
                        actionMenuJellyfin = HomeJellyfinActionTarget(it, "jellyfin")
                    },
                    homeViewModel = homeViewModel,
                    sectionId = "jellyfin",
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "jellyfin",
                    onNextTab = onNextTab,
                )
            }
        }

        if (showJellyfinAudioSection) {
            item(key = "section_jellyfin_audio") {
                JellyfinRecentAudioSection(
                    items = jellyfinAudioHomeItems,
                    getImageUrl = { item ->
                        homeViewModel.getJellyfinImageUrl(
                            itemId = item.effectiveArtworkItemId,
                            maxWidth = 480,
                            maxHeight = 480,
                        )
                    },
                    leftEdgeFocusRequester = tabFocusRequester,
                    onItemClick = { _, index ->
                        onPlayAudioQueue(jellyfinAudioHomeItems, index, false, "HOME_RECENT_AUDIO")
                    },
                    onItemLongClick = {
                        actionMenuJellyfin = HomeJellyfinActionTarget(it, "jellyfinAudio")
                    },
                    homeViewModel = homeViewModel,
                    sectionId = "jellyfinAudio",
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "jellyfinAudio",
                    onNextTab = onNextTab,
                )
            }
        }

        if (showLastWatchedSection) {
            item(key = "section_last_watched") {
                LastWatchedSection(
                    channels = lastWatchedChannels,
                    groupedChannels = groupedChannels,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onChannelClick = onChannelClick,
                    onChannelLongClick = {
                        actionMenuLastWatchedFromHero = false
                        actionMenuLastWatchedChannel = it
                    },
                    homeViewModel = homeViewModel,
                    sectionId = "lastWatched",
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "lastWatched",
                    onNextTab = onNextTab,
                )
            }
        }

        if (showHotSection) {
            item(key = "section_hot") {
                HotChannelSection(
                    hotChannels = hotChannels,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onChannelClick = onChannelClick,
                    onChannelLongClick = { actionMenuHotChannel = it },
                    homeViewModel = homeViewModel,
                    sectionId = "hot",
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "hot",
                    onNextTab = onNextTab,
                )
            }
        }

        if (showPickupSection) {
            item(key = "section_pickup") {
                GenrePickupSection(
                    genrePickup = genrePickup,
                    pickupGenreName = pickupGenreName,
                    pickupTimeSlot = pickupTimeSlot,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onProgramClick = onProgramClick,
                    onProgramLongClick = { actionMenuPickup = it },
                    onNavigateToTab = onNavigateToTab,
                    homeViewModel = homeViewModel,
                    sectionId = "pickup",
                    timeFormat = timeFormat,
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "pickup",
                    onNextTab = onNextTab,
                )
            }
        }

        if (showUpcomingSection) {
            item(key = "section_upcoming") {
                UpcomingReserveSection(
                    upcomingReserves = upcomingReserves,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onReserveClick = onReserveClick,
                    onReserveLongClick = { actionMenuReserve = it },
                    onNavigateToTab = onNavigateToTab,
                    homeViewModel = homeViewModel,
                    sectionId = "upcoming",
                    timeFormat = timeFormat,
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "upcoming",
                    onNextTab = onNextTab,
                )
            }
        }
        }
    }

    }

    editingShortcutSlot?.let { slotIndex ->
        val currentShortcut = shortcutSlots.getOrNull(slotIndex)
        val defaultSlots = HomeQuickShortcuts.defaultSlots(isTif = isTifBackend)
        HomeShortcutEditDialog(
            slotIndex = slotIndex,
            currentShortcut = currentShortcut,
            allSlots = shortcutSlots,
            availableShortcuts = availableShortcuts,
            showResetDefaults = shortcutSlots != defaultSlots,
            onSelectShortcut = { selected ->
                editingShortcutSlot = null
                if (selected == HomeQuickShortcut.CHANNEL) selectingChannelSlot = slotIndex
                else homeViewModel.updateHomeQuickShortcut(slotIndex, selected, isTif = isTifBackend)
            },
            onClearSlot = {
                homeViewModel.updateHomeQuickShortcut(slotIndex, null, isTif = isTifBackend)
                editingShortcutSlot = null
            },
            onResetDefaults = {
                homeViewModel.resetHomeQuickShortcuts()
                editingShortcutSlot = null
            },
            onDismiss = { editingShortcutSlot = null },
        )
    }

    selectingChannelSlot?.let { slotIndex ->
        HomeShortcutChannelDialog(
            channels = shortcutChannels,
            onSelect = { channel ->
                homeViewModel.updateHomeQuickShortcut(slotIndex, HomeQuickShortcut.CHANNEL, isTifBackend, channel.id)
                selectingChannelSlot = null
            },
            onDismiss = { selectingChannelSlot = null },
        )
    }

    var showClearAllHistoryDialog by remember { mutableStateOf(false) }

    actionMenuHistory?.let { target ->
        val matchedHistoryProgram = recentRecordings.find { it.id.toString() == target.program.id }
        val historySeriesTarget = if (target.smbPath == null && !isTifBackend) {
            resolveSeriesJumpTarget(
                rawTitle = matchedHistoryProgram?.title ?: target.program.title,
                explicitSeriesId = matchedHistoryProgram?.seriesId,
                explicitSeriesName = matchedHistoryProgram?.seriesName,
                groupedSeries = groupedSeries,
            )
        } else {
            null
        }
        val restoreHistoryFocus = {
            val targetId = target.program.id.toString()
            if (actionMenuHistoryFromHero) {
                actionMenuHistoryFromHero = false
                externalFocusRequester.safeRequestFocus("HomeHeroHistoryActionDismiss")
            } else {
                focusMemory.remember(tabIndex, "history", targetId)
            }
        }
        WatchHistoryActionDialog(
            history = target,
            onPlay = {
                actionMenuHistory = null
                actionMenuHistoryFromHero = false
                onHistoryClick(target)
            },
            onDelete = {
                val targetId = target.program.id.toString()
                val ids = continueWatchEntries.map { it.stableId }
                val idx = ids.indexOf(targetId)
                val remaining = ids.filterNot { it == targetId }
                val neighborId = if (remaining.isNotEmpty() && idx >= 0) {
                    remaining[idx.coerceAtMost(remaining.lastIndex)]
                } else {
                    null
                }
                homeViewModel.deleteWatchHistoryItem(target)
                actionMenuHistory = null
                showToast(context.getString(R.string.appstrings_toast_watch_history_deleted))
                if (actionMenuHistoryFromHero) {
                    actionMenuHistoryFromHero = false
                    externalFocusRequester.safeRequestFocus("HomeHeroHistoryDeletedFallback")
                } else if (neighborId != null) {
                    focusMemory.remember(tabIndex, "history", neighborId)
                } else {
                    externalFocusRequester.safeRequestFocus("HomeHistoryDeletedFallback")
                }
            },
            onClearAll = {
                actionMenuHistory = null
                actionMenuHistoryFromHero = false
                showClearAllHistoryDialog = true
            },
            onOpenSeries = when {
                historySeriesTarget != null -> {
                    {
                        actionMenuHistory = null
                        actionMenuHistoryFromHero = false
                        openSeriesJump(historySeriesTarget)
                    }
                }
                target.smbPath != null -> {
                    {
                        actionMenuHistory = null
                        actionMenuHistoryFromHero = false
                        onShowSmbLibrary()
                    }
                }
                else -> null
            },
            seriesLabel = when {
                historySeriesTarget is SeriesJumpTarget.BySeriesId -> context.getString(R.string.home_series_view)
                historySeriesTarget != null -> context.getString(R.string.home_recordings_search)
                target.smbPath != null -> context.getString(R.string.home_smb_library)
                else -> context.getString(R.string.home_series_view)
            },
            onDismiss = {
                actionMenuHistory = null
                restoreHistoryFocus()
            },
        )
    }

    actionMenuRecording?.let { program ->
        val matchedHistory = watchHistory.firstOrNull { it.program.id == program.id.toString() }
        val watchedPos = matchedHistory?.playback_position ?: program.playbackPosition
        val spoilerTitle = maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, 
            program.title,
            enabled = LocalSpoilerBlurEnabled.current,
            isWatched = watchedPos > 5.0,
        )
        val broadcastDate = remember(program.startTime, timeFormat) {
            runCatching {
                ProgramTimeFormatter.formatDateTime(
                    OffsetDateTime.parse(program.startTime).toDeviceTime(),
                    timeFormat,
                    "M/d(E)",
                )
            }.getOrDefault("")
        }
        val subtitle = listOfNotNull(
            program.channel?.name?.takeIf { it.isNotBlank() },
            broadcastDate.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        val seriesTarget = if (!isTifBackend) {
            resolveSeriesJumpTarget(
                rawTitle = program.title,
                explicitSeriesId = program.seriesId,
                explicitSeriesName = program.seriesName,
                groupedSeries = groupedSeries,
            )
        } else null
        val inMylist = program.id in mylistProgramIds
        val actions = buildList {
            add(
                CardActionItem(
                    id = "play",
                    label = if (watchedPos > 5.0) stringResource(R.string.home_conditional_1) else stringResource(R.string.home_conditional_2),
                    icon = Icons.Default.PlayArrow,
                    role = CardActionRole.PRIMARY,
                    onClick = {
                        actionMenuRecording = null
                        onRecordedClick(program)
                    },
                )
            )
            if (seriesTarget != null) {
                add(
                    CardActionItem(
                        id = "series",
                        label = if (seriesTarget is SeriesJumpTarget.BySeriesId) stringResource(R.string.home_conditional_3) else stringResource(R.string.home_conditional_4),
                        subtitle = seriesTarget.displayTitle,
                        icon = Icons.Default.VideoLibrary,
                        onClick = {
                            actionMenuRecording = null
                            openSeriesJump(seriesTarget)
                        },
                    )
                )
            }
            val channelId = program.channel?.id?.takeIf { it.isNotBlank() }
            if (channelId != null && !isTifBackend) {
                add(
                    CardActionItem(
                        id = "channel_recordings",
                        label = stringResource(R.string.home_extra_1),
                        subtitle = program.channel?.name,
                        icon = Icons.Default.LiveTv,
                        onClick = {
                            actionMenuRecording = null
                            openChannelRecordings(channelId)
                        },
                    )
                )
            }
            if (backendType == "KONOMITV") {
                add(
                    CardActionItem(
                        id = "mylist",
                        label = if (inMylist) stringResource(R.string.home_conditional_5) else stringResource(R.string.home_conditional_6),
                        icon = if (inMylist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        onClick = {
                            actionMenuRecording = null
                            recordViewModel.toggleMylist(program)
                            showToast(context.getString(if (inMylist) R.string.home_mylist_removed else R.string.home_mylist_added))
                            focusMemory.remember(tabIndex, "recentRecordings", program.id.toString())
                        },
                    )
                )
                if (!program.isRecording && program.recordedVideo.status != "Recording") {
                    add(
                        CardActionItem(
                            id = "reanalyze",
                            label = stringResource(R.string.video_reanalyze_action),
                            subtitle = stringResource(R.string.video_reanalyze_subtitle),
                            icon = Icons.Default.Refresh,
                            onClick = {
                                actionMenuRecording = null
                                recordViewModel.fetchVideoAvailableChannels(program.id) { channelsResult ->
                                    val channels = channelsResult.getOrDefault(emptyList())
                                    if (channels.size > 1) {
                                        reanalyzeChannelPicker = program to channels
                                    } else {
                                        showToast(context.getString(R.string.video_reanalyze_started))
                                        recordViewModel.reanalyzeVideo(program.id, null) { result ->
                                            showToast(
                                                context.getString(
                                                    if (result.isSuccess) R.string.video_reanalyze_completed
                                                    else R.string.video_reanalyze_failed
                                                )
                                            )
                                        }
                                    }
                                }
                            },
                        )
                    )
                }
            }
            if (!isTifBackend) {
                add(
                    CardActionItem(
                        id = "series_list",
                        label = stringResource(R.string.home_extra_2),
                        icon = Icons.Default.List,
                        onClick = {
                            actionMenuRecording = null
                            onShowSeriesList()
                        },
                    )
                )
            }
        }
        CardActionDialog(
            title = spoilerTitle,
            subtitle = subtitle.takeIf { it.isNotBlank() },
            actions = actions,
            onDismiss = {
                actionMenuRecording = null
                focusMemory.remember(tabIndex, "recentRecordings", program.id.toString())
            },
        )
    }

    reanalyzeChannelPicker?.let { (program, channels) ->
        val pickerActions = buildList {
            add(
                CardActionItem(
                    id = "reanalyze_auto",
                    label = stringResource(R.string.video_reanalyze_channel_auto),
                    icon = Icons.Default.Refresh,
                    role = CardActionRole.PRIMARY,
                    onClick = {
                        reanalyzeChannelPicker = null
                        showToast(context.getString(R.string.video_reanalyze_started))
                        recordViewModel.reanalyzeVideo(program.id, null) { result ->
                            showToast(
                                context.getString(
                                    if (result.isSuccess) R.string.video_reanalyze_completed
                                    else R.string.video_reanalyze_failed
                                )
                            )
                        }
                    },
                )
            )
            channels.forEach { ch ->
                val subLabel = buildString {
                    if (ch.channelType.isNotBlank()) append(ch.channelType).append(" · ")
                    append("SID ").append(ch.serviceId)
                    if (ch.isSubchannel) append(" · ").append(context.getString(R.string.video_reanalyze_subchannel))
                }
                add(
                    CardActionItem(
                        id = "reanalyze_sid_${ch.serviceId}",
                        label = ch.channelName.ifBlank { "SID ${ch.serviceId}" },
                        subtitle = subLabel,
                        icon = Icons.Default.LiveTv,
                        onClick = {
                            reanalyzeChannelPicker = null
                            showToast(context.getString(R.string.video_reanalyze_started))
                            recordViewModel.reanalyzeVideo(program.id, ch.serviceId) { result ->
                                showToast(
                                    context.getString(
                                        if (result.isSuccess) R.string.video_reanalyze_completed
                                        else R.string.video_reanalyze_failed
                                    )
                                )
                            }
                        },
                    )
                )
            }
        }
        CardActionDialog(
            title = stringResource(R.string.video_reanalyze_select_channel_title),
            subtitle = program.title,
            actions = pickerActions,
            onDismiss = {
                reanalyzeChannelPicker = null
                focusMemory.remember(tabIndex, "recentRecordings", program.id.toString())
            },
        )
    }

    actionMenuJellyfin?.let { target ->
        val item = target.item
        JellyfinItemActionDialog(
            item = item,
            onPlay = {
                actionMenuJellyfin = null
                if (item.isAudio) {
                    onPlayAudioQueue(listOf(item), 0, false, "HOME_RECENT_AUDIO")
                } else {
                    onJellyfinClick(item)
                }
            },
            onOpenSeries = { seriesTarget ->
                actionMenuJellyfin = null
                onOpenJellyfinEntry(JellyfinLibraryEntry.Series(seriesTarget))
            },
            onOpenLibrary = {
                actionMenuJellyfin = null
                val targetMode = if (item.isAudio || item.isMusicAlbum || item.isMusicArtist || item.isPlaylist) {
                    JellyfinLibraryMode.MUSIC
                } else {
                    JellyfinLibraryMode.VIDEO
                }
                onOpenJellyfinEntry(JellyfinLibraryEntry.Root(targetMode))
            },
            onDismiss = {
                actionMenuJellyfin = null
                if (target.section == null) {
                    externalFocusRequester.safeRequestFocus("HomeHeroJellyfinActionDismiss")
                } else {
                    focusMemory.remember(tabIndex, target.section, target.focusId)
                }
            },
        )
    }

    actionMenuLastWatchedChannel?.let { channel ->
        val liveChannel = resolveMatchingChannel(channel.id, groupedChannels) ?: channel
        val present = liveChannel.programPresent
        val presentTitle = present?.title?.takeIf { it.isNotBlank() }
        val seriesTarget = if (presentTitle != null && !liveChannel.id.startsWith("tif:") && !isTifBackend) {
            resolveSeriesJumpTarget(rawTitle = presentTitle, groupedSeries = groupedSeries)
        } else null
        val actions = buildList {
            add(
                CardActionItem(
                    id = "watch",
                    label = stringResource(R.string.home_extra_3),
                    subtitle = liveChannel.name,
                    icon = Icons.Default.LiveTv,
                    role = CardActionRole.PRIMARY,
                    onClick = {
                        actionMenuLastWatchedChannel = null
                        actionMenuLastWatchedFromHero = false
                        onChannelClick(liveChannel)
                    },
                )
            )
            if (seriesTarget != null) {
                add(
                    CardActionItem(
                        id = "series",
                        label = if (seriesTarget is SeriesJumpTarget.BySeriesId) stringResource(R.string.home_conditional_7) else stringResource(R.string.home_conditional_8),
                        subtitle = seriesTarget.displayTitle,
                        icon = Icons.Default.VideoLibrary,
                        onClick = {
                            actionMenuLastWatchedChannel = null
                            actionMenuLastWatchedFromHero = false
                            openSeriesJump(seriesTarget)
                        },
                    )
                )
            }
            if (!liveChannel.id.startsWith("tif:") && !isTifBackend) {
                add(
                    CardActionItem(
                        id = "channel_recordings",
                        label = stringResource(R.string.home_extra_1),
                        subtitle = liveChannel.name,
                        icon = Icons.Default.List,
                        onClick = {
                            actionMenuLastWatchedChannel = null
                            actionMenuLastWatchedFromHero = false
                            openChannelRecordings(liveChannel.id)
                        },
                    )
                )
            }
            if (!liveChannel.isJellyfin) {
                add(
                    CardActionItem(
                        id = "epg",
                        label = stringResource(R.string.home_extra_4),
                        subtitle = liveChannel.name,
                        icon = Icons.Default.DateRange,
                        onClick = {
                            actionMenuLastWatchedChannel = null
                            actionMenuLastWatchedFromHero = false
                            onOpenEpgAt(liveChannel.id, liveChannel.type, present?.startTime)
                        },
                    )
                )
            }
        }
        CardActionDialog(
            title = presentTitle ?: liveChannel.name,
            subtitle = if (presentTitle != null) liveChannel.name else null,
            actions = actions,
            onDismiss = {
                actionMenuLastWatchedChannel = null
                if (actionMenuLastWatchedFromHero) {
                    actionMenuLastWatchedFromHero = false
                    externalFocusRequester.safeRequestFocus("HomeHeroChannelActionDismiss")
                } else {
                    focusMemory.remember(tabIndex, "lastWatched", channel.id)
                }
            },
        )
    }

    actionMenuHotChannel?.let { uiState ->
        val channel = uiState.channel
        val programTitle = uiState.programTitle.takeIf { it.isNotBlank() }
        val seriesTarget = if (programTitle != null && !channel.id.startsWith("tif:") && !isTifBackend) {
            resolveSeriesJumpTarget(rawTitle = programTitle, groupedSeries = groupedSeries)
        } else null
        val actions = buildList {
            add(
                CardActionItem(
                    id = "watch",
                    label = stringResource(R.string.home_extra_3),
                    subtitle = uiState.name,
                    icon = Icons.Default.LiveTv,
                    role = CardActionRole.PRIMARY,
                    onClick = {
                        actionMenuHotChannel = null
                        onChannelClick(channel)
                    },
                )
            )
            if (seriesTarget != null) {
                add(
                    CardActionItem(
                        id = "series",
                        label = if (seriesTarget is SeriesJumpTarget.BySeriesId) stringResource(R.string.home_conditional_7) else stringResource(R.string.home_conditional_8),
                        subtitle = seriesTarget.displayTitle,
                        icon = Icons.Default.VideoLibrary,
                        onClick = {
                            actionMenuHotChannel = null
                            openSeriesJump(seriesTarget)
                        },
                    )
                )
            }
            if (!channel.id.startsWith("tif:") && !isTifBackend) {
                add(
                    CardActionItem(
                        id = "channel_recordings",
                        label = stringResource(R.string.home_extra_1),
                        subtitle = uiState.name,
                        icon = Icons.Default.List,
                        onClick = {
                            actionMenuHotChannel = null
                            openChannelRecordings(channel.id)
                        },
                    )
                )
            }
            if (!channel.isJellyfin) {
                add(
                    CardActionItem(
                        id = "epg",
                        label = stringResource(R.string.home_extra_4),
                        subtitle = uiState.name,
                        icon = Icons.Default.DateRange,
                        onClick = {
                            actionMenuHotChannel = null
                            onOpenEpgAt(channel.id, channel.type, channel.programPresent?.startTime)
                        },
                    )
                )
            }
        }
        CardActionDialog(
            title = programTitle ?: uiState.name,
            subtitle = context.getString(R.string.home_comments_rate, uiState.name, uiState.jikkyoForce ?: 0),
            actions = actions,
            onDismiss = {
                actionMenuHotChannel = null
                focusMemory.remember(tabIndex, "hot", channel.id)
            },
        )
    }

    actionMenuPickup?.let { (program, channelName) ->
        val startFormat = remember(program.start_time, timeFormat) {
            runCatching {
                ProgramTimeFormatter.formatDateTime(
                    OffsetDateTime.parse(program.start_time).toDeviceTime(),
                    timeFormat,
                    "M/d(E) HH:mm",
                )
            }.getOrDefault("")
        }
        val matchedChannel = resolveMatchingChannel(program.channel_id, groupedChannels)
        val seriesTarget = if (!isTifBackend) {
            resolveSeriesJumpTarget(rawTitle = program.title, groupedSeries = groupedSeries)
        } else null
        val actions = buildList {
            add(
                CardActionItem(
                    id = "detail",
                    label = stringResource(R.string.home_extra_kanji_14),
                    icon = Icons.Default.Info,
                    role = CardActionRole.PRIMARY,
                    onClick = {
                        actionMenuPickup = null
                        onProgramClick(program)
                    },
                )
            )
            if (seriesTarget != null) {
                add(
                    CardActionItem(
                        id = "series",
                        label = if (seriesTarget is SeriesJumpTarget.BySeriesId) stringResource(R.string.home_conditional_3) else stringResource(R.string.home_conditional_4),
                        subtitle = seriesTarget.displayTitle,
                        icon = Icons.Default.VideoLibrary,
                        onClick = {
                            actionMenuPickup = null
                            openSeriesJump(seriesTarget)
                        },
                    )
                )
            }
            add(
                CardActionItem(
                    id = "epg",
                    label = stringResource(R.string.home_extra_4),
                    subtitle = channelName,
                    icon = Icons.Default.DateRange,
                    onClick = {
                        actionMenuPickup = null
                        onOpenEpgAt(program.channel_id, matchedChannel?.type, program.start_time)
                    },
                )
            )
            if (matchedChannel != null) {
                add(
                    CardActionItem(
                        id = "watch",
                        label = stringResource(R.string.home_extra_3),
                        subtitle = matchedChannel.name,
                        icon = Icons.Default.LiveTv,
                        onClick = {
                            actionMenuPickup = null
                            onChannelClick(matchedChannel)
                        },
                    )
                )
            }
        }
        CardActionDialog(
            title = program.title,
            subtitle = listOfNotNull(startFormat.takeIf { it.isNotBlank() }, channelName.takeIf { it.isNotBlank() }).joinToString(" · "),
            actions = actions,
            onDismiss = {
                actionMenuPickup = null
                focusMemory.remember(tabIndex, "pickup", program.id)
            },
        )
    }

    actionMenuReserve?.let { reserve ->
        val startFormat = remember(reserve.program.startTime, timeFormat) {
            runCatching {
                ProgramTimeFormatter.formatDateTime(
                    OffsetDateTime.parse(reserve.program.startTime).toDeviceTime(),
                    timeFormat,
                    "M/d(E) HH:mm",
                )
            }.getOrDefault("")
        }
        val matchedChannel = resolveMatchingChannel(reserve.channel.id, groupedChannels)
        val seriesTarget = if (!isTifBackend) {
            resolveSeriesJumpTarget(rawTitle = reserve.program.title, groupedSeries = groupedSeries)
        } else null
        val actions = buildList {
            add(
                CardActionItem(
                    id = "detail",
                    label = stringResource(R.string.home_extra_kanji_15),
                    icon = Icons.Default.Info,
                    role = CardActionRole.PRIMARY,
                    onClick = {
                        actionMenuReserve = null
                        onReserveClick(reserve)
                    },
                )
            )
            if (seriesTarget != null) {
                add(
                    CardActionItem(
                        id = "series",
                        label = if (seriesTarget is SeriesJumpTarget.BySeriesId) stringResource(R.string.home_conditional_3) else stringResource(R.string.home_conditional_4),
                        subtitle = seriesTarget.displayTitle,
                        icon = Icons.Default.VideoLibrary,
                        onClick = {
                            actionMenuReserve = null
                            openSeriesJump(seriesTarget)
                        },
                    )
                )
            }
            add(
                CardActionItem(
                    id = "epg",
                    label = stringResource(R.string.home_extra_4),
                    subtitle = reserve.channel.name,
                    icon = Icons.Default.DateRange,
                    onClick = {
                        actionMenuReserve = null
                        onOpenEpgAt(
                            reserve.channel.id,
                            reserve.channel.type.takeIf { it.isNotBlank() } ?: matchedChannel?.type,
                            reserve.program.startTime,
                        )
                    },
                )
            )
            add(
                CardActionItem(
                    id = "reserves",
                    label = stringResource(R.string.home_extra_5),
                    icon = Icons.Default.List,
                    onClick = {
                        actionMenuReserve = null
                        onNavigateToTab("録画予約")
                    },
                )
            )
        }
        CardActionDialog(
            title = reserve.program.title,
            subtitle = listOfNotNull(startFormat.takeIf { it.isNotBlank() }, reserve.channel.name.takeIf { it.isNotBlank() }).joinToString(" · "),
            actions = actions,
            onDismiss = {
                actionMenuReserve = null
                focusMemory.remember(tabIndex, "upcoming", reserve.id.toString())
            },
        )
    }

    if (showClearAllHistoryDialog) {
        ClearAllWatchHistoryDialog(
            isHonomiLoggedIn = homeViewModel.isHonomiLoggedIn(),
            onClearLocalOnly = {
                showClearAllHistoryDialog = false
                homeViewModel.clearAllWatchHistory(includeCloud = false) {
                    showToast(context.getString(R.string.home_history_local_deleted))
                    externalFocusRequester.safeRequestFocus("HomeHistoryClearedFallback")
                }
            },
            onClearLocalAndCloud = {
                showClearAllHistoryDialog = false
                homeViewModel.clearAllWatchHistory(includeCloud = true) { result ->
                    showToast(
                        context.getString(if (result.isSuccess) R.string.home_history_all_deleted else R.string.home_history_cloud_failed)
                    )
                    externalFocusRequester.safeRequestFocus("HomeHistoryClearedFallback")
                }
            },
            onDismiss = { showClearAllHistoryDialog = false },
        )
    }
}

private fun Modifier.simpleListVerticalScrollbar(
    state: LazyListState,
    color: Color,
    width: Dp = 4.dp,
    paddingEnd: Dp = 10.dp,
    verticalInset: Dp = 16.dp,
): Modifier = drawWithContent {
    drawContent()
    val totalItems = state.layoutInfo.totalItemsCount
    val visibleItems = state.layoutInfo.visibleItemsInfo.size
    if (totalItems <= 1 || visibleItems == 0 || visibleItems >= totalItems) return@drawWithContent

    val firstVisible = state.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0
    val trackTop = verticalInset.toPx()
    val trackHeight = (size.height - trackTop * 2f).coerceAtLeast(1f)
    val thumbHeightRatio = (visibleItems.toFloat() / totalItems.toFloat()).coerceIn(0.15f, 0.8f)
    val thumbHeight = trackHeight * thumbHeightRatio
    val thumbOffsetRatio =
        (firstVisible.toFloat() / (totalItems - visibleItems).coerceAtLeast(1).toFloat())
            .coerceIn(0f, 1f)
    val thumbY = trackTop + (trackHeight - thumbHeight) * thumbOffsetRatio
    val x = size.width - width.toPx() - paddingEnd.toPx()
    val radius = CornerRadius(width.toPx() / 2f, width.toPx() / 2f)

    drawRoundRect(
        color = color.copy(alpha = 0.08f),
        topLeft = Offset(x, trackTop),
        size = Size(width.toPx(), trackHeight),
        cornerRadius = radius,
    )
    drawRoundRect(
        color = color.copy(alpha = 0.42f),
        topLeft = Offset(x, thumbY),
        size = Size(width.toPx(), thumbHeight),
        cornerRadius = radius,
    )
}
