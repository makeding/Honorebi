package com.beeregg2001.komorebi.ui.video.player

import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import com.beeregg2001.komorebi.ui.player.PlaybackLoadingNotice
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.ui.player.PlayerCropState
import com.beeregg2001.komorebi.ui.player.PlayerScreenOffOverlay
import com.beeregg2001.komorebi.ui.player.PlayerSurface
import com.beeregg2001.komorebi.ui.player.PlayerZoomOrigin

/** Shared crop/zoom transform applied to the video surface across all video players. */
fun Modifier.playerCropTransform(crop: PlayerCropState): Modifier =
    graphicsLayer {
        if (crop.isEnabled) {
            scaleX = crop.zoomPercent / 100f
            scaleY = crop.zoomPercent / 100f
            translationX = size.width * crop.xPercent / 100f
            translationY = size.height * crop.yPercent / 100f
            transformOrigin = when (crop.origin) {
                PlayerZoomOrigin.TopLeft -> TransformOrigin(0f, 0f)
                PlayerZoomOrigin.TopRight -> TransformOrigin(1f, 0f)
                PlayerZoomOrigin.BottomLeft -> TransformOrigin(0f, 1f)
                PlayerZoomOrigin.BottomRight -> TransformOrigin(1f, 1f)
            }
        } else {
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
            translationY = 0f
            transformOrigin = TransformOrigin.Center
        }
    }

/**
 * Shared video surface wrapper that keeps Media3's built-in subtitleView hidden because
 * [com.beeregg2001.komorebi.ui.player.StandardSubtitleLayer] /
 * [com.beeregg2001.komorebi.ui.player.AribSubtitleLayer] own all subtitle rendering.
 */
@Composable
fun SharedVideoPlayerSurface(
    player: Player,
    crop: PlayerCropState,
    focusRequester: FocusRequester,
    canFocus: Boolean,
    modifier: Modifier = Modifier,
) {
    PlayerSurface(
        player = player,
        onViewCreated = { view ->
            view.subtitleView?.visibility = View.GONE
        },
        onViewUpdated = { view ->
            if (view.subtitleView?.visibility != View.GONE) {
                view.subtitleView?.visibility = View.GONE
            }
        },
        modifier = modifier
            .fillMaxSize()
            .playerCropTransform(crop)
            .focusRequester(focusRequester)
            .focusable(canFocus),
    )
}

/**
 * Shared chrome overlays (loading notice, L-crop panel, next-episode countdown, screen-off overlay)
 * used across SMB, Jellyfin, and Recorded video players.
 */
@Composable
fun BoxScope.SharedVideoPlayerChromeOverlays(
    state: VideoPlayerState,
    isPiPMode: Boolean,
    isSubOverlayOpen: Boolean,
    showLoadingNotice: Boolean,
    nextEpisodeTitle: String?,
    showNextEpisodeCountdown: Boolean,
    nextEpisodeCountdownProgress: Float,
    onPlayNextEpisodeNow: () -> Unit,
    onCancelNextEpisodeCountdown: () -> Unit,
    isScreenOff: Boolean,
    onDismissScreenOff: () -> Unit,
) {
    if (showLoadingNotice) {
        PlaybackLoadingNotice()
    }
    AnimatedVisibility(
        visible = !isPiPMode && state.crop.mode != PlayerCropMode.HIDDEN,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.zIndex(5f),
    ) {
        VideoLCropOverlay(
            state = state,
            onClose = { closeRecordedLCrop(state) },
        )
    }
    if (nextEpisodeTitle != null) {
        AnimatedVisibility(
            visible = showNextEpisodeCountdown && !isSubOverlayOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd),
        ) {
            NextEpisodeCountdownOverlay(
                title = nextEpisodeTitle,
                progress = nextEpisodeCountdownProgress,
                onPlayNow = onPlayNextEpisodeNow,
                onCancel = onCancelNextEpisodeCountdown,
            )
        }
    }
    if (isScreenOff && !isPiPMode) {
        PlayerScreenOffOverlay(
            onDismiss = onDismissScreenOff,
        )
    }
}

/** Shared playback speed step helper for all video players. */
fun stepVideoPlaybackSpeed(
    state: VideoPlayerState,
    player: Player,
    speeds: List<Float>,
    delta: Int,
    onShowToast: (String) -> Unit,
    onPersist: (Float) -> Unit,
) {
    if (speeds.isEmpty()) return
    val idx = speeds.indexOf(state.currentSpeed).coerceAtLeast(0)
    val next = speeds[(idx + delta).coerceIn(0, speeds.lastIndex)]
    state.currentSpeed = next
    player.setPlaybackSpeed(next)
    onShowToast("速度: ${next}x")
    onPersist(next)
}
