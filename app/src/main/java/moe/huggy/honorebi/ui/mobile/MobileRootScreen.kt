@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.huggy.honorebi.ui.mobile

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Close
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import android.net.Uri
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.beeregg2001.komorebi.data.BackgroundPlaybackMode
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.media.RootSystemMediaSessionHost
import com.beeregg2001.komorebi.media.session.PlaybackPhase
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import com.beeregg2001.komorebi.media.session.PlaybackSwitchReason
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import com.beeregg2001.komorebi.navigation.PlaybackOpenSource
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.catch
import com.beeregg2001.komorebi.ui.main.*
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.beeregg2001.komorebi.common.UrlBuilder
import moe.huggy.honorebi.viewmodel.OfflineDownloadsViewModel
import moe.huggy.honorebi.data.offline.OfflineDownload
import moe.huggy.honorebi.data.offline.OfflineDownloadManager
import moe.huggy.honorebi.data.offline.OfflineGenerationStore
import moe.huggy.honorebi.data.offline.OfflineNetworkPolicy
import moe.huggy.honorebi.media.local.LocalRecording
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import moe.huggy.honorebi.viewmodel.PlaybackOpenResolver
import moe.huggy.honorebi.viewmodel.PlaybackOpenResult
import moe.huggy.honorebi.viewmodel.resolveFile
import moe.huggy.honorebi.ui.display.MobileDisplayHost
import moe.huggy.honorebi.data.honolink.LinkState

@Composable
internal fun MobileRootScreen(
    deepLinkRequests: Flow<PlaybackOpenRequest>,
    openOfflineDownloadsTick: Int = 0,
    shortcutAction: Pair<Int, String>? = null,
    isInOsPip: Boolean,
    dismissPip: Flow<Unit>,
    onPipState: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    onPipActions: (() -> Unit, (Long) -> Unit) -> Unit,
    showTvPrompt: Boolean,
    onTvPromptResult: (Boolean) -> Unit,
    settings: SettingsViewModel = hiltViewModel(),
) {
    val themeName by settings.appTheme.collectAsStateWithLifecycle()
    val theme = remember(themeName) { AppTheme.entries.firstOrNull { it.name == themeName } ?: AppTheme.MONOTONE }
    val recovery by settings.accountRecoveryState.collectAsStateWithLifecycle()
    val startup by settings.upgradeCheckState.collectAsStateWithLifecycle()
    MobileTheme(theme) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val ready = startup as? SettingsViewModel.UpgradeCheckState.Ready
            when {
                ready == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    KeepScreenOnWhileLoading(true)
                    CircularProgressIndicator()
                }
                recovery.isPending -> AlertDialog(
                    onDismissRequest = {},
                    title = { Text(stringResource(R.string.app_name)) },
                    text = { Text(stringResource(R.string.setting_text_fceed0e8bab9)) },
                    confirmButton = {
                        TextButton(onClick = settings::importSavedAccountAndSettings, enabled = !recovery.isApplying) {
                            Text(stringResource(R.string.setting_text_731e4024b02a))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = settings::startFreshFromAccountRecovery, enabled = !recovery.isApplying) {
                            Text(stringResource(R.string.setting_text_123881c91b6b))
                        }
                    },
                )
                else -> MobileDisplayHost(promptBlocked = showTvPrompt || isInOsPip) {
                    MobileProfileGate(hiltViewModel()) { profile ->
                        MobileContent(
                            settings, profile, ready.isSettingsInitialized, deepLinkRequests, openOfflineDownloadsTick,
                            shortcutAction, isInOsPip, dismissPip, onPipState, onPipActions,
                        )
                    }
                }
            }
        }
        if (showTvPrompt && !isInOsPip) {
            AlertDialog(
                onDismissRequest = { onTvPromptResult(false) },
                title = { Text(stringResource(R.string.mobile_tv_mode_prompt)) },
                text = { Text(stringResource(R.string.mobile_tv_mode_description)) },
                confirmButton = {
                    TextButton(onClick = { onTvPromptResult(true) }) {
                        Text(stringResource(R.string.appstrings_button_confirm))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { onTvPromptResult(false) }) {
                        Text(stringResource(R.string.mobile_keep_touch_mode))
                    }
                },
            )
        }
    MobileUpdateHost(settings = settings, isInOsPip = isInOsPip)
    }
}

