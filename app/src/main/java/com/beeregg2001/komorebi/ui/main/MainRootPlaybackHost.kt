@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.main

import com.beeregg2001.komorebi.media.session.PlaybackPhase
import com.beeregg2001.komorebi.media.session.PlaybackSwitchReason
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import com.beeregg2001.komorebi.R
import androidx.compose.ui.platform.LocalContext

import com.beeregg2001.komorebi.ui.player.*

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.media.CastRouteDiscovery
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.ui.live.LivePlayerScreen
import com.beeregg2001.komorebi.ui.live.TifLivePlayerScreen
import com.beeregg2001.komorebi.ui.setting.SettingsDestination
import com.beeregg2001.komorebi.ui.video.player.RecordedProgramSelectionReason
import com.beeregg2001.komorebi.ui.video.player.VideoPlayerScreen

/** Inputs already collected by [MainRootScreen] for the root playback surface. */
data class MainRootPlaybackHostData(
    val groupedChannels: Map<String, List<Channel>>,
    val watchHistory: List<KonomiHistoryProgram>,
    val recentRecordings: List<RecordedProgram>,
    val defaultLiveQuality: String,
    val defaultVideoQuality: String,
    val timeFormat: String,
    val isNetworkAvailable: Boolean,
)

/**
 * The root-owned playback surface.
 *
 * It deliberately remains below [RootSystemMediaSessionHost], so changing a
 * keyed recorded player does not release the MediaSession or Cast discovery.
 */
