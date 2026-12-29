package com.beeregg2001.komorebi.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.text.Cue
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.ui.subtitle.NativeCaptionOverlay
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleCue
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleOverlay
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSize
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle

/**
 * Shared standard (non-ARIB) subtitle layer used by both SMB and Jellyfin players.
 * Renders bitmap cues (PGS / VobSub / DVB) via Media3 [SubtitleView] and text / external
 * ASS/SRT cues via [SmbSubtitleOverlay] (defaulting to the system caption style).
 */
@Composable
fun StandardSubtitleLayer(
    visible: Boolean,
    embeddedCues: List<Cue>,
    isEmbeddedSelected: Boolean,
    externalCues: List<SmbSubtitleCue> = emptyList(),
    positionMs: Long = 0L,
    shiftMs: Long = 0L,
    subtitleStyle: SmbSubtitleStyle = SmbSubtitleStyle.OUTLINE,
    subtitleSize: SmbSubtitleSize = SmbSubtitleSize.MEDIUM,
    avoidanceObstacles: List<Rect> = emptyList(),
    avoidanceProgress: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val filteredEmbeddedCues = remember(embeddedCues) {
        embeddedCues.filter { it.bitmap != null || !it.text.isNullOrBlank() }
    }
    // Route bitmap cues (PGS/DVB) and explicitly positioned cues (e.g. ASS/SSA \pos or \an)
    // to Media3 SubtitleView so cue.position / cue.line / cue.textAlignment are respected.
    val hasPositionedCue = filteredEmbeddedCues.any {
        it.position != Cue.DIMEN_UNSET ||
            (it.line != Cue.DIMEN_UNSET && it.lineType == Cue.LINE_TYPE_FRACTION)
    }
    val useMedia3SubtitleView = visible && isEmbeddedSelected &&
        (filteredEmbeddedCues.any { it.bitmap != null } || hasPositionedCue)
    val embeddedCueTexts = remember(visible, isEmbeddedSelected, useMedia3SubtitleView, filteredEmbeddedCues) {
        if (visible && isEmbeddedSelected && !useMedia3SubtitleView) {
            filteredEmbeddedCues.mapNotNull { cue ->
                cue.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            }
        } else {
            emptyList()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (useMedia3SubtitleView) {
            AndroidView(
                factory = { ctx ->
                    SubtitleView(ctx).apply {
                        setApplyEmbeddedStyles(true)
                        setApplyEmbeddedFontSizes(false)
                        setUserDefaultTextSize()
                    }
                },
                update = { view ->
                    if (subtitleStyle == SmbSubtitleStyle.SYSTEM) {
                        view.setUserDefaultTextSize()
                    } else {
                        view.setFixedTextSize(
                            android.util.TypedValue.COMPLEX_UNIT_SP,
                            subtitleSize.fontSizeSp * subtitleStyle.fontScale,
                        )
                    }
                    when (subtitleStyle) {
                        SmbSubtitleStyle.SYSTEM -> view.setUserDefaultStyle()
                        SmbSubtitleStyle.PLAIN -> view.setStyle(
                            CaptionStyleCompat(
                                android.graphics.Color.WHITE,
                                android.graphics.Color.TRANSPARENT,
                                android.graphics.Color.TRANSPARENT,
                                CaptionStyleCompat.EDGE_TYPE_NONE,
                                android.graphics.Color.TRANSPARENT,
                                null,
                            )
                        )
                        SmbSubtitleStyle.OUTLINE -> view.setStyle(
                            CaptionStyleCompat(
                                android.graphics.Color.WHITE,
                                android.graphics.Color.TRANSPARENT,
                                android.graphics.Color.TRANSPARENT,
                                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                                android.graphics.Color.BLACK,
                                null,
                            )
                        )
                        SmbSubtitleStyle.ARIB -> view.setStyle(
                            CaptionStyleCompat(
                                android.graphics.Color.WHITE,
                                0x8F000000.toInt(),
                                android.graphics.Color.TRANSPARENT,
                                CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                                android.graphics.Color.BLACK,
                                null,
                            )
                        )
                        SmbSubtitleStyle.BOX -> view.setStyle(
                            CaptionStyleCompat(
                                android.graphics.Color.WHITE,
                                if (hasPositionedCue) android.graphics.Color.TRANSPARENT else 0xAD000000.toInt(),
                                android.graphics.Color.TRANSPARENT,
                                if (hasPositionedCue) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                                android.graphics.Color.BLACK,
                                null,
                            )
                        )
                    }
                    view.setBottomPaddingFraction(
                        if (subtitleStyle == SmbSubtitleStyle.ARIB) 0.09f
                        else SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION,
                    )
                    view.setCues(filteredEmbeddedCues)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        SmbSubtitleOverlay(
            visible = visible && !useMedia3SubtitleView && (if (isEmbeddedSelected) embeddedCueTexts.isNotEmpty() else externalCues.isNotEmpty()),
            cues = externalCues,
            positionMs = positionMs,
            shiftMs = shiftMs,
            embeddedCueTexts = embeddedCueTexts,
            isEmbeddedSelected = isEmbeddedSelected,
            subtitleStyle = subtitleStyle,
            subtitleSize = subtitleSize,
            avoidanceObstacles = avoidanceObstacles,
            avoidanceProgress = avoidanceProgress,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Shared ARIB B24 caption + superimpose layer used by broadcast TS playback (Live / Recorded / SMB TS).
 */
@Composable
fun AribSubtitleLayer(
    caption: NativeCaptionCue?,
    superimpose: NativeCaptionCue?,
    captionVisible: Boolean,
    avoidanceObstacles: List<Rect> = emptyList(),
    avoidanceProgress: Float = 0f,
    avoidanceProgressProvider: (() -> Float)? = null,
    captionModifier: Modifier = Modifier,
    superimposeModifier: Modifier = Modifier,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        AribCaptionLayer(
            cue = caption,
            visible = captionVisible,
            avoidanceObstacles = avoidanceObstacles,
            avoidanceProgress = avoidanceProgress,
            avoidanceProgressProvider = avoidanceProgressProvider,
            modifier = captionModifier.fillMaxSize(),
        )
        NativeCaptionOverlay(
            cue = superimpose,
            visible = true,
            modifier = superimposeModifier.fillMaxSize(),
        )
    }
}

@Composable
fun AribCaptionLayer(
    cue: NativeCaptionCue?,
    visible: Boolean,
    avoidanceObstacles: List<Rect> = emptyList(),
    avoidanceProgress: Float = 0f,
    avoidanceProgressProvider: (() -> Float)? = null,
    modifier: Modifier = Modifier,
) {
    if (avoidanceProgressProvider != null) {
        NativeCaptionOverlay(
            cue = cue,
            visible = visible,
            modifier = modifier,
            avoidanceObstacles = avoidanceObstacles,
            avoidanceProgressProvider = avoidanceProgressProvider,
        )
    } else {
        NativeCaptionOverlay(
            cue = cue,
            visible = visible,
            modifier = modifier,
            avoidanceObstacles = avoidanceObstacles,
            avoidanceProgress = avoidanceProgress,
        )
    }
}
