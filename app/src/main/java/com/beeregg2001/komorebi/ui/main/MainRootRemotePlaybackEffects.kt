package com.beeregg2001.komorebi.ui.main
import com.beeregg2001.komorebi.R

import android.media.tv.TvInputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.data.remote.HonomiRemoteCommand
import com.beeregg2001.komorebi.data.remote.JellyfinRemoteCommand
import com.beeregg2001.komorebi.data.repository.NHKExclusionRepository
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import com.beeregg2001.komorebi.navigation.PlaybackOpenSource
import com.beeregg2001.komorebi.ui.player.PlaybackSwitchReason
import com.beeregg2001.komorebi.ui.player.PlaybackTarget
import com.beeregg2001.komorebi.ui.player.shouldDismissPlayerOverlaysForRemoteCommand
import com.beeregg2001.komorebi.ui.video.player.displayLabel
import com.beeregg2001.komorebi.viewmodel.AiConciergeAction
import com.beeregg2001.komorebi.viewmodel.AiConciergeViewModel
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.EpgViewModel
import com.beeregg2001.komorebi.viewmodel.HomeViewModel
import com.beeregg2001.komorebi.viewmodel.ProgramOpenLookup
import com.beeregg2001.komorebi.viewmodel.RecordViewModel
import com.beeregg2001.komorebi.viewmodel.RemoteControlViewModel
import com.beeregg2001.komorebi.viewmodel.ReserveViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import com.beeregg2001.komorebi.viewmodel.SingleReservationResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.OffsetDateTime

internal fun excludeCurrentNHKContent(
    state: MainRootState,
    isExclusionActive: Boolean,
    isChannelExcluded: (Channel) -> Boolean,
    isProgramExcluded: (RecordedProgram) -> Boolean,
    isChannelIdExcluded: (String) -> Boolean,
    isReserveExcluded: (ReserveItem) -> Boolean,
    onSendIdleState: () -> Unit,
    invalidatePendingOpens: Boolean = true,
): Boolean {
    fun isExcludedTarget(target: PlaybackTarget): Boolean = when (target) {
        is PlaybackTarget.Live -> isChannelExcluded(target.channel)
        is PlaybackTarget.Recorded -> isProgramExcluded(target.program)
        else -> false
    }
    val excluded = isExcludedTarget(state.playbackState.renderPlaybackTarget) ||
        isExcludedTarget(state.playbackState.playbackTarget)
    if (excluded) {
        state.playbackState.resetPlayback()
        onSendIdleState()
    }
    if (isExclusionActive) {
        if (invalidatePendingOpens) {
            state.playbackState.invalidatePlaybackOpenIntents()
        }
        if (state.epgSelectedProgram?.channel_id?.let(isChannelIdExcluded) == true) {
            state.epgSelectedProgram = null
        }
        if (state.selectedProgramForAutoReserve?.let(isProgramExcluded) == true) {
            state.selectedProgramForAutoReserve = null
        }
        if (state.selectedReserve?.let(isReserveExcluded) == true) state.selectedReserve = null
        if (state.editingReserveItem?.let(isReserveExcluded) == true) state.editingReserveItem = null
        if (state.reserveToDelete?.let(isReserveExcluded) == true) state.reserveToDelete = null
        if (state.selectedConditionReserveItem?.let(isReserveExcluded) == true) state.selectedConditionReserveItem = null
        if (state.editingNewProgram?.channel_id?.let(isChannelIdExcluded) == true) state.editingNewProgram = null
    }
    return excluded
}

internal fun excludeCurrentNHKContent(
    state: MainRootState,
    nhkExclusionRepository: NHKExclusionRepository,
    onSendIdleState: () -> Unit,
    invalidatePendingOpens: Boolean = true,
): Boolean = excludeCurrentNHKContent(
    state = state,
    isExclusionActive = nhkExclusionRepository.state.value.isActive,
    isChannelExcluded = nhkExclusionRepository::isExcluded,
    isProgramExcluded = nhkExclusionRepository::isExcluded,
    isChannelIdExcluded = nhkExclusionRepository::isExcludedChannelId,
    isReserveExcluded = nhkExclusionRepository::isExcluded,
    onSendIdleState = onSendIdleState,
    invalidatePendingOpens = invalidatePendingOpens,
)