@UnstableApi
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun MainRootPlaybackHost(
    state: MainRootState,
    data: MainRootPlaybackHostData,
    channelViewModel: com.beeregg2001.komorebi.viewmodel.ChannelViewModel,
    reserveViewModel: com.beeregg2001.komorebi.viewmodel.ReserveViewModel,
    recordViewModel: com.beeregg2001.komorebi.viewmodel.RecordViewModel,
    settingsViewModel: com.beeregg2001.komorebi.viewmodel.SettingsViewModel,
    onSaveLastChannel: (Channel) -> Unit,
    onPlaybackEnded: () -> Unit,
    suppressChrome: Boolean = false,
    isInOsPip: Boolean = false,
    onLaunchSystemSettings: () -> Unit = {},
    onTriggerScreensaver: () -> Unit = {},
    onRegisterAudioTransportActions: ((togglePlayPause: () -> Unit, previous: () -> Unit, next: () -> Unit) -> Unit)? = null,
    jellyfinConnections: kotlinx.coroutines.flow.Flow<Unit>,
) {
    val context = LocalContext.current
    val exclusion by settingsViewModel.nhkExclusionState.collectAsStateWithLifecycle()
    val mobile = moe.huggy.honorebi.ui.mobile.LocalMobilePlayer.current != null ||
        moe.huggy.honorebi.ui.mobile.LocalMobileMusic.current != null
    val controller = state.playbackState.session.controller
    val target = state.playbackState.session.renderPlaybackTarget
    if (!exclusion.isLoaded || when (target) {
            is PlaybackTarget.Live -> settingsViewModel.nhkExclusionRepository.isExcluded(target.channel)
            is PlaybackTarget.Recorded -> settingsViewModel.nhkExclusionRepository.isExcluded(target.program)
            is PlaybackTarget.LocalFile -> target.recording.offlineProgram?.let {
                settingsViewModel.nhkExclusionRepository.isExcluded(it)
            } ?: false
            else -> false
        }) return
    // Keep MediaRouter2 route discovery alive for the whole playback session.
    // A recorded-program transition replaces the keyed VideoPlayerScreen below,
    // but must not make Cast targets disappear while the next episode starts.
    val isTif = target is PlaybackTarget.Live && target.channel.id.startsWith("tif:")
    if (!isTif) CastRouteDiscovery()

    val playbackFocusRequester = remember { FocusRequester() }
    LaunchedEffect(state.remotePlaybackFocusTick) {
        if (state.remotePlaybackFocusTick == 0) return@LaunchedEffect
        withFrameNanos { }
        playbackFocusRequester.safeRequestFocusWithRetry("RemotePlaybackFocus")
    }

    MiniPlayerTransformLayout(
        isMiniPlayerMode = !mobile && state.playbackState.isMiniPlayerMode && !isInOsPip,
        hideMiniPlayerSurface = target is PlaybackTarget.JellyfinAudio,
        modifier = Modifier
            .fillMaxSize()
            .focusProperties {
                canFocus = !(state.playbackState.isMiniPlayerMode && target is PlaybackTarget.JellyfinAudio)
            }
            .focusRequester(playbackFocusRequester)
            .focusGroup()
            .zIndex(1f),
    ) {
        // Switching retains the committed target for the session/Cast lease,
        // while the host materializes the incoming recording until READY.
        when (val target = state.playbackState.session.renderPlaybackTarget) {
            is PlaybackTarget.Live -> if (target.channel.id.startsWith("tif:") &&
                !com.beeregg2001.komorebi.ui.live.usesLiveOsd(target.channel.id, target.channel.type)) {
                val subtitle by settingsViewModel.liveSubtitleDefault.collectAsStateWithLifecycle()
                val tifNoSignalStyle by settingsViewModel.tifNoSignalStyle.collectAsStateWithLifecycle()
                val tifNoSignalAccentColor by settingsViewModel.tifNoSignalAccentColor.collectAsStateWithLifecycle()
                val screensaverImageUris by settingsViewModel.screensaverImageUris.collectAsStateWithLifecycle()
                val screensaverIntervalSeconds by settingsViewModel.screensaverIntervalSeconds.collectAsStateWithLifecycle()
                val screensaverTransition by settingsViewModel.screensaverTransition.collectAsStateWithLifecycle()
                TifLivePlayerScreen(
                    standaloneInput = state.backendType != "TIF",
                    channel = target.channel,
                    groupedChannels = data.groupedChannels,
                    isMiniListOpen = state.playbackState.isPlayerMiniListOpen && !suppressChrome,
                    onMiniListToggle = { state.playbackState.isPlayerMiniListOpen = it },
                    onChannelSelect = { state.playbackState.enterLive(it, exitMiniPlayer = false) },
                    onChannelPlaybackCommitted = onSaveLastChannel,
                    showOverlay = state.playbackState.playerShowOverlay && !suppressChrome,
                    onShowOverlayChange = { state.playbackState.playerShowOverlay = it },
                    initialCaptions = subtitle == "ON",
                    timeFormat = data.timeFormat,
                    onLaunchSystemSettings = onLaunchSystemSettings,
                    onClockClick = onTriggerScreensaver,
                    noSignalStyle = tifNoSignalStyle,
                    noSignalAccentColor = tifNoSignalAccentColor,
                    screensaverImageUris = screensaverImageUris,
                    screensaverIntervalSeconds = screensaverIntervalSeconds,
                    screensaverTransition = screensaverTransition,
                    suppressNoSignalVisual = suppressChrome,
                    onExit = {
                        val isPassthrough = state.backendType != "TIF" || target.channel.id.startsWith("tif:input:")
                        state.playbackState.leavePlayback(returningFromPlayer = !isPassthrough)
                    },
                )
            } else {
                val liveSession = hiltViewModel<com.beeregg2001.komorebi.viewmodel.LivePlayerViewModel>().session
                DisposableEffect(controller, liveSession) {
                    onDispose(controller.bind { liveSession.releasePlayers("network_live_disposed") })
                }
                LivePlayerScreen(
                channelViewModel = channelViewModel,
                reserveViewModel = reserveViewModel,
                recordViewModel = recordViewModel,
                settingsViewModel = settingsViewModel,
                liveSession = liveSession,
                channel = target.channel,
                initialQuality = data.defaultLiveQuality,
                isNetworkAvailable = data.isNetworkAvailable,
                isMiniListOpen = state.playbackState.isPlayerMiniListOpen && !suppressChrome,
                onMiniListToggle = { state.playbackState.isPlayerMiniListOpen = it },
                showOverlay = state.playbackState.playerShowOverlay && !suppressChrome,
                onShowOverlayChange = { state.playbackState.playerShowOverlay = it },
                isManualOverlay = state.playbackState.playerIsManualOverlay && !suppressChrome,
                onManualOverlayChange = { state.playbackState.playerIsManualOverlay = it },
                isPinnedOverlay = state.playbackState.playerIsPinnedOverlay && !suppressChrome,
                onPinnedOverlayChange = { state.playbackState.playerIsPinnedOverlay = it },
                isSubMenuOpen = state.playbackState.playerIsSubMenuOpen && !suppressChrome,
                onSubMenuToggle = { state.playbackState.playerIsSubMenuOpen = it },
                onChannelSelect = { newChannel ->
                    state.playbackState.enterLive(
                        newChannel,
                        exitMiniPlayer = false,
                    )
                },
                onChannelPlaybackCommitted = onSaveLastChannel,
                onChasePlaybackSelect = { program ->
                    state.playbackState.isPlayerMiniListOpen = false
                    state.playbackState.playerIsSubMenuOpen = false
                    state.playbackState.isPlayerSubMenuOpen = false
                    state.playbackState.isPlayerSceneSearchOpen = false
                    state.playbackState.enterRecorded(program, playbackResumePositionMs(program, data.watchHistory))
                },
                onBackPressed = { state.playbackState.leavePlayback() },
                onCheckDeviceCapabilities = {
                    state.playbackState.leavePlayback()
                    state.openSettings(SettingsDestination.DeviceCapabilities)
                },
                onShowToast = state::showToast,
                isPiPMode = !mobile && state.playbackState.isMiniPlayerMode,
                onPiPRequested = {
                    state.playbackState.enterMiniPlayer()
                },
                timeFormat = data.timeFormat,
                )
            }

            is PlaybackTarget.Recorded -> {
                val selectedProgram = target.program
                val playbackToken = state.playbackState.session.recordedPlaybackToken
                val animeChannels = remember(data.groupedChannels) {
                    data.groupedChannels.values
                        .flatten()
                        .filter { channel ->
                            val present = channel.programPresent ?: return@filter false
                            val genreHit = present.genres.orEmpty().any {
                                it.major == "アニメ・特撮" || it.major.contains("アニメ")
                            }
                            genreHit || present.title.contains("アニメ")
                        }
                        .distinctBy { it.id }
                        .take(20)
                }
                // Capture commitment for this player instance: its disposal still persists A
                // while B is being prepared, but an uncommitted B never writes history.
                val shouldPersistSelectedProgram =
                    (state.playbackState.playbackTarget as? PlaybackTarget.Recorded)?.program?.id == selectedProgram.id
                androidx.compose.runtime.key(playbackToken) {
                    VideoPlayerScreen(
                        controller = controller,
                        videoPlayerViewModel = hiltViewModel(),
                        settingsViewModel = settingsViewModel,
                        program = selectedProgram,
                        initialPositionMs = state.playbackState.session.renderInitialPlaybackPositionMs,
                        initialQuality = data.defaultVideoQuality,
                        isNetworkAvailable = data.isNetworkAvailable,
                        showControls = state.playbackState.showPlayerControls && !suppressChrome,
                        onShowControlsChange = { state.playbackState.showPlayerControls = it },
                        isSubMenuOpen = state.playbackState.isPlayerSubMenuOpen && !suppressChrome,
                        onSubMenuToggle = { state.playbackState.isPlayerSubMenuOpen = it },
                        isSceneSearchOpen = state.playbackState.isPlayerSceneSearchOpen && !suppressChrome,
                        onSceneSearchToggle = { state.playbackState.isPlayerSceneSearchOpen = it },
                        recentRecordings = data.recentRecordings,
                        animeChannels = animeChannels,
                        onProgramSelect = { program, selectionReason ->
                            state.playbackState.isPlayerSubMenuOpen = false
                            state.playbackState.isPlayerSceneSearchOpen = false
                            val switchReason = when (selectionReason) {
                                RecordedProgramSelectionReason.NextEpisode -> PlaybackSwitchReason.NextEpisode
                                RecordedProgramSelectionReason.PreviousEpisode -> PlaybackSwitchReason.PreviousEpisode
                                RecordedProgramSelectionReason.QuickSelect -> PlaybackSwitchReason.QuickSelect
                            }
                            state.playbackState.session.beginRecordedSwitch(program = program, reason = switchReason)
                        },
                        recordedPlaybackToken = playbackToken,
                        isCurrentRecordedPlayback = state.playbackState.session::isCurrentRecordedPlayback,
                        isRecordedSwitching = state.playbackState.session.playbackPhase is PlaybackPhase.Switching,
                        onProgramReady = { readyProgramId, token ->
                            if (token.programId == readyProgramId && state.playbackState.session.isCurrentRecordedPlayback(token)) {
                                state.playbackState.commitRecordedSwitch(token)
                            }
                        },
                        onRecordedSwitchTerminalFailure = { token, failure ->
                            if (state.playbackState.session.isCurrentRecordedPlayback(token) && state.playbackState.session.failRecordedSwitch(token)) {
                                state.showToast(
                                    when (failure) {
                                        com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchTerminalFailure.InitialUrlUnavailable ->
                                            context.getString(R.string.components_next_stream_error)
                                        com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchTerminalFailure.SessionRenewalFailed ->
                                            context.getString(R.string.components_next_session_error)
                                        com.beeregg2001.komorebi.ui.video.player.policy.RecordedSwitchTerminalFailure.PlaybackError ->
                                            context.getString(R.string.components_next_playback_error)
                                    }
                                )
                            }
                        },
                        shouldPersistWatchHistory = { shouldPersistSelectedProgram },
                        onChannelSelect = { channel ->
                            state.playbackState.isPlayerSubMenuOpen = false
                            state.playbackState.isPlayerSceneSearchOpen = false
                            state.playbackState.showPlayerControls = false
                            state.playbackState.playerShowOverlay = false
                            state.playbackState.enterLive(channel)
                            onSaveLastChannel(channel)
                        },
                        onPlaybackEnded = onPlaybackEnded,
                        onBackPressed = { state.playbackState.leavePlayback() },
                        onShowToast = state::showToast,
                        isPiPMode = !mobile && state.playbackState.isMiniPlayerMode,
                        onPiPRequested = {
                            state.playbackState.enterMiniPlayer()
                        },
                    )
                }
            }

            is PlaybackTarget.LocalFile -> key(target.recording) {
                moe.huggy.honorebi.ui.player.LocalRecordingScreen(
                    recording = target.recording,
                    playback = state.playbackState,
                    settings = settingsViewModel,
                    timeFormat = data.timeFormat,
                    suppressChrome = suppressChrome && !mobile,
                )
            }
            is PlaybackTarget.Smb -> {
                key(target.item.path, state.playbackState.session.smbLaunchSerial) {
                    VideoPlayerScreen(
                        controller = controller,
                        videoPlayerViewModel = hiltViewModel(),
                        settingsViewModel = settingsViewModel,
                        program = null,
                        smbItem = target.item,
                        smbMetadata = com.beeregg2001.komorebi.ui.video.smb.SmbPlaybackMetadata.from(target.item),
                        initialPositionMs = state.playbackState.session.initialPlaybackPositionMs,
                        initialQuality = data.defaultVideoQuality,
                        isNetworkAvailable = data.isNetworkAvailable,
                        showControls = state.playbackState.showPlayerControls && !suppressChrome,
                        onShowControlsChange = { state.playbackState.showPlayerControls = it },
                        isSubMenuOpen = state.playbackState.isPlayerSubMenuOpen && !suppressChrome,
                        onSubMenuToggle = { state.playbackState.isPlayerSubMenuOpen = it },
                        isSceneSearchOpen = state.playbackState.isPlayerSceneSearchOpen && !suppressChrome,
                        onSceneSearchToggle = { state.playbackState.isPlayerSceneSearchOpen = it },
                        shouldPersistWatchHistory = { target.saveHistory },
                        onBackPressed = { state.playbackState.leavePlayback() },
                        onShowToast = state::showToast,
                        isPiPMode = !mobile && state.playbackState.isMiniPlayerMode,
                        onPiPRequested = {
                            state.playbackState.enterMiniPlayer()
                        },
                    )
                }
            }

            is PlaybackTarget.Jellyfin -> {
                key(target.item.id, state.playbackState.session.jellyfinLaunchSerial) {
                    VideoPlayerScreen(
                        controller = controller,
                        videoPlayerViewModel = hiltViewModel(),
                        settingsViewModel = settingsViewModel,
                        program = null,
                        jellyfinItem = target.item,
                        jellyfinEpisodes = target.episodes,
                        onJellyfinItemChanged = { state.playbackState.returnState.lastPlayedJellyfinItemId = it },
                        initialPositionMs = state.playbackState.session.initialPlaybackPositionMs,
                        initialQuality = data.defaultVideoQuality,
                        isNetworkAvailable = data.isNetworkAvailable,
                        showControls = state.playbackState.showPlayerControls && !suppressChrome,
                        onShowControlsChange = { state.playbackState.showPlayerControls = it },
                        isSubMenuOpen = state.playbackState.isPlayerSubMenuOpen && !suppressChrome,
                        onSubMenuToggle = { state.playbackState.isPlayerSubMenuOpen = it },
                        isSceneSearchOpen = state.playbackState.isPlayerSceneSearchOpen && !suppressChrome,
                        onSceneSearchToggle = { state.playbackState.isPlayerSceneSearchOpen = it },
                        onBackPressed = { state.playbackState.leavePlayback() },
                        onShowToast = state::showToast,
                        isPiPMode = !mobile && state.playbackState.isMiniPlayerMode,
                        onPiPRequested = {
                            state.playbackState.enterMiniPlayer()
                        },
                    )
                }
            }

            is PlaybackTarget.JellyfinAudio -> {
                key(state.playbackState.session.playbackSessionEpoch, state.playbackState.session.jellyfinAudioLaunchSerial) {
                    com.beeregg2001.komorebi.ui.video.player.JellyfinAudioPlayerScreen(
                        controller = controller,
                        queue = target.queue,
                        unshuffledQueue = target.unshuffledQueue,
                        currentIndex = target.currentIndex,
                        isShuffled = target.isShuffled,
                        repeatModeName = target.repeatMode.name,
                        initialPositionMs = state.playbackState.session.initialPlaybackPositionMs,
                        reloadSerial = state.playbackState.session.jellyfinAudioReloadSerial,
                        isMiniPlayerMode = state.playbackState.isMiniPlayerMode,
                        onEnterMiniPlayer = { state.playbackState.enterMiniPlayer() },
                        onSelectTrackIndex = { index -> state.playbackState.session.switchAudioTrack(index) },
                        onSwitchVariant = { item, position -> state.playbackState.session.switchAudioVariant(item, position) },
                        onNextTrack = {
                            if (!state.playbackState.session.nextAudioTrack(manual = true) && !state.playbackState.isMiniPlayerMode) {
                                state.showToast(context.getString(R.string.components_no_next_track))
                            }
                        },
                        onPreviousTrack = {
                            if (!state.playbackState.session.previousAudioTrack() && !state.playbackState.isMiniPlayerMode) {
                                state.showToast(context.getString(R.string.components_no_previous_track))
                            }
                        },
                        onToggleShuffle = { state.playbackState.session.toggleAudioShuffle() },
                        onShuffleQueueAndPlay = { state.playbackState.session.shuffleAudioAndPlayNext() },
                        jellyfinConnections = jellyfinConnections,
                        onCycleRepeat = { state.playbackState.session.cycleAudioRepeatMode() },
                        onTrackEnded = {
                            if (!state.playbackState.session.nextAudioTrack(manual = false)) {
                                state.playbackState.leavePlayback(returningFromPlayer = !state.playbackState.isMiniPlayerMode)
                            }
                        },
                        onBackPressed = { state.playbackState.leavePlayback() },
                        onShowToast = state::showToast,
                        onRegisterAudioTransportActions = onRegisterAudioTransportActions,
                    )
                }
            }

            PlaybackTarget.None -> Unit
        }
    }
}
