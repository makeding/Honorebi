package com.beeregg2001.komorebi.media

import android.media.AudioManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.beeregg2001.komorebi.data.remote.HonomiRemoteCommand
import com.beeregg2001.komorebi.data.remote.HonomiRemoteControlClient
import com.beeregg2001.komorebi.data.remote.JellyfinRemoteCommand
import com.beeregg2001.komorebi.data.remote.JellyfinRemoteControlClient
import com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop

internal val LocalSystemMediaSessionController = compositionLocalOf<SystemMediaSessionController?> { null }
internal val LocalSystemMediaSessionEpoch = compositionLocalOf<Long?> { null }
val LocalBackgroundAudioPlaybackEnabled = compositionLocalOf { false }
val LocalDeviceInteractive = compositionLocalOf { true }

internal fun shouldDispatchRemoteTransport(
    command: HonomiRemoteCommand,
    remoteContentType: String,
    isPlaybackSwitching: Boolean,
): Boolean = when (command) {
    HonomiRemoteCommand.Stop -> true
    HonomiRemoteCommand.Play,
    HonomiRemoteCommand.Pause -> !isPlaybackSwitching && remoteContentType != "Input"
    HonomiRemoteCommand.NextTrack,
    HonomiRemoteCommand.PreviousTrack -> !isPlaybackSwitching && (
        remoteContentType == "JellyfinAudio" || remoteContentType == "Jellyfin"
    )
    // シーク系は録画・SMB・Jellyfin音楽再生画面 (追いかけ再生を含む) が受け付ける。
    // 純ライブはシークがストリーム URL の再解決を伴い再生が一度途切れるため、ここでは対象外にしている。
    is HonomiRemoteCommand.SeekRelative,
    is HonomiRemoteCommand.SeekTo -> !isPlaybackSwitching && (
        remoteContentType == "Recorded" ||
            remoteContentType == "Smb" ||
            remoteContentType == "JellyfinAudio"
        )
    is HonomiRemoteCommand.SkipChapter,
    HonomiRemoteCommand.SkipCM -> !isPlaybackSwitching && remoteContentType == "Recorded"
    HonomiRemoteCommand.CycleAudioTrack,
    HonomiRemoteCommand.ToggleSubtitle,
    HonomiRemoteCommand.CycleSubtitleLanguage -> !isPlaybackSwitching && (remoteContentType == "Live" || remoteContentType == "Recorded" || remoteContentType == "Smb")
    is HonomiRemoteCommand.SetPlaybackSpeed,
    HonomiRemoteCommand.CyclePlaybackSpeed -> !isPlaybackSwitching && (
        remoteContentType == "Recorded" ||
            remoteContentType == "Smb" ||
            remoteContentType == "JellyfinAudio"
        )
    HonomiRemoteCommand.ToggleKaraoke -> !isPlaybackSwitching && remoteContentType == "JellyfinAudio"
    HonomiRemoteCommand.ToggleLCrop -> !isPlaybackSwitching && (
        remoteContentType == "Live" ||
            remoteContentType == "Recorded" ||
            remoteContentType == "Smb" ||
            remoteContentType == "Jellyfin"
        )
    HonomiRemoteCommand.TakeCapture,
    HonomiRemoteCommand.ToggleComment -> !isPlaybackSwitching && (remoteContentType == "Live" || remoteContentType == "Recorded")
    HonomiRemoteCommand.ToggleScreenOff -> !isPlaybackSwitching && (
        remoteContentType == "Live" ||
            remoteContentType == "Recorded" ||
            remoteContentType == "Smb" ||
            remoteContentType == "Jellyfin" ||
            remoteContentType == "JellyfinAudio"
        )
    is HonomiRemoteCommand.SetSleepTimer -> false
    is HonomiRemoteCommand.DataBroadcastKey -> !isPlaybackSwitching && (remoteContentType == "Live" || remoteContentType == "Recorded")
    HonomiRemoteCommand.VolumeUp,
    HonomiRemoteCommand.VolumeDown,
    HonomiRemoteCommand.VolumeMute,
    is HonomiRemoteCommand.SetVolume -> true
    // 画面遷移と CM スキップ設定の変更は再生セッションではなくアプリ全体の状態を触るため、
    // MainRootScreen 側のコレクターが担当する。
    is HonomiRemoteCommand.OpenLive,
    is HonomiRemoteCommand.SelectSource,
    is HonomiRemoteCommand.OpenRecording,
    is HonomiRemoteCommand.SetCMSkipMode,
    is HonomiRemoteCommand.EnableTemporaryNHKHide -> false
}

