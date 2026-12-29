@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.huggy.honorebi.ui.mobile

import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import com.beeregg2001.komorebi.media.session.PlaybackSwitchReason
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import com.beeregg2001.komorebi.ui.main.*
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import moe.huggy.honorebi.viewmodel.PlaybackOpenResolver
import moe.huggy.honorebi.viewmodel.PlaybackOpenResult
import moe.huggy.honorebi.ui.display.MobileDisplayHost

@Composable
internal fun MobileRootScreen(
    deepLinkRequests: Flow<PlaybackOpenRequest>,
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
                else -> MobileDisplayHost(promptBlocked = showTvPrompt) {
                    MobileProfileGate(hiltViewModel()) { profile ->
                        MobileContent(settings, profile, ready.isSettingsInitialized, deepLinkRequests)
                    }
                }
            }
        }
        if (showTvPrompt) {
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
    configured: Boolean,
    deepLinkRequests: Flow<PlaybackOpenRequest>,
    channels: ChannelViewModel = hiltViewModel(),
) {
    val root = rememberMainRootState()
    val playback = root.playbackState
    val backend by settings.configuredBackend.collectAsStateWithLifecycle(initialValue = null)
    val context = LocalContext.current
    val revision by settings.dataRefreshRevision.collectAsStateWithLifecycle()
    val wake = rememberAppWakeState(channels::setAppAwake)
    val network by rememberNetworkConnectionStatus(wake.isAwake, wake.generation, channels::onPhysicalNetworkRestored)
    if (backend == null) return
    val available = configured && backend != "TIF"
    LaunchedEffect(network.isAvailable) { channels.setNetworkAvailable(network.isAvailable) }
    LaunchedEffect(available, wake.isAwake, network.isAvailable) {
        if (available && wake.isAwake && network.isAvailable) {
            channels.refreshChannelsIfStale()
        }
    }
    LaunchedEffect(revision) {
        if (revision > 0 && available) channels.refreshChannelsForOpen()
    }
    val grouped by channels.groupedChannels.collectAsStateWithLifecycle()
    val onAir = remember(grouped) {
        grouped.mapValues { (_, stations) -> stations.filterNot { it.id.startsWith("tif:") } }
            .filterValues { it.isNotEmpty() }
    }
    val recent by channels.recentRecordings.collectAsStateWithLifecycle()
    val home: HomeViewModel? = if (available) hiltViewModel() else null
    val history = home?.watchHistory?.collectAsStateWithLifecycle()?.value.orEmpty()
    val exclusions by settings.nhkExclusionState.collectAsStateWithLifecycle()
    LaunchedEffect(exclusions) {
        excludeCurrentNHKContent(root, settings.nhkExclusionRepository, onSendIdleState = {})
    }
    if (available) {
        val recordings: RecordViewModel = hiltViewModel()
        LaunchedEffect(deepLinkRequests, recordings) {
            val resolver = PlaybackOpenResolver(channels, recordings, settings.nhkExclusionRepository)
            deepLinkRequests.collectLatest { request ->
                val token = playback.session.beginPlaybackOpenIntent()
                val result = resolver.resolve(request)
                if (!playback.session.completePlaybackOpenIntent(token)) return@collectLatest
                when (result) {
                    is PlaybackOpenResult.Live -> if (!result.channel.id.startsWith("tif:")) playback.enterLive(result.channel)
                    is PlaybackOpenResult.Recording -> {
                        if (!playback.session.beginRecordedSwitch(result.program, result.positionMs, PlaybackSwitchReason.RemoteOpen)) {
                            playback.enterRecorded(result.program, result.positionMs)
                        }
                    }
                    is PlaybackOpenResult.Failed -> root.showToast(
                        playbackOpenFailureToast(context.getString(playbackOpenFailureMessage(request)), result.code)
                    )
                    PlaybackOpenResult.Excluded -> Unit
                }
            }
        }
    }
    LaunchedEffect(root.toastTick) {
        root.toastMessage?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    // Keep the player outside the responsive layout: resizing only remeasures its Surface.
    val navigation = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize()) {
        if (!playback.isPlaybackActive || playback.isMiniPlayerMode) {
            navigation.SaveableStateProvider("catalogue") {
                MobileScaffold(initial = if (available) MobileDestination.LIVE else MobileDestination.SETTINGS) { page, select ->
                    when {
                        page == MobileDestination.SETTINGS -> MobileSettings(settings, profile) { select(MobileDestination.LIVE) }
                        !available -> MobileMessage(R.string.appstrings_setup_required_message, R.string.onair_open_connection_settings) {
                            select(MobileDestination.SETTINGS)
                        }
                        else -> MobileCatalogue(
                            page = page, channels = channels, grouped = onAir, recent = recent,
                            onLive = { playback.enterLive(it) },
                            onRecording = { playback.enterRecorded(it, playbackResumePositionMs(it, history)) },
                        )
                    }
                }
            }
        }
        if (playback.isPlaybackActive && home != null) {
            BackHandler { playback.handleBack() }
            val liveQuality by settings.liveQuality.collectAsStateWithLifecycle()
            val videoQuality by settings.videoQuality.collectAsStateWithLifecycle()
            val timeFormat by settings.timeFormat.collectAsStateWithLifecycle()
            val remote: RemoteControlViewModel = hiltViewModel()
            RootSystemMediaSessionHost(
                playbackSessionEpoch = playback.session.playbackSessionEpoch,
                remoteContentType = if (playback.livePlayback != null) "Live" else "Recorded",
                remoteSeriesId = playback.recordedPlayback?.program?.seriesId,
                isPlaybackSwitching = playback.session.playbackPhase is PlaybackPhase.Switching,
                remoteControlClient = remote.client,
                jellyfinRemoteControlClient = remote.jellyfinClient,
                sleepTimerManager = remote.sleepTimerManager,
                isDeviceInteractive = wake.isInteractive,
                isDeviceInteractiveFlow = wake.isInteractiveFlow,
            ) {
                KomorebiTheme(KomorebiTheme.theme) {
                    MainRootPlaybackHost(
                        state = root,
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
