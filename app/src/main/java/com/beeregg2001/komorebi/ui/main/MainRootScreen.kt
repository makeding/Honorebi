@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.main
import androidx.compose.ui.platform.LocalContext
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.ReportDrawnWhen
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import moe.huggy.honorebi.ui.input.LocalRemoteInputHost
import moe.huggy.honorebi.ui.input.remoteConfirmBoundary
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.BuildConfig
import com.beeregg2001.komorebi.common.LocalLateNightWatchEnabled
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.LocalRandomGachaEnabled
import com.beeregg2001.komorebi.common.detectJikkyoFestival
import com.beeregg2001.komorebi.data.BackgroundPlaybackMode
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.ui.profile.OwnerGuardDialog
import com.beeregg2001.komorebi.ui.profile.ProfileEditDialog
import com.beeregg2001.komorebi.ui.profile.ProfilePickerMode
import com.beeregg2001.komorebi.ui.profile.ProfilePickerScreen
import com.beeregg2001.komorebi.ui.profile.ProfilePinDialog
import com.beeregg2001.komorebi.ui.profile.ProfilePinDialogMode
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel
import com.beeregg2001.komorebi.media.RootSystemMediaSessionHost
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import com.beeregg2001.komorebi.notification.MediaTransportAction
import com.beeregg2001.komorebi.notification.NotificationCenterViewModel
import com.beeregg2001.komorebi.ui.components.ExitDialog
import com.beeregg2001.komorebi.ui.components.GlobalToast
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.ui.home.LoadingScreen
import com.beeregg2001.komorebi.ui.home.LocalUpgradeSpotlightTargets
import com.beeregg2001.komorebi.ui.home.LocalUpgradeTourActive
import com.beeregg2001.komorebi.ui.home.UpgradeSpotlightOverlay
import com.beeregg2001.komorebi.ui.home.UpgradeTourCatalog
import com.beeregg2001.komorebi.ui.home.rememberUpgradeSpotlightTargets
import com.beeregg2001.komorebi.ui.home.shouldShowUpgradeLandingTour
import com.beeregg2001.komorebi.media.session.PlaybackPhase
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import com.beeregg2001.komorebi.ui.setting.SettingsCategory
import com.beeregg2001.komorebi.ui.setting.SettingsDestination
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.getSeasonalBackgroundBrush
import com.beeregg2001.komorebi.util.UpdateState
import com.beeregg2001.komorebi.viewmodel.AiConciergeViewModel
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.EpgViewModel
import com.beeregg2001.komorebi.viewmodel.HomeViewModel
import com.beeregg2001.komorebi.viewmodel.RecordViewModel
import com.beeregg2001.komorebi.viewmodel.RemoteControlViewModel
import com.beeregg2001.komorebi.viewmodel.ReserveViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalTime

private const val TAG = "MainRootScreen"
private const val AI_FEATURES_ENABLED = false

private sealed interface MainProfileModal {
    data class PinVerify(val target: UserProfile, val forEdit: Boolean = false) : MainProfileModal
    data object AddProfile : MainProfileModal
    data class EditProfile(val target: UserProfile) : MainProfileModal
    data class OwnerGuard(val onAuthorized: () -> Unit) : MainProfileModal
}

