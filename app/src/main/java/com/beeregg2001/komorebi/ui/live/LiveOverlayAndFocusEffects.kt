@file:OptIn(UnstableApi::class)

package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.viewmodel.LivePlayerViewModel

import android.os.Build
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.FocusRequester
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.DataBroadcastingVirtualRemoteMode
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.ui.focus.awaitNextFrame
import com.beeregg2001.komorebi.ui.player.DataBroadcastingInputState
import com.beeregg2001.komorebi.ui.player.PLAYER_CONTROLS_AUTO_HIDE_MS
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import kotlinx.coroutines.delay

/**
 * Owns overlay auto-hide timers, heavy UI warm-up, channel-logo prefetching,
 * D-Pad focus restoration, B24 preload/virtual-remote auto-close, and overlay polling.
 */
@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun LiveOverlayAndFocusEffects(
    tag: String,
    currentChannelItem: Channel,
    displayFlatChannels: List<Channel>,
    ps: LivePlayerState,
    channelViewModel: ChannelViewModel,
    scrollState: ScrollState,
    isUiVisible: Boolean,
    isPiPMode: Boolean,
    isMiniListOpen: Boolean,
    isSubMenuOpen: Boolean,
    isManualOverlay: Boolean,
    isPinnedOverlay: Boolean,
    onShowOverlayChange: (Boolean) -> Unit,
    onManualOverlayChange: (Boolean) -> Unit,
    onPinnedOverlayChange: (Boolean) -> Unit,
    onMiniPlayerSelectionPendingChange: (Boolean) -> Unit,
    onHeavyUiReadyChange: (Boolean) -> Unit,
    mainFocusRequester: FocusRequester,
    subMenuFocusRequester: FocusRequester,
    isB24Channel: Boolean,
    b24ApiQuality: String,
    preloadB24InBackground: Boolean,
    mainPlaybackState: Int,
    isB24PreloadReady: Boolean,
    onB24PreloadReadyChange: (Boolean) -> Unit,
    isDataBroadcastingActive: Boolean,
    isDataBroadcastingBlank: Boolean,
    virtualRemoteMode: DataBroadcastingVirtualRemoteMode,
    dataBroadcastingInput: DataBroadcastingInputState,
    onB60CaptionSubscribedChange: (Boolean) -> Unit,
) {
    val currentIsManualOverlay by rememberUpdatedState(isManualOverlay)
    val currentIsPinnedOverlay by rememberUpdatedState(isPinnedOverlay)
    val currentIsSubMenuOpen by rememberUpdatedState(isSubMenuOpen)
    val currentIsMiniListOpen by rememberUpdatedState(isMiniListOpen)

    LaunchedEffect(
        currentChannelItem.id,
        b24ApiQuality,
        isB24Channel,
        preloadB24InBackground,
        mainPlaybackState,
        isPiPMode,
        ps.isDualDisplayMode,
    ) {
        if (!isB24Channel ||
            !preloadB24InBackground ||
            isPiPMode ||
            ps.isDualDisplayMode
        ) {
            onB24PreloadReadyChange(false)
            return@LaunchedEffect
        }
        if (isB24PreloadReady) return@LaunchedEffect
        if (mainPlaybackState == Player.STATE_READY) {
            delay(5_000L)
            onB24PreloadReadyChange(true)
        }
    }

    LaunchedEffect(currentChannelItem.id, ps.retryKey) {
        onManualOverlayChange(false)
        onPinnedOverlayChange(false)
        onShowOverlayChange(true)
        scrollState.scrollTo(0)
        delay(PLAYER_CONTROLS_AUTO_HIDE_MS)
        if (!currentIsManualOverlay && !currentIsPinnedOverlay && !currentIsSubMenuOpen) {
            onShowOverlayChange(false)
        }
    }

    // ユーザー操作 (手元のキー入力) のたびに非表示タイマーを起動し直す。
    // 録画側の lastInteractionTime 再起動と同じ挙動。強制的な再表示は行わない。
    LaunchedEffect(ps.lastInteractionTime) {
        if (currentIsManualOverlay || currentIsPinnedOverlay) return@LaunchedEffect
        delay(PLAYER_CONTROLS_AUTO_HIDE_MS)
        if (!currentIsManualOverlay && !currentIsPinnedOverlay && !currentIsSubMenuOpen) {
            onShowOverlayChange(false)
        }
    }

    LaunchedEffect(Unit) {
        delay(800)
        onHeavyUiReadyChange(true)
    }

    LaunchedEffect(
        isDataBroadcastingActive,
        dataBroadcastingInput.isVirtualRemoteVisible,
        dataBroadcastingInput.virtualRemoteInteractionSequence,
        virtualRemoteMode,
    ) {
        if (isDataBroadcastingActive &&
            dataBroadcastingInput.isVirtualRemoteVisible &&
            virtualRemoteMode != DataBroadcastingVirtualRemoteMode.ALWAYS
        ) {
            delay(10_000L)
            dataBroadcastingInput.closeVirtualRemote()
        }
    }

    LaunchedEffect(
        isDataBroadcastingActive,
        isDataBroadcastingBlank,
        isPiPMode,
        ps.isDualDisplayMode,
    ) {
        if (!isDataBroadcastingActive || isDataBroadcastingBlank ||
            isPiPMode || ps.isDualDisplayMode
        ) {
            onB60CaptionSubscribedChange(false)
            dataBroadcastingInput.reset()
        }
    }

    LaunchedEffect(isUiVisible, isPiPMode) {
        channelViewModel.setLiveOverlayPollingActive(!isPiPMode && isUiVisible)
    }

    LaunchedEffect(isMiniListOpen) {
        if (!isMiniListOpen) {
            onMiniPlayerSelectionPendingChange(false)
            if (!currentIsManualOverlay && !currentIsSubMenuOpen && !isPiPMode && ps.crop.mode == PlayerCropMode.HIDDEN) {
                awaitNextFrame()
                mainFocusRequester.safeRequestFocusWithRetry(
                    tag = tag,
                    maxRetries = 6,
                    delayMillis = 80L,
                    isCurrent = {
                        !isMiniListOpen && !currentIsManualOverlay && !currentIsSubMenuOpen &&
                            !isPiPMode && ps.crop.mode == PlayerCropMode.HIDDEN
                    },
                )
            }
        }
    }

    LaunchedEffect(isSubMenuOpen) {
        if (isSubMenuOpen && !isPiPMode) {
            awaitNextFrame()
            subMenuFocusRequester.safeRequestFocusWithRetry(
                tag = tag,
                maxRetries = 6,
                delayMillis = 80L,
                isCurrent = { isSubMenuOpen && !isPiPMode },
            )
        } else if (
            !isPiPMode &&
            !currentIsMiniListOpen &&
            !currentIsManualOverlay &&
            !currentIsPinnedOverlay &&
            ps.crop.mode == PlayerCropMode.HIDDEN
        ) {
            delay(120)
            mainFocusRequester.safeRequestFocusWithRetry(
                tag = tag,
                maxRetries = 6,
                delayMillis = 80L,
                isCurrent = {
                    !isSubMenuOpen && !isPiPMode &&
                        !currentIsMiniListOpen && !currentIsManualOverlay &&
                        !currentIsPinnedOverlay && ps.crop.mode == PlayerCropMode.HIDDEN
                },
            )
        }
    }

    LaunchedEffect(currentChannelItem.id, currentChannelItem.displayChannelId) {
        channelViewModel.prefetchChannelLogoUrls(listOf(currentChannelItem))
    }

    LaunchedEffect(displayFlatChannels) {
        if (displayFlatChannels.isNotEmpty()) {
            channelViewModel.prefetchChannelLogoUrls(displayFlatChannels)
        }
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun LiveSignalInfoPollingEffect(
    livePlayerViewModel: LivePlayerViewModel,
    isSignalInfoOverlayVisible: Boolean,
) {
    DisposableEffect(livePlayerViewModel, isSignalInfoOverlayVisible) {
        livePlayerViewModel.setSignalInfoEnabled(isSignalInfoOverlayVisible)
        onDispose {
            if (isSignalInfoOverlayVisible) {
                livePlayerViewModel.setSignalInfoEnabled(false)
            }
        }
    }
}
