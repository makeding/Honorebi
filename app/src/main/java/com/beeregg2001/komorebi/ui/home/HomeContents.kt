@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.home

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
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
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.HomeQuickShortcut
import com.beeregg2001.komorebi.data.HomeQuickShortcuts
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.data.watchnext.WatchProgressPolicy
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.ui.components.ProvideVerticalFocusScrollSpec
import com.beeregg2001.komorebi.ui.home.components.*
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvContentPaddingEnd
import com.beeregg2001.komorebi.ui.theme.TvContentPaddingStart
import com.beeregg2001.komorebi.viewmodel.HomeViewModel
import com.beeregg2001.komorebi.viewmodel.RecordViewModel

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun HomeContents(
    lastWatchedChannels: List<Channel>,
    watchHistory: List<KonomiHistoryProgram>,
    hotChannels: List<UiChannelState>,
    upcomingReserves: List<ReserveItem>,
    genrePickup: List<Pair<EpgProgram, String>>,
    pickupGenreName: String,
    pickupTimeSlot: String,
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
    onShowJellyfinLibrary: () -> Unit = {},
    onJellyfinClick: (JellyfinVodItem) -> Unit = {},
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
    val recentRecordings by recordViewModel.recentRecordings.collectAsState()
    LaunchedEffect(recordViewModel) {
        recordViewModel.fetchRecentRecordings()
    }
    val launcherApps by homeViewModel.launcherApps.collectAsState()
    val colors = KomorebiTheme.colors
    val showToast = LocalShowToast.current
    var actionMenuHistory by remember { mutableStateOf<KonomiHistoryProgram?>(null) }
    var editingShortcutSlot by remember { mutableStateOf<Int?>(null) }
    var selectingChannelSlot by remember { mutableStateOf<Int?>(null) }
    var lastEditedShortcutSlot by remember { mutableStateOf<Int?>(null) }
    val rawShortcutsJson by homeViewModel.homeQuickShortcutsJson.collectAsState()
    val shortcutChannelIds = remember(rawShortcutsJson) { HomeQuickShortcuts.channelIds(rawShortcutsJson) }
    val shortcutChannels = groupedChannels.values.flatten().distinctBy { it.id }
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
    val isJellyfinReady by homeViewModel.isJellyfinReady.collectAsState()
    val jellyfinResumeItems by homeViewModel.jellyfinResumeItems.collectAsState()
    val jellyfinLatestItems by homeViewModel.jellyfinLatestItems.collectAsState()
    val jellyfinHomeItems = remember(isJellyfinReady, jellyfinResumeItems, jellyfinLatestItems) {
        if (!isJellyfinReady) emptyList()
        else (jellyfinResumeItems + jellyfinLatestItems).distinctBy { it.id }.take(20)
    }

    val quickApps = remember(launcherApps) {
        launcherApps.filterNot { homeViewModel.isPinnedSystemApp(it) }.take(5)
    }
    val showQuickApps = !hideAppsTab && quickApps.isNotEmpty()
    val topBarTarget = topBarFocusRequester ?: tabFocusRequester

    val availableSections =
        remember(continueWatchHistory, recentRecordings, jellyfinHomeItems, lastWatchedChannels, hotChannels, genrePickup, upcomingReserves) {
            buildList {
                if (continueWatchHistory.isNotEmpty()) add("history")
                if (recentRecordings.isNotEmpty()) add("recentRecordings")
                if (jellyfinHomeItems.isNotEmpty()) add("jellyfin")
                if (lastWatchedChannels.isNotEmpty()) add("lastWatched")
                if (hotChannels.isNotEmpty()) add("hot")
                if (genrePickup.isNotEmpty()) add("pickup")
                if (upcomingReserves.isNotEmpty()) add("upcoming")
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
                onShowJellyfinLibrary()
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
                val isHomeLoading by homeViewModel.isLoading.collectAsState()
                QuickResumeHeroCard(
                    watchHistory = continueWatchHistory,
                    recentRecordings = recentRecordings,
                    lastWatchedChannels = lastWatchedChannels,
                    hotChannels = hotChannels,
                    groupedChannels = groupedChannels,
                    timeFormat = timeFormat,
                    isLoading = isHomeLoading,
                    onHistoryClick = {
                        clearLastClickedSection()
                        onHistoryClick(it)
                    },
                    onChannelClick = {
                        clearLastClickedSection()
                        onChannelClick(it)
                    },
                    onNavigateToTab = {
                        clearLastClickedSection()
                        onNavigateToTab(it)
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
        if (continueWatchHistory.isNotEmpty()) {
            item(key = "section_history") {
                WatchHistorySection(
                    watchHistory = continueWatchHistory,
                    recentRecordings = recentRecordings,
                    konomiIp = konomiIp,
                    konomiPort = konomiPort,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onHistoryClick = onHistoryClick,
                    onHistoryLongClick = { actionMenuHistory = it },
                    homeViewModel = homeViewModel,
                    sectionId = "history",
                    focusMemory = focusMemory,
                    timeFormat = timeFormat,
                    isLastSection = lastSectionId == "history",
                    onNextTab = onNextTab,
                )
            }
        }

        if (recentRecordings.isNotEmpty()) {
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
                    homeViewModel = homeViewModel,
                    sectionId = "recentRecordings",
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "recentRecordings",
                    timeFormat = timeFormat,
                    onNextTab = onNextTab,
                )
            }
        }

        if (jellyfinHomeItems.isNotEmpty()) {
            item(key = "section_jellyfin") {
                JellyfinHomeSection(
                    items = jellyfinHomeItems,
                    getImageUrl = { item -> homeViewModel.getJellyfinImageUrl(item.id) },
                    leftEdgeFocusRequester = tabFocusRequester,
                    onItemClick = { item ->
                        if (item.isSeries) {
                            onShowJellyfinLibrary()
                        } else {
                            onJellyfinClick(item)
                        }
                    },
                    homeViewModel = homeViewModel,
                    sectionId = "jellyfin",
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "jellyfin",
                    onNextTab = onNextTab,
                )
            }
        }

        if (lastWatchedChannels.isNotEmpty()) {
            item(key = "section_last_watched") {
                LastWatchedSection(
                    channels = lastWatchedChannels,
                    groupedChannels = groupedChannels,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onChannelClick = onChannelClick,
                    homeViewModel = homeViewModel,
                    sectionId = "lastWatched",
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "lastWatched",
                    onNextTab = onNextTab,
                )
            }
        }

        if (hotChannels.isNotEmpty()) {
            item(key = "section_hot") {
                HotChannelSection(
                    hotChannels = hotChannels,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onChannelClick = onChannelClick,
                    homeViewModel = homeViewModel,
                    sectionId = "hot",
                    focusMemory = focusMemory,
                    isLastSection = lastSectionId == "hot",
                    onNextTab = onNextTab,
                )
            }
        }

        if (genrePickup.isNotEmpty()) {
            item(key = "section_pickup") {
                GenrePickupSection(
                    genrePickup = genrePickup,
                    pickupGenreName = pickupGenreName,
                    pickupTimeSlot = pickupTimeSlot,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onProgramClick = onProgramClick,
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

        if (upcomingReserves.isNotEmpty()) {
            item(key = "section_upcoming") {
                UpcomingReserveSection(
                    upcomingReserves = upcomingReserves,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    leftEdgeFocusRequester = tabFocusRequester,
                    onReserveClick = onReserveClick,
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
        WatchHistoryActionDialog(
            history = target,
            onPlay = {
                actionMenuHistory = null
                onHistoryClick(target)
            },
            onDelete = {
                val targetId = target.program.id.toString()
                val ids = continueWatchHistory.map { it.program.id.toString() }
                val idx = ids.indexOf(targetId)
                val remaining = ids.filterNot { it == targetId }
                val neighborId = if (remaining.isNotEmpty() && idx >= 0) {
                    remaining[idx.coerceAtMost(remaining.lastIndex)]
                } else {
                    null
                }
                homeViewModel.deleteWatchHistoryItem(target)
                actionMenuHistory = null
                showToast(AppStrings.TOAST_WATCH_HISTORY_DELETED)
                if (neighborId != null) {
                    focusMemory.remember(tabIndex, "history", neighborId)
                } else {
                    externalFocusRequester.safeRequestFocus("HomeHistoryDeletedFallback")
                }
            },
            onClearAll = {
                actionMenuHistory = null
                showClearAllHistoryDialog = true
            },
            onDismiss = {
                val targetId = target.program.id.toString()
                actionMenuHistory = null
                focusMemory.remember(tabIndex, "history", targetId)
            },
        )
    }

    if (showClearAllHistoryDialog) {
        ClearAllWatchHistoryDialog(
            isHonomiLoggedIn = homeViewModel.isHonomiLoggedIn(),
            onClearLocalOnly = {
                showClearAllHistoryDialog = false
                homeViewModel.clearAllWatchHistory(includeCloud = false) {
                    showToast("ローカルの視聴履歴を削除しました")
                    externalFocusRequester.safeRequestFocus("HomeHistoryClearedFallback")
                }
            },
            onClearLocalAndCloud = {
                showClearAllHistoryDialog = false
                homeViewModel.clearAllWatchHistory(includeCloud = true) { result ->
                    showToast(
                        if (result.isSuccess) "ローカルおよびクラウドの視聴履歴を削除しました"
                        else "ローカル履歴は削除しましたが、クラウド履歴の削除に失敗しました"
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
