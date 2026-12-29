@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.main

import com.beeregg2001.komorebi.data.model.RecordCategory
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.isReady
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.notification.InternalNowPlayingState
import com.beeregg2001.komorebi.notification.MediaTransportAction
import com.beeregg2001.komorebi.notification.NotificationCenterViewModel
import com.beeregg2001.komorebi.ui.home.HomeLauncherScreen
import com.beeregg2001.komorebi.ui.player.AudioRepeatMode
import com.beeregg2001.komorebi.ui.player.JellyfinAudioOrigin
import com.beeregg2001.komorebi.ui.player.PlaybackTarget
import com.beeregg2001.komorebi.ui.profile.ProfilePickerMode
import com.beeregg2001.komorebi.ui.reserve.ConditionEditDialog
import com.beeregg2001.komorebi.ui.setting.SettingsCategory
import com.beeregg2001.komorebi.ui.setting.SettingsDestination
import com.beeregg2001.komorebi.ui.setting.SettingsFocusTarget
import com.beeregg2001.komorebi.ui.video.RecordListScreen
import com.beeregg2001.komorebi.viewmodel.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@UnstableApi
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun MainRootBackground(
    state: MainRootState,
    channelViewModel: ChannelViewModel,
    homeViewModel: HomeViewModel,
    epgViewModel: EpgViewModel,
    recordViewModel: RecordViewModel,
    reserveViewModel: ReserveViewModel,
    settingsViewModel: SettingsViewModel,
    groupedChannels: Map<String, List<Channel>>,
    watchHistory: List<KonomiHistoryProgram>,
    lastChannels: List<Channel>,
    recentRecordings: List<RecordedProgram>,
    reserves: List<ReserveItem>,
    mirakurunIp: String,
    mirakurunPort: String,
    konomiIp: String,
    konomiPort: String,
    timeFormat: String,
    networkConnectionStatus: NetworkConnectionStatus,
    safeTabIndex: Int,
    isSyncingInitial: Boolean,
    hasBackendFailure: Boolean,
    backendFailureReason: String?,
    isBackendRecoveryInProgress: Boolean,
    onExitApp: () -> Unit,
    onTriggerScreensaver: () -> Unit = {},
    onInternalActivityLaunch: () -> Unit = {},
    notificationCenterViewModel: NotificationCenterViewModel = hiltViewModel(),
    hasPendingHomeIntent: () -> Boolean = { false },
    systemPlaybackIsPlaying: Boolean = true,
    onSendInternalMediaAction: ((MediaTransportAction) -> Unit)? = null,
    isProfileGateLocked: Boolean = false,
    activeProfile: UserProfile? = null,
    activeProfileAvatarFile: File? = null,
    showProfileSwitcher: Boolean = activeProfile != null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val onAirInitialFocusRequester = remember { FocusRequester() }
    val jellyfinLibraryViewModel: JellyfinLibraryViewModel? =
        if (state.isJellyfinTabEnabled) hiltViewModel() else null

    // ★ 修正: SMBアイテムが選択されている場合も背面を非表示（ホームレイヤー維持）にする
    val showHomeLayer = !state.playbackState.isPlaybackActive || state.playbackState.isMiniPlayerMode

    LaunchedEffect(state.playbackState.isReturningFromPlayer, state.playbackState.lastPlayedJellyfinItemId) {
        if (state.playbackState.isReturningFromPlayer && state.playbackState.lastPlayedJellyfinItemId != null) {
            homeViewModel.refreshJellyfinHomeContent(force = true)
        }
    }

    if (showHomeLayer) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(0f)
        ) {
            when {
                state.activeSubScreen is RootSubScreen.Recordings -> {
                    val conditions by reserveViewModel.conditions.collectAsStateWithLifecycle()
                    val autoReserveKeywords = remember(conditions) {
                        conditions.map { it.programSearchCondition.keyword }.filter { it.isNotBlank() }
                    }
                    RecordListScreen(
                        konomiIp = konomiIp, konomiPort = konomiPort,
                        customTitle = (state.activeSubScreen as? RootSubScreen.RecordList)?.seriesTitle,
                        onProgramClick = { program, forcedPosition ->
                            val isRecordingProgram =
                                program.isRecording || program.recordedVideo.status == "Recording"
                            val isAnalyzed = isRecordingProgram || (program.recordedVideo.hasKeyFrames ?: true)
                            if (!isAnalyzed) return@RecordListScreen
                            state.playbackState.enterRecorded(
                                program,
                                playbackResumePositionMs(program, watchHistory, forcedPosition),
                            )
                        },
                        onBack = { state.closeRecordings { recordViewModel.searchRecordings("") } },
                        isReturningFromPlayer = state.playbackState.isReturningFromPlayer,
                        lastPlayedProgramId = state.playbackState.lastPlayedRecordingId,
                        onReturnFocusConsumed = { state.playbackState.isReturningFromPlayer = false },
                        timeFormat = timeFormat,
                        autoReserveKeywords = autoReserveKeywords,
                        onAutoReserveClick = { program ->
                            state.selectedProgramForAutoReserve = program
                        },
                        aiFocusReturnTick = state.aiFocusReturnTick,
                        onAiReturnConsumed = { state.aiFocusReturnTick = 0 },
                    )
                }

                state.activeSubScreen == RootSubScreen.SmbLibrary -> {
                    com.beeregg2001.komorebi.ui.video.smb.SmbLibraryScreen(
                        onBack = { state.activeSubScreen = null },
                        onFileClick = { item, initialPositionMs, saveHistory ->
                            state.playbackState.enterSmb(item, initialPositionMs, saveHistory)
                        },
                        // ★ 追加: 再生画面から戻ってきた際のフォーカス復帰用パラメータ
                        isReturningFromPlayer = state.playbackState.isReturningFromPlayer,
                        lastPlayedPath = state.playbackState.lastPlayedSmbPath,
                        onReturnFocusConsumed = { state.playbackState.isReturningFromPlayer = false }
                    )
                }

                state.activeSubScreen == RootSubScreen.OnAir -> {
                    com.beeregg2001.komorebi.ui.onair.OnAirScreen(
                        konomiIp = konomiIp,
                        konomiPort = konomiPort,
                        timeFormat = timeFormat,
                        onProgramClick = { program ->
                            val isRecordingProgram =
                                program.isRecording || program.recordedVideo.status == "Recording"
                            val isAnalyzed =
                                isRecordingProgram || (program.recordedVideo.hasKeyFrames ?: true)
                            if (isAnalyzed) {
                                state.playbackState.enterRecorded(
                                    program,
                                    playbackResumePositionMs(program, watchHistory),
                                )
                            }
                        },
                        onBack = { state.closeOnAir() },
                        onSettings = {
                            state.openSettings(SettingsDestination.Category(SettingsCategory.CONNECTION))
                        },
                        initialFocusRequester = onAirInitialFocusRequester,
                        isReturningFromPlayer = state.playbackState.isReturningFromPlayer,
                        onReturnFocusConsumed = { state.playbackState.isReturningFromPlayer = false },
                        topFocusRequester = FocusRequester.Cancel,
                    )
                }

                state.editingCondition != null -> {
                    val conditions by reserveViewModel.conditions.collectAsStateWithLifecycle()
                    val currentCondition = conditions.find { it.id == state.editingCondition!!.id }
                        ?: state.editingCondition!!
                    val relatedReserves =
                        reserves.filter { it.comment.contains(currentCondition.programSearchCondition.keyword) }

                    ConditionEditDialog(
                        condition = currentCondition,
                        relatedReserves = relatedReserves,
                        onConfirmUpdate = { isEnabled, keyword, daysOfWeek, startH, startM, endH, endM, exc, tOnly, bType, fuzzy, dup, pri, relay, exact ->
                            reserveViewModel.updateEpgReserve(
                                originalCondition = currentCondition,
                                isEnabled = isEnabled,
                                keyword = keyword,
                                daysOfWeek = daysOfWeek,
                                startHour = startH,
                                startMinute = startM,
                                endHour = endH,
                                endMinute = endM,
                                excludeKeyword = exc,
                                isTitleOnly = tOnly,
                                broadcastType = bType,
                                isFuzzySearch = fuzzy,
                                duplicateScope = dup,
                                priority = pri,
                                isEventRelay = relay,
                                isExactRecord = exact,
                                onSuccess = {
                                    scope.launch {
                                        state.editingCondition = null
                                        delay(300)
                                        state.showToast(context.getString(R.string.components_reservation_updated))
                                    }
                                }
                            )
                        },
                        onConfirmDelete = { deleteRelated ->
                            reserveViewModel.deleteConditionWithCleanup(
                                condition = currentCondition, deleteRelatedReserves = deleteRelated,
                                onSuccess = {
                                    scope.launch {
                                        state.editingCondition = null
                                        delay(300)
                                        state.showToast(
                                            context.getString(if (deleteRelated) R.string.components_reservation_deleted_related else R.string.components_reservation_deleted)
                                        )
                                    }
                                }
                            )
                        },
                        onDismiss = { state.editingCondition = null },
                        onReserveItemClick = { state.selectedConditionReserveItem = it },
                        timeFormat = timeFormat
                    )
                }

                else -> {
                    val jellyfinConfig by homeViewModel.jellyfinConfig.collectAsStateWithLifecycle()
                    val internalNowPlaying = if (state.playbackState.isMiniPlayerMode) {
                        when (val target = state.playbackState.renderPlaybackTarget) {
                            is PlaybackTarget.Live -> {
                                val programTitle = target.channel.programPresent?.title.orEmpty()
                                InternalNowPlayingState(
                                    title = programTitle.ifBlank { target.channel.name },
                                    subtitle = if (programTitle.isNotBlank()) target.channel.name else "",
                                    badgeLabel = stringResource(R.string.components_playing),
                                    isPlaying = true,
                                )
                            }
                            is PlaybackTarget.Recorded -> InternalNowPlayingState(
                                title = target.program.title,
                                subtitle = target.program.channel?.name.orEmpty(),
                                badgeLabel = stringResource(R.string.components_playing),
                                isPlaying = true,
                            )
                            is PlaybackTarget.Smb -> InternalNowPlayingState(
                                title = target.item.name,
                                subtitle = "SMB",
                                badgeLabel = stringResource(R.string.components_playing),
                                isPlaying = true,
                            )
                            is PlaybackTarget.Jellyfin -> InternalNowPlayingState(
                                title = target.item.name,
                                subtitle = target.item.seriesName?.takeIf { it.isNotBlank() } ?: "Jellyfin",
                                badgeLabel = stringResource(R.string.components_playing),
                                isPlaying = true,
                            )
                            is PlaybackTarget.JellyfinAudio -> {
                                val track = target.currentTrack
                                val artistAlbum = listOfNotNull(
                                    track?.displayArtist?.takeIf { it.isNotBlank() },
                                    track?.albumName?.takeIf { it.isNotBlank() },
                                ).joinToString(" · ").ifBlank { "Jellyfin Music" }
                                val artworkUrl = track?.let {
                                    homeViewModel.getJellyfinImageUrl(
                                        itemId = it.effectiveArtworkItemId,
                                        imageType = "Primary",
                                        maxWidth = 320,
                                        maxHeight = 320,
                                    ).takeIf { url -> url.isNotBlank() }
                                }
                                val artworkHeaders = if (jellyfinConfig.isReady) {
                                    mapOf(
                                        JellyfinAuthHeader.HEADER_NAME to JellyfinAuthHeader.build(jellyfinConfig),
                                    )
                                } else {
                                    emptyMap()
                                }
                                val canPrev = target.queue.isNotEmpty() &&
                                    (target.currentIndex > 0 || target.repeatMode == AudioRepeatMode.ALL)
                                val canNext = target.queue.isNotEmpty() &&
                                    (target.currentIndex < target.queue.lastIndex ||
                                        target.repeatMode == AudioRepeatMode.ALL ||
                                        (target.repeatMode == AudioRepeatMode.ONE && target.queue.size > 1))
                                InternalNowPlayingState(
                                    title = track?.name ?: stringResource(R.string.components_music_playing),
                                    subtitle = artistAlbum,
                                    badgeLabel = stringResource(if (systemPlaybackIsPlaying) R.string.components_music_playing else R.string.components_paused),
                                    isPlaying = systemPlaybackIsPlaying,
                                    artworkUrl = artworkUrl,
                                    artworkHeaders = artworkHeaders,
                                    isAudioOnly = true,
                                    canSkipToPrevious = canPrev,
                                    canSkipToNext = canNext,
                                    pillLabel = track?.name ?: stringResource(R.string.components_music_playing),
                                )
                            }
                            PlaybackTarget.None -> null
                        }
                    } else {
                        null
                    }
                    HomeLauncherScreen(
                        channelViewModel = channelViewModel,
                        homeViewModel = homeViewModel,
                        epgViewModel = epgViewModel,
                        recordViewModel = recordViewModel,
                        reserveViewModel = reserveViewModel,
                        groupedChannels = groupedChannels,
                        watchHistory = watchHistory,
                        recentRecordings = recentRecordings,
                        lastChannels = lastChannels,
                        reserves = reserves,
                        mirakurunIp = mirakurunIp,
                        mirakurunPort = mirakurunPort,
                        konomiIp = konomiIp,
                        konomiPort = konomiPort,
                        initialTabIndex = safeTabIndex,
                        startupFocusTarget = state.startupSettings?.startupFocusTarget
                            ?: com.beeregg2001.komorebi.data.StartupFocusTarget.SIDEBAR,
                        launcherHomeFocusTick = state.launcherHomeFocusTick,
                        isLauncherHomeFocusPending = state.hasPendingLauncherHomeFocus,
                        onLauncherHomeFocusConsumed = {
                            state.consumeLauncherHomeFocus(state.launcherHomeFocusTick)
                        },
                        hasPendingHomeIntent = hasPendingHomeIntent,
                        onTabChange = { state.currentTabIndex = it },
                        selectedChannel = state.playbackState.livePlayback?.channel,
                        onChannelClick = { channel ->
                            if (channel != null) {
                                state.playbackState.enterLive(channel)
                                if (!channel.id.startsWith("tif:")) homeViewModel.saveLastChannel(channel)
                            } else if (state.playbackState.livePlayback != null) {
                                state.playbackState.leavePlayback(returningFromPlayer = false)
                            }
                        },
                        selectedProgram = state.playbackState.recordedPlayback?.program,
                        onProgramSelected = { program ->
                            if (program != null) {
                                val isRecordingProgram =
                                    program.isRecording || program.recordedVideo.status == "Recording"
                                val isAnalyzed = isRecordingProgram || (program.recordedVideo.hasKeyFrames ?: true)
                                if (!isAnalyzed) return@HomeLauncherScreen
                                state.playbackState.enterRecorded(program, playbackResumePositionMs(program, watchHistory))
                            }
                        },
                        onReserveSelected = { reserveItem -> state.selectedReserve = reserveItem },
                        onConditionClick = { condition -> state.editingCondition = condition },
                        isReserveOverlayOpen = state.hasReserveOverlay(),
                        epgSelectedProgram = state.epgSelectedProgram,
                        onEpgProgramSelected = { state.epgSelectedProgram = it },
                        isEpgJumpMenuOpen = state.isEpgJumpMenuOpen,
                        onEpgJumpMenuStateChanged = { state.isEpgJumpMenuOpen = it },
                        triggerBack = state.triggerHomeBack,
                        onBackTriggered = { state.triggerHomeBack = false },
                        onUiReady = { state.isUiReady = true },
                        onNavigateToPlayer = { channelId, _, _ ->
                            val channel =
                                groupedChannels.values.flatten().find { ch -> ch.id == channelId }
                            if (channel != null) {
                                state.playbackState.enterLive(channel)
                                homeViewModel.saveLastChannel(channel)
                                state.epgSelectedProgram = null; state.isEpgJumpMenuOpen = false
                            }
                        },
                        lastPlayerChannelId = state.playbackState.lastSelectedChannelId,
                        lastPlayerProgramId = state.playbackState.lastSelectedProgramId,
                        isSettingsOpen = state.isSettingsOpen,
                        onSettingsToggle = { open ->
                            if (open) state.openSettings() else state.closeSettings()
                        },
                        onOpenAppInfo = {
                            state.openSettings(SettingsDestination.Item(SettingsFocusTarget.APP_INFO_VERSION))
                        },
                        isFullScreenOverlayOpen = state.hasLauncherFullScreenOverlay() || state.isProfilePickerOpen || isProfileGateLocked,
                        activeProfile = activeProfile,
                        activeProfileAvatarFile = activeProfileAvatarFile,
                        showProfileSwitcher = showProfileSwitcher,
                        onOpenProfilePicker = { state.openProfilePicker(ProfilePickerMode.IN_APP_SWITCHER) },
                        onShowAllRecordings = { state.activeSubScreen = RootSubScreen.RecordList() },
                        onShowSeriesList = {
                            recordViewModel.clearSearch()
                            recordViewModel.updateCategory(RecordCategory.SERIES)
                            state.activeSubScreen = RootSubScreen.SeriesList
                        },
                        onShowSmbLibrary = { state.activeSubScreen = RootSubScreen.SmbLibrary },
                        showJellyfinTab = state.isJellyfinTabEnabled,
                        jellyfinLibraryViewModel = jellyfinLibraryViewModel,
                        onPlayJellyfinItem = { item, episodes ->
                            state.playbackState.enterJellyfin(item, episodes, item.playbackPositionMs)
                        },
                        lastPlayedJellyfinItemId = state.playbackState.lastPlayedJellyfinItemId,
                        onJellyfinSelected = { item ->
                            state.playbackState.enterJellyfin(item, emptyList(), item.playbackPositionMs)
                        },
                        onPlayAudioQueue = { tracks, startIndex, shuffle, origin ->
                            if (origin == "LIBRARY_RESUME") scope.launch {
                                val restored = try { jellyfinLibraryViewModel?.restoredAudioQueue() } catch (error: Exception) {
                                    state.showToast(context.getString(R.string.components_queue_error, error.message))
                                    return@launch
                                }
                                if (restored != null) {
                                    val (saved, restoredTracks) = restored
                                    state.playbackState.enterJellyfinAudio(
                                        tracks = restoredTracks,
                                        startIndex = saved.index,
                                        initialPositionMs = saved.positionMs,
                                        repeatMode = AudioRepeatMode.valueOf(saved.repeatMode),
                                        origin = JellyfinAudioOrigin.LIBRARY_RECENT,
                                        restoredShuffled = saved.shuffled,
                                        restoredOriginal = saved.originalIds.map { id -> restoredTracks.first { it.id == id } },
                                    )
                                } else state.playbackState.enterJellyfinAudio(tracks, startIndex, initialPositionMs = tracks[startIndex].playbackPositionMs)
                            } else state.playbackState.enterJellyfinAudio(
                                tracks = tracks,
                                startIndex = startIndex,
                                shuffle = shuffle,
                                origin = JellyfinAudioOrigin.fromString(origin),
                            )
                        },
                        onSmbSelected = { item, resumeMs ->
                            state.playbackState.enterSmb(item, resumeMs)
                        },
                        onShowOnAir = { state.activeSubScreen = RootSubScreen.OnAir },
                        isReturningFromPlayer = state.playbackState.isReturningFromPlayer,
                        onReturnFocusConsumed = { state.playbackState.isReturningFromPlayer = false },
                        isUiReadyFlag = state.isUiReady,
                        settingsViewModel = settingsViewModel,
                        timeFormat = timeFormat,
                        networkConnectionStatus = networkConnectionStatus,
                        hasBackendFailure = hasBackendFailure,
                        backendFailureReason = backendFailureReason,
                        isBackendRecoveryInProgress = isBackendRecoveryInProgress,
                        hasActivePlayer = state.playbackState.isMiniPlayerMode,
                        internalNowPlaying = internalNowPlaying,
                        onReturnToPlayerClick = { state.playbackState.exitMiniPlayer() },
                        onSendInternalMediaAction = onSendInternalMediaAction,
                        onInternalActivityLaunch = onInternalActivityLaunch,
                        onClockClick = onTriggerScreensaver,
                        aiFocusReturnTick = state.aiFocusReturnTick,
                        onAiReturnConsumed = { state.aiFocusReturnTick = 0 },
                        overlayReturnFocusTick = state.overlayReturnFocusTick,
                        onOverlayReturnConsumed = { state.overlayReturnFocusTick = 0 },
                        notificationCenterViewModel = notificationCenterViewModel,
                    )
                }
            }

            if (!state.playbackState.isPlaybackActive && !isSyncingInitial) {
                SyncProgressIndicator(
                    recordViewModel = recordViewModel,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 40.dp, bottom = 40.dp)
                )
            }
        }
    }
}
