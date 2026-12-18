package com.beeregg2001.komorebi.ui.video.player

import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import com.beeregg2001.komorebi.media.LocalBackgroundAudioPlaybackEnabled
import com.beeregg2001.komorebi.media.LocalDeviceInteractive

@Composable
internal fun EnforcePlaybackLifecycle(player: Player) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val powerManager = remember(context) { context.getSystemService(PowerManager::class.java) }
    val keepPlaying by rememberUpdatedState(LocalBackgroundAudioPlaybackEnabled.current)
    val interactive = LocalDeviceInteractive.current

    DisposableEffect(player, lifecycle, powerManager) {
        fun pauseIfBackground() {
            if (powerManager.isInteractive.not() ||
                (!keepPlaying && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
            ) player.pause()
        }
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) pauseIfBackground()
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) pauseIfBackground()
        }
        player.addListener(listener)
        lifecycle.addObserver(observer)
        if (player.playWhenReady) pauseIfBackground()
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
        }
    }
    LaunchedEffect(player, interactive) {
        if (!interactive) player.pause()
    }
}