private const val REMOTE_PLAYBACK_TAG = "MainRootRemotePlayback"

internal fun playbackOpenFailureMessage(request: PlaybackOpenRequest): Int = when (request) {
    is PlaybackOpenRequest.Live -> when (request.source) {
        PlaybackOpenSource.Remote -> R.string.components_remote_channel_error
        PlaybackOpenSource.DeepLink -> R.string.components_channel_error
    }
    is PlaybackOpenRequest.Recording -> when (request.source) {
        PlaybackOpenSource.Remote -> R.string.components_remote_recording_error
        PlaybackOpenSource.DeepLink -> R.string.components_recording_error
    }
}

internal fun playbackOpenFailureToast(baseMessage: String, errorCode: String?): String =
    if (errorCode.isNullOrBlank()) baseMessage else "$baseMessage [$errorCode]"

internal fun resolveLiveOpenFailureCode(isLoading: Boolean, channelError: String?): String = when {
    isLoading -> "CHANNEL_LOAD_TIMEOUT"
    !channelError.isNullOrBlank() -> "CHANNEL_LOAD_FAILED"
    else -> "CHANNEL_NOT_FOUND"
}

@UnstableApi
@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun MainRootRemotePlaybackEffects(
    state: MainRootState,
    channelViewModel: ChannelViewModel,
    homeViewModel: HomeViewModel,
    settingsViewModel: SettingsViewModel,
    recordViewModel: RecordViewModel,
    remoteControlViewModel: RemoteControlViewModel,
    launchedFromDeepLink: Boolean,
    deepLinkRequests: Flow<PlaybackOpenRequest>,
    isProfileGateLocked: Boolean = false,
    onRemotePlaybackOpened: (Boolean) -> Unit,
    onRemotePlaybackInteraction: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnRemotePlaybackOpened by rememberUpdatedState(onRemotePlaybackOpened)
    val currentOnRemotePlaybackInteraction by rememberUpdatedState(onRemotePlaybackInteraction)
    var remoteMessage by remember { mutableStateOf<JellyfinRemoteCommand.Message?>(null) }
    LaunchedEffect(remoteMessage) {
        remoteMessage?.timeoutMs?.takeIf { it > 0 }?.let { delay(it); remoteMessage = null }
    }
    remoteMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { remoteMessage = null },
            title = { Text(message.title) },
            text = { Text(message.text, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { remoteMessage = null }) { Text(stringResource(android.R.string.ok)) } },
        )
    }

    val hideEmptyInputs by settingsViewModel.tifHideEmptyInputs.collectAsState()
    val integrationActive by settingsViewModel.tifIntegrationActive.collectAsState()
    val showTuners by settingsViewModel.tifShowTunerInputs.collectAsState()
    var inputGeneration by remember { mutableIntStateOf(0) }
    var remoteInputs by remember { mutableStateOf<RemoteInputs?>(null) }
    val selectedInputId = (state.playbackState.renderPlaybackTarget as? PlaybackTarget.Live)?.channel?.id

    DisposableEffect(context) {
        val manager = context.getSystemService(TvInputManager::class.java)
        val callback = object : TvInputManager.TvInputCallback() {
            override fun onInputAdded(inputId: String) { inputGeneration++ }
            override fun onInputRemoved(inputId: String) { inputGeneration++ }
            override fun onInputUpdated(inputId: String) { inputGeneration++ }
            override fun onInputStateChanged(inputId: String, state: Int) { inputGeneration++ }
        }
        manager?.registerCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { manager?.unregisterCallback(callback) }
    }

    LaunchedEffect(inputGeneration, hideEmptyInputs, showTuners, integrationActive, selectedInputId) {
        remoteInputs = remoteInputs(context, hideEmptyInputs, showTuners && integrationActive, selectedInputId)
        remoteControlViewModel.client.updateInputSources(remoteInputs!!.json)
    }

    remember(launchedFromDeepLink) {
        if (launchedFromDeepLink) state.hasAppliedStartupChannel = true
    }

    val nhkExclusionRepository = settingsViewModel.nhkExclusionRepository
    val nhkExclusionState by nhkExclusionRepository.state.collectAsState()
    var wasNHKExclusionLoaded by remember { mutableStateOf(nhkExclusionState.isLoaded) }
    var wasNHKExclusionActive by remember { mutableStateOf(nhkExclusionState.isActive) }

    LaunchedEffect(integrationActive) {
        if (!integrationActive) {
            (state.playbackState.renderPlaybackTarget as? PlaybackTarget.Live)
                ?.takeIf { it.channel.id.startsWith("tif:") }
                ?.let { state.playbackState.leavePlayback(returningFromPlayer = false) }
        }
    }

    LaunchedEffect(nhkExclusionState, state.playbackState.renderPlaybackTarget) {
        val newlyActivated = wasNHKExclusionLoaded && !wasNHKExclusionActive && nhkExclusionState.isActive
        wasNHKExclusionLoaded = nhkExclusionState.isLoaded
        wasNHKExclusionActive = nhkExclusionState.isActive
        excludeCurrentNHKContent(
            state = state,
            nhkExclusionRepository = nhkExclusionRepository,
            onSendIdleState = { remoteControlViewModel.client.sendState(contentType = "Idle") },
            invalidatePendingOpens = newlyActivated,
        )
        remoteControlViewModel.client.refreshNHKExclusionState()
    }

    val currentIsProfileGateLocked by rememberUpdatedState(isProfileGateLocked)
    fun openPlayback(request: PlaybackOpenRequest) {
        if (!state.hasEvaluatedStartupGate || currentIsProfileGateLocked || state.isProfilePickerOpen) {
            state.pendingDeepLinkWhileLocked = request
            return
        }
        val intent = state.playbackState.beginPlaybackOpenIntent()
        scope.launch {
            val exclusionLoaded = withTimeoutOrNull(10_000) {
                nhkExclusionRepository.state.first { it.isLoaded }
            }
            if (exclusionLoaded == null) {
                Log.w(REMOTE_PLAYBACK_TAG, "Timed out waiting for NHK exclusion state before opening $request")
                if (state.playbackState.failPlaybackOpenIntent(intent)) {
                    state.showToast(
                        playbackOpenFailureToast(
                            context.getString(playbackOpenFailureMessage(request)),
                            "EXCLUSION_LOAD_TIMEOUT",
                        ),
                    )
                }
                return@launch
            }
            when (request) {
                is PlaybackOpenRequest.Live -> {
                    val findChannel = {
                        channelViewModel.findChannelForOpen(request.displayChannelId)
                    }
                    val channel: Channel? = findChannel() ?: run {
                        channelViewModel.refreshChannelsForOpen()
                        var retriedAfterError = false
                        withTimeoutOrNull<Channel?>(10_000) {
                            while (true) {
                                findChannel()?.let { return@withTimeoutOrNull it }
                                if (!channelViewModel.isLoading.value) {
                                    findChannel()?.let { return@withTimeoutOrNull it }
                                    if (channelViewModel.channelError.value != null && !retriedAfterError) {
                                        retriedAfterError = true
                                        delay(500)
                                        channelViewModel.refreshChannelsForOpen()
                                    } else {
                                        return@withTimeoutOrNull null
                                    }
                                } else {
                                    delay(100)
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            null
                        }
                    }
                    when {
                        channel == null -> {
                            val code = resolveLiveOpenFailureCode(
                                isLoading = channelViewModel.isLoading.value,
                                channelError = channelViewModel.channelError.value,
                            )
                            Log.w(
                                REMOTE_PLAYBACK_TAG,
                                "Failed to resolve live channel '${request.displayChannelId}' (code=$code, channelError=${channelViewModel.channelError.value})",
                            )
                            if (state.playbackState.failPlaybackOpenIntent(intent)) {
                                state.showToast(
                                    playbackOpenFailureToast(
                                        context.getString(playbackOpenFailureMessage(request)),
                                        code,
                                    ),
                                )
                            }
                        }
                        nhkExclusionRepository.isExcluded(channel) -> {
                            state.playbackState.failPlaybackOpenIntent(intent)
                        }
                        state.playbackState.completePlaybackOpenIntent(intent) -> {
                            state.bringRemotePlaybackToFront()
                            currentOnRemotePlaybackOpened(request.source == PlaybackOpenSource.Remote)
                            state.playbackState.enterLive(channel)
                            homeViewModel.saveLastChannel(channel)
                        }
                    }
                }
                is PlaybackOpenRequest.Recording -> {
                    when (val lookup = recordViewModel.lookupProgramForOpen(request.recordedProgramId)) {
                        is ProgramOpenLookup.Found -> {
                            val program = lookup.program
                            val positionSeconds = request.positionSeconds
                                ?: recordViewModel.resumePositionSeconds(program)
                            if (nhkExclusionRepository.isExcluded(program)) {
                                state.playbackState.failPlaybackOpenIntent(intent)
                            } else if (state.playbackState.completePlaybackOpenIntent(intent)) {
                                state.bringRemotePlaybackToFront()
                                currentOnRemotePlaybackOpened(request.source == PlaybackOpenSource.Remote)
                                val positionMs = (positionSeconds * 1_000).toLong().coerceAtLeast(0L)
                                if (!state.playbackState.beginRecordedSwitch(program, positionMs, PlaybackSwitchReason.RemoteOpen)) {
                                    state.playbackState.enterRecorded(program, positionMs)
                                }
                            }
                        }
                        ProgramOpenLookup.Excluded -> {
                            state.playbackState.failPlaybackOpenIntent(intent)
                        }
                        ProgramOpenLookup.NotFound -> {
                            Log.w(
                                REMOTE_PLAYBACK_TAG,
                                "Recorded program ${request.recordedProgramId} was not found on server",
                            )
                            if (state.playbackState.failPlaybackOpenIntent(intent)) {
                                state.showToast(
                                    playbackOpenFailureToast(
                                        context.getString(playbackOpenFailureMessage(request)),
                                        "RECORDING_NOT_FOUND",
                                    ),
                                )
                            }
                        }
                        is ProgramOpenLookup.Failure -> {
                            Log.w(
                                REMOTE_PLAYBACK_TAG,
                                "Failed to resolve recorded program ${request.recordedProgramId} (code=${lookup.failure.code})",
                            )
                            if (state.playbackState.failPlaybackOpenIntent(intent)) {
                                state.showToast(
                                    playbackOpenFailureToast(
                                        context.getString(playbackOpenFailureMessage(request)),
                                        lookup.failure.code,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(deepLinkRequests) {
        deepLinkRequests.collect { request ->
            state.hasAppliedStartupChannel = true
            if (!state.hasEvaluatedStartupGate || currentIsProfileGateLocked || state.isProfilePickerOpen) {
                state.pendingDeepLinkWhileLocked = request
            } else {
                state.playbackState.dismissPlayerOverlaysForRemoteControl()
                openPlayback(request)
            }
        }
    }

    LaunchedEffect(
        state.hasEvaluatedStartupGate,
        isProfileGateLocked,
        state.isProfilePickerOpen,
        state.pendingDeepLinkWhileLocked,
    ) {
        if (state.hasEvaluatedStartupGate && !isProfileGateLocked && !state.isProfilePickerOpen) {
            val pending = state.pendingDeepLinkWhileLocked ?: return@LaunchedEffect
            state.pendingDeepLinkWhileLocked = null
            state.hasAppliedStartupChannel = true
            state.playbackState.dismissPlayerOverlaysForRemoteControl()
            openPlayback(pending)
        }
    }

    LaunchedEffect(remoteControlViewModel) {
        coroutineScope {
        var pendingPlay: Job? = null
        suspend fun handleOpen(command: JellyfinRemoteCommand.Open) {
            val intent = state.playbackState.beginPlaybackOpenIntent()
            if (command.command == "PlayNow") {
                delay(180L)
                val current = state.playbackState.jellyfinAudioPlayback
                val index = command.startIndex
                if (current != null && command.itemIds == current.queue.map { it.id } &&
                    index in current.queue.indices && index != current.currentIndex) {
                    if (!state.playbackState.completePlaybackOpenIntent(intent)) return
                    state.hasAppliedStartupChannel = true
                    state.playbackState.dismissPlayerOverlaysForRemoteControl()
                    state.bringRemotePlaybackToFront()
                    currentOnRemotePlaybackOpened(true)
                    state.playbackState.switchAudioTrack(index, command.positionMs)
                    return
                }
            }
            val items = try {
                remoteControlViewModel.resolveJellyfinItems(command.itemIds)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (state.playbackState.failPlaybackOpenIntent(intent)) {
                    state.showToast(context.getString(R.string.components_jellyfin_open_error, error.message))
                }
                return
            }
            if (!state.playbackState.completePlaybackOpenIntent(intent)) return
            if (items.isEmpty() || items.any { it.isAudio != items.first().isAudio }) {
                state.showToast(context.getString(R.string.components_jellyfin_mixed_open))
                return
            }
            if (command.command == "PlayNext" || command.command == "PlayLast") {
                if (state.playbackState.enqueueJellyfin(items, next = command.command == "PlayNext")) return
                if (state.playbackState.jellyfinPlayback != null || state.playbackState.jellyfinAudioPlayback != null) {
                    state.showToast(context.getString(R.string.components_jellyfin_mixed_queue))
                    return
                }
            }
            val playbackItems = if (command.command == "PlayShuffle") items.shuffled() else items
            val index = if (command.command == "PlayShuffle") 0 else command.startIndex.coerceIn(0, playbackItems.lastIndex)
            state.hasAppliedStartupChannel = true
            state.playbackState.dismissPlayerOverlaysForRemoteControl()
            state.bringRemotePlaybackToFront()
            currentOnRemotePlaybackOpened(true)
            if (playbackItems[index].isAudio) {
                state.playbackState.enterJellyfinAudio(playbackItems, startIndex = index, initialPositionMs = command.positionMs, reuseAudioPlayer = true)
            } else {
                state.playbackState.enterJellyfin(playbackItems[index], episodes = playbackItems, initialPositionMs = command.positionMs)
            }
        }
        remoteControlViewModel.jellyfinClient.commands.collect { command ->
            if (command is JellyfinRemoteCommand.Message) {
                remoteMessage = command
                return@collect
            }
            if (command !is JellyfinRemoteCommand.Open && state.playbackState.isPlaybackActive) {
                currentOnRemotePlaybackInteraction()
            }
            if (command !is JellyfinRemoteCommand.Open) return@collect
            if (command.command == "PlayNow") {
                pendingPlay?.cancel()
                pendingPlay = launch { handleOpen(command) }
            } else {
                pendingPlay?.join()
                handleOpen(command)
            }
        }
        }
    }

    // HonomiTV Web クライアントで選択されたライブ放送・録画番組を、既存の再生状態へ直接引き渡す。
    // 再生開始後の操作は既存の Android MediaSession / Cast 経路へ任せ、独自制御を重複実装しない。
    LaunchedEffect(remoteControlViewModel) {
        remoteControlViewModel.client.commands.collect { command ->
            if (state.playbackState.isPlaybackActive && command !is HonomiRemoteCommand.OpenLive &&
                command !is HonomiRemoteCommand.OpenRecording && command !is HonomiRemoteCommand.SelectSource) {
                currentOnRemotePlaybackInteraction()
            }
            // 視聴者はテレビの前にいないので、再生を動かすコマンドが来たら開きっぱなしのメニューを畳む。
            // 特に再生終了後のおすすめメニューは自動では消えず、Web UI から再生を再開しても
            // 本編がメニューに隠れたままになってしまう。
            if (shouldDismissPlayerOverlaysForRemoteCommand(command)) {
                state.playbackState.dismissPlayerOverlaysForRemoteControl()
            }
            when (command) {
                is HonomiRemoteCommand.SelectSource -> {
                    if (command.sourceId == KOMOREBI_SELF_SOURCE_ID) {
                        val isOnTifInput = (state.playbackState.renderPlaybackTarget as? PlaybackTarget.Live)
                            ?.channel?.id?.startsWith("tif:") == true
                        if (isOnTifInput) {
                            state.playbackState.leavePlayback(returningFromPlayer = false)
                            remoteControlViewModel.client.sendState(contentType = "Idle")
                        }
                        remoteControlViewModel.client.reportSourceResult(command.commandId, true, null)
                    } else {
                        val channel = remoteInputs?.channels?.get(command.sourceId)
                        if (channel == null) {
                            remoteControlViewModel.client.reportSourceResult(command.commandId, false, "SOURCE_UNAVAILABLE")
                        } else {
                            val contentType = if (com.beeregg2001.komorebi.ui.live.usesLiveOsd(channel.id, channel.type)) "Live" else "Input"
                            remoteControlViewModel.client.sendState(contentType = contentType, title = channel.name, isBuffering = true)
                            remoteControlViewModel.client.reportInputSignal(channel.id, "Loading", null)
                            state.bringRemotePlaybackToFront()
                            currentOnRemotePlaybackOpened(true)
                            state.playbackState.enterLive(channel)
                            homeViewModel.saveLastChannel(channel)
                            remoteControlViewModel.client.reportSourceResult(command.commandId, true, null)
                        }
                    }
                }
                is HonomiRemoteCommand.OpenLive -> {
                    openPlayback(
                        PlaybackOpenRequest.Live(
                            displayChannelId = command.displayChannelId,
                            source = PlaybackOpenSource.Remote,
                        )
                    )
                }
                is HonomiRemoteCommand.OpenRecording -> {
                    openPlayback(
                        PlaybackOpenRequest.Recording(
                            recordedProgramId = command.recordedProgramId,
                            positionSeconds = command.positionSeconds,
                            source = PlaybackOpenSource.Remote,
                        )
                    )
                }
                // CM スキップ設定は再生セッションではなくアプリ全体の設定なので、
                // 再生画面が開いていなくても反映できるようここで受ける。
                is HonomiRemoteCommand.EnableTemporaryNHKHide -> {
                    try {
                        if (!remoteControlViewModel.client.wasNHKCommandApplied(command.commandId)) {
                            nhkExclusionRepository.enableTemporaryNHKHide()
                        }
                        excludeCurrentNHKContent(
                            state = state,
                            nhkExclusionRepository = nhkExclusionRepository,
                            onSendIdleState = { remoteControlViewModel.client.sendState(contentType = "Idle") },
                        )
                        withFrameNanos { }
                        remoteControlViewModel.client.reportNHKExclusionResult(command.commandId, applied = true)
                    } catch (failure: Exception) {
                        if (failure is CancellationException) throw failure
                        remoteControlViewModel.client.reportNHKExclusionResult(command.commandId, applied = false)
                        state.showToast(context.getString(R.string.components_nhk_save_failed))
                    }
                }
                is HonomiRemoteCommand.SetCMSkipMode -> {
                    settingsViewModel.setCmSkipMode(command.mode)
                    state.showToast(context.getString(R.string.components_cm_skip, command.mode.displayLabel))
                }
                is HonomiRemoteCommand.SetSleepTimer -> {
                    when (command.mode) {
                        com.beeregg2001.komorebi.data.remote.HonomiRemoteSleepTimerMode.OFF -> {
                            remoteControlViewModel.sleepTimerManager.cancel()
                            state.showToast(context.getString(R.string.player_sleep_timer_cancelled_toast))
                        }
                        com.beeregg2001.komorebi.data.remote.HonomiRemoteSleepTimerMode.END_OF_PROGRAM -> {
                            val next = remoteControlViewModel.sleepTimerManager.setEndOfProgram()
                            val label = next.formatLabel(context)
                            if (label != null) {
                                state.showToast(context.getString(R.string.player_sleep_timer_set_toast, label))
                            }
                        }
                        com.beeregg2001.komorebi.data.remote.HonomiRemoteSleepTimerMode.DURATION -> {
                            val minutes = command.minutes ?: 30
                            val next = remoteControlViewModel.sleepTimerManager.setMinutes(minutes)
                            val label = next.formatLabel(context)
                            if (label != null) {
                                state.showToast(context.getString(R.string.player_sleep_timer_set_toast, label))
                            }
                        }
                    }
                }
                HonomiRemoteCommand.Play,
                HonomiRemoteCommand.Pause,
                HonomiRemoteCommand.Stop,
                HonomiRemoteCommand.NextTrack,
                HonomiRemoteCommand.PreviousTrack,
                is HonomiRemoteCommand.SeekRelative,
                is HonomiRemoteCommand.SeekTo,
                is HonomiRemoteCommand.SkipChapter,
                HonomiRemoteCommand.SkipCM,
                HonomiRemoteCommand.VolumeUp,
                HonomiRemoteCommand.VolumeDown,
                HonomiRemoteCommand.VolumeMute,
                is HonomiRemoteCommand.SetVolume,
                HonomiRemoteCommand.CycleAudioTrack,
                HonomiRemoteCommand.ToggleSubtitle,
                HonomiRemoteCommand.CycleSubtitleLanguage,
                is HonomiRemoteCommand.SetPlaybackSpeed,
                HonomiRemoteCommand.CyclePlaybackSpeed,
                HonomiRemoteCommand.ToggleKaraoke,
                HonomiRemoteCommand.ToggleLCrop,
                HonomiRemoteCommand.TakeCapture,
                HonomiRemoteCommand.ToggleComment,
                HonomiRemoteCommand.ToggleScreenOff,
                is HonomiRemoteCommand.DataBroadcastKey -> Unit
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun MainRootAiConciergeEffect(
    enabled: Boolean,
    state: MainRootState,
    tabs: List<String>,
    channelViewModel: ChannelViewModel,
    epgViewModel: EpgViewModel,
    homeViewModel: HomeViewModel,
    recordViewModel: RecordViewModel,
    reserveViewModel: ReserveViewModel,
    aiConciergeViewModel: AiConciergeViewModel?,
    onCloseAiConcierge: (restoreFocus: Boolean) -> Unit,
) {
    if (!enabled || aiConciergeViewModel == null) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentTabs by rememberUpdatedState(tabs)
    val currentOnCloseAiConcierge by rememberUpdatedState(onCloseAiConcierge)

    LaunchedEffect(Unit) {
        aiConciergeViewModel.pendingAction.collect { action ->
            when (action) {
                is AiConciergeAction.PlayLive -> {
                    currentOnCloseAiConcierge(false)
                    val target = channelViewModel.groupedChannels.value.values.flatten()
                        .find { it.id == action.channelId }
                    if (target != null) {
                        state.playbackState.isPlayerMiniListOpen = false
                        state.playbackState.playerIsSubMenuOpen = false
                        state.playbackState.isPlayerSubMenuOpen = false
                        state.playbackState.isPlayerSceneSearchOpen = false
                        state.playbackState.enterLive(target)
                        homeViewModel.saveLastChannel(target)
                    }
                }

                is AiConciergeAction.PlayRecorded -> {
                    currentOnCloseAiConcierge(false)
                    val target =
                        recordViewModel.recentRecordings.value.find { it.id == action.videoId }
                    if (target != null) {
                        state.playbackState.isPlayerMiniListOpen = false
                        state.playbackState.playerIsSubMenuOpen = false
                        state.playbackState.isPlayerSubMenuOpen = false
                        state.playbackState.isPlayerSceneSearchOpen = false
                        state.playbackState.enterRecorded(target)
                    }
                }

                is AiConciergeAction.SearchEpg -> {
                    currentOnCloseAiConcierge(false)
                    val isOnlyDate =
                        action.keyword.isBlank() && action.genre.isBlank() && action.date.isNotBlank() && !action.isLiveOnly && action.channelName.isBlank()
                    if (isOnlyDate) {
                        try {
                            val parsedDate = LocalDate.parse(action.date.replace("/", "-"))
                            val jumpTime = OffsetDateTime.now().withYear(parsedDate.year)
                                .withMonth(parsedDate.monthValue)
                                .withDayOfMonth(parsedDate.dayOfMonth).withHour(4).withMinute(0)
                                .withSecond(0).withNano(0)
                            epgViewModel.updateTargetTime(jumpTime)
                            val tabIndex = currentTabs.indexOf("番組表")
                            if (tabIndex != -1) state.currentTabIndex = tabIndex
                            state.showToast(context.getString(R.string.components_epg_date, action.date))
                        } catch (e: Exception) {
                            state.showToast(context.getString(R.string.components_invalid_date))
                        }
                    } else {
                        epgViewModel.executeSearch(
                            action.keyword,
                            action.genre,
                            action.date,
                            action.isLiveOnly,
                            action.channelName,
                        )
                        val tabIndex = currentTabs.indexOf("番組表")
                        if (tabIndex != -1) state.currentTabIndex = tabIndex
                        state.showToast(
                            if (action.keyword.isNotBlank()) context.getString(R.string.components_keyword_search, action.keyword) else context.getString(R.string.components_show_search)
                        )
                    }
                }

                is AiConciergeAction.SearchRecord -> {
                    currentOnCloseAiConcierge(false)
                    val tabIndex = currentTabs.indexOf("ビデオ")
                    if (tabIndex != -1) {
                        state.currentTabIndex = tabIndex
                        state.isRecordListOpen = true
                        if (action.keyword.isNotBlank()) recordViewModel.searchRecordings(
                            action.keyword.split(",").firstOrNull()?.trim() ?: ""
                        )
                        if (action.genre.isNotBlank()) recordViewModel.updateGenre(action.genre)
                        state.showToast(
                            if (action.keyword.isNotBlank()) context.getString(R.string.components_record_search, action.keyword.split(",").firstOrNull()) else context.getString(R.string.components_show_recordings)
                        )
                    } else state.showToast(
                        context.getString(R.string.components_record_search_unavailable)
                    )
                }

                is AiConciergeAction.ReqEpgSearch -> {
                    scope.launch {
                        val results = epgViewModel.searchSilently(
                            action.keyword,
                            action.genre,
                            action.date,
                            action.isLiveOnly,
                            action.channelName,
                        )
                        aiConciergeViewModel.submitSilentSearchResult(action.keyword, results)
                    }
                }

                is AiConciergeAction.ReqRecSearch -> {
                    scope.launch {
                        val allRecs = recordViewModel.recentRecordings.value
                        val keywords =
                            action.keyword.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        val results = allRecs.filter { program ->
                            val matchKeyword = keywords.isEmpty() || keywords.any { kw ->
                                program.title.contains(kw, ignoreCase = true) ||
                                    program.description.contains(kw, ignoreCase = true)
                            }
                            val matchGenre = action.genre.isBlank() || program.genres?.any { g ->
                                g.major.contains(action.genre)
                            } == true
                            matchKeyword && matchGenre
                        }
                        aiConciergeViewModel.submitSilentRecordSearchResult(action.keyword, results)
                    }
                }

                is AiConciergeAction.ReserveSingle -> {
                    currentOnCloseAiConcierge(true)
                    reserveViewModel.addReserve(action.programId) { result ->
                        when (result) {
                            SingleReservationResult.Success ->
                                state.showToast(context.getString(R.string.components_reservation_created))
                            is SingleReservationResult.Failure ->
                                state.showToast("${result.failure.message} [${result.failure.code}]")
                            SingleReservationResult.AlreadySubmitting -> Unit
                        }
                    }
                }

                is AiConciergeAction.ReserveAuto -> {
                    currentOnCloseAiConcierge(true)
                    reserveViewModel.addEpgReserve(
                        keyword = action.keyword,
                        networkId = 0,
                        transportStreamId = 0,
                        serviceId = 0,
                        daysOfWeek = setOf(0, 1, 2, 3, 4, 5, 6),
                        startHour = 0,
                        startMinute = 0,
                        endHour = 23,
                        endMinute = 59,
                        excludeKeyword = "",
                        isTitleOnly = false,
                        broadcastType = "GR,BS,BS4K,CS,SKY",
                        isFuzzySearch = true,
                        duplicateScope = "SameTitle",
                        priority = 3,
                        isEventRelay = true,
                        isExactRecord = true,
                        onSuccess = {
                            state.showToast(context.getString(R.string.components_auto_record_created, action.keyword))
                        },
                    )
                }
            }
        }
    }
}
