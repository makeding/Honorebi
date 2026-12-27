package com.beeregg2001.komorebi.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.media3.common.C
import androidx.media3.common.Player
import com.beeregg2001.komorebi.media.LocalDeviceInteractive
import kotlinx.coroutines.delay

/**
 * Tracks screen-off overlay state and automatically clears it when the device
 * becomes non-interactive or enters Picture-in-Picture mode.
 */
@Composable
internal fun rememberPlayerScreenOffState(isPiPMode: Boolean): MutableState<Boolean> {
    val screenOffState = remember { mutableStateOf(false) }
    val isDeviceInteractive = LocalDeviceInteractive.current
    LaunchedEffect(isDeviceInteractive, isPiPMode) {
        if (!isDeviceInteractive || isPiPMode) {
            screenOffState.value = false
        }
    }
    return screenOffState
}

/** Disables or enables the player's video track renderer in sync with [isScreenOff]. */
@Composable
internal fun PlayerScreenOffVideoTrackEffect(
    player: Player,
    isScreenOff: Boolean,
) {
    LaunchedEffect(player, isScreenOff) {
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, isScreenOff)
            .build()
    }
}

/**
 * Applies the persisted playback speed string to both UI state and [player].
 * [key] allows screens whose player lifecycle is wrapped in a runtime object
 * to preserve their exact effect restart key.
 */
@Composable
internal fun PlayerPlaybackSpeedEffect(
    player: Player,
    savedSpeedStr: String,
    playbackSpeeds: List<Float>,
    onSpeedApplied: (Float) -> Unit,
    key: Any? = player,
) {
    val currentOnSpeedApplied by rememberUpdatedState(onSpeedApplied)
    LaunchedEffect(key, savedSpeedStr) {
        val saved = savedSpeedStr.toFloatOrNull()?.takeIf { it in playbackSpeeds } ?: 1.0f
        currentOnSpeedApplied(saved)
        player.setPlaybackSpeed(saved)
    }
}

/** Cancels any active directional seek gesture whenever player controls hide. */
@Composable
internal fun PlayerDirectionalSeekCancelEffect(
    showControls: Boolean,
    onCancel: () -> Unit,
) {
    val currentOnCancel by rememberUpdatedState(onCancel)
    LaunchedEffect(showControls) {
        if (!showControls) {
            currentOnCancel()
        }
    }
}

/**
 * Schedules automatic hiding of player controls while [enabled] is true,
 * restarting whenever [enabled], [delayMs], or [lastInteractionTime] changes.
 */
@Composable
internal fun PlayerControlsAutoHideEffect(
    enabled: Boolean,
    delayMs: Long = 5_000L,
    lastInteractionTime: Long,
    onAutoHide: () -> Unit,
) {
    val currentOnAutoHide by rememberUpdatedState(onAutoHide)
    LaunchedEffect(enabled, delayMs, lastInteractionTime) {
        if (enabled) {
            delay(delayMs)
            currentOnAutoHide()
        }
    }
}
