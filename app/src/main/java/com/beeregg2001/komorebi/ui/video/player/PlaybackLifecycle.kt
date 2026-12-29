package com.beeregg2001.komorebi.ui.video.player

import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import moe.huggy.honorebi.media.session.PlaybackLifecycleGuard
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import com.beeregg2001.komorebi.media.LocalBackgroundAudioPlaybackEnabled
import com.beeregg2001.komorebi.media.LocalDeviceInteractive

@Composable
internal fun EnforcePlaybackLifecycle(player: Player, pauseOnStandby: Boolean = true) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
    val keepPlaying by rememberUpdatedState(LocalBackgroundAudioPlaybackEnabled.current)
    val interactive = LocalDeviceInteractive.current

    DisposableEffect(player, lifecycle, powerManager, pauseOnStandby) {
        val guard = PlaybackLifecycleGuard(
            player, lifecycle, { powerManager.isInteractive }, { keepPlaying }, pauseOnStandby,
        )
        onDispose { guard.close() }
    }
    LaunchedEffect(player, interactive, pauseOnStandby) {
        if (pauseOnStandby && !interactive) player.pause()
    }
}
