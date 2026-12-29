@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.home
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.*
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.common.UiSoundEffect
import com.beeregg2001.komorebi.common.rememberUiSoundPlayer
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.data.StartupFocusTarget
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.mapper.KonomiDataMapper
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.notification.InternalNowPlayingState
import com.beeregg2001.komorebi.notification.LauncherMediaPillState
import com.beeregg2001.komorebi.notification.MediaTransportAction
import com.beeregg2001.komorebi.notification.NotificationCenterViewModel
import com.beeregg2001.komorebi.ui.components.LocalFocusScrollMode
import com.beeregg2001.komorebi.ui.epg.EpgNavigationContainer
import com.beeregg2001.komorebi.ui.main.NetworkConnectionStatus
import com.beeregg2001.komorebi.ui.reserve.ReserveListScreen
import com.beeregg2001.komorebi.viewmodel.*
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.ui.theme.TvRailCollapsedWidth
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val TAG = "HomeLauncher"

@Composable
internal fun RailPendingEntryFocusEffect(
    pending: LauncherTab?,
    controller: LauncherTabController,
    isFullScreen: Boolean,
    railHasFocus: Boolean,
    isCurrent: (LauncherTab) -> Boolean,
    clearPending: (LauncherTab) -> Unit,
) {
    LaunchedEffect(pending, controller.activeTab, controller.readyGeneration, isFullScreen, railHasFocus) {
        val target = pending ?: return@LaunchedEffect
        if (isFullScreen || !railHasFocus) {
            clearPending(target)
            return@LaunchedEffect
        }
        if (controller.isContentReadyFor(target)) {
            withFrameNanos { }
            controller.contentRequester(target).safeRequestFocusWithRetry(
                "RailEnterContent_${target.name}", isCurrent = { isCurrent(target) },
            )
            clearPending(target)
        }
    }
}

