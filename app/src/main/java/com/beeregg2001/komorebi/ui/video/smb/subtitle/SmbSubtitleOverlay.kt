package com.beeregg2001.komorebi.ui.video.smb.subtitle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

@Composable
fun SmbSubtitleOverlay(
    visible: Boolean,
    cues: List<SmbSubtitleCue>,
    positionMs: Long,
    shiftMs: Long,
    embeddedCueTexts: List<String>,
    isEmbeddedSelected: Boolean,
    subtitleStyle: SmbSubtitleStyle = SmbSubtitleStyle.OUTLINE,
    subtitleSize: SmbSubtitleSize = SmbSubtitleSize.MEDIUM,
    avoidanceObstacles: List<Rect>,
    avoidanceProgress: Float,
    modifier: Modifier = Modifier,
) {
    if (!visible) return

    val activeCues = if (isEmbeddedSelected) {
        embeddedCueTexts.map {
            SmbSubtitleCue(startMs = 0L, endMs = 1L, text = it, verticalAlign = SmbSubtitleVerticalAlign.BOTTOM)
        }
    } else {
        SmbSubtitleParser.activeCuesAt(cues, positionMs, shiftMs)
    }

    if (activeCues.isEmpty()) return

    val density = LocalDensity.current
    val obstacleTopPx = avoidanceObstacles.minOfOrNull { it.top }
    val bottomLiftDp = if (obstacleTopPx != null && avoidanceProgress > 0f) {
        with(density) {
            val liftPx = (1080f - obstacleTopPx).coerceAtLeast(0f) * avoidanceProgress
            liftPx.toDp().coerceIn(0.dp, 180.dp)
        }
    } else {
        0.dp
    }

    val topCues = activeCues.filter { it.verticalAlign == SmbSubtitleVerticalAlign.TOP }
    val middleCues = activeCues.filter { it.verticalAlign == SmbSubtitleVerticalAlign.MIDDLE }
    val bottomCues = activeCues.filter { it.verticalAlign == SmbSubtitleVerticalAlign.BOTTOM }

    Box(modifier = modifier.fillMaxSize()) {
        if (topCues.isNotEmpty()) {
            SubtitleCueStack(
                cues = topCues,
                subtitleStyle = subtitleStyle,
                subtitleSize = subtitleSize,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 36.dp, start = 48.dp, end = 48.dp),
            )
        }
        if (middleCues.isNotEmpty()) {
            SubtitleCueStack(
                cues = middleCues,
                subtitleStyle = subtitleStyle,
                subtitleSize = subtitleSize,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 48.dp),
            )
        }
        if (bottomCues.isNotEmpty()) {
            SubtitleCueStack(
                cues = bottomCues,
                subtitleStyle = subtitleStyle,
                subtitleSize = subtitleSize,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 36.dp + bottomLiftDp, start = 48.dp, end = 48.dp),
            )
        }
    }
}

@Composable
private fun SubtitleCueStack(
    cues: List<SmbSubtitleCue>,
    subtitleStyle: SmbSubtitleStyle,
    subtitleSize: SmbSubtitleSize,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        cues.forEach { cue ->
            val primaryColor = cue.primaryColorArgb?.let(::Color) ?: Color.White
            val outlineColor = cue.outlineColorArgb?.let(::Color) ?: Color.Black
            val baseStyle = TextStyle(
                fontSize = subtitleSize.fontSizeSp.sp,
                lineHeight = subtitleSize.lineHeightSp.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            when (subtitleStyle) {
                SmbSubtitleStyle.OUTLINE -> {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = cue.text,
                            color = outlineColor,
                            style = baseStyle.copy(
                                drawStyle = Stroke(width = 6f),
                                shadow = Shadow(color = Color.Black.copy(alpha = 0.85f), blurRadius = 6f),
                            ),
                        )
                        Text(
                            text = cue.text,
                            color = primaryColor,
                            style = baseStyle,
                        )
                    }
                }
                SmbSubtitleStyle.BOX -> {
                    Text(
                        text = cue.text,
                        color = primaryColor,
                        style = baseStyle.copy(
                            shadow = Shadow(color = Color.Black, blurRadius = 4f),
                        ),
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}
