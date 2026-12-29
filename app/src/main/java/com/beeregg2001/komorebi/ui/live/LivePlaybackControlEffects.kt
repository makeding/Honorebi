@file:OptIn(UnstableApi::class)

package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.viewmodel.LivePlayerViewModel

import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import kotlinx.coroutines.delay

/**
 * Owns source/quality initialization, PiP source fallback, playback start/stop orchestration
 * for both main and dual slots, volume routing, subtitle toggle sync, and status mirroring.
 */
@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun LivePlaybackControlEffects(
    tag: String,
    currentChannelItem: Channel,
    ps: LivePlayerState,
    livePlayerViewModel: LivePlayerViewModel,
    mainPlayer: ExoPlayer?,
    dualPlayer: ExoPlayer?,
    mainError: String?,
    mainStatus: String,
    mainDetail: String,
    dualStatus: String,
    dualDetail: String,
    isMainPlaying: Boolean,
    availableSources: List<StreamSource>,
    effectiveAvailableQualities: List<StreamQuality>,
    isQualitiesLoaded: Boolean,
    currentLiveQualityStr: String,
    streamRestartQualityKey: String,
    dualQuality: StreamQuality?,
    dualQualityKey: String?,
    allowMirakurunDual: String,
    isSourceInitialized: Boolean,
    onSourceInitializedChange: (Boolean) -> Unit,
    isTifChannel: Boolean,
    isPiPMode: Boolean,
    isDeviceInteractive: Boolean,
    keepPlayingInBackground: Boolean,
    hasStoppedByLifecycle: Boolean,
    onHasStoppedByLifecycleChange: (Boolean) -> Unit,
    powerManager: PowerManager?,
    lifecycleOwner: LifecycleOwner,
    isSubtitleEnabled: Boolean,
    lastChannelIdForSwitchHint: String,
    onLastChannelIdForSwitchHintChange: (String) -> Unit,
    onChannelSwitchDebouncingChange: (Boolean) -> Unit,
    mainFocusRequester: FocusRequester,
    onChannelPlaybackCommitted: (Channel) -> Unit,
    onShowToast: (String) -> Unit,
) {
    val uiContext = LocalContext.current
    val currentKeepPlayingInBackground by rememberUpdatedState(keepPlayingInBackground)
    val currentOnShowToast by rememberUpdatedState(onShowToast)

    LaunchedEffect(livePlayerViewModel) {
        livePlayerViewModel.playbackNotices.collect { notice -> currentOnShowToast(notice) }
    }

    LaunchedEffect(currentChannelItem.id, effectiveAvailableQualities) {
        if (ps.currentQuality.isRawMmts &&
            effectiveAvailableQualities.none { it.value == ps.currentQuality.value }
        ) {
            val automatic = effectiveAvailableQualities.firstOrNull()
                ?: StreamQuality.rawMmtsQualities(currentChannelItem).first()
            if (livePlayerViewModel.switchRawMmtsLayer(
                    automatic,
                    ps.currentAudioMode == AudioMode.MAIN,
                )
            ) {
                ps.currentQuality = automatic
                currentOnShowToast(uiContext.getString(R.string.live_screen_quality_reset))
            }
        }
    }

    LaunchedEffect(mainError, mainStatus, mainDetail) {
        ps.playerError = mainError
        ps.sseStatus = mainStatus
        ps.sseDetail = mainDetail
    }

    LaunchedEffect(dualStatus, dualDetail) {
        ps.dualSseStatus = dualStatus
        ps.dualSseDetail = dualDetail
    }

    LaunchedEffect(Unit) {
        if (!isSourceInitialized) {
            ps.currentStreamSource = livePlayerViewModel.getInitialStreamSource()
            ps.isEdcbDirect = livePlayerViewModel.getInitialEdcbDirect()
            onSourceInitializedChange(true)
        }
    }

    LaunchedEffect(ps.currentStreamSource, ps.isEdcbDirect) {
        livePlayerViewModel.fetchAvailableQualities(ps.currentStreamSource, ps.isEdcbDirect)
    }

    var bs4kInitialQualityApplied by remember(currentChannelItem.id) { mutableStateOf(false) }
    LaunchedEffect(
        effectiveAvailableQualities,
        isQualitiesLoaded,
        currentLiveQualityStr,
        currentChannelItem.id,
    ) {
        if (isQualitiesLoaded && effectiveAvailableQualities.isNotEmpty()) {
            val isBs4k = currentChannelItem.type.equals("BS4K", ignoreCase = true)
            val matched = when {
                isBs4k && !bs4kInitialQualityApplied -> effectiveAvailableQualities.firstOrNull { it.isRawMmts }
                isBs4k -> effectiveAvailableQualities.firstOrNull { it.value == ps.currentQuality.value }
                else -> effectiveAvailableQualities.find { it.value == currentLiveQualityStr }
            }
            if (matched != null) {
                ps.currentQuality = matched
            } else {
                val fallback = effectiveAvailableQualities.first()
                ps.currentQuality = fallback
                if (!fallback.isRawMmts && !currentChannelItem.supportsLiveStreamSession()) {
                    Log.w(
                        tag,
                        "User's liveQuality ($currentLiveQualityStr) is not in the list. Falling back to default."
                    )
                    livePlayerViewModel.saveLiveQuality(fallback.value)
                }
            }
            if (isBs4k) bs4kInitialQualityApplied = true
        }
    }

    LaunchedEffect(isPiPMode) {
        if (isPiPMode) {
            if ((ps.currentStreamSource == StreamSource.MIRAKURUN || ps.currentStreamSource == StreamSource.EDCB) &&
                allowMirakurunDual != "ON"
            ) {
                ps.previousStreamSource = ps.currentStreamSource
                if (availableSources.contains(StreamSource.KONOMITV)) {
                    ps.currentStreamSource = StreamSource.KONOMITV
                    currentOnShowToast(uiContext.getString(R.string.live_screen_switched_konomi))
                }
            }
        } else {
            if (!ps.isDualDisplayMode && ps.previousStreamSource != null) {
                if (availableSources.contains(ps.previousStreamSource!!)) {
                    ps.currentStreamSource = ps.previousStreamSource!!
                    currentOnShowToast(uiContext.getString(R.string.live_screen_restored_source))
                }
                ps.previousStreamSource = null
            }
        }
    }

    LaunchedEffect(currentChannelItem.id) {
        if (currentChannelItem.id == lastChannelIdForSwitchHint) return@LaunchedEffect
        onLastChannelIdForSwitchHintChange(currentChannelItem.id)
        onChannelSwitchDebouncingChange(true)
        delay(LivePlayerViewModel.CHANNEL_SWITCH_STREAM_DEBOUNCE_MS)
        onChannelSwitchDebouncingChange(false)
    }

    LaunchedEffect(isMainPlaying) {
        ps.isPlayerPlaying = isMainPlaying
    }

    LaunchedEffect(
        currentChannelItem.id,
        ps.currentStreamSource,
        ps.isEdcbDirect,
        ps.retryKey,
        streamRestartQualityKey,
        isSourceInitialized,
        isQualitiesLoaded,
        isTifChannel,
        hasStoppedByLifecycle,
    ) {
        if (powerManager?.isInteractive == false || !isDeviceInteractive ||
            (!currentKeepPlayingInBackground &&
                !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        ) {
            onHasStoppedByLifecycleChange(true)
            return@LaunchedEffect
        }
        if (hasStoppedByLifecycle) return@LaunchedEffect
        if (isTifChannel) {
            livePlayerViewModel.releasePlayers("tif_source_selected")
            return@LaunchedEffect
        }
        if (!isSourceInitialized || !isQualitiesLoaded) return@LaunchedEffect
        if (currentChannelItem.displayChannelId.isBlank() || currentChannelItem.displayChannelId == "null") return@LaunchedEffect
        if (ps.currentQuality.value.isBlank()) return@LaunchedEffect
        if (effectiveAvailableQualities.isNotEmpty() &&
            effectiveAvailableQualities.none { it.value == ps.currentQuality.value }
        ) {
            return@LaunchedEffect
        }

        livePlayerViewModel.playMainChannel(
            channel = currentChannelItem,
            source = ps.currentStreamSource,
            isEdcbDirect = ps.isEdcbDirect,
            quality = ps.currentQuality,
            onPlaybackRequestCommitted = onChannelPlaybackCommitted,
        )
        delay(300)
        mainFocusRequester.safeRequestFocus(tag)
    }

    LaunchedEffect(
        ps.dualRightChannel?.id,
        ps.currentStreamSource,
        ps.isEdcbDirect,
        ps.isDualDisplayMode,
        dualQualityKey,
        isSourceInitialized,
        isQualitiesLoaded,
        hasStoppedByLifecycle,
    ) {
        if (hasStoppedByLifecycle || powerManager?.isInteractive == false || !isDeviceInteractive ||
            (!currentKeepPlayingInBackground &&
                !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        ) return@LaunchedEffect
        if (!isSourceInitialized || !isQualitiesLoaded) return@LaunchedEffect

        val rightChannel = ps.dualRightChannel
        if (ps.isDualDisplayMode && rightChannel != null) {
            if (rightChannel.displayChannelId.isBlank() || rightChannel.displayChannelId == "null") return@LaunchedEffect
            if (dualQuality == null || dualQuality.value.isBlank()) return@LaunchedEffect

            livePlayerViewModel.playDualChannel(
                channel = rightChannel,
                source = ps.currentStreamSource,
                isEdcbDirect = ps.isEdcbDirect,
                quality = dualQuality,
            )
        } else {
            livePlayerViewModel.stopDualPlayer()
        }
    }

    LaunchedEffect(ps.isDualDisplayMode, ps.activeDualPlayerIndex, mainPlayer, dualPlayer) {
        val mainVol = if (ps.isDualDisplayMode && ps.activeDualPlayerIndex != 0) 0f else 1f
        val dualVol = if (ps.isDualDisplayMode && ps.activeDualPlayerIndex == 1) 1f else 0f
        livePlayerViewModel.setVolumes(mainVol, dualVol)
    }

    LaunchedEffect(isSubtitleEnabled) {
        livePlayerViewModel.setSubtitlesEnabled(isSubtitleEnabled)
    }
}