internal fun shouldDispatchJellyfinTransport(
    command: String,
    remoteContentType: String,
    isPlaybackSwitching: Boolean,
): Boolean = when (command) {
    "Stop" -> true
    "Pause",
    "Unpause",
    "PlayPause" -> !isPlaybackSwitching && remoteContentType != "Input"
    "Seek",
    "Rewind",
    "FastForward" -> !isPlaybackSwitching && (
        remoteContentType == "Jellyfin" ||
            remoteContentType == "JellyfinAudio" ||
            remoteContentType == "Recorded" ||
            remoteContentType == "Smb"
        )
    "NextTrack",
    "PreviousTrack" -> !isPlaybackSwitching && (
        remoteContentType == "Jellyfin" ||
            remoteContentType == "JellyfinAudio"
        )
    else -> false
}

/** Provides one media-session owner for the current root playback epoch. */
@Composable
fun RootSystemMediaSessionHost(
    playbackSessionEpoch: Long?,
    remoteContentType: String,
    remoteSeriesId: Int? = null,
    displayChannelId: String? = null,
    recordedProgramId: Int? = null,
    isPlaybackSwitching: Boolean,
    remoteControlClient: HonomiRemoteControlClient,
    jellyfinRemoteControlClient: JellyfinRemoteControlClient,
    sleepTimerManager: SleepTimerManager? = null,
    remoteVolumeControlMode: RemoteVolumeControlMode = RemoteVolumeControlMode.DIRECT,
    backgroundAudioPlaybackEnabled: Boolean = false,
    isDeviceInteractive: Boolean = true,
    isDeviceInteractiveFlow: StateFlow<Boolean>? = null,
    isBackgroundAudioPlaybackEnabledNow: (() -> Boolean)? = null,
    currentPlaybackEpochNow: (() -> Long?)? = null,
    currentContentTypeNow: (() -> String)? = null,
    currentSeriesIdNow: (() -> Int?)? = null,
    isPlaybackSwitchingNow: (() -> Boolean)? = null,
    onSystemPlaybackSnapshotChanged: ((isPlaying: Boolean, canSeek: Boolean) -> Unit)? = null,
    onRegisterTransportActions: ((
        togglePlayPause: () -> Unit,
        seekRelativeMs: (Long) -> Unit,
        stop: () -> Unit,
    ) -> Unit)? = null,
    onRegisterAudioTransportActions: ((
        togglePlayPause: () -> Unit,
        previous: () -> Unit,
        next: () -> Unit,
        stop: () -> Unit,
    ) -> Unit)? = null,
    onRegisterPositionReader: (((() -> Long?)?) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val controller = remember(context) { SystemMediaSessionController(context) }
    val currentRegisterPositionReader by rememberUpdatedState(onRegisterPositionReader)
    DisposableEffect(controller) {
        currentRegisterPositionReader?.invoke {
            controller.playbackState()?.positionSeconds?.let { (it * 1_000.0).toLong() }
        }
        onDispose { currentRegisterPositionReader?.invoke(null) }
    }
    val audioManager = remember(context) { context.getSystemService(AudioManager::class.java) }
    val currentVolumeControlMode by rememberUpdatedState(remoteVolumeControlMode)
    val volumeScope = rememberCoroutineScope()
    val volumeController = remember(audioManager, volumeScope, remoteControlClient) {
        RemoteVolumeController(
            backend = AndroidSystemVolumeBackend(audioManager),
            scope = volumeScope,
            modeProvider = { currentVolumeControlMode },
            onVolumeChanged = { level, muted ->
                remoteControlClient.updateVolumeState(volumeLevel = level, isMuted = muted)
            },
        )
    }
    DisposableEffect(volumeController) {
        onDispose { volumeController.cancelPendingRamp() }
    }
    val currentContentType by rememberUpdatedState(remoteContentType)
    val currentSeriesId by rememberUpdatedState(remoteSeriesId)
    val channelId by rememberUpdatedState(displayChannelId)
    val recordingId by rememberUpdatedState(recordedProgramId)
    val currentPlaybackSwitching by rememberUpdatedState(isPlaybackSwitching)
    val currentBackgroundAudioEnabled by rememberUpdatedState(backgroundAudioPlaybackEnabled)
    val currentIsDeviceInteractive by rememberUpdatedState(isDeviceInteractive)
    val currentInteractiveFlow by rememberUpdatedState(isDeviceInteractiveFlow)
    val currentPlaybackEpoch by rememberUpdatedState(playbackSessionEpoch)
    val currentSnapshotCallback by rememberUpdatedState(onSystemPlaybackSnapshotChanged)

    fun sendCurrentState() {
        val liveContentType = currentContentTypeNow?.invoke() ?: currentContentType
        val liveSeriesId = currentSeriesIdNow?.invoke() ?: currentSeriesId
        val livePlaybackSwitching = isPlaybackSwitchingNow?.invoke() ?: currentPlaybackSwitching
        val liveBackgroundAudioEnabled =
            isBackgroundAudioPlaybackEnabledNow?.invoke() ?: currentBackgroundAudioEnabled
        val livePlaybackEpoch = currentPlaybackEpochNow?.invoke() ?: currentPlaybackEpoch

        val state = controller.playbackState()
        val isPlaying = state?.isPlaying ?: false
        val canSeek = !livePlaybackSwitching &&
            (liveContentType == "Recorded" ||
                liveContentType == "LocalFile" ||
                liveContentType == "Smb" ||
                liveContentType == "JellyfinAudio") &&
            state?.canSeek == true
        currentSnapshotCallback?.invoke(isPlaying, canSeek)
        BackgroundPlaybackService.sync(
            context = context,
            active = liveBackgroundAudioEnabled && livePlaybackEpoch != null,
            title = state?.title.orEmpty(),
            subtitle = state?.subtitle.orEmpty(),
            isPlaying = isPlaying,
            hasPrevious = state?.hasPrevious == true,
            hasNext = state?.hasNext == true,
        )
        // 外部入力 (HDMI / Aux 等) は SystemMediaSession を持たず TifLivePlayerScreen 側が
        // contentType="Input" と input_signal を直接通知するため、5秒周期ポーリングで Idle 上書きしない。
        if (liveContentType == "Input") return
        if (liveContentType == "LocalFile") {
            remoteControlClient.sendState(contentType = "Idle")
            return
        }
        val sleepTimerState = sleepTimerManager?.state?.value
        remoteControlClient.sendState(
            contentType = if (state == null) "Idle" else liveContentType,
            displayChannelId = channelId,
            recordedProgramId = recordingId.takeUnless { livePlaybackSwitching },
            title = state?.title,
            subtitle = state?.subtitle,
            artworkUrl = state?.artworkUrl,
            artworkData = state?.artworkData,
            isPlaying = isPlaying,
            isBuffering = livePlaybackSwitching || state?.isBuffering == true,
            positionSeconds = state?.positionSeconds,
            durationSeconds = state?.durationSeconds,
            canSeek = canSeek,
            playbackRate = state?.playbackRate,
            isChasePlayback = state?.isChasePlayback == true,
            chapters = state?.chapters ?: emptyList(),
            cmSkipMode = state?.cmSkipMode,
            seriesId = if (state == null || liveContentType != "Recorded") null else liveSeriesId,
            audioMode = state?.audioMode,
            isSubtitleEnabled = state?.isSubtitleEnabled,
            subtitleLanguageId = state?.subtitleLanguageId,
            subtitleLanguages = state?.subtitleLanguages ?: emptyList(),
            canChangeSpeed = state?.canChangeSpeed == true,
            isDataBroadcastingAvailable = state?.isDataBroadcastingAvailable == true,
            isDataBroadcastingActive = state?.isDataBroadcastingActive == true,
            isKaraokeEnabled = state?.isKaraokeEnabled == true,
            isLCropEnabled = state?.isLCropEnabled == true,
            isCommentEnabled = state?.isCommentEnabled,
            isScreenOff = state?.isScreenOff == true,
            sleepTimerMode = sleepTimerState?.mode?.toRemoteValue() ?: "Off",
            sleepTimerRemainingSeconds = if (sleepTimerState?.mode == SleepTimerMode.MINUTES) sleepTimerState.remainingSeconds else null,
            hasPrevious = state?.hasPrevious == true,
            hasNext = state?.hasNext == true,
            volumeLevel = volumeController.currentVolumePercent(),
            isMuted = volumeController.isMuted(),
        )
    }

    DisposableEffect(controller) {
        BackgroundPlaybackService.onTogglePlayPauseRequested = { controller.togglePlayPause() }
        BackgroundPlaybackService.onPreviousRequested = { controller.skipToPrevious() }
        BackgroundPlaybackService.onNextRequested = { controller.skipToNext() }
        BackgroundPlaybackService.onStopRequested = {
            val interactive = currentInteractiveFlow?.value ?: currentIsDeviceInteractive
            if (interactive) {
                val epochToClose = currentPlaybackEpochNow?.invoke() ?: currentPlaybackEpoch
                controller.stop()
                epochToClose?.let(controller::closeEpoch)
            }
        }
        onRegisterTransportActions?.invoke(
            { controller.togglePlayPause() },
            { deltaMs -> controller.seekRelative(deltaMs) },
            { controller.stop() },
        )
        onRegisterAudioTransportActions?.invoke(
            { controller.togglePlayPause() },
            { controller.skipToPrevious() },
            { controller.skipToNext() },
            {
                val epochToClose = currentPlaybackEpochNow?.invoke() ?: currentPlaybackEpoch
                controller.stop()
                epochToClose?.let(controller::closeEpoch)
            },
        )
        onDispose {
            BackgroundPlaybackService.onTogglePlayPauseRequested = null
            BackgroundPlaybackService.onPreviousRequested = null
            BackgroundPlaybackService.onNextRequested = null
            BackgroundPlaybackService.onStopRequested = null
            BackgroundPlaybackService.sync(context, active = false)
        }
    }

    LaunchedEffect(backgroundAudioPlaybackEnabled, playbackSessionEpoch, remoteSeriesId) {
        sendCurrentState()
    }

    LaunchedEffect(controller, isDeviceInteractiveFlow) {
        isDeviceInteractiveFlow?.drop(1)?.collect { interactive ->
            if (!interactive) {
                controller.pause()
                sendCurrentState()
            }
        }
    }

    LaunchedEffect(controller, remoteControlClient) {
        remoteControlClient.commands.collect { command ->
            val liveContentType = currentContentTypeNow?.invoke() ?: currentContentType
            val livePlaybackSwitching = isPlaybackSwitchingNow?.invoke() ?: currentPlaybackSwitching
            if (!shouldDispatchRemoteTransport(command, liveContentType, livePlaybackSwitching)) return@collect
            when (command) {
                HonomiRemoteCommand.Play -> controller.play()
                HonomiRemoteCommand.Pause -> controller.pause()
                HonomiRemoteCommand.Stop -> controller.stop()
                HonomiRemoteCommand.NextTrack -> controller.skipToNext()
                HonomiRemoteCommand.PreviousTrack -> controller.skipToPrevious()
                // シーク系の「録画再生中か」の判定は上の shouldDispatchRemoteTransport() に一本化している。
                // この collect は LaunchedEffect のキーが変わらない限り作り直されないため、
                // ここで引数の remoteContentType を読むと画面を開く前の古い値のまま固定されてしまう
                // (再生状態を追えるのは rememberUpdatedState 経由の currentContentType だけ)。
                is HonomiRemoteCommand.SeekRelative -> controller.seekRelative((command.deltaSeconds * 1_000).toLong())
                is HonomiRemoteCommand.SeekTo -> controller.seekTo((command.positionSeconds * 1_000).toLong())
                is HonomiRemoteCommand.SkipChapter -> controller.skipChapter(command.direction)
                HonomiRemoteCommand.SkipCM -> controller.skipCM()
                HonomiRemoteCommand.CycleAudioTrack -> controller.cycleAudioTrack()
                HonomiRemoteCommand.ToggleSubtitle -> controller.toggleSubtitle()
                HonomiRemoteCommand.CycleSubtitleLanguage -> controller.cycleSubtitleLanguage()
                is HonomiRemoteCommand.SetPlaybackSpeed -> controller.setPlaybackSpeed(command.speed)
                HonomiRemoteCommand.CyclePlaybackSpeed -> controller.cyclePlaybackSpeed()
                HonomiRemoteCommand.ToggleKaraoke -> controller.toggleKaraoke()
                HonomiRemoteCommand.ToggleLCrop -> controller.toggleLCrop()
                HonomiRemoteCommand.TakeCapture -> controller.takeCapture()
                HonomiRemoteCommand.ToggleComment -> controller.toggleComment()
                HonomiRemoteCommand.ToggleScreenOff -> controller.toggleScreenOff()
                is HonomiRemoteCommand.SetSleepTimer -> Unit
                is HonomiRemoteCommand.DataBroadcastKey -> controller.dispatchDataBroadcastKey(command.key)
                HonomiRemoteCommand.VolumeUp -> volumeController.volumeUp()
                HonomiRemoteCommand.VolumeDown -> volumeController.volumeDown()
                HonomiRemoteCommand.VolumeMute -> volumeController.toggleMute()
                is HonomiRemoteCommand.SetVolume -> volumeController.setVolumePercent(command.volume)
                is HonomiRemoteCommand.OpenLive,
                is HonomiRemoteCommand.SelectSource,
                is HonomiRemoteCommand.OpenRecording,
                is HonomiRemoteCommand.SetCMSkipMode,
                is HonomiRemoteCommand.EnableTemporaryNHKHide -> Unit
            }
        }
    }

    LaunchedEffect(controller, jellyfinRemoteControlClient) {
        jellyfinRemoteControlClient.commands.collect { command ->
            when (command) {
                is JellyfinRemoteCommand.Transport -> {
                    val content = currentContentTypeNow?.invoke() ?: currentContentType
                    val switching = isPlaybackSwitchingNow?.invoke() ?: currentPlaybackSwitching
                    if (!shouldDispatchJellyfinTransport(command.command, content, switching)) return@collect
                    when (command.command) {
                        "Stop" -> controller.stop()
                        "Pause" -> controller.pause()
                        "Unpause" -> controller.play()
                        "PlayPause" -> controller.togglePlayPause()
                        "Seek" -> command.positionMs?.let(controller::seekTo)
                        "NextTrack" -> controller.skipToNext()
                        "PreviousTrack" -> controller.skipToPrevious()
                        "Rewind" -> controller.seekRelative(-10_000)
                        "FastForward" -> controller.seekRelative(30_000)
                    }
                    sendCurrentState()
                }
                is JellyfinRemoteCommand.General -> when (command.command) {
                    "VolumeUp" -> volumeController.volumeUp()
                    "VolumeDown" -> volumeController.volumeDown()
                    "ToggleMute" -> volumeController.toggleMute()
                    "Mute" -> volumeController.mute()
                    "Unmute" -> volumeController.unmute()
                    "SetVolume" -> command.argument?.toIntOrNull()?.let { level ->
                        volumeController.setVolumePercent(level)
                    }
                }
                is JellyfinRemoteCommand.Open -> Unit
                is JellyfinRemoteCommand.Message -> Unit
            }
        }
    }

    LaunchedEffect(controller, remoteControlClient, remoteContentType, playbackSessionEpoch) {
        while (true) {
            sendCurrentState()
            delay(5_000)
        }
    }

    // プレイヤーの外部更新は即時通知し、上記の5秒周期送信は位置更新と取りこぼしの補完に限定する。
    DisposableEffect(controller, remoteControlClient, remoteContentType, playbackSessionEpoch) {
        controller.setPlaybackStateChangedListener(::sendCurrentState)
        onDispose {
            controller.setPlaybackStateChangedListener(null)
        }
    }

    // Parent effects are installed before the child SystemMediaSession effects,
    // so an attachment can only acquire the epoch that currently owns the root.
    DisposableEffect(controller, playbackSessionEpoch) {
        playbackSessionEpoch?.let(controller::openEpoch)
        onDispose {
            playbackSessionEpoch?.let(controller::closeEpoch)
        }
    }

    CompositionLocalProvider(
        LocalSystemMediaSessionController provides controller,
        LocalSystemMediaSessionEpoch provides playbackSessionEpoch,
        LocalBackgroundAudioPlaybackEnabled provides backgroundAudioPlaybackEnabled,
        LocalDeviceInteractive provides isDeviceInteractive,
        content = content,
    )
}