@UnstableApi
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun MainRootScreen(
    channelViewModel: ChannelViewModel,
    epgViewModel: EpgViewModel,
    homeViewModel: HomeViewModel,
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    recordViewModel: RecordViewModel,
    reserveViewModel: ReserveViewModel = hiltViewModel(),
    aiConciergeViewModel: AiConciergeViewModel? = if (AI_FEATURES_ENABLED) hiltViewModel() else null,
    remoteControlViewModel: RemoteControlViewModel = hiltViewModel(),
    notificationCenterViewModel: NotificationCenterViewModel = hiltViewModel(),
    profileViewModel: ProfileViewModel = hiltViewModel(),
    homeIntentVersion: Int = 0,
    latestHomeIntentVersion: () -> Int = { homeIntentVersion },
    settingsIntentVersion: Int = 0,
    launchedFromDeepLink: Boolean = false,
    deepLinkRequests: Flow<PlaybackOpenRequest> = emptyFlow(),
    externalHandoffRequests: Flow<moe.huggy.honorebi.ui.display.ExternalPlaybackSnapshot> = emptyFlow(),
    onExternalHandoffConsumed: () -> Unit = {},
    onRegisterExternalPlaybackCapture: (((() -> moe.huggy.honorebi.ui.display.ExternalPlaybackSnapshot?)?) -> Unit)? = null,
    onRemotePlaybackOpened: () -> Unit = {},
    isInOsPip: Boolean = false,
    osPipDismissEvents: Flow<Unit> = emptyFlow(),
    onOsPipStateChanged: (eligible: Boolean, autoEnter: Boolean, isPlaying: Boolean, canSeek: Boolean) -> Unit = { _, _, _, _ -> },
    onRegisterPipTransportActions: (togglePlayPause: () -> Unit, seekRelativeMs: (Long) -> Unit) -> Unit = { _, _ -> },
    onInternalActivityLaunch: () -> Unit = {},
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    val state = rememberMainRootState()
    val profileUiState by profileViewModel.uiState.collectAsStateWithLifecycle()
    val profileAvatarFiles = remember(profileUiState.profiles) {
        profileUiState.profiles.associate { profile ->
            profile.id to profileViewModel.avatarManager.avatarFile(profile.id)
        }
    }
    var pendingOpenProfileSettingsAfterSwitch by remember { mutableStateOf(false) }
    var activeProfileModal by remember { mutableStateOf<MainProfileModal?>(null) }
    val settingsDataRefreshRevision by settingsViewModel.dataRefreshRevision.collectAsStateWithLifecycle()
    val navController = rememberMainRootNavigationController(
        state = state,
        initialSettingsDataRevision = settingsDataRefreshRevision,
        initialHomeIntentVersion = homeIntentVersion,
    )
    val remoteKeyController = rememberMainRootRemoteKeyController(
        state = state,
        aiFeaturesEnabled = AI_FEATURES_ENABLED,
    )

    var remotePlaybackActive by remember { mutableStateOf(false) }
    LaunchedEffect(state.playbackState.isPlaybackActive) {
        if (!state.playbackState.isPlaybackActive) remotePlaybackActive = false
    }
    val positionReaderRef = remember { java.util.concurrent.atomic.AtomicReference<(() -> Long?)?>(null) }
    val currentProfileGateLocked by rememberUpdatedState(profileUiState.isGateLocked)
    androidx.compose.runtime.DisposableEffect(onRegisterExternalPlaybackCapture) {
        if (onRegisterExternalPlaybackCapture != null) {
            onRegisterExternalPlaybackCapture {
                moe.huggy.honorebi.ui.display.captureExternalPlaybackSnapshot(state.playbackState) {
                    positionReaderRef.get()?.invoke()
                }
            }
        }
        onDispose { onRegisterExternalPlaybackCapture?.invoke(null) }
    }
    LaunchedEffect(externalHandoffRequests) {
        externalHandoffRequests.collect { snapshot ->
            androidx.compose.runtime.snapshotFlow {
                state.hasEvaluatedStartupGate && !currentProfileGateLocked && !state.isProfilePickerOpen
            }.first { it }
            state.hasAppliedStartupChannel = true
            state.bringRemotePlaybackToFront()
            moe.huggy.honorebi.ui.display.applyExternalPlaybackSnapshot(state.playbackState, snapshot)
            onExternalHandoffConsumed()
        }
    }

    MainRootRemotePlaybackEffects(
        state = state,
        channelViewModel = channelViewModel,
        homeViewModel = homeViewModel,
        settingsViewModel = settingsViewModel,
        recordViewModel = recordViewModel,
        remoteControlViewModel = remoteControlViewModel,
        launchedFromDeepLink = launchedFromDeepLink,
        deepLinkRequests = deepLinkRequests,
        isProfileGateLocked = profileUiState.isGateLocked,
        onRemotePlaybackOpened = { remote ->
            remotePlaybackActive = remote
            onRemotePlaybackOpened()
        },
        onRemotePlaybackInteraction = { remotePlaybackActive = true },
    )

    // =========================================================================================
    // ★ 追加: アプリのバックグラウンド移行（スリープ）と復帰を検知する機構
    // =========================================================================================
    val appWakeState = rememberAppWakeState(channelViewModel::setAppAwake)

    val nhkExclusionRepository = settingsViewModel.nhkExclusionRepository
    val nhkExclusionState by nhkExclusionRepository.state.collectAsStateWithLifecycle()
    val tifActive by settingsViewModel.tifIntegrationActive.collectAsStateWithLifecycle()
    val timeFormat by settingsViewModel.timeFormat.collectAsStateWithLifecycle()
    val geminiApiKey by settingsViewModel.geminiApiKey.collectAsStateWithLifecycle(initialValue = "")
    val hideAppsTab by settingsViewModel.hideAppsTab.collectAsStateWithLifecycle(initialValue = false)
    val deepTv by settingsViewModel.deepTvFeatureSettings.collectAsStateWithLifecycle()
    val backendType by settingsViewModel.configuredBackend.collectAsStateWithLifecycle(initialValue = null)
    val tif = backendType == "TIF"
    val isJellyfinReady by homeViewModel.isJellyfinReady.collectAsStateWithLifecycle()
    LaunchedEffect(isJellyfinReady, hideAppsTab) {
        state.updateJellyfinTabEnabled(isJellyfinReady, hideAppsTab)
    }

    val tabs = state.getVisibleTabs(hideAppsTab)
    val safeTabIndex = state.currentTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))

    val closeAiConcierge = { restoreFocus: Boolean ->
        navController.closeAiConcierge(
            restoreFocus = restoreFocus,
            hideAppsTab = hideAppsTab,
            onResetAiState = { aiConciergeViewModel?.resetState() },
            onRestoreEpgFocus = epgViewModel::triggerRestore,
            onClearEpgSearch = epgViewModel::clearSearch,
        )
    }

    MainRootAiConciergeEffect(
        enabled = AI_FEATURES_ENABLED,
        state = state,
        tabs = tabs,
        channelViewModel = channelViewModel,
        epgViewModel = epgViewModel,
        homeViewModel = homeViewModel,
        recordViewModel = recordViewModel,
        reserveViewModel = reserveViewModel,
        aiConciergeViewModel = aiConciergeViewModel,
        onCloseAiConcierge = closeAiConcierge,
    )

    val themeName by settingsViewModel.appTheme.collectAsStateWithLifecycle(initialValue = "MONOTONE")
    val currentTheme = remember(themeName) {
        runCatching { AppTheme.valueOf(themeName) }.getOrDefault(AppTheme.MONOTONE)
    }
    val themeSeason = remember(themeName) {
        when (themeName) {
            "SPRING", "SPRING_LIGHT" -> "SPRING"
            "SUMMER", "SUMMER_LIGHT" -> "SUMMER"
            "AUTUMN", "AUTUMN_LIGHT" -> "AUTUMN"
            "WINTER_DARK", "WINTER_LIGHT" -> "WINTER"
            "KOMOREBI", "KOMOREBI_DAY", "KOMOREBI_NIGHT" -> "KOMOREBI"
            "KYLE", "KYLE_DAY", "KYLE_NIGHT" -> "KYLE"
            else -> "DEFAULT"
        }
    }

    val detailFocusRequester = remember { FocusRequester() }

    val groupedChannels by channelViewModel.groupedChannels.collectAsStateWithLifecycle()
    val isChannelLoading by channelViewModel.isLoading.collectAsStateWithLifecycle()
    val isChannelRecovering by channelViewModel.isRecovering.collectAsStateWithLifecycle()
    val isChannelError by channelViewModel.connectionError.collectAsStateWithLifecycle()
    val channelErrorReason by channelViewModel.channelError.collectAsStateWithLifecycle()
    val isSettingsInitialized by settingsViewModel.isSettingsInitialized.collectAsStateWithLifecycle()
    val accountRecoveryState by settingsViewModel.accountRecoveryState.collectAsStateWithLifecycle()
    val upgradeCheckState by settingsViewModel.upgradeCheckState.collectAsStateWithLifecycle()
    val upgradeTourState = remember {
        UpgradeTourHostState(
            steps = UpgradeTourCatalog.tourForVersion(BuildConfig.VERSION_CODE),
            introducedVersionCode = UpgradeTourCatalog.tourIntroducedVersionFor(BuildConfig.VERSION_CODE),
        )
    }
    val spotlightTargets = rememberUpgradeSpotlightTargets()
    val shouldAutoShowUpgradeTour = (upgradeCheckState as? SettingsViewModel.UpgradeCheckState.Ready)?.let { ready ->
        upgradeTourState.shouldAutoShow(
            lastSeenVersionCode = ready.lastSeenVersionCode,
            currentVersionCode = BuildConfig.VERSION_CODE,
            isSettingsInitialized = ready.isSettingsInitialized,
        )
    } == true

    LaunchedEffect(upgradeCheckState) {
        val ready = upgradeCheckState as? SettingsViewModel.UpgradeCheckState.Ready ?: return@LaunchedEffect
        val shouldShow = shouldShowUpgradeLandingTour(
            lastSeenVersionCode = ready.lastSeenVersionCode,
            currentVersionCode = BuildConfig.VERSION_CODE,
            isSettingsInitialized = ready.isSettingsInitialized,
            hasTourForCurrentVersion = upgradeTourState.steps.isNotEmpty(),
            tourIntroducedVersionCode = upgradeTourState.introducedVersionCode ?: BuildConfig.VERSION_CODE,
        )
        if (!shouldShow && ready.lastSeenVersionCode != BuildConfig.VERSION_CODE) {
            settingsViewModel.markVersionUpgradeSeen(BuildConfig.VERSION_CODE)
        }
    }

    var pendingPhysicalNetworkRecovery by remember { mutableStateOf(false) }
    var physicalRecoveryGeneration by remember { mutableIntStateOf(0) }
    val networkConnectionStatus by rememberNetworkConnectionStatus(
        awake = appWakeState.isAwake,
        wakeGeneration = appWakeState.generation,
        onPhysicalNetworkRestored = {
            pendingPhysicalNetworkRecovery = true
            physicalRecoveryGeneration++
        },
    )
    val isNetworkAvailable = networkConnectionStatus.isAvailable
    val watchHistory by homeViewModel.watchHistory.collectAsStateWithLifecycle()
    val recentRecordings by recordViewModel.recentRecordings.collectAsStateWithLifecycle()
    val lastChannels by homeViewModel.lastWatchedChannelFlow.collectAsStateWithLifecycle()
    val reserves by reserveViewModel.reserves.collectAsStateWithLifecycle()

    val screensaverHostState = rememberMainRootScreensaverHostState(
        settingsViewModel = settingsViewModel,
        appWakeState = appWakeState,
        onInternalActivityLaunch = onInternalActivityLaunch,
    )

    var systemPlaybackIsPlaying by remember { mutableStateOf(false) }
    var systemPlaybackCanSeek by remember { mutableStateOf(false) }
    val renderTarget = state.playbackState.session.renderPlaybackTarget
    val localFile = renderTarget is PlaybackTarget.LocalFile
    val isTifLiveTarget = renderTarget is PlaybackTarget.Live &&
        renderTarget.channel.id.startsWith("tif:")
    // PlaybackTarget.JellyfinAudio is audio-only and never enters OS video PiP.
    val isOsPipEligible = state.playbackState.isPlaybackActive &&
        (renderTarget is PlaybackTarget.Live ||
            renderTarget is PlaybackTarget.Recorded ||
            localFile ||
            renderTarget is PlaybackTarget.Smb ||
            renderTarget is PlaybackTarget.Jellyfin) &&
        !state.isSettingsOpen &&
        !screensaverHostState.isVisible
    val osPipAutoEnter = deepTv.backgroundPlaybackMode == BackgroundPlaybackMode.PIP
    val effectivePipIsPlaying = if (isTifLiveTarget) true else systemPlaybackIsPlaying
    val backgroundAudioPlaybackEnabled =
        appWakeState.isInteractive &&
            state.playbackState.isPlaybackActive &&
            (renderTarget is PlaybackTarget.JellyfinAudio ||
                (deepTv.backgroundPlaybackMode == BackgroundPlaybackMode.AUDIO_ONLY &&
                    !isTifLiveTarget &&
                    (renderTarget is PlaybackTarget.Live ||
                        renderTarget is PlaybackTarget.Recorded ||
                        localFile ||
                        renderTarget is PlaybackTarget.Smb ||
                        renderTarget is PlaybackTarget.Jellyfin)))

    val defaultSystemChannel = remember(groupedChannels) {
        val channels = groupedChannels.values.flatten()
        channels.firstOrNull { it.type == "GR" } ?: channels.firstOrNull()
    }
    MainRootOsPipEffects(
        state = state,
        homeViewModel = homeViewModel,
        defaultSystemChannel = defaultSystemChannel,
        isInOsPip = isInOsPip,
        osPipDismissEvents = osPipDismissEvents,
        isOsPipEligible = isOsPipEligible,
        osPipAutoEnter = osPipAutoEnter,
        effectivePipIsPlaying = effectivePipIsPlaying,
        systemPlaybackCanSeek = systemPlaybackCanSeek,
        onOsPipStateChanged = onOsPipStateChanged,
    )

    val updateState by homeViewModel.updateState.collectAsStateWithLifecycle()
    val dismissRemoteUpdate = shouldDismissAutomaticUpdateForRemotePlayback(updateState, remotePlaybackActive)
    LaunchedEffect(updateState, remotePlaybackActive) {
        val available = updateState as? UpdateState.UpdateAvailable
        if (dismissRemoteUpdate && available != null) homeViewModel.dismissAutomaticUpdate(available)
    }
    val visibleUpdateState = if (dismissRemoteUpdate) UpdateState.Idle else updateState
    val isSyncingInitial by remember(recordViewModel) {
        recordViewModel.syncProgress.map { it.isSyncing && it.isInitialBuild }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val hasSyncError by remember(recordViewModel) {
        recordViewModel.syncProgress.map { it.error != null }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val isEpgReady by epgViewModel.isInitialLoadComplete.collectAsStateWithLifecycle()

    val mirakurunIp by settingsViewModel.mirakurunIp.collectAsStateWithLifecycle(initialValue = "")
    val mirakurunPort by settingsViewModel.mirakurunPort.collectAsStateWithLifecycle(initialValue = "")
    val konomiIp by settingsViewModel.konomiIp.collectAsStateWithLifecycle(initialValue = "")
    val konomiPort by settingsViewModel.konomiPort.collectAsStateWithLifecycle(initialValue = "")
    val defaultLiveQuality by settingsViewModel.liveQuality.collectAsStateWithLifecycle(initialValue = "1080p-60fps")
    val defaultVideoQuality by settingsViewModel.videoQuality.collectAsStateWithLifecycle(initialValue = "1080p-60fps")

    val closeSettings = {
        navController.closeSettings(
            currentDataRevision = settingsDataRefreshRevision,
            isChannelError = isChannelError,
            onRefreshAllData = {
                channelViewModel.fetchChannels()
                epgViewModel.preloadAllEpgData()
                homeViewModel.refreshHomeData()
                recordViewModel.fetchRecentRecordings(forceRefresh = false)
                reserveViewModel.fetchReserves()
            },
        )
    }

    val dismissRootOverlays = {
        navController.dismissRootOverlays(onCloseSettings = closeSettings)
    }

    val returnToLauncherHome = {
        navController.returnToLauncherHome(
            hideAppsTab = hideAppsTab,
            onCloseSettings = closeSettings,
            onEnsureEpgLoaded = epgViewModel::ensureInitialDataLoaded,
        )
    }

    val isStartupProfileGatePending =
        isSettingsInitialized && !accountRecoveryState.isPending && !state.hasEvaluatedStartupGate
    val isStartupProfileGateBlocking =
        profileUiState.isGateLocked ||
            (state.isProfilePickerOpen && state.profilePickerMode == ProfilePickerMode.STARTUP_GATE)
    val isAnyProfileOverlayOpen =
        state.isProfilePickerOpen || activeProfileModal != null || profileUiState.isGateLocked || isStartupProfileGatePending
    LaunchedEffect(isAnyProfileOverlayOpen) {
        if (isAnyProfileOverlayOpen) {
            remoteKeyController.channelNumberBuffer = ""
            remoteKeyController.clearNotFound()
        }
    }
    val isSystemReady = isMainSystemReady(
        state = state,
        isSettingsInitialized = isSettingsInitialized,
        startupChannelSetting = state.startupSettings?.startupChannel,
        tifBackend = tif,
        isChannelLoading = isChannelLoading,
        hasAnyChannels = groupedChannels.isNotEmpty(),
        isProfileGateLocked = profileUiState.isGateLocked,
    )
    val startupRenderPlan = startupRenderPlan(
        isSystemReady = isSystemReady || localFile,
        isSettingsInitialized = isSettingsInitialized || localFile,
        hasConnectionError = state.showConnectionErrorDialog && !localFile,
        isSyncingInitial = isSyncingInitial && !tif && !localFile,
        isPlaybackActive = state.playbackState.isPlaybackActive,
        isStartupProfileGatePending = isStartupProfileGatePending,
        isStartupProfileGateBlocking = isStartupProfileGateBlocking,
    )
    ReportDrawnWhen {
        startupRenderPlan.showMainContent ||
            isStartupProfileGateBlocking ||
            state.showConnectionErrorDialog ||
            !isSettingsInitialized && state.isSplashFinished
    }

    LaunchedEffect(profileViewModel) {
        profileViewModel.profileSwitchEvents.collect { event ->
            if (event.fromProfileId != event.toProfileId) {
                state.playbackState.resetPlayback()
                state.clearRootOverlays()
                val updatedStartup = settingsViewModel.loadStartupSettings()
                state.startupSettings = updatedStartup
                val visibleTabs = state.getVisibleTabs(updatedStartup.hideAppsTab)
                val targetIdx = visibleTabs.indexOf(event.startupTab)
                state.currentTabIndex = if (targetIdx >= 0) targetIdx else 0
                if (pendingOpenProfileSettingsAfterSwitch) {
                    pendingOpenProfileSettingsAfterSwitch = false
                    state.openSettings(SettingsDestination.Category(SettingsCategory.PROFILE))
                } else if (state.isSettingsOpen) {
                    state.closeSettings()
                }
            } else if (event.konomiServerChanged && state.playbackState.isPlaybackActive) {
                state.playbackState.resetPlayback()
            }
            if (event.konomiServerChanged) {
                channelViewModel.fetchChannels()
                epgViewModel.preloadAllEpgData()
                recordViewModel.fetchRecentRecordings(forceRefresh = true)
                reserveViewModel.fetchReserves()
            }
        }
    }

    MainRootStartupEffects(
        state = state,
        navController = navController,
        upgradeTourState = upgradeTourState,
        appWakeState = appWakeState,
        channelViewModel = channelViewModel,
        epgViewModel = epgViewModel,
        homeViewModel = homeViewModel,
        settingsViewModel = settingsViewModel,
        recordViewModel = recordViewModel,
        reserveViewModel = reserveViewModel,
        profileViewModel = profileViewModel,
        backendType = backendType,
        tifActive = tifActive,
        groupedChannels = groupedChannels,
        isChannelLoading = isChannelLoading,
        isChannelError = isChannelError,
        isSettingsInitialized = isSettingsInitialized,
        isAccountRecoveryPending = accountRecoveryState.isPending,
        isProfileGateLocked = profileUiState.isGateLocked,
        isEpgReady = isEpgReady,
        isNetworkAvailable = isNetworkAvailable,
        physicalRecoveryPending = pendingPhysicalNetworkRecovery,
        physicalRecoveryGeneration = physicalRecoveryGeneration,
        onPhysicalRecoveryConsumed = { pendingPhysicalNetworkRecovery = false },
        hideAppsTab = hideAppsTab,
        shouldAutoShowUpgradeTour = shouldAutoShowUpgradeTour,
        homeIntentVersion = homeIntentVersion,
        settingsIntentVersion = settingsIntentVersion,
        settingsDataRefreshRevision = settingsDataRefreshRevision,
        startupUpdateGateReady = startupRenderPlan.showMainContent ||
            state.showConnectionErrorDialog ||
            !isSettingsInitialized,
        onReturnToLauncherHome = returnToLauncherHome,
    )

    BackHandler(enabled = true) {
        navController.handleBackPress(
            onCloseAiConcierge = closeAiConcierge,
            onCloseSettings = closeSettings,
            onResetRecordSearch = { recordViewModel.searchRecordings("") },
        )
    }

    val lateNightWatchMode by settingsViewModel.lateNightWatchMode.collectAsStateWithLifecycle()
    val spoilerBlurEnabled by settingsViewModel.spoilerBlurEnabled.collectAsStateWithLifecycle()
    val jikkyoFestivalAlert by settingsViewModel.jikkyoFestivalAlert.collectAsStateWithLifecycle()
    val cmPanicZapEnabled by settingsViewModel.cmPanicZapEnabled.collectAsStateWithLifecycle()
    val randomGachaEnabled by settingsViewModel.randomGachaEnabled.collectAsStateWithLifecycle()

    JikkyoFestivalAlertEffect(
        enabled = jikkyoFestivalAlert == "ON" &&
            !state.isSettingsOpen &&
            !isStartupProfileGatePending &&
            !isStartupProfileGateBlocking,
        channelViewModel = channelViewModel,
        currentChannelId = state.playbackState.livePlayback?.channel?.id,
        onAlert = state::showToast,
    )

    CompositionLocalProvider(
        LocalLateNightWatchEnabled provides (lateNightWatchMode == "ON"),
        LocalSpoilerBlurEnabled provides (spoilerBlurEnabled == "ON"),
        LocalRandomGachaEnabled provides (randomGachaEnabled == "ON"),
    ) {
        KomorebiTheme(theme = currentTheme) {
            var showExitDialog by remember { mutableStateOf(false) }
            val hostModals = RootHostModalState(
                hasSyncError = hasSyncError,
                isUpdateDialogVisible = visibleUpdateState is UpdateState.UpdateAvailable,
                isScreensaverVisible = screensaverHostState.isVisible,
                isExitDialogVisible = showExitDialog,
            )
            val isUpgradeTourActive = upgradeTourState.isActive(
                showMainContent = startupRenderPlan.showMainContent,
                isPlaybackActive = state.playbackState.isPlaybackActive,
                isSettingsOpen = state.isSettingsOpen,
                hasBlockingOverlay = state.hasUpgradeTourBlockingOverlay(
                    isSettingsInitialized = isSettingsInitialized,
                    hostModals = hostModals,
                    isProfileGateLocked = profileUiState.isGateLocked,
                ),
                shouldAutoShow = shouldAutoShowUpgradeTour,
            )
            val showToast: (String) -> Unit = remember(state) { state::showToast }
            val tunableChannels = remember(groupedChannels, nhkExclusionState) {
                groupedChannels.values.flatten().filterNot(nhkExclusionRepository::isExcluded)
            }
            val liveChannel = state.playbackState.livePlayback?.channel
            val currentLiveType = liveChannel?.type
            val remoteKeyContext = remoteKeyController.buildRemoteKeyContext(
                isInOsPip = isInOsPip,
                showMainContent = startupRenderPlan.showMainContent,
                isUpgradeTourActive = isUpgradeTourActive,
                hostModals = hostModals,
                isProfileGateLocked = isAnyProfileOverlayOpen,
            )
            val osdState = remember(
                remoteKeyController.channelNumberBuffer,
                remoteKeyController.channelNumberNotFound,
                tunableChannels,
                currentLiveType,
            ) {
                remoteKeyController.buildOsdState(tunableChannels, currentLiveType)
            }

            MainRootRemoteKeyEffects(
                controller = remoteKeyController,
                liveChannel = liveChannel,
                isInOsPip = isInOsPip,
                tunableChannels = tunableChannels,
                currentLiveType = currentLiveType,
                onSaveLastChannel = homeViewModel::saveLastChannel,
            )

            val resolveRemoteContentType: () -> String = {
                when {
                    state.playbackState.livePlayback != null -> {
                        val live = state.playbackState.livePlayback!!.channel
                        if (live.id.startsWith("tif:") &&
                            !com.beeregg2001.komorebi.ui.live.usesLiveOsd(live.id, live.type)
                        ) "Input" else "Live"
                    }
                    state.playbackState.recordedPlayback != null -> "Recorded"
                    state.playbackState.session.renderPlaybackTarget is PlaybackTarget.LocalFile -> "LocalFile"
                    state.playbackState.session.renderPlaybackTarget is PlaybackTarget.Smb -> "Smb"
                    state.playbackState.session.renderPlaybackTarget is PlaybackTarget.Jellyfin -> "Jellyfin"
                    state.playbackState.session.renderPlaybackTarget is PlaybackTarget.JellyfinAudio -> "JellyfinAudio"
                    else -> "Idle"
                }
            }
            var audioTogglePlayPause by remember { mutableStateOf<(() -> Unit)?>(null) }
            var audioPrevious by remember { mutableStateOf<(() -> Unit)?>(null) }
            var audioNext by remember { mutableStateOf<(() -> Unit)?>(null) }
            var systemTogglePlayPause by remember { mutableStateOf<(() -> Unit)?>(null) }
            var systemPrevious by remember { mutableStateOf<(() -> Unit)?>(null) }
            var systemNext by remember { mutableStateOf<(() -> Unit)?>(null) }
            var systemStop by remember { mutableStateOf<(() -> Unit)?>(null) }
            LaunchedEffect(renderTarget is PlaybackTarget.JellyfinAudio) {
                if (renderTarget !is PlaybackTarget.JellyfinAudio) {
                    audioTogglePlayPause = null
                    audioPrevious = null
                    audioNext = null
                }
            }
            LaunchedEffect(remoteControlViewModel.sleepTimerManager) {
                remoteControlViewModel.sleepTimerManager.expiredEvents.collect {
                    if (state.playbackState.isPlaybackActive) {
                        state.playbackState.resetPlayback()
                        showToast(context.getString(R.string.player_sleep_timer_expired_toast))
                    }
                }
            }
            CompositionLocalProvider(
                LocalUpgradeSpotlightTargets provides spotlightTargets,
                LocalUpgradeTourActive provides isUpgradeTourActive,
                LocalShowToast provides showToast,
                com.beeregg2001.komorebi.media.LocalSleepTimerManager provides remoteControlViewModel.sleepTimerManager,
            ) {
                val remoteVolumeControlMode by settingsViewModel.remoteVolumeControlMode.collectAsStateWithLifecycle()
                RootSystemMediaSessionHost(
                    playbackSessionEpoch = state.playbackState.session.playbackSessionEpoch,
                    remoteContentType = resolveRemoteContentType(),
                    remoteSeriesId = state.playbackState.recordedPlayback?.program?.seriesId,
                    displayChannelId = state.playbackState.livePlayback?.channel?.displayChannelId,
                    recordedProgramId = state.playbackState.recordedPlayback?.program?.id,
                    isPlaybackSwitching = state.playbackState.session.playbackPhase is PlaybackPhase.Switching,
                    remoteControlClient = remoteControlViewModel.client,
                    jellyfinRemoteControlClient = remoteControlViewModel.jellyfinClient,
                    sleepTimerManager = remoteControlViewModel.sleepTimerManager,
                    remoteVolumeControlMode = remoteVolumeControlMode,
                    backgroundAudioPlaybackEnabled = backgroundAudioPlaybackEnabled,
                    isDeviceInteractive = appWakeState.isInteractive,
                    isDeviceInteractiveFlow = appWakeState.isInteractiveFlow,
                    isBackgroundAudioPlaybackEnabledNow = {
                        val currentRenderTarget = state.playbackState.session.renderPlaybackTarget
                        val currentIsTifLive = currentRenderTarget is PlaybackTarget.Live &&
                            currentRenderTarget.channel.id.startsWith("tif:")
                        appWakeState.isInteractiveFlow.value &&
                            state.playbackState.isPlaybackActive &&
                            (currentRenderTarget is PlaybackTarget.JellyfinAudio ||
                                (settingsViewModel.deepTvFeatureSettings.value.backgroundPlaybackMode == BackgroundPlaybackMode.AUDIO_ONLY &&
                                    !currentIsTifLive &&
                                    (currentRenderTarget is PlaybackTarget.Live ||
                                        currentRenderTarget is PlaybackTarget.Recorded ||
                                        currentRenderTarget is PlaybackTarget.Smb ||
                                        currentRenderTarget is PlaybackTarget.LocalFile ||
                                        currentRenderTarget is PlaybackTarget.Jellyfin)))
                    },
                    currentPlaybackEpochNow = { state.playbackState.session.playbackSessionEpoch },
                    currentContentTypeNow = resolveRemoteContentType,
                    currentSeriesIdNow = { state.playbackState.recordedPlayback?.program?.seriesId },
                    isPlaybackSwitchingNow = { state.playbackState.session.playbackPhase is PlaybackPhase.Switching },
                    onSystemPlaybackSnapshotChanged = { isPlaying, canSeek ->
                        systemPlaybackIsPlaying = isPlaying
                        systemPlaybackCanSeek = canSeek
                    },
                    onRegisterTransportActions = { togglePlayPause, seekRelativeMs, stop ->
                        onRegisterPipTransportActions(togglePlayPause, seekRelativeMs)
                        systemTogglePlayPause = togglePlayPause
                        systemStop = stop
                    },
                    onRegisterAudioTransportActions = { togglePlayPause, previous, next, stop ->
                        systemTogglePlayPause = togglePlayPause
                        systemPrevious = previous
                        systemNext = next
                        systemStop = stop
                    },
                    onRegisterPositionReader = { positionReaderRef.set(it) },
                ) {
                    val colors = KomorebiTheme.colors
                    val backPressedDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
                    val inputHost = LocalRemoteInputHost.current

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            // ★ 修正: onPreviewKeyEvent（トップダウン）に戻し、グローバルショートカットの確実性を復活
                            .remoteConfirmBoundary(inputHost)
                            .onPreviewKeyEvent { event ->
                                val handled = remoteKeyController.handlePreviewKeyEvent(
                                    nativeEvent = event.nativeKeyEvent,
                                    cmPanicZapEnabled = cmPanicZapEnabled == "ON",
                                    tunableChannels = tunableChannels,
                                    onSaveLastChannel = homeViewModel::saveLastChannel,
                                )
                                if (handled) {
                                    inputHost?.dispatcher?.onConfirmCancel(event.nativeKeyEvent) {
                                        remoteKeyController.isLongPressHandled = false
                                        remoteKeyController.consumedOsdActionKeyCode = null
                                    }
                                }
                                handled
                            }
                            .onKeyEvent { event ->
                                val handledByRemote = remoteKeyController.handleKeyEvent(
                                    nativeEvent = event.nativeKeyEvent,
                                    remoteShortcutKeysEnabled = deepTv.remoteShortcutKeysEnabled,
                                    remoteNumberTuningEnabled = deepTv.remoteNumberTuningEnabled,
                                    remoteKeyContext = remoteKeyContext,
                                    tabs = tabs,
                                    tifActive = tifActive,
                                    lastChannels = lastChannels,
                                    tunableChannels = tunableChannels,
                                    defaultSystemChannel = defaultSystemChannel,
                                    isChannelExcluded = nhkExclusionRepository::isExcluded,
                                    onDismissRootOverlays = dismissRootOverlays,
                                    onEnsureEpgLoaded = epgViewModel::ensureInitialDataLoaded,
                                    onSaveLastChannel = homeViewModel::saveLastChannel,
                                )
                                if (handledByRemote) return@onKeyEvent true
                                val native = event.nativeKeyEvent
                                if ((event.key == Key.Escape || native.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) &&
                                    native.action == android.view.KeyEvent.ACTION_DOWN &&
                                    native.repeatCount == 0
                                ) {
                                    backPressedDispatcher?.onBackPressed()
                                    return@onKeyEvent true
                                }
                                false
                            }
                            .background(colors.background)
                    ) {
                        if (!state.playbackState.isPlaybackActive) {
                            SeasonalBackgroundOverlay(
                                theme = KomorebiTheme.theme,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (startupRenderPlan.showSeasonalDecor) {
                            SeasonalDecor(
                                season = themeSeason,
                                isDark = colors.isDark,
                                modifier = Modifier.align(Alignment.BottomEnd),
                            )
                        }

                        if (startupRenderPlan.showMainContent) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .focusProperties {
                                        canFocus = !isAnyProfileOverlayOpen
                                        onEnter = {
                                            if (isAnyProfileOverlayOpen) cancelFocusChange()
                                        }
                                    },
                            ) {
                                MainRootBackground(
                                    state = state,
                                    channelViewModel = channelViewModel,
                                    homeViewModel = homeViewModel,
                                    epgViewModel = epgViewModel,
                                    recordViewModel = recordViewModel,
                                    reserveViewModel = reserveViewModel,
                                    settingsViewModel = settingsViewModel,
                                    groupedChannels = groupedChannels,
                                    watchHistory = watchHistory,
                                    lastChannels = lastChannels,
                                    recentRecordings = recentRecordings,
                                    reserves = reserves,
                                    mirakurunIp = mirakurunIp,
                                    mirakurunPort = mirakurunPort,
                                    konomiIp = konomiIp,
                                    konomiPort = konomiPort,
                                    timeFormat = timeFormat,
                                    networkConnectionStatus = networkConnectionStatus,
                                    safeTabIndex = safeTabIndex,
                                    isSyncingInitial = isSyncingInitial,
                                    hasBackendFailure = isChannelError,
                                    backendFailureReason = channelErrorReason,
                                    isBackendRecoveryInProgress = isNetworkAvailable &&
                                        (isChannelRecovering || state.isConnectionRetryPending),
                                    onExitApp = { showExitDialog = true },
                                    onTriggerScreensaver = screensaverHostState.trigger,
                                    onInternalActivityLaunch = onInternalActivityLaunch,
                                    notificationCenterViewModel = notificationCenterViewModel,
                                    hasPendingHomeIntent = { latestHomeIntentVersion() != navController.handledHomeIntentVersion },
                                    systemPlaybackIsPlaying = systemPlaybackIsPlaying,
                                    isProfileGateLocked = profileUiState.isGateLocked,
                                    activeProfileId = profileUiState.activeProfile.id,
                                    activeProfile = if (profileUiState.profiles.size > 1 || profileUiState.activeProfile.isGuest) {
                                        profileUiState.activeProfile
                                    } else {
                                        null
                                    },
                                    activeProfileAvatarFile = if (profileUiState.profiles.size > 1 && !profileUiState.activeProfile.isGuest) {
                                        profileAvatarFiles[profileUiState.activeProfile.id]
                                    } else {
                                        null
                                    },
                                    showProfileSwitcher = profileUiState.profiles.size > 1 || profileUiState.activeProfile.isGuest,
                                    onSendInternalMediaAction = { action ->
                                        when (action) {
                                            MediaTransportAction.PLAY_PAUSE ->
                                                (audioTogglePlayPause ?: systemTogglePlayPause)?.invoke()
                                            MediaTransportAction.PLAY ->
                                                if (!systemPlaybackIsPlaying) (audioTogglePlayPause ?: systemTogglePlayPause)?.invoke()
                                            MediaTransportAction.PAUSE ->
                                                if (systemPlaybackIsPlaying) (audioTogglePlayPause ?: systemTogglePlayPause)?.invoke()
                                            MediaTransportAction.SKIP_TO_PREVIOUS ->
                                                (audioPrevious ?: systemPrevious)?.invoke()
                                            MediaTransportAction.SKIP_TO_NEXT ->
                                                (audioNext ?: systemNext)?.invoke()
                                            MediaTransportAction.STOP -> {
                                                state.playbackState.leavePlayback(returningFromPlayer = false)
                                                systemStop?.invoke()
                                            }
                                        }
                                    },
                                )

                                if (state.playbackState.isPlaybackActive) {
                                    MainRootPlaybackHost(
                                        state = state,
                                        channelViewModel = channelViewModel,
                                        reserveViewModel = reserveViewModel,
                                        recordViewModel = recordViewModel,
                                        settingsViewModel = settingsViewModel,
                                        jellyfinConnections = remoteControlViewModel.jellyfinClient.connections,
                                        suppressChrome = (screensaverHostState.isVisible && screensaverHostState.usePlayerSaver) || isInOsPip,
                                        isInOsPip = isInOsPip,
                                        data = MainRootPlaybackHostData(
                                            groupedChannels = groupedChannels,
                                            watchHistory = watchHistory,
                                            recentRecordings = recentRecordings,
                                            defaultLiveQuality = defaultLiveQuality,
                                            defaultVideoQuality = defaultVideoQuality,
                                            timeFormat = timeFormat,
                                            isNetworkAvailable = isNetworkAvailable,
                                        ),
                                        onSaveLastChannel = homeViewModel::saveLastChannel,
                                        onPlaybackEnded = {
                                            recordViewModel.fetchRecentRecordings(forceRefresh = true)
                                            channelViewModel.fetchChannels()
                                        },
                                        onLaunchSystemSettings = {
                                            onInternalActivityLaunch()
                                            homeViewModel.launchSystemSettings()
                                        },
                                        onTriggerScreensaver = screensaverHostState.trigger,
                                        onRegisterAudioTransportActions = { togglePlayPause, previous, next ->
                                            audioTogglePlayPause = togglePlayPause
                                            audioPrevious = previous
                                            audioNext = next
                                        },
                                    )
                                }
                            }
                        }

                        // Strictly mutually exclusive with MainRootBackground. An exit animation here
                        // would still animate the spinner while the complete Home tree is first composed.
                        if (startupRenderPlan.showLoading) {
                            if (isSyncingInitial) {
                                val currentSync by recordViewModel.syncProgress.collectAsStateWithLifecycle()
                                val pRatio =
                                    if (currentSync.total > 0) currentSync.current.toFloat() / currentSync.total.toFloat() else 0f
                                LoadingScreen(message = currentSync.progressText, progressRatio = pRatio)
                            } else {
                                LoadingScreen()
                            }
                        }

                        if (state.showConnectionErrorDialog && !localFile &&
                            isSettingsInitialized &&
                            !state.isSettingsOpen &&
                            !isStartupProfileGatePending &&
                            !isStartupProfileGateBlocking
                        ) {
                            val localRecordedCount by recordViewModel.localRecordedCount.collectAsStateWithLifecycle()
                            val offlineStore = remember(context) {
                                dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, OfflineTvEntryPoint::class.java).offlineDownloads().store
                            }
                            val offlineItems by offlineStore.items.collectAsStateWithLifecycle()
                            val offlineExclusion by settingsViewModel.nhkExclusionState.collectAsStateWithLifecycle()
                            val hasOfflineCache = remember(
                                groupedChannels,
                                watchHistory,
                                recentRecordings,
                                lastChannels,
                                localRecordedCount,
                                offlineItems,
                                offlineExclusion,
                                profileUiState.activeProfile.id,
                            ) {
                                groupedChannels.isNotEmpty() ||
                                    watchHistory.isNotEmpty() ||
                                    recentRecordings.isNotEmpty() ||
                                    lastChannels.isNotEmpty() ||
                                    localRecordedCount > 0 || offlineExclusion.isLoaded && offlineItems.any { item ->
                                        item.profile == profileUiState.activeProfile.id &&
                                            item.state == moe.huggy.honorebi.data.offline.OfflineDownloadState.COMPLETED &&
                                            offlineProgram(item)?.let { !settingsViewModel.nhkExclusionRepository.isExcluded(it) } == true &&
                                            moe.huggy.honorebi.data.offline.OfflineGenerationStore(context).directory(item.generation).resolve("playlist.m3u8").isFile
                                    }
                            }

                            OfflineGuideScreen(
                                hasOfflineCache = hasOfflineCache,
                                isDeviceOffline = !isNetworkAvailable,
                                onContinueOffline = {
                                    state.isConnectionRetryPending = false
                                    state.showConnectionErrorDialog = false
                                    state.isOfflineMode = true
                                    state.isDataReady = true
                                    state.isSplashFinished = true
                                    state.isUiReady = true
                                    state.hasAppliedStartupChannel = true
                                },
                                onOpenSettings = {
                                    state.isConnectionRetryPending = false
                                    state.showConnectionErrorDialog = false
                                    state.openSettings(SettingsDestination.Category(SettingsCategory.CONNECTION))
                                },
                                modifier = Modifier.zIndex(6f),
                                reason = if (!isNetworkAvailable) {
                                    context.getString(R.string.components_device_offline_reason)
                                } else {
                                    channelErrorReason
                                },
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .focusProperties {
                                    canFocus = !isAnyProfileOverlayOpen
                                    onEnter = {
                                        if (isAnyProfileOverlayOpen) cancelFocusChange()
                                    }
                                },
                        ) {
                        MainRootDialogs(
                            state = state,
                            channelViewModel = channelViewModel,
                            epgViewModel = epgViewModel,
                            homeViewModel = homeViewModel,
                            recordViewModel = recordViewModel,
                            reserveViewModel = reserveViewModel,
                            aiConciergeViewModel = aiConciergeViewModel,
                            groupedChannels = groupedChannels,
                            reserves = reserves,
                            updateState = visibleUpdateState,
                            timeFormat = timeFormat,
                            isSettingsInitialized = isSettingsInitialized,
                            isProfileGateLocked = isAnyProfileOverlayOpen,
                            hasSyncError = hasSyncError,
                            detailFocusRequester = detailFocusRequester,
                            apiKey = if (AI_FEATURES_ENABLED) geminiApiKey else "",
                            onExitApp = { showExitDialog = true },
                            onCloseSettings = closeSettings,
                            closeAiConcierge = closeAiConcierge,
                            onGoToSettings = {
                                closeAiConcierge(true)
                                state.openSettings()
                            },
                            onOpenWhatsNew = {
                                upgradeTourState.openManually(
                                    onCloseSettings = closeSettings,
                                    onUnavailable = {
                                        state.showToast(context.getString(R.string.components_no_upgrade_guide))
                                    },
                                )
                            },
                            onOpenProfilePicker = {
                                state.openProfilePicker(ProfilePickerMode.IN_APP_SWITCHER)
                            },
                            onSwitchAndLinkProfile = { targetProfileId ->
                                pendingOpenProfileSettingsAfterSwitch = true
                                profileViewModel.switchProfile(targetProfileId)
                            },
                        )
                        }
                        if (state.isProfilePickerOpen) {
                            var showProfilePickerTvInputs by remember { mutableStateOf(false) }
                            val launcherApps by homeViewModel.launcherApps.collectAsStateWithLifecycle()
                            val inputSourceApp = remember(launcherApps) {
                                launcherApps.firstOrNull { homeViewModel.isPinnedSystemApp(it) }
                            }
                            val supportsTvInput = remember(context) {
                                com.beeregg2001.komorebi.data.repository.tif.TifInput.isSupported(context)
                            }
                            val tifHideEmptyInputs by settingsViewModel.tifHideEmptyInputs.collectAsStateWithLifecycle()
                            val tifShowTunerInputs by settingsViewModel.tifShowTunerInputs.collectAsStateWithLifecycle()
                            val useTifPicker = supportsTvInput && tifActive
                            val hasInputs = com.beeregg2001.komorebi.ui.home.hasVisibleTvInputs(
                                useTifPicker,
                                tifHideEmptyInputs,
                                tifShowTunerInputs,
                            )
                            val showPickerInputSource = com.beeregg2001.komorebi.ui.home.showInputSourceAction(
                                hasInputs,
                                inputSourceApp != null,
                            )
                            ProfilePickerScreen(
                                mode = state.profilePickerMode,
                                profiles = profileUiState.profiles,
                                activeProfileId = profileUiState.activeProfile.id,
                                activeThemeName = themeName,
                                avatarFiles = profileAvatarFiles,
                                isBlockedByChildDialog = activeProfileModal != null || showExitDialog || showProfilePickerTvInputs,
                                allowAddProfile = profileUiState.registry.isAddProfileOnPickerEnabled,
                                onSelectProfile = { target ->
                                    val requiresPin = target.hasPin && (
                                        state.profilePickerMode == ProfilePickerMode.STARTUP_GATE ||
                                            target.id != profileUiState.activeProfile.id
                                        )
                                    if (requiresPin) {
                                        activeProfileModal = MainProfileModal.PinVerify(target = target, forEdit = false)
                                    } else if (state.profilePickerMode == ProfilePickerMode.STARTUP_GATE) {
                                        profileViewModel.unlockProfile(target.id) {
                                            state.closeProfilePicker()
                                        }
                                    } else if (target.id != profileUiState.activeProfile.id) {
                                        profileViewModel.switchProfile(target.id) {
                                            state.closeProfilePicker()
                                        }
                                    } else {
                                        state.closeProfilePicker()
                                    }
                                },
                                onSelectGuest = if (profileUiState.registry.isGuestModeEnabled) {
                                    {
                                        if (profileUiState.activeProfile.isGuest && state.profilePickerMode == ProfilePickerMode.IN_APP_SWITCHER) {
                                            state.closeProfilePicker()
                                        } else {
                                            profileViewModel.enterGuestMode {
                                                state.closeProfilePicker()
                                                state.showToast(context.getString(R.string.profile_guest_entered_toast))
                                            }
                                        }
                                    }
                                } else {
                                    null
                                },
                                onAddProfile = {
                                    activeProfileModal = MainProfileModal.AddProfile
                                },
                                onEditProfile = { target ->
                                    val isAuthenticatedOwner = !profileUiState.isGateLocked &&
                                        profileUiState.canModifyOwnerProtected
                                    val requiresPinToEdit = target.hasPin && (
                                        profileUiState.isGateLocked ||
                                            target.id != profileUiState.activeProfile.id
                                        )
                                    if (requiresPinToEdit && !isAuthenticatedOwner) {
                                        activeProfileModal = MainProfileModal.PinVerify(target = target, forEdit = true)
                                    } else {
                                        activeProfileModal = MainProfileModal.EditProfile(target)
                                    }
                                },
                                onBack = {
                                    if (state.profilePickerMode == ProfilePickerMode.STARTUP_GATE) {
                                        showExitDialog = true
                                    } else {
                                        state.closeProfilePicker()
                                    }
                                },
                                timeFormat = timeFormat,
                                networkConnectionStatus = networkConnectionStatus,
                                hasBackendFailure = isChannelError,
                                isBackendRecoveryInProgress = isNetworkAvailable && (isChannelRecovering || state.isConnectionRetryPending),
                                showInputSource = showPickerInputSource,
                                onLaunchInputSourcePicker = {
                                    if (useTifPicker) {
                                        showProfilePickerTvInputs = true
                                    } else {
                                        inputSourceApp?.let {
                                            onInternalActivityLaunch()
                                            homeViewModel.launchInputSourcePicker(it)
                                        }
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
                                onClockClick = screensaverHostState.trigger,
                                modifier = Modifier.zIndex(80f),
                            )

                            if (showProfilePickerTvInputs) {
                                Box(modifier = Modifier.fillMaxSize().zIndex(92f)) {
                                    com.beeregg2001.komorebi.ui.home.TvInputSourceDialog(
                                        onOpenChannel = { channel ->
                                            showProfilePickerTvInputs = false
                                            if (state.profilePickerMode == ProfilePickerMode.STARTUP_GATE || profileUiState.isGateLocked) {
                                                profileViewModel.enterGuestMode {
                                                    state.closeProfilePicker()
                                                    state.playbackState.enterLive(channel)
                                                }
                                            } else {
                                                state.closeProfilePicker()
                                                state.playbackState.enterLive(channel)
                                            }
                                        },
                                        onSystemPicker = inputSourceApp?.let { app ->
                                            {
                                                showProfilePickerTvInputs = false
                                                onInternalActivityLaunch()
                                                homeViewModel.launchInputSourcePicker(app)
                                            }
                                        },
                                        hideEmptyInputs = tifHideEmptyInputs,
                                        showTunerChannels = tifShowTunerInputs,
                                        onDismiss = { showProfilePickerTvInputs = false },
                                    )
                                }
                            }
                        }
                        when (val modal = activeProfileModal) {
                            null -> Unit
                            is MainProfileModal.PinVerify -> {
                                Box(modifier = Modifier.fillMaxSize().zIndex(90f)) {
                                    ProfilePinDialog(
                                        profile = modal.target,
                                        mode = ProfilePinDialogMode.VERIFY,
                                        avatarFile = profileAvatarFiles[modal.target.id],
                                        cooldownRemainingSec = profileUiState.pinCooldownRemainingSec,
                                        onVerifyCurrentPin = { rawPin ->
                                            profileViewModel.verifyPin(modal.target.id, rawPin)
                                        },
                                        onVerified = {
                                            activeProfileModal = null
                                            if (modal.forEdit) {
                                                activeProfileModal = MainProfileModal.EditProfile(modal.target)
                                            } else if (state.profilePickerMode == ProfilePickerMode.STARTUP_GATE) {
                                                profileViewModel.unlockProfile(modal.target.id) {
                                                    state.closeProfilePicker()
                                                }
                                            } else if (modal.target.id != profileUiState.activeProfile.id) {
                                                profileViewModel.switchProfile(modal.target.id) {
                                                    state.closeProfilePicker()
                                                }
                                            } else {
                                                state.closeProfilePicker()
                                            }
                                        },
                                        onDismiss = { activeProfileModal = null },
                                    )
                                }
                            }
                            MainProfileModal.AddProfile -> {
                                Box(modifier = Modifier.fillMaxSize().zIndex(90f)) {
                                    ProfileEditDialog(
                                        existingProfile = null,
                                        canTransferOwnership = false,
                                        pinCooldownRemainingSec = profileUiState.pinCooldownRemainingSec,
                                        onCreated = { name, avatar, rawPin, switchAndLinkNow ->
                                            activeProfileModal = null
                                            profileViewModel.createProfile(
                                                name = name,
                                                avatar = avatar,
                                                rawPin = rawPin,
                                                onCreated = { created ->
                                                    if (switchAndLinkNow) {
                                                        pendingOpenProfileSettingsAfterSwitch = true
                                                        state.closeProfilePicker()
                                                        if (state.profilePickerMode == ProfilePickerMode.STARTUP_GATE || profileUiState.isGateLocked) {
                                                            profileViewModel.unlockProfile(created.id)
                                                        } else {
                                                            profileViewModel.switchProfile(created.id)
                                                        }
                                                    }
                                                },
                                                onError = { err ->
                                                    state.showToast(err.message ?: context.getString(R.string.components_unknown_error))
                                                },
                                            )
                                        },
                                        onDismiss = { activeProfileModal = null },
                                    )
                                }
                            }
                            is MainProfileModal.EditProfile -> {
                                val latestTarget = profileUiState.profiles.find { it.id == modal.target.id } ?: modal.target
                                Box(modifier = Modifier.fillMaxSize().zIndex(90f)) {
                                    ProfileEditDialog(
                                        existingProfile = latestTarget,
                                        avatarFile = profileAvatarFiles[latestTarget.id],
                                        canTransferOwnership = !profileUiState.isGateLocked &&
                                            profileUiState.activeProfile.isOwner &&
                                            !latestTarget.isOwner,
                                        onVerifyPin = { id, rawPin -> profileViewModel.verifyPin(id, rawPin) },
                                        pinCooldownRemainingSec = profileUiState.pinCooldownRemainingSec,
                                        onUpdated = { id, name, avatar, pinUpdate ->
                                            activeProfileModal = null
                                            profileViewModel.updateProfile(
                                                profileId = id,
                                                name = name,
                                                avatar = avatar,
                                                pinUpdate = pinUpdate,
                                                onError = { err ->
                                                    state.showToast(err.message ?: context.getString(R.string.components_unknown_error))
                                                },
                                            )
                                        },
                                        onDelete = { id ->
                                            if (profileUiState.isGateLocked || !profileUiState.canModifyOwnerProtected) {
                                                activeProfileModal = MainProfileModal.OwnerGuard {
                                                    profileViewModel.deleteProfile(
                                                        profileId = id,
                                                        onError = { err ->
                                                            state.showToast(err.message ?: context.getString(R.string.components_unknown_error))
                                                        },
                                                    )
                                                }
                                            } else {
                                                activeProfileModal = null
                                                profileViewModel.deleteProfile(
                                                    profileId = id,
                                                    onError = { err ->
                                                        state.showToast(err.message ?: context.getString(R.string.components_unknown_error))
                                                    },
                                                )
                                            }
                                        },
                                        onTransferOwnership = { id ->
                                            activeProfileModal = null
                                            profileViewModel.transferOwnership(
                                                profileId = id,
                                                onError = { err ->
                                                    state.showToast(err.message ?: context.getString(R.string.components_unknown_error))
                                                },
                                            )
                                        },
                                        onDismiss = { activeProfileModal = null },
                                    )
                                }
                            }
                            is MainProfileModal.OwnerGuard -> {
                                val owner = profileUiState.ownerProfile
                                if (owner == null) {
                                    activeProfileModal = null
                                } else {
                                    Box(modifier = Modifier.fillMaxSize().zIndex(90f)) {
                                        OwnerGuardDialog(
                                            ownerProfile = owner,
                                            avatarFile = profileAvatarFiles[owner.id],
                                            cooldownRemainingSec = profileUiState.pinCooldownRemainingSec,
                                            onVerifyOwnerPin = { rawPin ->
                                                profileViewModel.verifyOwnerPinForElevation(rawPin)
                                            },
                                            onOwnerPinVerified = {
                                                activeProfileModal = null
                                                modal.onAuthorized()
                                            },
                                            onSwitchToOwner = {
                                                activeProfileModal = null
                                                if (state.profilePickerMode == ProfilePickerMode.STARTUP_GATE) {
                                                    profileViewModel.unlockProfile(owner.id) {
                                                        state.closeProfilePicker()
                                                    }
                                                } else {
                                                    state.closeProfilePicker()
                                                    profileViewModel.switchProfile(owner.id)
                                                }
                                            },
                                            onDismiss = { activeProfileModal = null },
                                        )
                                    }
                                }
                            }
                        }
                        if (isUpgradeTourActive && upgradeTourState.steps.isNotEmpty()) {
                            UpgradeSpotlightOverlay(
                                steps = upgradeTourState.steps,
                                onStepChanged = { idx ->
                                    upgradeTourState.handleStepChanged(idx, state)
                                },
                                onStepAction = { action ->
                                    upgradeTourState.handleStepAction(action, state) {
                                        settingsViewModel.markVersionUpgradeSeen(BuildConfig.VERSION_CODE)
                                    }
                                },
                                onFinish = {
                                    upgradeTourState.finish(state) {
                                        settingsViewModel.markVersionUpgradeSeen(BuildConfig.VERSION_CODE)
                                    }
                                },
                                modifier = Modifier.zIndex(50f),
                            )
                        }
                        if (showExitDialog) {
                            ExitDialog(onConfirm = onExitApp, onDismiss = { showExitDialog = false })
                        }
                        ChannelNumberOsd(
                            state = osdState,
                            isInOsPip = isInOsPip,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 28.dp, end = 36.dp)
                                .zIndex(5f),
                        )
                        MainRootScreensaverDialog(
                            hostState = screensaverHostState,
                            settingsViewModel = settingsViewModel,
                            appWakeState = appWakeState,
                            isInOsPip = isInOsPip,
                        )
                        GlobalToast(
                            message = if (isInOsPip) null else state.toastMessage,
                            modifier = Modifier.zIndex(1100f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonalBackgroundOverlay(
    theme: AppTheme,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var currentTime by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                currentTime = LocalTime.now()
                delay(60_000L)
            }
        }
    }
    val backgroundBrush = getSeasonalBackgroundBrush(theme, currentTime)
    Box(modifier = modifier.background(backgroundBrush))
}

@Composable
private fun JikkyoFestivalAlertEffect(
    enabled: Boolean,
    channelViewModel: ChannelViewModel,
    currentChannelId: String?,
    onAlert: (String) -> Unit,
) {
    if (!enabled) return
    val context = LocalContext.current
    val liveRows by channelViewModel.liveRows.collectAsStateWithLifecycle()
    val alertedAt = remember { mutableMapOf<String, Long>() }
    val currentOnAlert by rememberUpdatedState(onAlert)
    LaunchedEffect(liveRows, currentChannelId) {
        val nowMillis = System.currentTimeMillis()
        val alert = detectJikkyoFestival(
            rows = liveRows,
            currentChannelId = currentChannelId,
            alertedAtMillis = alertedAt,
            nowMillis = nowMillis,
        )
        if (alert != null) {
            alertedAt[alert.cooldownKey] = nowMillis
            currentOnAlert(alert.bannerText(context))
        }
    }
}