@Composable
internal fun HomeTabRenderEffect(
    requestedIndex: Int,
    requestedContentKey: String,
    state: HomeTabRenderState,
) {
    LaunchedEffect(requestedIndex, requestedContentKey) {
        if (state.activeIndex != requestedIndex ||
            state.activeContentKey != requestedContentKey
        ) {
            delay(TAB_RENDER_COALESCE_MS)
            state.commit(requestedIndex, requestedContentKey)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun HomeLauncherScreen(
    channelViewModel: ChannelViewModel,
    homeViewModel: HomeViewModel,
    epgViewModel: EpgViewModel,
    recordViewModel: RecordViewModel,
    reserveViewModel: ReserveViewModel,
    settingsViewModel: SettingsViewModel,
    groupedChannels: Map<String, List<Channel>>,
    watchHistory: List<KonomiHistoryProgram>,
    recentRecordings: List<RecordedProgram>,
    lastChannels: List<Channel>,
    reserves: List<ReserveItem>,
    mirakurunIp: String, mirakurunPort: String,
    konomiIp: String, konomiPort: String,
    onChannelClick: (Channel?) -> Unit,
    selectedChannel: Channel?,
    onTabChange: (Int) -> Unit,
    initialTabIndex: Int = 0,
    startupFocusTarget: StartupFocusTarget = StartupFocusTarget.SIDEBAR,
    launcherHomeFocusTick: Int = 0,
    isLauncherHomeFocusPending: Boolean = launcherHomeFocusTick > 0,
    onLauncherHomeFocusConsumed: () -> Unit = {},
    hasPendingHomeIntent: () -> Boolean = { false },
    selectedProgram: RecordedProgram?,
    onProgramSelected: (RecordedProgram?) -> Unit,
    epgSelectedProgram: EpgProgram?,
    onEpgProgramSelected: (EpgProgram?) -> Unit,
    onReserveSelected: (ReserveItem) -> Unit = {},
    onConditionClick: (ReservationCondition) -> Unit = {},
    isReserveOverlayOpen: Boolean = false,
    isEpgJumpMenuOpen: Boolean,
    onEpgJumpMenuStateChanged: (Boolean) -> Unit,
    triggerBack: Boolean,
    onBackTriggered: () -> Unit,
    onUiReady: () -> Unit,
    isUiReadyFlag: Boolean,
    onNavigateToPlayer: (String, String, String) -> Unit,
    lastPlayerChannelId: String? = null,
    lastPlayerProgramId: String? = null,
    isSettingsOpen: Boolean = false,
    onSettingsToggle: (Boolean) -> Unit = {},
    onOpenAppInfo: () -> Unit = { onSettingsToggle(true) },
    isFullScreenOverlayOpen: Boolean = isSettingsOpen || epgSelectedProgram != null || isReserveOverlayOpen,
    onShowAllRecordings: () -> Unit = {},
    onShowSeriesList: () -> Unit = {},
    onShowSmbLibrary: () -> Unit = {},
    showJellyfinTab: Boolean = false,
    jellyfinLibraryViewModel: JellyfinLibraryViewModel? = null,
    lastPlayedJellyfinItemId: String? = null,
    onJellyfinSelected: (JellyfinVodItem) -> Unit = {},
    onPlayJellyfinItem: (item: JellyfinVodItem, episodes: List<JellyfinVodItem>) -> Unit = { item, _ -> onJellyfinSelected(item) },
    onPlayAudioQueue: (tracks: List<JellyfinVodItem>, startIndex: Int, shuffle: Boolean, origin: String) -> Unit = { _, _, _, _ -> },
    onSmbSelected: (com.beeregg2001.komorebi.ui.video.smb.SmbItem, Long) -> Unit = { _, _ -> },
    onShowOnAir: () -> Unit = {},
    isReturningFromPlayer: Boolean = false,
    onReturnFocusConsumed: () -> Unit = {},
    timeFormat: String = "24H",
    networkConnectionStatus: NetworkConnectionStatus = NetworkConnectionStatus.Disconnected,
    hasBackendFailure: Boolean = false,
    backendFailureReason: String? = null,
    isBackendRecoveryInProgress: Boolean = false,
    hasActivePlayer: Boolean = false,
    internalNowPlaying: InternalNowPlayingState? = null,
    onReturnToPlayerClick: () -> Unit = {},
    onSendInternalMediaAction: ((MediaTransportAction) -> Unit)? = null,
    onInternalActivityLaunch: () -> Unit = {},
    onClockClick: () -> Unit = {},
    aiFocusReturnTick: Int = 0,
    onAiReturnConsumed: () -> Unit = {},
    overlayReturnFocusTick: Int = 0,
    onOverlayReturnConsumed: () -> Unit = {},
    notificationCenterViewModel: NotificationCenterViewModel = hiltViewModel(),
    activeProfile: com.beeregg2001.komorebi.data.profile.UserProfile? = null,
    activeProfileAvatarFile: java.io.File? = null,
    showProfileSwitcher: Boolean = activeProfile != null,
    onOpenProfilePicker: () -> Unit = {},
) {
    val isUpgradeTourActive = LocalUpgradeTourActive.current
    val ui = rememberHomeLauncherState(initialTabIndex)

    val focusMemory = rememberFocusMemory()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val supportsTvInput = remember(context) {
        com.beeregg2001.komorebi.data.repository.tif.TifInput.isSupported(context)
    }
    var showTvInputs by remember { mutableStateOf(false) }
    var tvInputsOpenedFromShortcut by remember { mutableStateOf(false) }
    var showNotificationCenter by remember { mutableStateOf(false) }
    var notificationDrawerOpenReason by remember { mutableStateOf(NotificationDrawerOpenReason.BELL) }
    var notificationOpenedFromShortcut by remember { mutableStateOf(false) }
    var isRestoringStripFocus by remember { mutableStateOf(false) }

    val notificationUiState by notificationCenterViewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(
        showNotificationCenter,
        notificationUiState.ongoingNotifications,
        notificationUiState.isOngoingStateLoaded,
    ) {
        if (showNotificationCenter &&
            notificationUiState.isOngoingStateLoaded &&
            notificationUiState.unseenOngoingCount > 0
        ) {
            notificationCenterViewModel.markOngoingNotificationsSeen()
        }
    }
    val nowPlayingLabel = stringResource(R.string.home_notification_playing)
    val effectiveInternalNowPlaying = remember(hasActivePlayer, internalNowPlaying, nowPlayingLabel) {
        when {
            !hasActivePlayer -> null
            internalNowPlaying != null -> internalNowPlaying
            else -> InternalNowPlayingState(title = nowPlayingLabel)
        }
    }
    val mediaPillState = remember(notificationUiState.externalMediaSessions, effectiveInternalNowPlaying) {
        notificationUiState.resolveMediaPillState(effectiveInternalNowPlaying)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        homeViewModel.refreshLauncherApps()
        notificationCenterViewModel.refreshAccessStatus()
    }

    val launcherApps by homeViewModel.launcherApps.collectAsStateWithLifecycle()
    val inputSourceApp = remember(launcherApps) {
        launcherApps.firstOrNull { homeViewModel.isPinnedSystemApp(it) }
    }

    val backendType by homeViewModel.backendType.collectAsStateWithLifecycle()
    val shouldCropLogo = remember(backendType) { backendType == "KONOMITV" }

    val hideAppsTab by settingsViewModel.hideAppsTab.collectAsStateWithLifecycle()
    val currentStartupFocusTarget by settingsViewModel.startupFocusTarget.collectAsStateWithLifecycle()
    val uiSoundEffectsMode by settingsViewModel.uiSoundEffectsMode.collectAsStateWithLifecycle()
    val focusScrollMode by settingsViewModel.focusScrollMode.collectAsStateWithLifecycle()
    val tabBoundaryHintSeenCount by settingsViewModel.tabBoundaryHintSeenCount.collectAsStateWithLifecycle()
    val tifHideEmptyInputs by settingsViewModel.tifHideEmptyInputs.collectAsStateWithLifecycle()
    val tifShowTunerInputs by settingsViewModel.tifShowTunerInputs.collectAsStateWithLifecycle()
    val tifActive by settingsViewModel.tifIntegrationActive.collectAsStateWithLifecycle()
    val useTifPicker = supportsTvInput && tifActive
    val hasInputs = hasVisibleTvInputs(useTifPicker, tifHideEmptyInputs, tifShowTunerInputs)
    val showInputSource = showInputSourceAction(hasInputs, inputSourceApp != null)
    LaunchedEffect(useTifPicker) {
        if (!useTifPicker) showTvInputs = false
    }
    val visibleTabs = remember(hideAppsTab, backendType, showJellyfinTab) {
        LauncherTab.visibleTabs(
            hideAppsTab = hideAppsTab,
            tif = backendType == "TIF",
            jellyfin = showJellyfinTab,
        )
    }

    val safeTabIndex = initialTabIndex.coerceIn(0, (visibleTabs.size - 1).coerceAtLeast(0))
    val requestedTab = visibleTabs.getOrNull(safeTabIndex) ?: LauncherTab.HOME

    val tabController = remember {
        LauncherTabController(
            initialTab = requestedTab,
            initialVisibleTabs = visibleTabs,
        )
    }

    val isFullScreenPlayer = (selectedChannel != null || selectedProgram != null) && !hasActivePlayer
    val isFullScreenMode = isFullScreenOverlayOpen || isFullScreenPlayer
    val uiSoundPlayer = rememberUiSoundPlayer(mode = uiSoundEffectsMode, active = !isFullScreenMode)
    var hasCommittedInitialTabSound by remember { mutableStateOf(false) }
    LaunchedEffect(tabController.activeTab) {
        if (hasCommittedInitialTabSound) {
            uiSoundPlayer.play(UiSoundEffect.TAB_SWITCH)
        } else {
            hasCommittedInitialTabSound = true
        }
    }

    LaunchedEffect(visibleTabs) {
        val fallback = tabController.syncVisibleTabs(visibleTabs)
        val syncedIndex = tabController.selectedIndex
        ui.selectedTabIndex = syncedIndex
        if (syncedIndex != initialTabIndex || fallback != null) {
            onTabChange(syncedIndex)
        }
        if (fallback != null && !isFullScreenMode) {
            focusMemory.remember(0)
        }
    }

    LaunchedEffect(initialTabIndex, isLauncherHomeFocusPending) {
        if (isLauncherHomeFocusPending) return@LaunchedEffect
        val target = visibleTabs.getOrNull(initialTabIndex.coerceIn(0, (visibleTabs.size - 1).coerceAtLeast(0)))
            ?: LauncherTab.HOME
        if (target != tabController.selectedTab || target != tabController.activeTab) {
            tabController.selectTab(target, immediate = true)
        }
    }

    var jellyfinReturnTab by remember { mutableStateOf<LauncherTab?>(null) }
    var syncedActiveTab by remember { mutableStateOf(tabController.activeTab) }
    LaunchedEffect(tabController.activeTab) {
        if (tabController.activeTab != LauncherTab.EPG) {
            ui.isEpgJumping = false
        }
        if (tabController.activeTab != LauncherTab.JELLYFIN) {
            jellyfinReturnTab = null
        }
        if (tabController.activeTab != syncedActiveTab) {
            syncedActiveTab = tabController.activeTab
            val committedIndex = tabController.activeIndex
            ui.selectedTabIndex = committedIndex
            ui.onTabSelected(committedIndex, onTabChange, homeViewModel)
        }
    }

    var pendingEnterContentTab by remember { mutableStateOf<LauncherTab?>(null) }
    var railHasFocus by remember { mutableStateOf(false) }
    var isEnteringContentFromRail by remember { mutableStateOf(false) }
    var stripHasFocus by remember { mutableStateOf(false) }
    var lastNonStripFocusWasRail by remember { mutableStateOf(false) }
    LaunchedEffect(railHasFocus, stripHasFocus) {
        if (!railHasFocus && !stripHasFocus) {
            lastNonStripFocusWasRail = false
        }
    }
    var suppressInitialRailExpand by remember {
        mutableStateOf(
            (if (isLauncherHomeFocusPending) currentStartupFocusTarget else startupFocusTarget) == StartupFocusTarget.SIDEBAR
        )
    }

    LaunchedEffect(isFullScreenMode) {
        if (isFullScreenMode) {
            pendingEnterContentTab = null
            suppressInitialRailExpand = false
        }
    }

    suspend fun handleLauncherBack() {
        pendingEnterContentTab = null
        if (stripHasFocus) {
            tabController.tabRequester(tabController.selectedTab).safeRequestFocus("Back_StripToRail")
            onBackTriggered()
            return
        }
        if (railHasFocus) {
            val activeTab = tabController.selectedTab
            if (tabController.isContentReadyFor(activeTab)) {
                isEnteringContentFromRail = true
                androidx.compose.runtime.withFrameNanos { }
                if (tabController.contentRequester(activeTab).safeRequestFocus("Back_CollapseRail")) {
                    onBackTriggered()
                    return
                }
                isEnteringContentFromRail = false
            }
        }
        val defaultTab = LauncherTab.fromTitle(settingsViewModel.getStartupTabOnce())
            ?.takeIf { it in visibleTabs }
            ?: visibleTabs.first()
        val defaultIndex = visibleTabs.indexOf(defaultTab).coerceAtLeast(0)
        if (railHasFocus && tabController.selectedIndex == defaultIndex) {
            onBackTriggered()
            return
        }
        ui.handleBackNavigation(
            defaultTabIndex = defaultIndex,
            onTabChange = { targetIndex ->
                tabController.selectIndex(targetIndex, immediate = true)
                onTabChange(targetIndex)
            },
            onBackTriggered = onBackTriggered,
            requestTopNavFocus = { targetIndex -> focusMemory.remember(targetIndex) },
            escapeToSafeHouse = { ui.safeHouseRequester.safeRequestFocus("Back_SafeHouse") },
        )
    }

    fun applyReturnFocus(trigger: FocusReturnTrigger): TabFocusAction {
        val currentTab = tabController.selectedTab
        val currentIndex = tabController.selectedIndex
        val action = resolveTabReturnFocus(
            trigger = trigger,
            tab = currentTab,
            tabIndex = currentIndex,
            lastClickedSection = homeViewModel.lastClickedSection,
            lastClickedItemId = homeViewModel.lastClickedItemId,
        )
        when (action) {
            is TabFocusAction.FocusTab -> focusMemory.remember(action.tabIndex)
            is TabFocusAction.FocusContentTop -> focusMemory.requestContent(action.tabIndex)
            is TabFocusAction.FocusItem -> focusMemory.remember(
                action.tabIndex,
                action.section,
                action.itemId,
            )
            is TabFocusAction.DelegateToTabContent -> Unit
            TabFocusAction.NoOp -> Unit
        }
        return action
    }

    HomeResumeFocusEffect {
        if (!isFullScreenMode && !isReturningFromPlayer && !hasPendingHomeIntent() && !isLauncherHomeFocusPending && !isUpgradeTourActive) {
            applyReturnFocus(FocusReturnTrigger.ACTIVITY_RESUME)
        }
    }

    val returnPlayerFocusRequester = remember { FocusRequester() }
    val inputSourceFocusRequester = remember { FocusRequester() }
    val railProfileFocusRequester = remember { FocusRequester() }
    val railSettingsFocusRequester = remember { FocusRequester() }
    val wifiSettingsFocusRequester = remember { FocusRequester() }
    val bellFocusRequester = remember { FocusRequester() }
    val clockFocusRequester = remember { FocusRequester() }
    val displayFlatChannels = remember(groupedChannels) { groupedChannels.values.flatten() }

    val translatedLastChannels = remember(lastChannels, displayFlatChannels) {
        lastChannels.mapNotNull { savedChannel ->
            displayFlatChannels.find {
                if (savedChannel.id.startsWith("tif:")) it.id == savedChannel.id
                else it.networkId == savedChannel.networkId && it.serviceId == savedChannel.serviceId
            } ?: savedChannel.takeUnless { it.id.startsWith("tif:") }
        }
    }

    LaunchedEffect(lastPlayerChannelId) {
        if (lastPlayerChannelId != null) {
            ui.internalLastPlayerChannelId = lastPlayerChannelId
        }
    }

    LaunchedEffect(launcherHomeFocusTick, isLauncherHomeFocusPending) {
        if (launcherHomeFocusTick > 0 && isLauncherHomeFocusPending) {
            val targetTab = visibleTabs.getOrNull(initialTabIndex.coerceIn(0, (visibleTabs.size - 1).coerceAtLeast(0)))
                ?: LauncherTab.HOME
            ui.safeHouseRequester.safeRequestFocus("HomeKey_SafeHouse")
            pendingEnterContentTab = null
            isEnteringContentFromRail = false
            tabController.selectTab(targetTab, immediate = true)
            val targetIndex = tabController.selectedIndex
            ui.selectedTabIndex = targetIndex
            syncedActiveTab = tabController.activeTab
            homeViewModel.clearFocusMemory()
            if (currentStartupFocusTarget == StartupFocusTarget.CONTENT) {
                suppressInitialRailExpand = false
                focusMemory.requestContent(targetIndex)
            } else {
                suppressInitialRailExpand = true
                focusMemory.remember(targetIndex)
            }
            onLauncherHomeFocusConsumed()
        }
    }

    LauncherTabLifecycleHost(
        controller = tabController,
        isFullScreenMode = isFullScreenMode,
        networkAvailable = networkConnectionStatus.isAvailable,
        onEnsureEpgLoaded = { epgViewModel.ensureInitialDataLoaded() },
        onPollingChanged = { shouldPoll ->
            if (shouldPoll) channelViewModel.startPolling()
            else channelViewModel.stopPolling()
        },
        onRefreshHomeData = homeViewModel::refreshHomeDataIfStale,
    )

    LaunchedEffect(aiFocusReturnTick) {
        if (aiFocusReturnTick > 0) {
            val action = applyReturnFocus(FocusReturnTrigger.AI_RETURN)
            if (action !is TabFocusAction.DelegateToTabContent) {
                onAiReturnConsumed()
            }
        }
    }

    LaunchedEffect(overlayReturnFocusTick, isFullScreenMode) {
        if (overlayReturnFocusTick > 0 && !isFullScreenMode) {
            val action = applyReturnFocus(FocusReturnTrigger.OVERLAY_DISMISS)
            if (action !is TabFocusAction.DelegateToTabContent) {
                onOverlayReturnConsumed()
            }
        }
    }

    LaunchedEffect(isReturningFromPlayer, isFullScreenMode) {
        if (isReturningFromPlayer && !isFullScreenMode) {
            val currentTab = tabController.selectedTab
            if (!currentTab.ownsExternalReturnFocus) {
                val action = applyReturnFocus(FocusReturnTrigger.PLAYER_RETURN)
                if (action is TabFocusAction.DelegateToTabContent) {
                    if (action.consumeImmediately) {
                        snapshotFlow {
                            tabController.selectedTab != currentTab || tabController.isContentReadyFor(currentTab)
                        }.first { it }
                        withFrameNanos { }
                        onReturnFocusConsumed()
                    }
                } else {
                    ui.safeHouseRequester.safeRequestFocusWithRetry("SafeHouse_Return", isCurrent = {
                        tabController.selectedTab == currentTab && focusMemory.request != null
                    })
                }
            }
        }
    }

    var localOverlayReturnTick by remember { mutableIntStateOf(0) }
    val combinedOverlayReturnTick = overlayReturnFocusTick + localOverlayReturnTick
    val consumeOverlayReturn: () -> Unit = {
        localOverlayReturnTick = 0
        onOverlayReturnConsumed()
    }

    var wasShowingUpgradeTour by remember { mutableStateOf(isUpgradeTourActive) }

    HomeOverlayReturnFocusEffect(
        isFullScreen = isFullScreenMode,
        returnInProgress = isReturningFromPlayer || aiFocusReturnTick > 0 || overlayReturnFocusTick > 0 || isLauncherHomeFocusPending || isUpgradeTourActive || wasShowingUpgradeTour,
        onInitialEntry = {
            if (startupFocusTarget == StartupFocusTarget.CONTENT) {
                focusMemory.requestContent(tabController.selectedIndex)
            } else {
                focusMemory.remember(tabController.selectedIndex)
            }
        },
        onRestore = {
            if (applyReturnFocus(FocusReturnTrigger.OVERLAY_DISMISS) is TabFocusAction.DelegateToTabContent) {
                localOverlayReturnTick++
            }
        },
    )

    LaunchedEffect(triggerBack) {
        if (triggerBack) {
            handleLauncherBack()
        }
    }

    if (!isUpgradeTourActive) {
        HomeEntryFocusEffect(
            memory = focusMemory,
            tabRequester = { tabController.tabRequesterAt(it) },
            contentRequester = { tabController.contentRequesterAt(it) },
            contentReadyGeneration = tabController.readyGeneration,
            isContentReady = { tabController.isContentReadyAt(it) },
        )
    }

    LaunchedEffect(isUpgradeTourActive, isSettingsOpen) {
        if (wasShowingUpgradeTour && !isUpgradeTourActive && !isSettingsOpen) {
            if (currentStartupFocusTarget == StartupFocusTarget.SIDEBAR) {
                focusMemory.remember(tabController.selectedIndex)
            } else {
                focusMemory.requestContent(tabController.selectedIndex)
            }
        }
        wasShowingUpgradeTour = isUpgradeTourActive
    }

    RailPendingEntryFocusEffect(pendingEnterContentTab, tabController, isFullScreenMode, railHasFocus, { target ->
        pendingEnterContentTab == target && railHasFocus && !isFullScreenMode
    }) { target ->
        if (pendingEnterContentTab == target) pendingEnterContentTab = null
    }

    LaunchedEffect(focusMemory.completedId) {
        if (focusMemory.completedId > 0 && isReturningFromPlayer &&
            !tabController.selectedTab.ownsExternalReturnFocus
        ) {
            onReturnFocusConsumed()
        }
    }

    var isBottomRowFocused by remember { mutableStateOf(false) }
    LaunchedEffect(tabController.activeTab) {
        isBottomRowFocused = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (!isFullScreenMode && event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionUp,
                        Key.DirectionDown,
                        Key.DirectionLeft,
                        Key.DirectionRight -> uiSoundPlayer.play(UiSoundEffect.MOVE)

                        Key.DirectionCenter,
                        Key.Enter,
                        Key.NumPadEnter -> if (event.nativeKeyEvent.repeatCount == 0) {
                            uiSoundPlayer.play(UiSoundEffect.SELECT)
                        }

                        else -> Unit
                    }
                }
                false
            },
    ) {
        Box(
            modifier = Modifier
                .size(1.dp)
                .graphicsLayer { alpha = 0f }
                .focusRequester(ui.safeHouseRequester)
                .focusable()
        )

        var isContentScrolled by remember(tabController.activeTab) { mutableStateOf(false) }
        val isCompactStrip = isContentScrolled && !stripHasFocus && !showNotificationCenter && !isRestoringStripFocus
        val showStripActions = !isCompactStrip
        val isEpgJumpingActive = tabController.selectedTab == LauncherTab.EPG && ui.isEpgJumping
        val topBarEntryRequester = when {
            mediaPillState !is LauncherMediaPillState.None -> returnPlayerFocusRequester
            !showStripActions -> wifiSettingsFocusRequester
            showInputSource -> inputSourceFocusRequester
            else -> ui.settingsFocusRequester
        }
        val stripDownRequester = if (tabController.isActiveContentReady) {
            tabController.contentRequester(tabController.selectedTab)
        } else {
            FocusRequester.Cancel
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = if (!isFullScreenMode) TvRailCollapsedWidth else 0.dp)
                .upgradeSpotlightTarget(UpgradeTourTargetId.CONTENT_STAGE)
        ) {
            val onBottomFocusChanged = remember {
                { focused: Boolean -> isBottomRowFocused = focused }
            }
            CompositionLocalProvider(
                LocalBottomBoundaryFocusObserver provides onBottomFocusChanged,
                LocalFocusScrollMode provides focusScrollMode,
            ) {
                AnimatedContent(
                    targetState = tabController.activeSnapshot,
                    transitionSpec = {
                        launcherTabContentTransform(tabController.transitionDirection)
                    },
                    contentKey = { "${it.tab.name}-${it.generation}" },
                    label = "launcher_tab_content",
                    modifier = Modifier.fillMaxSize(),
                ) { snapshot ->
                    val isCurrentSnapshot = snapshot.generation == tabController.generation
                    val snapshotTabIndex = visibleTabs.indexOf(snapshot.tab).coerceAtLeast(0)
                    val snapshotTabRequester = tabController.tabRequester(snapshot.tab)
                    val snapshotContentRequester = tabController.contentRequester(snapshot.tab)
                    val snapshotContentTopRequestId = focusMemory.request
                        ?.takeIf { it.contentTop && it.tab == snapshotTabIndex }
                        ?.id
                        ?: 0L
                    val snapshotReady: () -> Unit = remember(snapshot.generation) {
                        {
                            if (tabController.markContentReady(snapshot.generation)) {
                                onUiReady()
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusProperties {
                                canFocus = isCurrentSnapshot &&
                                    !isFullScreenMode &&
                                    !showTvInputs &&
                                    !showNotificationCenter &&
                                    !isUpgradeTourActive &&
                                    (!railHasFocus || isEnteringContentFromRail || pendingEnterContentTab != null || focusMemory.request?.contentTop == true)
                            },
                    ) {
                        val canAdvanceFromSnapshot = snapshot.tab != LauncherTab.EPG &&
                            snapshot.tab != LauncherTab.RESERVE &&
                            snapshotTabIndex < visibleTabs.lastIndex
                        val switchToNextTab: (() -> Unit)? = if (canAdvanceFromSnapshot) {
                            {
                                ui.safeHouseRequester.safeRequestFocus("TabSwitch_Next_SafeHouse")
                                val nextTab = tabController.selectNextTab()
                                if (nextTab != null) {
                                    val nextIndex = tabController.selectedIndex
                                    suppressInitialRailExpand = false
                                    syncedActiveTab = tabController.activeTab
                                    ui.selectedTabIndex = nextIndex
                                    ui.onTabSelected(nextIndex, onTabChange, homeViewModel)
                                    focusMemory.requestContent(nextIndex)
                                }
                            }
                        } else {
                            null
                        }
                        val navigateToTab: (LauncherTab, Boolean) -> Boolean = { targetTab, requestContentFocus ->
                            val targetIndex = visibleTabs.indexOf(targetTab)
                            if (targetIndex == -1) {
                                false
                            } else {
                                suppressInitialRailExpand = false
                                tabController.selectTab(targetTab, immediate = true)
                                ui.selectedTabIndex = targetIndex
                                ui.onTabSelected(targetIndex, onTabChange, homeViewModel)
                                if (requestContentFocus) {
                                    focusMemory.requestContent(targetIndex)
                                }
                                true
                            }
                        }
                        val openOnAirTab: () -> Unit = {
                            if (!navigateToTab(LauncherTab.ON_AIR, true)) {
                                onShowOnAir()
                            }
                        }
                        val openJellyfinEntry: (JellyfinLibraryEntry) -> Unit = { entry ->
                            if (LauncherTab.JELLYFIN in visibleTabs) {
                                jellyfinReturnTab = tabController.activeTab.takeIf { it != LauncherTab.JELLYFIN }
                                jellyfinLibraryViewModel?.openEntry(entry)
                                navigateToTab(
                                    LauncherTab.JELLYFIN,
                                    entry is JellyfinLibraryEntry.Root,
                                )
                            }
                        }
                        val getChannelLogoUrl: suspend (String) -> String = remember(channelViewModel) {
                            channelViewModel::getChannelLogoUrl
                        }

                        when (snapshot.tab) {
                            LauncherTab.HOME -> HomeContents(
                                lastWatchedChannels = translatedLastChannels,
                                watchHistory = watchHistory,
                                recentRecordings = recentRecordings,
                                launcherApps = launcherApps,
                                channelViewModel = channelViewModel,
                                reserves = reserves,
                                groupedChannels = groupedChannels,
                                getLogoUrl = getChannelLogoUrl,
                                shouldCropLogo = shouldCropLogo,
                                onChannelClick = onChannelClick,
                                onHistoryClick = { historyItem ->
                                    if (historyItem.smbPath != null) {
                                        onSmbSelected(
                                            com.beeregg2001.komorebi.ui.video.smb.SmbItem(
                                                name = historyItem.smbPath.substringAfterLast('/'),
                                                path = historyItem.smbPath,
                                                isDirectory = false,
                                                size = historyItem.smbSizeBytes,
                                                lastModified = historyItem.smbLastModifiedMs,
                                                thumbnailUrl = historyItem.smbThumbnailPath,
                                            ),
                                            (historyItem.playback_position * 1000.0).toLong().coerceAtLeast(0L),
                                        )
                                    } else {
                                        val programId = historyItem.program.id.toIntOrNull()
                                        val betterProgram = recentRecordings.find { it.id == programId }
                                        onProgramSelected(
                                            betterProgram?.copy(playbackPosition = historyItem.playback_position)
                                                ?: KonomiDataMapper.toDomainModel(historyItem)
                                        )
                                    }
                                },
                                onRecordedClick = { onProgramSelected(it) },
                                onReserveClick = onReserveSelected,
                                onProgramClick = { onEpgProgramSelected(it) },
                                onNavigateToTab = { targetTitle ->
                                    LauncherTab.fromTitle(targetTitle)?.let { targetTab ->
                                        navigateToTab(targetTab, true)
                                    }
                                },
                                konomiIp = konomiIp,
                                konomiPort = konomiPort,
                                mirakurunIp = mirakurunIp,
                                mirakurunPort = mirakurunPort,
                                backendType = backendType,
                                tabFocusRequester = snapshotTabRequester,
                                externalFocusRequester = snapshotContentRequester,
                                lastFocusedChannelId = ui.internalLastPlayerChannelId
                                    ?: lastPlayerChannelId,
                                lastFocusedProgramId = lastPlayerProgramId,
                                isTopNavFocused = ui.topNavHasFocus,
                                onUiReady = snapshotReady,
                                homeViewModel = homeViewModel,
                                timeFormat = timeFormat,
                                focusMemory = focusMemory,
                                tabIndex = snapshotTabIndex,
                                topBarFocusRequester = topBarEntryRequester,
                                onShowAllRecordings = onShowAllRecordings,
                                onShowSeriesList = onShowSeriesList,
                                onShowSmbLibrary = onShowSmbLibrary,
                                onOpenJellyfinEntry = openJellyfinEntry,
                                onJellyfinClick = onJellyfinSelected,
                                onPlayAudioQueue = onPlayAudioQueue,
                                onOpenEpgAt = { channelId, broadcastType, startTimeIso ->
                                    val epgTab = LauncherTab.EPG.takeIf { it in visibleTabs }
                                    if (epgTab != null) {
                                        epgViewModel.ensureInitialDataLoaded()
                                        val resolvedType = broadcastType?.takeIf { it in groupedChannels.keys }
                                            ?: groupedChannels.values.flatten()
                                                .firstOrNull { it.id == channelId }
                                                ?.type
                                                ?.takeIf { it in groupedChannels.keys }
                                        if (resolvedType != null) {
                                            epgViewModel.updateBroadcastingType(resolvedType)
                                        }
                                        val targetTime = startTimeIso?.let {
                                            runCatching { java.time.OffsetDateTime.parse(it) }.getOrNull()
                                        } ?: java.time.OffsetDateTime.now()
                                        epgViewModel.saveEpgFocus(channelId, targetTime)
                                        epgViewModel.updateTargetTime(targetTime)
                                        navigateToTab(epgTab, true)
                                    }
                                },
                                onShowOnAir = openOnAirTab,
                                onOpenSettings = { onSettingsToggle(true) },
                                showInputSource = showInputSource,
                                onOpenInputSource = {
                                    if (useTifPicker) {
                                        tvInputsOpenedFromShortcut = true
                                        showTvInputs = true
                                    } else {
                                        inputSourceApp?.let {
                                            onInternalActivityLaunch()
                                            homeViewModel.launchInputSourcePicker(it)
                                        }
                                    }
                                },
                                onOpenNotifications = {
                                    notificationDrawerOpenReason = NotificationDrawerOpenReason.BELL
                                    notificationOpenedFromShortcut = true
                                    showNotificationCenter = true
                                },
                                onTriggerScreensaver = onClockClick,
                                hideAppsTab = hideAppsTab,
                                onScrolledChanged = { isContentScrolled = it },
                                onNextTab = switchToNextTab,
                            )

                            LauncherTab.LIVE -> LiveContent(
                                channelViewModel = channelViewModel,
                                epgViewModel = epgViewModel,
                                groupedChannels = groupedChannels,
                                onChannelClick = onChannelClick,
                                onFocusChannelChange = { ui.internalLastPlayerChannelId = it },
                                mirakurunIp = mirakurunIp,
                                mirakurunPort = mirakurunPort,
                                konomiIp = konomiIp,
                                konomiPort = konomiPort,
                                topNavFocusRequester = snapshotTabRequester,
                                topBarFocusRequester = topBarEntryRequester,
                                contentFirstItemRequester = snapshotContentRequester,
                                lastFocusedChannelId = ui.internalLastPlayerChannelId
                                    ?: lastPlayerChannelId,
                                isReturningFromPlayer = isReturningFromPlayer && isCurrentSnapshot,
                                onReturnFocusConsumed = onReturnFocusConsumed,
                                timeFormat = timeFormat,
                                aiFocusReturnTick = if (isCurrentSnapshot) aiFocusReturnTick else 0,
                                onAiReturnConsumed = onAiReturnConsumed,
                                overlayReturnFocusTick = if (isCurrentSnapshot) combinedOverlayReturnTick else 0,
                                onOverlayReturnConsumed = consumeOverlayReturn,
                                onContentReady = snapshotReady,
                                contentTopRequestId = snapshotContentTopRequestId,
                                onScrolledChanged = { isContentScrolled = it },
                                onNextTab = switchToNextTab,
                            )

                            LauncherTab.APPS -> AppsTabContent(
                                homeViewModel = homeViewModel,
                                tabFocusRequester = snapshotTabRequester,
                                topBarFocusRequester = topBarEntryRequester,
                                contentFirstItemRequester = snapshotContentRequester,
                                isTopNavFocused = ui.topNavHasFocus,
                                onUiReady = snapshotReady,
                                focusMemory = focusMemory,
                                tabIndex = snapshotTabIndex,
                                onScrolledChanged = { isContentScrolled = it },
                                onNextTab = switchToNextTab,
                            )

                            LauncherTab.VIDEO -> VideoTabContent(
                                recordViewModel = recordViewModel,
                                homeViewModel = homeViewModel,
                                onProgramClick = { onProgramSelected(it) },
                                onShowAllRecordings = onShowAllRecordings,
                                onShowSeriesList = onShowSeriesList,
                                onShowSmbLibrary = onShowSmbLibrary,
                                onOpenJellyfinEntry = openJellyfinEntry,
                                onJellyfinSelected = onJellyfinSelected,
                                onPlayAudioQueue = onPlayAudioQueue,
                                onSmbSelected = onSmbSelected,
                                onShowOnAir = openOnAirTab,
                                topBarFocusRequester = topBarEntryRequester,
                                openedSeriesTitle = ui.openedSeriesTitle,
                                onOpenedSeriesTitleChange = { ui.openedSeriesTitle = it },
                                tabFocusRequester = snapshotTabRequester,
                                contentFirstItemRequester = snapshotContentRequester,
                                isTopNavFocused = ui.topNavHasFocus,
                                isReturningFromPlayer = isReturningFromPlayer && isCurrentSnapshot,
                                lastPlayedProgramId = lastPlayerProgramId,
                                onReturnFocusConsumed = onReturnFocusConsumed,
                                konomiIp = konomiIp,
                                konomiPort = konomiPort,
                                getLogoUrl = { channelId -> channelViewModel.getChannelLogoUrl(channelId) },
                                shouldCropLogo = shouldCropLogo,
                                timeFormat = timeFormat,
                                watchHistory = watchHistory,
                                isNetworkAvailable = networkConnectionStatus.isAvailable,
                                aiFocusReturnTick = if (isCurrentSnapshot) aiFocusReturnTick else 0,
                                onAiReturnConsumed = onAiReturnConsumed,
                                overlayReturnFocusTick = if (isCurrentSnapshot) combinedOverlayReturnTick else 0,
                                onOverlayReturnConsumed = consumeOverlayReturn,
                                onContentReady = snapshotReady,
                                contentTopRequestId = snapshotContentTopRequestId,
                                onScrolledChanged = { isContentScrolled = it },
                                onNextTab = switchToNextTab,
                            )

                            LauncherTab.JELLYFIN -> com.beeregg2001.komorebi.ui.video.jellyfin.JellyfinLibraryScreen(
                                onPlayItem = onPlayJellyfinItem,
                                onPlayAudioQueue = onPlayAudioQueue,
                                viewModel = jellyfinLibraryViewModel ?: hiltViewModel(),
                                isReturningFromPlayer = isReturningFromPlayer && isCurrentSnapshot,
                                lastPlayedItemId = lastPlayedJellyfinItemId,
                                onReturnFocusConsumed = onReturnFocusConsumed,
                                leftNavFocusRequester = snapshotTabRequester,
                                topBarFocusRequester = topBarEntryRequester,
                                contentFirstItemRequester = snapshotContentRequester,
                                isCurrentSnapshot = isCurrentSnapshot,
                                onExitToRail = {
                                    snapshotTabRequester.safeRequestFocus(TAG)
                                },
                                onExitDeepLink = jellyfinReturnTab?.let { originTab ->
                                    {
                                        jellyfinReturnTab = null
                                        navigateToTab(originTab, false)
                                        localOverlayReturnTick++
                                    }
                                },
                                onContentReady = snapshotReady,
                            )

                            LauncherTab.ON_AIR -> com.beeregg2001.komorebi.ui.onair.OnAirScreen(
                                konomiIp = konomiIp,
                                konomiPort = konomiPort,
                                timeFormat = timeFormat,
                                onProgramClick = { onProgramSelected(it) },
                                onBack = {
                                    snapshotTabRequester.safeRequestFocus(TAG)
                                },
                                onSettings = { onSettingsToggle(true) },
                                initialFocusRequester = snapshotContentRequester,
                                isReturningFromPlayer = isReturningFromPlayer && isCurrentSnapshot,
                                onReturnFocusConsumed = onReturnFocusConsumed,
                                topFocusRequester = topBarEntryRequester,
                                leftNavFocusRequester = snapshotTabRequester,
                                isEmbeddedTab = true,
                                autoRequestInitialFocus = false,
                                onContentReady = snapshotReady,
                                onNextTab = switchToNextTab,
                            )

                            LauncherTab.EPG -> EpgNavigationContainer(
                                uiState = epgViewModel.uiState,
                                logoUrls = (epgViewModel.uiState as? EpgUiState.Success)?.logoUrls.orEmpty(),
                                mainTabFocusRequester = snapshotTabRequester,
                                topBarFocusRequester = topBarEntryRequester,
                                contentRequester = snapshotContentRequester,
                                selectedProgram = epgSelectedProgram,
                                onProgramSelected = onEpgProgramSelected,
                                isJumpMenuOpen = isEpgJumpMenuOpen,
                                onJumpMenuStateChanged = onEpgJumpMenuStateChanged,
                                onNavigateToPlayer = onNavigateToPlayer,
                                currentType = epgViewModel.selectedBroadcastingType.collectAsStateWithLifecycle().value,
                                onTypeChanged = { epgViewModel.updateBroadcastingType(it) },
                                restoreChannelId = if (isReturningFromPlayer && isCurrentSnapshot) {
                                    lastPlayerChannelId
                                } else {
                                    null
                                },
                                availableTypes = remember(groupedChannels) { groupedChannels.keys.toList() },
                                onJumpStateChanged = { ui.isEpgJumping = it },
                                reserves = reserves,
                                onUpdateTargetTime = { epgViewModel.updateTargetTime(it) },
                                searchQuery = epgViewModel.searchQuery.collectAsStateWithLifecycle().value,
                                searchHistory = epgViewModel.searchHistory.collectAsStateWithLifecycle().value,
                                onSearchQueryChange = { epgViewModel.updateSearchQuery(it) },
                                onExecuteSearch = { epgViewModel.executeSearch(it) },
                                activeSearchQuery = epgViewModel.activeSearchQuery.collectAsStateWithLifecycle().value,
                                searchResults = epgViewModel.searchResults.collectAsStateWithLifecycle().value,
                                isSearching = epgViewModel.isSearching.collectAsStateWithLifecycle().value,
                                onClearSearch = { epgViewModel.clearSearch() },
                                timeFormat = timeFormat,
                                onContentReady = snapshotReady,
                            )

                            LauncherTab.RESERVE -> ReserveListScreen(
                                onBack = {
                                    snapshotTabRequester.safeRequestFocus(TAG)
                                },
                                onProgramClick = onReserveSelected,
                                onConditionClick = onConditionClick,
                                onRankingProgramClick = onEpgProgramSelected,
                                konomiIp = konomiIp,
                                konomiPort = konomiPort,
                                contentFirstItemRequester = snapshotContentRequester,
                                topNavFocusRequester = snapshotTabRequester,
                                topBarFocusRequester = topBarEntryRequester,
                                groupedChannels = groupedChannels,
                                isReserveOverlayOpen = isReserveOverlayOpen,
                                isTopNavFocused = ui.topNavHasFocus,
                                isReturningFromPlayer = isReturningFromPlayer && isCurrentSnapshot,
                                onReturnFocusConsumed = onReturnFocusConsumed,
                                timeFormat = timeFormat,
                                aiFocusReturnTick = if (isCurrentSnapshot) aiFocusReturnTick else 0,
                                onAiReturnConsumed = onAiReturnConsumed,
                                onContentReady = snapshotReady,
                            )
                        }
                    }
                }
            }

            if (!isFullScreenMode) {
                val connectionFeedbackState = homeConnectionFeedbackState(
                    networkAvailable = networkConnectionStatus.isAvailable,
                    hasBackendFailure = hasBackendFailure,
                    backendFailureReason = backendFailureReason,
                    recoveryInProgress = isBackendRecoveryInProgress,
                )
                LauncherSystemStrip(
                    timeFormat = timeFormat,
                    mediaPillState = mediaPillState,
                    showInputSource = showInputSource,
                    networkConnectionStatus = networkConnectionStatus,
                    connectionFeedbackKind = connectionFeedbackState.kind,
                    canTakeFocus = !isEpgJumpingActive && !isUpgradeTourActive && !showNotificationCenter,
                    returnPlayerFocusRequester = returnPlayerFocusRequester,
                    inputSourceFocusRequester = inputSourceFocusRequester,
                    wifiSettingsFocusRequester = wifiSettingsFocusRequester,
                    systemSettingsFocusRequester = ui.settingsFocusRequester,
                    leftEdgeFocusRequester = tabController.tabRequester(tabController.selectedTab),
                    downFocusRequester = stripDownRequester,
                    onMediaPillClick = {
                        when (mediaPillState) {
                            is LauncherMediaPillState.InternalMiniPlayer -> {
                                if (effectiveInternalNowPlaying?.isAudioOnly == true) {
                                    notificationDrawerOpenReason = NotificationDrawerOpenReason.MEDIA_PILL
                                    notificationOpenedFromShortcut = false
                                    showNotificationCenter = true
                                } else {
                                    onReturnToPlayerClick()
                                }
                            }
                            is LauncherMediaPillState.ExternalMedia -> {
                                notificationDrawerOpenReason = NotificationDrawerOpenReason.MEDIA_PILL
                                notificationOpenedFromShortcut = false
                                showNotificationCenter = true
                            }
                            LauncherMediaPillState.None -> Unit
                        }
                    },
                    onLaunchInputSourcePicker = {
                        if (useTifPicker) {
                            tvInputsOpenedFromShortcut = false
                            showTvInputs = true
                        }
                        else inputSourceApp?.let {
                            onInternalActivityLaunch()
                            homeViewModel.launchInputSourcePicker(it)
                        }
                    },
                    onLaunchWifiSettings = {
                        onInternalActivityLaunch()
                        homeViewModel.launchWifiSettings()
                    },
                    onLaunchSystemSettings = {
                        onInternalActivityLaunch()
                        homeViewModel.launchSystemSettings()
                    },
                    onHasFocusChanged = { hasFocus ->
                        stripHasFocus = hasFocus
                        if (hasFocus) {
                            pendingEnterContentTab = null
                            isEnteringContentFromRail = false
                            tabController.cancelPendingSelection()
                            ui.selectedTabIndex = tabController.selectedIndex
                        }
                        ui.topNavHasFocus = railHasFocus || hasFocus
                    },
                    onBack = { scope.launch { handleLauncherBack() } },
                    notificationCount = notificationUiState.badgeNotificationCount,
                    bellFocusRequester = bellFocusRequester,
                    onBellClick = {
                        notificationDrawerOpenReason = NotificationDrawerOpenReason.BELL
                        notificationOpenedFromShortcut = false
                        showNotificationCenter = true
                    },
                    clockFocusRequester = clockFocusRequester,
                    onClockClick = onClockClick,
                    isContentReady = tabController.isActiveContentReady,
                    isCompactStatusOnly = isCompactStrip,
                    onPreviousTab = if (!lastNonStripFocusWasRail &&
                        tabController.activeTab != LauncherTab.RESERVE &&
                        tabController.previousTab() != null
                    ) {
                        {
                            ui.safeHouseRequester.safeRequestFocus("TabSwitch_Prev_SafeHouse")
                            val prevTab = tabController.selectPreviousTab()
                            if (prevTab != null) {
                                val prevIndex = tabController.selectedIndex
                                suppressInitialRailExpand = false
                                syncedActiveTab = tabController.activeTab
                                ui.selectedTabIndex = prevIndex
                                ui.onTabSelected(prevIndex, onTabChange, homeViewModel)
                                focusMemory.requestContent(prevIndex)
                            }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 12.dp, end = 24.dp)
                        .upgradeSpotlightTarget(UpgradeTourTargetId.SYSTEM_STRIP)
                        .zIndex(25f),
                )

                val nextTab = tabController.nextTab()
                val prevTab = tabController.previousTab()
                val hintEligible = !showTvInputs &&
                    !showNotificationCenter &&
                    !isUpgradeTourActive
                val wantsBottomHint = hintEligible &&
                    isBottomRowFocused &&
                    !railHasFocus &&
                    !stripHasFocus &&
                    nextTab != null
                val wantsTopHint = hintEligible &&
                    stripHasFocus &&
                    !lastNonStripFocusWasRail &&
                    prevTab != null
                val desiredHintKey = when {
                    wantsBottomHint -> "down:${nextTab.name}"
                    wantsTopHint -> "up:${prevTab.name}"
                    else -> null
                }
                var activeHintKey by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(desiredHintKey, tabBoundaryHintSeenCount) {
                    if (desiredHintKey == null) {
                        activeHintKey = null
                    } else if (activeHintKey != desiredHintKey &&
                        tabBoundaryHintSeenCount < MAX_TAB_BOUNDARY_HINT_COUNT
                    ) {
                        activeHintKey = desiredHintKey
                        settingsViewModel.recordTabBoundaryHintSeen(MAX_TAB_BOUNDARY_HINT_COUNT)
                    }
                }
                val showBottomHint = wantsBottomHint && activeHintKey?.startsWith("down:") == true
                val showTopHint = wantsTopHint && activeHintKey?.startsWith("up:") == true

                AnimatedVisibility(
                    visible = showBottomHint,
                    enter = fadeIn(animationSpec = tween(160)),
                    exit = fadeOut(animationSpec = tween(120)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp)
                        .zIndex(24f),
                ) {
                    TabBoundaryHintPill(
                        text = stringResource(R.string.home_next_tab_hint, nextTab?.let { stringResource(it.labelRes) }.orEmpty()),
                    )
                }

                AnimatedVisibility(
                    visible = showTopHint,
                    enter = fadeIn(animationSpec = tween(160)),
                    exit = fadeOut(animationSpec = tween(120)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 72.dp, end = 24.dp)
                        .zIndex(24f),
                ) {
                    TabBoundaryHintPill(
                        text = stringResource(R.string.home_previous_tab_hint, prevTab?.let { stringResource(it.labelRes) }.orEmpty()),
                    )
                }
            }
        }

        if (!isFullScreenMode) {
            LauncherNavRail(
                controller = tabController,
                isEpgJumping = isEpgJumpingActive,
                upEdgeFocusRequester = topBarEntryRequester,
                settingsItemFocusRequester = railSettingsFocusRequester,
                activeProfile = activeProfile,
                activeProfileAvatarFile = activeProfileAvatarFile,
                showProfileSwitcher = showProfileSwitcher,
                profileItemFocusRequester = railProfileFocusRequester,
                onOpenProfilePicker = onOpenProfilePicker,
                onTabFocused = { tab ->
                    focusMemory.clear()
                    isEnteringContentFromRail = false
                    if (pendingEnterContentTab != null && pendingEnterContentTab != tab) {
                        pendingEnterContentTab = null
                    }
                    tabController.selectTab(tab)
                    ui.selectedTabIndex = tabController.selectedIndex
                    ui.topNavHasFocus = true
                },
                onTabActivated = { tab ->
                    focusMemory.clear()
                    isEnteringContentFromRail = true
                    tabController.selectTab(tab, immediate = true)
                    val targetIndex = tabController.selectedIndex
                    ui.selectedTabIndex = targetIndex
                    syncedActiveTab = tabController.activeTab
                    ui.onTabSelected(targetIndex, onTabChange, homeViewModel)
                    pendingEnterContentTab = tab
                },
                onOpenSettings = { onSettingsToggle(true) },
                onOpenAppInfo = onOpenAppInfo,
                onSettingsFocused = {
                    pendingEnterContentTab = null
                    isEnteringContentFromRail = false
                    tabController.cancelPendingSelection()
                    ui.selectedTabIndex = tabController.selectedIndex
                },
                onPrepareEnterContent = { isEnteringContentFromRail = true },
                onHasFocusChanged = { hasFocus ->
                    val hadFocus = railHasFocus
                    railHasFocus = hasFocus
                    if (hasFocus) {
                        lastNonStripFocusWasRail = true
                    }
                    if (hadFocus && !hasFocus) {
                        isEnteringContentFromRail = false
                        tabController.cancelPendingSelection()
                        ui.selectedTabIndex = tabController.selectedIndex
                    } else if (!hasFocus) {
                        isEnteringContentFromRail = false
                    }
                    ui.topNavHasFocus = hasFocus || stripHasFocus
                },
                onBack = { scope.launch { handleLauncherBack() } },
                startCollapsed = suppressInitialRailExpand,
                onStartCollapsedConsumed = { suppressInitialRailExpand = false },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .zIndex(30f),
            )
        }
        if (showTvInputs) {
            TvInputSourceDialog(
                onOpenChannel = { channel ->
                    showTvInputs = false
                    onChannelClick(channel)
                },
                onSystemPicker = inputSourceApp?.let { app ->
                    { showTvInputs = false; homeViewModel.launchInputSourcePicker(app) }
                },
                hideEmptyInputs = tifHideEmptyInputs,
                showTunerChannels = tifShowTunerInputs,
                onDismiss = {
                    val returnToShortcut = tvInputsOpenedFromShortcut
                    tvInputsOpenedFromShortcut = false
                    showTvInputs = false
                    if (returnToShortcut) {
                        applyReturnFocus(FocusReturnTrigger.OVERLAY_DISMISS)
                    } else {
                        scope.launch {
                            androidx.compose.runtime.withFrameNanos { }
                            inputSourceFocusRequester.safeRequestFocus("TvInputDismiss")
                        }
                    }
                },
            )
        }
        if (showNotificationCenter) {
            NotificationMediaDrawer(
                uiState = notificationUiState,
                internalNowPlaying = effectiveInternalNowPlaying,
                openReason = notificationDrawerOpenReason,
                timeFormat = timeFormat,
                onReturnToInternalPlayer = {
                    showNotificationCenter = false
                    onReturnToPlayerClick()
                },
                onSendInternalMediaAction = onSendInternalMediaAction,
                onSendMediaAction = { session, action ->
                    notificationCenterViewModel.sendMediaAction(session, action)
                },
                onOpenMediaApp = { session ->
                    val launched = notificationCenterViewModel.openMediaApp(session, onInternalActivityLaunch)
                    if (launched) showNotificationCenter = false
                },
                onOpenNotification = { item ->
                    val launched = notificationCenterViewModel.openNotification(item, onInternalActivityLaunch)
                    if (launched) showNotificationCenter = false
                },
                onDismissNotification = { key ->
                    notificationCenterViewModel.dismissNotification(key)
                },
                onClearAllNotifications = {
                    notificationCenterViewModel.clearAllClearable()
                },
                onOpenNotificationSettings = {
                    notificationCenterViewModel.openNotificationListenerSettings(context, onInternalActivityLaunch)
                },
                onRefreshAccessStatus = {
                    notificationCenterViewModel.refreshAccessStatus()
                },
                onToggleOngoingCollapsed = {
                    notificationCenterViewModel.toggleOngoingNotificationsCollapsed()
                },
                onDismiss = {
                    val returnToShortcut = notificationOpenedFromShortcut
                    notificationOpenedFromShortcut = false
                    if (returnToShortcut) {
                        showNotificationCenter = false
                        applyReturnFocus(FocusReturnTrigger.OVERLAY_DISMISS)
                    } else {
                        val opener = if (notificationDrawerOpenReason == NotificationDrawerOpenReason.MEDIA_PILL) {
                            returnPlayerFocusRequester
                        } else {
                            bellFocusRequester
                        }
                        isRestoringStripFocus = true
                        showNotificationCenter = false
                        scope.launch {
                            withFrameNanos { }
                            val restored = opener.safeRequestFocus("NotificationDrawerDismiss_Opener") ||
                                bellFocusRequester.safeRequestFocus("NotificationDrawerDismiss_Bell") ||
                                wifiSettingsFocusRequester.safeRequestFocus("NotificationDrawerDismiss_Wifi") ||
                                clockFocusRequester.safeRequestFocus("NotificationDrawerDismiss_Clock")
                            if (!restored) {
                                tabController.tabRequester(tabController.selectedTab).safeRequestFocus("NotificationDrawerDismiss_Rail")
                            }
                            withFrameNanos { }
                            isRestoringStripFocus = false
                        }
                    }
                },
            )
        }
    }
}

private fun launcherTabContentTransform(direction: TabTransitionDirection): ContentTransform {
    val sign = direction.sign
    return if (sign == 0) {
        fadeIn(animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)) togetherWith
            fadeOut(animationSpec = tween(durationMillis = 100, easing = FastOutSlowInEasing))
    } else {
        val enter = fadeIn(
            animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
        ) + slideInVertically(
            animationSpec = tween(durationMillis = 210, easing = FastOutSlowInEasing),
            initialOffsetY = { height -> sign * (height / 24).coerceIn(18, 36) },
        )
        val exit = fadeOut(
            animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing),
        ) + slideOutVertically(
            animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
            targetOffsetY = { height -> -sign * (height / 32).coerceIn(12, 24) },
        )
        enter togetherWith exit
    }
}

@Composable
private fun TabBoundaryHintPill(
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier,
        shape = shape,
        colors = SurfaceDefaults.colors(
            containerColor = colors.surface1.copy(alpha = 0.92f),
            contentColor = colors.textPrimary,
        ),
        border = Border(
            border = BorderStroke(1.dp, colors.borderSubtle),
            shape = shape,
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textPrimary,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}
