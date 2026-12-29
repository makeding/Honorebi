@file:OptIn(UnstableApi::class)

package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.viewmodel.LivePlayerViewModel

import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.beeregg2001.komorebi.common.JikkyoWordCounter
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel

/**
 * Owns Android lifecycle, connectivity, standby/screen-off, word-counter summary,
 * and pending chase/record action teardown effects for [LivePlayerScreen].
 */
@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun LiveLifecycleRecoveryEffects(
    tag: String,
    currentChannelItem: Channel,
    ps: LivePlayerState,
    livePlayerViewModel: LivePlayerViewModel,
    channelViewModel: ChannelViewModel,
    mainPlayer: ExoPlayer?,
    isNetworkAvailable: Boolean,
    isDeviceInteractive: Boolean,
    isPiPMode: Boolean,
    isScreenOff: Boolean,
    onScreenOffChange: (Boolean) -> Unit,
    isStoppedByLifecycle: () -> Boolean,
    onHasStoppedByLifecycleChange: (Boolean) -> Unit,
    keepPlayingInBackground: Boolean,
    powerManager: PowerManager?,
    lifecycleOwner: LifecycleOwner,
    commentWordCounterEnabled: Boolean,
    jikkyoWordCounter: JikkyoWordCounter,
    onShowToast: (String) -> Unit,
    onCancelPendingActions: () -> Unit,
    onDisposePendingActions: () -> Unit,
) {
    val uiContext = androidx.compose.ui.platform.LocalContext.current
    val currentKeepPlayingInBackground by rememberUpdatedState(keepPlayingInBackground)
    val currentOnShowToast by rememberUpdatedState(onShowToast)
    val currentCommentWordCounterEnabled by rememberUpdatedState(commentWordCounterEnabled)
    val currentOnCancelPendingActions by rememberUpdatedState(onCancelPendingActions)
    val currentOnDisposePendingActions by rememberUpdatedState(onDisposePendingActions)
    val currentIsStoppedByLifecycle by rememberUpdatedState(isStoppedByLifecycle)

    fun stopLiveForLifecycle(reason: String) {
        if (!currentIsStoppedByLifecycle()) {
            onHasStoppedByLifecycleChange(true)
            livePlayerViewModel.releasePlayers(reason)
        }
    }

    fun resumeLiveNow(reason: String) {
        Log.i(
            tag,
            "Live screen resuming ($reason): channel=${currentChannelItem.displayChannelId}"
        )
        onHasStoppedByLifecycleChange(false)
        ps.retryKey++
        if (ps.isDualDisplayMode) livePlayerViewModel.retryDual()
        channelViewModel.fetchChannels()
    }

    fun resumeLiveIfStopped(reason: String) {
        if (currentIsStoppedByLifecycle() &&
            powerManager?.isInteractive != false &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        ) {
            resumeLiveNow(reason)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            Log.d(
                tag,
                "LivePlayerScreen disposed: channel=${currentChannelItem.displayChannelId}, " +
                    "releasing players to free hardware decoders."
            )
            if (!currentIsStoppedByLifecycle()) livePlayerViewModel.releasePlayers("screen_dispose")
            channelViewModel.setLiveOverlayPollingActive(false)
        }
    }

    // The root has the single process-wide connectivity observer. Feed its current state
    // into the live slot gate so an offline media/SSE callback waits for an online edge.
    LaunchedEffect(isNetworkAvailable) {
        livePlayerViewModel.onDeviceNetworkChanged(isNetworkAvailable)
    }

    LaunchedEffect(isDeviceInteractive) {
        if (!isDeviceInteractive) {
            onScreenOffChange(false)
            stopLiveForLifecycle("screen_off_standby")
        } else {
            resumeLiveIfStopped("screen_on")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            if (currentCommentWordCounterEnabled) {
                jikkyoWordCounter.formatSummary(uiContext)?.let { currentOnShowToast(it) }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                currentOnCancelPendingActions()
            }
            if (event == Lifecycle.Event.ON_PAUSE) {
                if (powerManager?.isInteractive == false) {
                    Log.i(
                        tag,
                        "Live screen lifecycle ON_PAUSE standby: releasing players for channel=${currentChannelItem.displayChannelId}"
                    )
                    stopLiveForLifecycle("lifecycle_on_pause_standby")
                }
            } else if (event == Lifecycle.Event.ON_STOP) {
                val isStandby = powerManager?.isInteractive == false
                if (currentKeepPlayingInBackground && !isStandby) {
                    Log.i(
                        tag,
                        "Live screen lifecycle ON_STOP: keeping audio alive in background for channel=${currentChannelItem.displayChannelId}"
                    )
                } else {
                    val reason = if (isStandby) {
                        "lifecycle_on_stop_standby"
                    } else {
                        "lifecycle_on_stop"
                    }
                    Log.w(
                        tag,
                        "Live screen lifecycle ON_STOP: reason=$reason, channel=${currentChannelItem.displayChannelId}, " +
                            "state=${lifecycleOwner.lifecycle.currentState}"
                    )
                    stopLiveForLifecycle(reason)
                }
            } else if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                Log.i(
                    tag,
                    "Live screen lifecycle ${event.name}: channel=${currentChannelItem.displayChannelId}, " +
                        "wasStopped=${currentIsStoppedByLifecycle()}"
                )
                resumeLiveIfStopped(event.name)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(currentChannelItem.id) {
        currentOnCancelPendingActions()
    }

    DisposableEffect(Unit) {
        onDispose {
            currentOnDisposePendingActions()
        }
    }

    LaunchedEffect(isPiPMode) {
        if (isPiPMode) onScreenOffChange(false)
    }

    LaunchedEffect(mainPlayer, isScreenOff) {
        mainPlayer?.let { player ->
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, isScreenOff)
                .build()
        }
    }
}
