package com.beeregg2001.komorebi.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.zIndex
import androidx.media3.common.text.Cue
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleCue
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSize
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle

/**
 * Subtitle rendering mode for the unified [PlayerShell].
 *
 * All four player input sources (Live, Recorded, SMB, Jellyfin) select one mode instead of
 * maintaining separate subtitle rendering code paths.
 */
sealed interface PlayerSubtitleMode {
    /** Broadcast ARIB B24 caption + superimpose (Live / Recorded). */
    data class Arib(
        val caption: NativeCaptionCue?,
        val superimpose: NativeCaptionCue?,
        val captionVisible: Boolean,
        val captionModifier: Modifier = Modifier,
        val superimposeModifier: Modifier = Modifier,
        val avoidanceObstacles: List<Rect> = emptyList(),
        val avoidanceProgress: Float = 0f,
        val avoidanceProgressProvider: (() -> Float)? = null,
    ) : PlayerSubtitleMode

    /** Standard Media3 / external ASS / SRT subtitles (Jellyfin / SMB). */
    data class Standard(
        val visible: Boolean,
        val embeddedCues: List<Cue>,
        val isEmbeddedSelected: Boolean,
        val externalCues: List<SmbSubtitleCue> = emptyList(),
        val positionMs: Long = 0L,
        val shiftMs: Long = 0L,
        val subtitleStyle: SmbSubtitleStyle = SmbSubtitleStyle.OUTLINE,
        val subtitleSize: SmbSubtitleSize = SmbSubtitleSize.MEDIUM,
        val avoidanceObstacles: List<Rect> = emptyList(),
        val avoidanceProgress: Float = 0f,
    ) : PlayerSubtitleMode

    /** Standard subtitles with ARIB B24 caption/superimpose fallback (SMB TS files). */
    data class Hybrid(
        val standard: Standard,
        val arib: Arib,
    ) : PlayerSubtitleMode
}

/** Single entry point for rendering subtitles inside the unified player shell. */
@Composable
fun PlayerShellSubtitleLayer(
    mode: PlayerSubtitleMode,
    modifier: Modifier = Modifier,
) {
    when (mode) {
        is PlayerSubtitleMode.Arib -> {
            AribSubtitleLayer(
                caption = mode.caption,
                superimpose = mode.superimpose,
                captionVisible = mode.captionVisible,
                avoidanceObstacles = mode.avoidanceObstacles,
                avoidanceProgress = mode.avoidanceProgress,
                avoidanceProgressProvider = mode.avoidanceProgressProvider,
                captionModifier = mode.captionModifier,
                superimposeModifier = mode.superimposeModifier,
                modifier = modifier.fillMaxSize(),
            )
        }
        is PlayerSubtitleMode.Standard -> {
            StandardSubtitleLayer(
                visible = mode.visible,
                embeddedCues = mode.embeddedCues,
                isEmbeddedSelected = mode.isEmbeddedSelected,
                externalCues = mode.externalCues,
                positionMs = mode.positionMs,
                shiftMs = mode.shiftMs,
                subtitleStyle = mode.subtitleStyle,
                subtitleSize = mode.subtitleSize,
                avoidanceObstacles = mode.avoidanceObstacles,
                avoidanceProgress = mode.avoidanceProgress,
                modifier = modifier.fillMaxSize(),
            )
        }
        is PlayerSubtitleMode.Hybrid -> {
            StandardSubtitleLayer(
                visible = mode.standard.visible,
                embeddedCues = mode.standard.embeddedCues,
                isEmbeddedSelected = mode.standard.isEmbeddedSelected,
                externalCues = mode.standard.externalCues,
                positionMs = mode.standard.positionMs,
                shiftMs = mode.standard.shiftMs,
                subtitleStyle = mode.standard.subtitleStyle,
                subtitleSize = mode.standard.subtitleSize,
                avoidanceObstacles = mode.standard.avoidanceObstacles,
                avoidanceProgress = mode.standard.avoidanceProgress,
                modifier = modifier.fillMaxSize(),
            )
            AribSubtitleLayer(
                caption = mode.arib.caption,
                superimpose = mode.arib.superimpose,
                captionVisible = mode.arib.captionVisible,
                avoidanceObstacles = mode.arib.avoidanceObstacles,
                avoidanceProgress = mode.arib.avoidanceProgress,
                avoidanceProgressProvider = mode.arib.avoidanceProgressProvider,
                captionModifier = mode.arib.captionModifier,
                superimposeModifier = mode.arib.superimposeModifier,
                modifier = modifier.fillMaxSize(),
            )
        }
    }
}

/** Shared virtual remote bar host for ARIB B24/B60 data broadcasting (Live & Recorded). */
@Composable
fun SharedDataBroadcastingVirtualRemoteHost(
    visible: Boolean,
    inputState: DataBroadcastingInputState,
    onBack: () -> Unit,
    onBlank: () -> Unit,
    onColorKey: (DataBroadcastingColorKey) -> Unit,
    onRemoteKey: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.zIndex(10f),
    ) {
        DataBroadcastingVirtualRemoteBarOverlay(
            selectedKey = inputState.selectedVirtualKey,
            isFocused = inputState.isVirtualRemoteFocused,
            onKeyClick = { virtualKey ->
                inputState.dispatchVirtualKey(
                    key = virtualKey,
                    onBack = onBack,
                    onBlank = onBlank,
                    onColorKey = onColorKey,
                    onRemoteKey = onRemoteKey,
                )
            },
            onDismiss = inputState::closeVirtualRemote,
        )
    }
}