@Composable
private fun MobileContent(
    settings: SettingsViewModel,
    profile: UserProfile,
    isSettingsInitialized: Boolean,
    deepLinkRequests: Flow<PlaybackOpenRequest>,
    openOfflineDownloadsTick: Int,
    shortcutAction: Pair<Int, String>?,
    isInOsPip: Boolean,
    dismissPip: Flow<Unit>,
    onPipState: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    onPipActions: (() -> Unit, (Long) -> Unit) -> Unit,
    channels: ChannelViewModel = hiltViewModel(),
) {
    val root = rememberMainRootState()
    val playback = root.playbackState
    val context = LocalContext.current
    var musicPages by remember { mutableStateOf<Pair<Long, MusicQueuePages>?>(null) }
    val queueOwner = playback.jellyfinAudioPlayback?.let { playback.session.jellyfinAudioLaunchSerial }
    LaunchedEffect(queueOwner, musicPages) {
        val (owner, pages) = musicPages ?: return@LaunchedEffect
        if (owner == queueOwner) {
            pages.catch { error ->
                root.showToast(error.message ?: context.getString(R.string.jellyfin_music_library_fetch_failed))
            }.collect { tracks ->
                if (playback.jellyfinAudioPlayback != null && playback.session.jellyfinAudioLaunchSerial == owner) {
                    playback.session.enqueueJellyfin(tracks, next = false)
                }
            }
        }
        musicPages = null
    }
    val remoteOpens = remember { MutableSharedFlow<PlaybackOpenRequest>(extraBufferCapacity = 1) }
    var sendTarget by remember { mutableStateOf<PlaybackOpenRequest.Castable?>(null) }
    val receive: (PlaybackOpenRequest) -> Unit = {
        sendTarget = null
        remoteOpens.tryEmit(it)
    }
    val capabilities = settings.mobileCapabilities.collectAsStateWithLifecycle(initialValue = null).value ?: return
    val offline: OfflineDownloadsViewModel = hiltViewModel()
    val tvControl: moe.huggy.honorebi.viewmodel.TvControlViewModel = hiltViewModel()
    var connectedCastId by rememberSaveable { mutableStateOf<String?>(null) }
    var connectedCastDevice by remember { mutableStateOf<moe.huggy.honorebi.data.remote.TvReceiver?>(null) }
    LaunchedEffect(connectedCastId, capabilities.honomi) {
        val id = connectedCastId
        if (id == null || !capabilities.honomi) {
            connectedCastDevice = null
            return@LaunchedEffect
        }
        while (true) {
            runCatching { tvControl.receivers() }
                .onSuccess { list ->
                    val found = list.firstOrNull { it.id == id }
                    if (found != null) connectedCastDevice = found
                }
            kotlinx.coroutines.delay(5000)
        }
    }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var notificationDenied by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val download = pendingNotificationAction
        pendingNotificationAction = null
        download?.invoke()
        if (!granted && download != null) notificationDenied = true
    }
    fun withDownloadNotification(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingNotificationAction = action
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else action()
    }
    val manager = offline.manager
    val downloads by manager.store.items.collectAsStateWithLifecycle()
    val allowMetered by manager.store.allowMeteredFlow.collectAsStateWithLifecycle()
    val offlineError by offline.error.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val policy = remember(context) { OfflineNetworkPolicy(context) }
    val exclusionState by settings.nhkExclusionState.collectAsStateWithLifecycle()
    var downloadProgram by remember { mutableStateOf<RecordedProgram?>(null) }
    var downloadSeries by remember { mutableStateOf<OfflineSeriesDownloadRequest?>(null) }
    var resumeDownload by remember { mutableStateOf<OfflineDownload?>(null) }
    val ip by settings.konomiIp.collectAsStateWithLifecycle()
    val port by settings.konomiPort.collectAsStateWithLifecycle()
    val server = UrlBuilder.formatBaseUrl(ip, port, "https")
    val visibleDownloads = remember(downloads, profile.id, exclusionState) {
        downloads.filter { it.profile == profile.id && exclusionState.isLoaded &&
            !settings.nhkExclusionRepository.isExcluded(offline.program(it.programJson)) }
    }
    val revision by settings.dataRefreshRevision.collectAsStateWithLifecycle()
    val wake = rememberAppWakeState(channels::setAppAwake)
    var physicalRecovery by remember { mutableStateOf(false) }
    var physicalRecoveryGeneration by remember { mutableIntStateOf(0) }
    val network by rememberNetworkConnectionStatus(wake.isAwake, wake.generation) {
        physicalRecovery = true
        physicalRecoveryGeneration += 1
    }
    var completedUpdateWakeGeneration by remember { mutableStateOf<Int?>(null) }
    var sawOfflineForUpdateWakeGeneration by remember { mutableStateOf<Int?>(null) }
    var lastHandledUpdateRecoveryGeneration by remember { mutableIntStateOf(physicalRecoveryGeneration) }
    LaunchedEffect(wake.isAwake, wake.generation, network.isAvailable, physicalRecoveryGeneration) {
        val generation = wake.generation
        if (!network.isAvailable) {
            sawOfflineForUpdateWakeGeneration = generation
            lastHandledUpdateRecoveryGeneration = physicalRecoveryGeneration
            return@LaunchedEffect
        }
        if (!wake.isAwake || completedUpdateWakeGeneration == generation) {
            lastHandledUpdateRecoveryGeneration = physicalRecoveryGeneration
            return@LaunchedEffect
        }
        val isPhysicalRecovery = physicalRecoveryGeneration != lastHandledUpdateRecoveryGeneration
        lastHandledUpdateRecoveryGeneration = physicalRecoveryGeneration
        val isNetworkRecovery = sawOfflineForUpdateWakeGeneration == generation || isPhysicalRecovery
        val succeeded = runAutomaticUpdateCheckWithRetry(
            wakeGeneration = generation,
            isNetworkRecovery = isNetworkRecovery,
            waitForStartupGate = {},
            delayMillis = { delay(it) },
            performCheck = { settings.checkForUpdatesAutomatically() },
        )
        if (succeeded) {
            completedUpdateWakeGeneration = generation
            if (sawOfflineForUpdateWakeGeneration == generation) {
                sawOfflineForUpdateWakeGeneration = null
            }
        }
    }
    var previousTransport by remember { mutableStateOf(network.transport) }
    val reconnect = remember { NetworkReconnectGate() }
    var initialSetupActive by rememberSaveable { mutableStateOf(!isSettingsInitialized) }
    LaunchedEffect(isSettingsInitialized) {
        if (!isSettingsInitialized) initialSetupActive = true
    }
    val showInitialSetup = (!isSettingsInitialized || initialSetupActive) &&
        profile.isOwner && !playback.isPlaybackActive
    val available = capabilities.live && !showInitialSetup
    val home: HomeViewModel? = if (available || playback.isPlaybackActive) hiltViewModel() else null
    LaunchedEffect(available, wake.isAwake, wake.generation, network, physicalRecovery) {
        channels.setNetworkAvailable(network.isAvailable)
        val recheck = reconnect.shouldRecheck(network.isAvailable, available, wake.isAwake, wake.generation)
        if (available && wake.isAwake && network.isAvailable) {
            val switchedTransport = previousTransport != NetworkTransport.DISCONNECTED &&
                previousTransport != network.transport
            previousTransport = network.transport
            when {
                physicalRecovery || switchedTransport -> {
                    physicalRecovery = false
                    moe.huggy.honorebi.data.honolink.HonoLinkRoute.onNetworkChanged()
                    channels.onPhysicalNetworkRestored()
                    if (capabilities.recordings) home?.refreshHomeData()
                }
                recheck -> {
                    channels.refreshAfterRecovery()
                    if (capabilities.recordings) home?.refreshHomeData()
                }
                else -> {
                    channels.resumeInterruptedRefreshes()
                    channels.refreshChannelsIfStale()
                }
            }
        }
    }
    LaunchedEffect(revision) {
        if (revision > 0 && available) {
            channels.refreshChannelsForOpen()
            if (capabilities.recordings) home?.refreshHomeData()
        }
    }
    val grouped by channels.groupedChannels.collectAsStateWithLifecycle()
    val onAir = remember(grouped) {
        grouped.mapValues { (_, stations) -> stations.filterNot { it.id.startsWith("tif:") } }
            .filterValues { it.isNotEmpty() }
    }
    LaunchedEffect(onAir) {
        val allStations = onAir.values.flatten()
        if (allStations.isNotEmpty()) channels.prefetchChannelLogoUrls(allStations)
    }
    val recent by channels.recentRecordings.collectAsStateWithLifecycle()
    val history = home?.watchHistory?.collectAsStateWithLifecycle()?.value.orEmpty()
    val exclusions by settings.nhkExclusionState.collectAsStateWithLifecycle()
    LaunchedEffect(exclusions) {
        excludeCurrentNHKContent(root, settings.nhkExclusionRepository, onSendIdleState = {})
    }
    fun connectCast(receiver: moe.huggy.honorebi.data.remote.TvReceiver) {
        connectedCastId = receiver.id
        connectedCastDevice = receiver
        val handoffRequest: PlaybackOpenRequest.Castable? = sendTarget ?: when (val target = playback.session.renderPlaybackTarget) {
            is PlaybackTarget.Live -> PlaybackOpenRequest.Live(target.channel.displayChannelId, PlaybackOpenSource.Remote)
            is PlaybackTarget.Recorded -> {
                val posSec = playbackResumePositionMs(target.program, history) / 1000.0
                PlaybackOpenRequest.Recording(target.program.id, posSec, PlaybackOpenSource.Remote)
            }
            else -> null
        }
        if (handoffRequest != null) {
            scope.launch {
                runCatching { tvControl.open(receiver, handoffRequest) }
                    .onSuccess {
                        playback.leavePlayback()
                        sendTarget = null
                        root.showToast(context.getString(R.string.mobile_cast_handoff, receiver.name))
                    }
                    .onFailure { err ->
                        root.showToast(com.beeregg2001.komorebi.common.userFacingFailure(err, "REMOTE").message)
                    }
            }
        }
    }
    fun disconnectCast() {
        connectedCastId = null
        connectedCastDevice = null
    }
    val externalDisplayCast = moe.huggy.honorebi.ui.display.LocalExternalDisplayCast.current
    val externalDisplayHandoff = moe.huggy.honorebi.ui.display.LocalExternalDisplayHandoff.current
    val phonePositionReaderRef = remember { java.util.concurrent.atomic.AtomicReference<(() -> Long?)?>(null) }
    DisposableEffect(playback) {
        val unregister = moe.huggy.honorebi.ui.display.ExternalDisplaySession.registerPhonePlayback(
            capture = {
                moe.huggy.honorebi.ui.display.captureExternalPlaybackSnapshot(playback) {
                    phonePositionReaderRef.get()?.invoke()
                }
            },
            leave = { playback.leavePlayback(returningFromPlayer = false) },
        )
        onDispose { unregister() }
    }
    LaunchedEffect(playback.isPlaybackActive, externalDisplayHandoff?.pendingPhoneHandoff) {
        if (playback.isPlaybackActive && externalDisplayHandoff?.pendingPhoneHandoff != null) {
            externalDisplayHandoff.dismissPhoneHandoff()
        }
    }
    fun castToConnected(request: PlaybackOpenRequest.Castable): Boolean {
        if (externalDisplayCast != null) {
            externalDisplayCast.onOpen(request)
            root.showToast(context.getString(R.string.mobile_cast_sent, externalDisplayCast.displayName))
            return true
        }
        val target = connectedCastDevice ?: return false
        scope.launch {
            runCatching { tvControl.open(target, request) }
                .onSuccess {
                    root.showToast(context.getString(R.string.mobile_cast_sent, target.name))
                }
                .onFailure { err ->
                    root.showToast(com.beeregg2001.komorebi.common.userFacingFailure(err, "REMOTE").message)
                }
        }
        return true
    }
    fun playLive(channel: Channel) {
        if (castToConnected(PlaybackOpenRequest.Live(channel.displayChannelId, PlaybackOpenSource.Remote))) return
        val activeLive = playback.session.renderPlaybackTarget as? PlaybackTarget.Live
        if (activeLive?.channel?.id == channel.id) playback.exitMiniPlayer()
        else playback.enterLive(channel)
    }
    fun playRecording(program: RecordedProgram) {
        val position = playbackResumePositionMs(program, history)
        if (castToConnected(PlaybackOpenRequest.Recording(program.id, position / 1000.0, PlaybackOpenSource.Remote))) return
        val activeRecorded = playback.session.renderPlaybackTarget as? PlaybackTarget.Recorded
        if (activeRecorded?.program?.id == program.id) {
            playback.exitMiniPlayer()
            return
        }
        if (!playback.session.beginRecordedSwitch(program, position, PlaybackSwitchReason.QuickSelect)) {
            playback.enterRecorded(program, position)
        } else {
            playback.exitMiniPlayer()
        }
    }
    fun playOffline(item: OfflineDownload) {
        scope.launch {
            settings.nhkExclusionRepository.state.first { it.isLoaded }
            val program = offline.program(item.programJson)
            if (item.profile != profile.id || settings.nhkExclusionRepository.isExcluded(program)) return@launch
            val playlist = OfflineGenerationStore(context).directory(item.generation).resolve("playlist.m3u8")
            if (item.state == moe.huggy.honorebi.data.offline.OfflineDownloadState.COMPLETED) {
                if (playlist.isFile) {
                    val local = LocalRecording(Uri.fromFile(playlist), item.title, isOfflineHls = true, offlineProgram = program)
                    if (externalDisplayCast != null) {
                        externalDisplayCast.onHandoff(
                            moe.huggy.honorebi.ui.display.ExternalPlaybackSnapshot(
                                target = PlaybackTarget.LocalFile(local),
                                positionMs = 0L,
                                title = item.title,
                            ),
                        )
                        root.showToast(context.getString(R.string.mobile_cast_sent, externalDisplayCast.displayName))
                    } else {
                        playback.enterLocalFile(local)
                    }
                } else {
                    offline.showError(context.getString(R.string.local_bs4k_open_error))
                }
            } else {
                // Watch online while downloading/paused in the background.
                playRecording(program)
            }
        }
    }
    val recordings: RecordViewModel? = if (available) hiltViewModel() else null
    val epg: EpgViewModel? = if (available && capabilities.guide) hiltViewModel() else null
    var quickSearchNav by remember { mutableStateOf<Pair<Int, MobileDestination>?>(null) }
    val quickSearchActions = remember(capabilities.recordings, capabilities.guide, recordings, epg) {
        MobileQuickSearchActions(
            searchRecordings = if (capabilities.recordings && recordings != null) ({ query ->
                recordings.searchRecordings(query)
                if (playback.isPlaybackActive && !playback.isMiniPlayerMode) playback.enterMiniPlayer()
                quickSearchNav = ((quickSearchNav?.first ?: 0) + 1) to MobileDestination.RECORDINGS
            }) else null,
            searchGuide = if (capabilities.guide && epg != null) ({ query ->
                epg.executeSearch(query)
                if (playback.isPlaybackActive && !playback.isMiniPlayerMode) playback.enterMiniPlayer()
                quickSearchNav = ((quickSearchNav?.first ?: 0) + 1) to MobileDestination.GUIDE
            }) else null,
        )
    }
    val currentRecordings by rememberUpdatedState(recordings)
    LaunchedEffect(deepLinkRequests, remoteOpens) {
        merge(deepLinkRequests, remoteOpens).collectLatest { request ->
            val token = playback.session.beginPlaybackOpenIntent()
            val result = when (request) {
                is PlaybackOpenRequest.LocalFile -> request.resolveFile(context)
                is PlaybackOpenRequest.Castable -> {
                    val ready = snapshotFlow { currentRecordings }.filterNotNull().first()
                    PlaybackOpenResolver(channels, ready, settings.nhkExclusionRepository).resolve(request)
                }
            }
            if (!playback.session.completePlaybackOpenIntent(token)) return@collectLatest
            when (result) {
                is PlaybackOpenResult.LocalFile -> playback.enterLocalFile(result.recording)
                is PlaybackOpenResult.Live -> if (!result.channel.id.startsWith("tif:")) playLive(result.channel)
                is PlaybackOpenResult.Recording -> {
                    if (!playback.session.beginRecordedSwitch(result.program, result.positionMs, PlaybackSwitchReason.RemoteOpen)) {
                        playback.enterRecorded(result.program, result.positionMs)
                    } else playback.exitMiniPlayer()
                }
                is PlaybackOpenResult.Failed -> root.showToast(
                    playbackOpenFailureToast(context.getString(playbackOpenFailureMessage(request)), result.code)
                )
                PlaybackOpenResult.Excluded -> Unit
            }
        }
    }
    LaunchedEffect(root.toastTick) {
        if (!isInOsPip) root.toastMessage?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    // Keep the player outside the responsive layout: resizing only remeasures its Surface.
    val navigation = rememberSaveableStateHolder()
    var revealCatalogue by remember { mutableStateOf(false) }
    LaunchedEffect(playback.isPlaybackActive, playback.jellyfinAudioPlayback != null) {
        if (!playback.isPlaybackActive || playback.jellyfinAudioPlayback != null) revealCatalogue = false
    }
    LaunchedEffect(openOfflineDownloadsTick) {
        if (openOfflineDownloadsTick > 0 && playback.isPlaybackActive && !playback.isMiniPlayerMode) {
            playback.enterMiniPlayer()
        }
    }
    var handledShortcutTick by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(shortcutAction, capabilities) {
        val (tick, action) = shortcutAction ?: return@LaunchedEffect
        if (tick <= handledShortcutTick) return@LaunchedEffect
        val target = when (action) {
            com.beeregg2001.komorebi.MainActivity.ACTION_OPEN_ON_AIR ->
                MobileDestination.ON_AIR.takeIf { capabilities.extras } ?: MobileDestination.GUIDE.takeIf { capabilities.guide }
            com.beeregg2001.komorebi.MainActivity.ACTION_OPEN_RECORDINGS -> MobileDestination.RECORDINGS.takeIf { capabilities.recordings }
            com.beeregg2001.komorebi.MainActivity.ACTION_OPEN_GUIDE -> MobileDestination.GUIDE.takeIf { capabilities.guide }
            else -> null
        } ?: return@LaunchedEffect
        handledShortcutTick = tick
        if (playback.isPlaybackActive && !playback.isMiniPlayerMode) playback.enterMiniPlayer()
        quickSearchNav = ((quickSearchNav?.first ?: 0) + 1) to target
    }
    val linkState by settings.honoLinkState.collectAsStateWithLifecycle()
    CompositionLocalProvider(
        LocalOfflineDownload provides if (capabilities.honomi) ({ program: RecordedProgram -> downloadProgram = program }) else null,
        LocalOfflineSeriesDownload provides if (capabilities.honomi) ({ id: Int, seriesTitle: String, count: Int ->
            downloadSeries = OfflineSeriesDownloadRequest(id, seriesTitle, count)
        }) else null,
        LocalOfflineMeteredSetting provides (allowMetered to manager::setAllowMetered),
        LocalOfflineActiveCount provides visibleDownloads.count { it.state in OfflineDownloadManager.activeStates },
        LocalOfflineItems provides visibleDownloads.filter { it.server == server.trimEnd('/') },
        LocalOfflinePlaybackItems provides visibleDownloads.filter { it.state == moe.huggy.honorebi.data.offline.OfflineDownloadState.COMPLETED },
        LocalPlayOffline provides ::playOffline,
        LocalMobileQuickSearch provides quickSearchActions,
        moe.huggy.honorebi.ui.setting.LocalHonoLinkState provides linkState,
    ) {
    Box(Modifier.fillMaxSize()) {
        if (!isInOsPip && showInitialSetup) {
            KeepScreenOnWhileLoading(linkState is LinkState.Connecting)
            MobileInitialSetupScreen(
                settings = settings,
                profile = profile,
                canFinish = isSettingsInitialized,
                onFinish = { initialSetupActive = false },
            )
        } else if (!isInOsPip && (!playback.isPlaybackActive || playback.isMiniPlayerMode || revealCatalogue)) {
            navigation.SaveableStateProvider("catalogue") {
                MobileScaffold(
                    capabilities, openOfflineTick = openOfflineDownloadsTick,
                    navigateRequest = quickSearchNav,
                    showMusicBar = playback.isMiniPlayerMode && playback.jellyfinAudioPlayback != null,
                    canConnectLibrary = !profile.isGuest,
                    connecting = linkState is LinkState.Connecting,
                    isCastConnected = externalDisplayCast != null || connectedCastDevice != null,
                    castBar = when {
                        externalDisplayCast != null -> { _ ->
                            MobileExternalDisplayCastBar(
                                displayName = externalDisplayCast.displayName,
                                onSwitchToRemote = externalDisplayCast.onSwitchToRemote,
                                onDisconnect = externalDisplayCast.onDisconnect,
                            )
                        }
                        connectedCastDevice != null -> { openDest ->
                            val activeCast = connectedCastDevice!!
                            MobileCastMiniBar(
                                device = activeCast,
                                onOpenRemote = { openDest(MobileDestination.REMOTE) },
                                onTogglePlayPause = {
                                    scope.launch {
                                        runCatching {
                                            tvControl.control(activeCast, if (activeCast.playing) "Pause" else "Play")
                                            tvControl.receivers().firstOrNull { it.id == activeCast.id }?.let { connectedCastDevice = it }
                                        }
                                    }
                                },
                                onDisconnect = ::disconnectCast,
                            )
                        }
                        externalDisplayHandoff?.pendingPhoneHandoff != null -> { _ ->
                            val pending = externalDisplayHandoff.pendingPhoneHandoff
                            MobileExternalHandoffResumeBar(
                                title = pending.snapshot.title,
                                displayName = pending.displayName,
                                onResume = {
                                    externalDisplayHandoff.consumePhoneHandoff()?.let { snapshot ->
                                        moe.huggy.honorebi.ui.display.applyExternalPlaybackSnapshot(playback, snapshot)
                                    }
                                },
                                onDismiss = externalDisplayHandoff.dismissPhoneHandoff,
                            )
                        }
                        else -> null
                    },
                ) { page, select ->
                    val logos by channels.channelLogoUrls.collectAsStateWithLifecycle()
                    val pinnedIds by channels.pinnedChannelIds.collectAsStateWithLifecycle()
                    when {
                        page == MobileDestination.OFFLINE -> MobileOfflineList(
                            downloads = visibleDownloads,
                            logos = logos,
                            onPlay = ::playOffline,
                            onDelete = { manager.delete(it.id) },
                            onDeleteMany = { targets ->
                                targets.forEach { target ->
                                    if (target.state in OfflineDownloadManager.pendingStates) manager.cancel(target.id)
                                    else manager.delete(target.id)
                                }
                            },
                            onCancel = { manager.cancel(it.id) },
                            onPause = { manager.pause(it.id) },
                            onContinue = { if (policy.requiresApproval() && !allowMetered) resumeDownload = it else withDownloadNotification { manager.resume(it.id) } },
                            allowMetered = allowMetered,
                            onAllowMetered = manager::setAllowMetered,
                        )
                        page == MobileDestination.MY_PAGE -> MobileMyPage(
                            capabilities = capabilities,
                            settings = settings,
                            profile = profile,
                            network = network,
                            offlineSavedCount = visibleDownloads.size,
                            select = select,
                        )
                        page == MobileDestination.SETTINGS -> MobileSettings(
                            settings = settings,
                            profile = profile,
                            network = network,
                            onOpenConnections = { select(MobileDestination.CONNECTION_SETTINGS) },
                            onOpenHeaderProfiles = { select(MobileDestination.HEADER_PROFILES) },
                            onOpenHonoLink = { select(MobileDestination.HONOLINK) },
                        )
                        page == MobileDestination.CONNECTION_SETTINGS -> MobileConnectionSettingsScreen(
                            settings = settings,
                            profile = profile,
                            onOpenHeaderProfiles = { select(MobileDestination.HEADER_PROFILES) },
                            onOpenHonoLink = { select(MobileDestination.HONOLINK) },
                        )
                        page == MobileDestination.HEADER_PROFILES -> MobileHeaderProfilesScreen(
                            settings = settings,
                            profile = profile,
                        )
                        page == MobileDestination.HONOLINK -> MobileHonoLinkSettingsScreen(
                            settings = settings,
                            profile = profile,
                            onConfigureServer = { select(MobileDestination.CONNECTION_SETTINGS) },
                        )
                        page == MobileDestination.ABOUT -> MobileAbout(settings)
                        page == MobileDestination.LIBRARY -> MobileLibrary(capabilities, settings, profile, playback) { pages ->
                            musicPages = playback.session.jellyfinAudioLaunchSerial to pages
                        }
                        page == MobileDestination.REMOTE -> MobileRemote(
                            stations = onAir.values.flatten(),
                            openLocal = receive,
                            connectedDeviceId = connectedCastId,
                            onConnectDevice = ::connectCast,
                            onDisconnectDevice = ::disconnectCast,
                        )
                        page == MobileDestination.GUIDE && capabilities.guide -> MobileGuide(
                            onAir.values.flatten(), logos, pinnedIds, capabilities.reservations,
                            ::playLive, ::playRecording,
                        )
                        page == MobileDestination.RESERVATIONS && capabilities.reservations -> MobileReservations(
                            onAir.values.flatten(), logos, capabilities.extras, ::playLive, ::playRecording,
                            home = home,
                        )
                        page == MobileDestination.ON_AIR && capabilities.extras -> MobileOnAirScreen(
                            caps = capabilities,
                            settings = settings,
                            stations = onAir.values.flatten(),
                            logos = logos,
                            onProgram = ::playRecording,
                        )
                        page == MobileDestination.RECORDINGS && capabilities.recordings -> MobileRecordings(
                            capabilities, settings, logos, ::playRecording,
                        )
                        !available -> MobileMessage(R.string.appstrings_setup_required_message, R.string.onair_open_connection_settings) {
                            select(if (profile.isOwner) MobileDestination.CONNECTION_SETTINGS else MobileDestination.SETTINGS)
                        }
                        else -> MobileCatalogue(
                            page = page, channels = channels, grouped = onAir, recent = recent,
                            onLive = ::playLive,
                            onRecording = ::playRecording,
                        )
                    }
                }
            }
        }
        if (playback.isPlaybackActive && home != null) {
            val deepTv by settings.deepTvFeatureSettings.collectAsStateWithLifecycle()
            val backgroundMode = deepTv.backgroundPlaybackMode
            val mediaType = when (playback.session.renderPlaybackTarget) {
                is PlaybackTarget.Live -> "Live"
                is PlaybackTarget.Recorded -> "Recorded"
                is PlaybackTarget.Jellyfin -> "Jellyfin"
                is PlaybackTarget.JellyfinAudio -> "JellyfinAudio"
                is PlaybackTarget.Smb -> "Smb"
                is PlaybackTarget.LocalFile -> "LocalFile"
                PlaybackTarget.None -> "Idle"
            }
            val audio = playback.jellyfinAudioPlayback != null
            val backgroundAudio = audio || backgroundMode == BackgroundPlaybackMode.AUDIO_ONLY
            var playing by remember { mutableStateOf(false) }
            var canSeek by remember { mutableStateOf(false) }
            var isFullScreen by remember { mutableStateOf(false) }
            MainRootOsPipEffects(
                state = root, homeViewModel = home, defaultSystemChannel = null,
                isInOsPip = isInOsPip, osPipDismissEvents = dismissPip,
                isOsPipEligible = !audio && sendTarget == null,
                osPipAutoEnter = !audio && backgroundMode == BackgroundPlaybackMode.PIP && !isFullScreen,
                effectivePipIsPlaying = playing, systemPlaybackCanSeek = canSeek,
                onOsPipStateChanged = onPipState,
            )
            val liveQualityWifi by settings.liveQuality.collectAsStateWithLifecycle()
            val videoQualityWifi by settings.videoQuality.collectAsStateWithLifecycle()
            val liveQualityCellular by settings.liveQualityCellular.collectAsStateWithLifecycle()
            val videoQualityCellular by settings.videoQualityCellular.collectAsStateWithLifecycle()
            val isCellular = network.transport == NetworkTransport.CELLULAR
            val liveQuality = if (isCellular) liveQualityCellular else liveQualityWifi
            val videoQuality = if (isCellular) videoQualityCellular else videoQualityWifi
            val timeFormat by settings.timeFormat.collectAsStateWithLifecycle()
            val remote: RemoteControlViewModel = hiltViewModel()
            RootSystemMediaSessionHost(
                playbackSessionEpoch = playback.session.playbackSessionEpoch,
                remoteContentType = mediaType,
                remoteSeriesId = playback.recordedPlayback?.program?.seriesId,
                displayChannelId = playback.livePlayback?.channel?.displayChannelId,
                recordedProgramId = playback.recordedPlayback?.program?.id,
                isPlaybackSwitching = playback.session.playbackPhase is PlaybackPhase.Switching,
                remoteControlClient = remote.client,
                jellyfinRemoteControlClient = remote.jellyfinClient,
                sleepTimerManager = remote.sleepTimerManager,
                backgroundAudioPlaybackEnabled = backgroundAudio,
                isDeviceInteractive = wake.isInteractive || backgroundAudio,
                isBackgroundAudioPlaybackEnabledNow = {
                    playback.isPlaybackActive && (playback.jellyfinAudioPlayback != null ||
                        settings.deepTvFeatureSettings.value.backgroundPlaybackMode == BackgroundPlaybackMode.AUDIO_ONLY)
                },
                currentPlaybackEpochNow = { playback.session.playbackSessionEpoch },
                currentSeriesIdNow = { playback.recordedPlayback?.program?.seriesId },
                isPlaybackSwitchingNow = { playback.session.playbackPhase is PlaybackPhase.Switching },
                onSystemPlaybackSnapshotChanged = { active, seekable -> playing = active; canSeek = seekable },
                onRegisterTransportActions = { toggle, seek, _ -> onPipActions(toggle, seek) },
                onRegisterPositionReader = { phonePositionReaderRef.set(it) },
                isDeviceInteractiveFlow = if (backgroundAudio) null else wake.isInteractiveFlow,
            ) {
                val cast: ((Long) -> Unit)? = if (capabilities.honomi && (playback.livePlayback != null || playback.recordedPlayback != null)) {
                    { position ->
                        sendTarget = when (val target = playback.session.renderPlaybackTarget) {
                            is PlaybackTarget.Live -> PlaybackOpenRequest.Live(target.channel.displayChannelId, PlaybackOpenSource.Remote)
                            is PlaybackTarget.Recorded -> PlaybackOpenRequest.Recording(target.program.id, position / 1000.0, PlaybackOpenSource.Remote)
                            else -> null
                        }
                    }
                } else null
                val player: @Composable () -> Unit = {
                    KomorebiTheme(KomorebiTheme.theme) {
                        MainRootPlaybackHost(
                            state = root,
                            isInOsPip = isInOsPip,
                            suppressChrome = true,
                            data = MainRootPlaybackHostData(onAir, history, recent, liveQuality, videoQuality, timeFormat, network.isAvailable),
                            channelViewModel = channels,
                            reserveViewModel = hiltViewModel(),
                            recordViewModel = hiltViewModel(),
                            settingsViewModel = settings,
                            onSaveLastChannel = home::saveLastChannel,
                            onPlaybackEnded = channels::fetchRecentRecordings,
                            jellyfinConnections = remote.jellyfinClient.connections,
                        )
                    }
                }
                if (audio) {
                    MobileMusicLayout(playback, player)
                } else {
                    MobilePlaybackLayout(
                        playback, channels, onAir, timeFormat, capabilities.reservations, isInOsPip,
                        onRecording = ::playRecording,
                        cast = cast,
                        onRevealCatalogue = { revealCatalogue = it },
                        onFullScreenChanged = { isFullScreen = it },
                        player = player,
                    )
                }
            }
        }
    }
    if (!isInOsPip) sendTarget?.let { request ->
        Dialog(
            onDismissRequest = { sendTarget = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                Modifier.fillMaxSize().padding(16.dp),
                contentAlignment = Alignment.TopEnd,
            ) {
                Surface(
                    modifier = Modifier.widthIn(min = 260.dp, max = 340.dp).heightIn(max = 420.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    shadowElevation = 12.dp,
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.Cast, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                stringResource(R.string.mobile_remote),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            IconButton(onClick = { sendTarget = null }) {
                                Icon(Icons.Outlined.Close, stringResource(R.string.components_close))
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        MobileRemote(
                            sending = request,
                            stations = onAir.values.flatten(),
                            openLocal = receive,
                            connectedDeviceId = connectedCastId,
                            onConnectDevice = ::connectCast,
                            onDisconnectDevice = ::disconnectCast,
                        )
                    }
                }
            }
        }
    }
    downloadProgram?.let { program ->
        MobileOfflineDownloadDialog(program, policy.requiresApproval(), allowMetered,
            onDismiss = { downloadProgram = null },
            onStart = { quality, approved ->
                withDownloadNotification { offline.start(server, profile.id, program, quality, approved) }
                downloadProgram = null
            })
    }
    downloadSeries?.let { seriesReq ->
        MobileOfflineSeriesDownloadDialog(
            seriesTitle = seriesReq.title,
            episodeCount = seriesReq.programCount,
            isMetered = policy.requiresApproval(),
            allowMetered = allowMetered,
            onDismiss = { downloadSeries = null },
            onStart = { quality, approved ->
                withDownloadNotification { offline.startSeries(server, profile.id, seriesReq.seriesId, quality, approved) }
                downloadSeries = null
            },
        )
    }
    resumeDownload?.let { item ->
        AlertDialog(onDismissRequest = { resumeDownload = null },
            title = { Text(stringResource(R.string.mobile_offline_metered_title)) },
            text = { Text(stringResource(R.string.mobile_offline_metered_message)) },
            confirmButton = { TextButton(onClick = { withDownloadNotification { manager.resume(item.id, true) }; resumeDownload = null }) { Text(stringResource(R.string.mobile_offline_continue)) } },
            dismissButton = { TextButton(onClick = { resumeDownload = null }) { Text(stringResource(android.R.string.cancel)) } })
    }
    offlineError?.let { message ->
        AlertDialog(onDismissRequest = offline::dismissError, title = { Text(stringResource(R.string.mobile_offline_failed)) },
            text = { Text(message) }, confirmButton = { TextButton(onClick = offline::dismissError) { Text(stringResource(android.R.string.ok)) } })
    }
    if (notificationDenied) {
        AlertDialog(onDismissRequest = { notificationDenied = false },
            title = { Text(stringResource(R.string.mobile_offline_notification_title)) },
            text = { Text(stringResource(R.string.mobile_offline_notification_denied)) },
            confirmButton = { TextButton(onClick = {
                notificationDenied = false
                context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }) { Text(stringResource(R.string.appstrings_settings_title)) } },
            dismissButton = { TextButton(onClick = { notificationDenied = false }) { Text(stringResource(android.R.string.cancel)) } })
    }
    MobileUpdateHost(settings = settings, isInOsPip = isInOsPip)
    }
}
