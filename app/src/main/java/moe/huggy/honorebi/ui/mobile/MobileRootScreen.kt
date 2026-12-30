@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.huggy.honorebi.ui.mobile

import android.widget.Toast
import com.beeregg2001.komorebi.data.BackgroundPlaybackMode
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import com.beeregg2001.komorebi.ui.main.*
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import moe.huggy.honorebi.viewmodel.PlaybackOpenResolver
import moe.huggy.honorebi.viewmodel.PlaybackOpenResult
import moe.huggy.honorebi.viewmodel.resolveFile
import moe.huggy.honorebi.ui.display.MobileDisplayHost

@Composable
internal fun MobileRootScreen(
    deepLinkRequests: Flow<PlaybackOpenRequest>,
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
                            settings, profile, deepLinkRequests,
                            isInOsPip, dismissPip, onPipState, onPipActions,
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
    }
}

@Composable
private fun MobileContent(
    settings: SettingsViewModel,
    profile: UserProfile,
    deepLinkRequests: Flow<PlaybackOpenRequest>,
    isInOsPip: Boolean,
    dismissPip: Flow<Unit>,
    onPipState: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    onPipActions: (() -> Unit, (Long) -> Unit) -> Unit,
    channels: ChannelViewModel = hiltViewModel(),
) {
    val root = rememberMainRootState()
    val playback = root.playbackState
    val remoteOpens = remember { MutableSharedFlow<PlaybackOpenRequest>(extraBufferCapacity = 1) }
    var sendTarget by remember { mutableStateOf<PlaybackOpenRequest.Castable?>(null) }
    val receive: (PlaybackOpenRequest) -> Unit = {
        sendTarget = null
        remoteOpens.tryEmit(it)
    }
    val capabilities = settings.mobileCapabilities.collectAsStateWithLifecycle(initialValue = null).value ?: return
    val context = LocalContext.current
    val revision by settings.dataRefreshRevision.collectAsStateWithLifecycle()
    val wake = rememberAppWakeState(channels::setAppAwake)
    var physicalRecovery by remember { mutableStateOf(false) }
    val network by rememberNetworkConnectionStatus(wake.isAwake, wake.generation) { physicalRecovery = true }
    var previousTransport by remember { mutableStateOf(network.transport) }
    val reconnect = remember { NetworkReconnectGate() }
    val available = capabilities.live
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
    fun playLive(channel: Channel) {
        if (playback.livePlayback?.channel?.id == channel.id) playback.exitMiniPlayer()
        else playback.enterLive(channel)
    }
    fun playRecording(program: RecordedProgram) {
        if (playback.recordedPlayback?.program?.id == program.id) {
            playback.exitMiniPlayer()
            return
        }
        val position = playbackResumePositionMs(program, history)
        if (!playback.session.beginRecordedSwitch(program, position, PlaybackSwitchReason.QuickSelect)) {
            playback.enterRecorded(program, position)
        } else {
            playback.exitMiniPlayer()
        }
    }
    val recordings: RecordViewModel? = if (available) hiltViewModel() else null
    LaunchedEffect(deepLinkRequests, recordings) {
            val resolver = recordings?.let { PlaybackOpenResolver(channels, it, settings.nhkExclusionRepository) }
            merge(deepLinkRequests, remoteOpens).collectLatest { request ->
                if (request is PlaybackOpenRequest.Castable && resolver == null) return@collectLatest
                val token = playback.session.beginPlaybackOpenIntent()
                val result = when (request) {
                    is PlaybackOpenRequest.LocalFile -> request.resolveFile(context)
                    is PlaybackOpenRequest.Castable -> requireNotNull(resolver).resolve(request)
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
    LaunchedEffect(playback.isPlaybackActive) {
        if (!playback.isPlaybackActive) revealCatalogue = false
    }
    Box(Modifier.fillMaxSize()) {
        if (!isInOsPip && (!playback.isPlaybackActive || playback.isMiniPlayerMode || revealCatalogue)) {
            navigation.SaveableStateProvider("catalogue") {
                MobileScaffold(capabilities) { page, select ->
                    val logos by channels.channelLogoUrls.collectAsStateWithLifecycle()
                    val pinnedIds by channels.pinnedChannelIds.collectAsStateWithLifecycle()
                    when {
                        page == MobileDestination.SETTINGS -> MobileSettings(settings, profile, network) { select(MobileDestination.HOME) }
                        page == MobileDestination.LIBRARY -> MobileLibrary(capabilities, settings, profile, playback)
                        page == MobileDestination.REMOTE -> MobileRemote(stations = onAir.values.flatten(), openLocal = receive)
                        page == MobileDestination.GUIDE && capabilities.guide -> MobileGuide(
                            onAir.values.flatten(), logos, pinnedIds, capabilities.reservations,
                            ::playLive, { playback.enterRecorded(it, 0L) },
                        )
                        page == MobileDestination.RESERVATIONS && capabilities.reservations -> MobileReservations(
                            onAir.values.flatten(), logos, capabilities.extras, ::playLive, { playback.enterRecorded(it, 0L) },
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
                            select(MobileDestination.SETTINGS)
                        }
                        page == MobileDestination.HOME && home != null -> MobileHome(
                            home, channels, settings, onAir, history, recent, network.isAvailable, capabilities.recordings,
                            onLive = ::playLive, onRecording = ::playRecording, select = select,
                        )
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
            MainRootOsPipEffects(
                state = root, homeViewModel = home, defaultSystemChannel = null,
                isInOsPip = isInOsPip, osPipDismissEvents = dismissPip,
                isOsPipEligible = !audio && sendTarget == null, osPipAutoEnter = backgroundMode == BackgroundPlaybackMode.PIP,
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
                MobilePlaybackLayout(
                    playback, channels, onAir, timeFormat, capabilities.reservations, isInOsPip,
                    onRecording = ::playRecording,
                    cast = cast,
                    onRevealCatalogue = { revealCatalogue = it },
                ) {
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
            }
        }
    }
    if (!isInOsPip) sendTarget?.let { request ->
        AlertDialog(
            onDismissRequest = { sendTarget = null },
            title = { Text(stringResource(R.string.mobile_remote)) },
            text = { MobileRemote(request, onAir.values.flatten(), receive) },
            confirmButton = { TextButton(onClick = { sendTarget = null }) { Text(stringResource(R.string.components_close)) } },
        )
    }
}
