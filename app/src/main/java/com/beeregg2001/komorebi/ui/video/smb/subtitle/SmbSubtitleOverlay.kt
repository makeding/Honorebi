package com.beeregg2001.komorebi.ui.video.smb.subtitle

import android.view.accessibility.CaptioningManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

private data class ResolvedSystemCaptionStyle(
    val enabled: Boolean,
    val foregroundColor: Color?,
    val backgroundColor: Color?,
    val edgeType: Int,
    val edgeColor: Color?,
    val fontScale: Float,
)

@Composable
private fun rememberSystemCaptionStyle(): ResolvedSystemCaptionStyle {
    val context = LocalContext.current
    val manager = remember(context) {
        context.getSystemService(CaptioningManager::class.java)
    }

    fun readCurrent(): ResolvedSystemCaptionStyle {
        val mgr = manager ?: return ResolvedSystemCaptionStyle(
            enabled = false,
            foregroundColor = null,
            backgroundColor = null,
            edgeType = CaptioningManager.CaptionStyle.EDGE_TYPE_NONE,
            edgeColor = null,
            fontScale = 1f,
        )
        val userStyle = mgr.userStyle
        return ResolvedSystemCaptionStyle(
            enabled = mgr.isEnabled,
            foregroundColor = if (userStyle.hasForegroundColor()) Color(userStyle.foregroundColor) else null,
            backgroundColor = if (userStyle.hasBackgroundColor()) Color(userStyle.backgroundColor) else null,
            edgeType = if (userStyle.hasEdgeType()) userStyle.edgeType else CaptioningManager.CaptionStyle.EDGE_TYPE_NONE,
            edgeColor = if (userStyle.hasEdgeColor()) Color(userStyle.edgeColor) else null,
            fontScale = mgr.fontScale.takeIf { it > 0f } ?: 1f,
        )
    }

    var state by remember(manager) { mutableStateOf(readCurrent()) }
    DisposableEffect(manager) {
        val listener = object : CaptioningManager.CaptioningChangeListener() {
            override fun onEnabledChanged(enabled: Boolean) { state = readCurrent() }
            override fun onUserStyleChanged(userStyle: CaptioningManager.CaptionStyle) { state = readCurrent() }
            override fun onFontScaleChanged(fontScale: Float) { state = readCurrent() }
        }
        manager?.addCaptioningChangeListener(listener)
        onDispose { manager?.removeCaptioningChangeListener(listener) }
    }
    return state
}

@Composable
fun SmbSubtitleOverlay(
    visible: Boolean,
    cues: List<SmbSubtitleCue>,
    positionMs: Long,
    shiftMs: Long,
    embeddedCueTexts: List<String>,
    isEmbeddedSelected: Boolean,
    subtitleStyle: SmbSubtitleStyle = SmbSubtitleStyle.PLAIN,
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

    val systemStyle = if (subtitleStyle == SmbSubtitleStyle.SYSTEM) rememberSystemCaptionStyle() else null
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
                systemStyle = systemStyle,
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
                systemStyle = systemStyle,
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
                systemStyle = systemStyle,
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
    systemStyle: ResolvedSystemCaptionStyle?,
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
            val scale = if (subtitleStyle == SmbSubtitleStyle.SYSTEM && systemStyle?.enabled == true) {
                systemStyle.fontScale
            } else {
                1f
            }
            val baseStyle = TextStyle(
                fontSize = (subtitleSize.fontSizeSp * scale).sp,
                lineHeight = (subtitleSize.lineHeightSp * scale).sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
            when (subtitleStyle) {
                SmbSubtitleStyle.SYSTEM -> {
                    val fgColor = cue.primaryColorArgb?.let(::Color)
                        ?: systemStyle?.takeIf { it.enabled }?.foregroundColor
                        ?: Color.White
                    val bgColor = systemStyle?.takeIf { it.enabled }?.backgroundColor
                        ?.takeIf { it.alpha > 0f }
                    val edgeColor = cue.outlineColorArgb?.let(::Color)
                        ?: systemStyle?.takeIf { it.enabled }?.edgeColor
                        ?: Color.Black
                    val edgeType = systemStyle?.takeIf { it.enabled }?.edgeType
                        ?: CaptioningManager.CaptionStyle.EDGE_TYPE_NONE
                    val bgModifier = if (bgColor != null) {
                        Modifier
                            .background(bgColor, RoundedCornerShape(6.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                    } else {
                        Modifier
                    }
                    when (edgeType) {
                        CaptioningManager.CaptionStyle.EDGE_TYPE_OUTLINE -> {
                            Box(modifier = bgModifier, contentAlignment = Alignment.Center) {
                                Text(
                                    text = cue.text,
                                    color = edgeColor,
                                    style = baseStyle.copy(drawStyle = Stroke(width = 4f)),
                                )
                                Text(
                                    text = cue.text,
                                    color = fgColor,
                                    style = baseStyle,
                                )
                            }
                        }
                        CaptioningManager.CaptionStyle.EDGE_TYPE_DROP_SHADOW -> {
                            Text(
                                text = cue.text,
                                color = fgColor,
                                style = baseStyle.copy(
                                    shadow = Shadow(
                                        color = edgeColor.copy(alpha = 0.85f),
                                        offset = Offset(1.5f, 1.5f),
                                        blurRadius = 3f,
                                    ),
                                ),
                                modifier = bgModifier,
                            )
                        }
                        else -> {
                            Text(
                                text = cue.text,
                                color = fgColor,
                                style = baseStyle,
                                modifier = bgModifier,
                            )
                        }
                    }
                }
                SmbSubtitleStyle.PLAIN -> {
                    Text(
                        text = cue.text,
                        color = primaryColor,
                        style = baseStyle,
                    )
                }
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
                SmbSubtitleStyle.ARIB -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.56f), RoundedCornerShape(2.dp))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = cue.text,
                            color = Color.Black,
                            style = baseStyle.copy(
                                drawStyle = Stroke(width = 4f),
                                shadow = Shadow(color = Color.Black.copy(alpha = 0.9f), blurRadius = 2f),
                            ),
                        )
                        Text(
                            text = cue.text,
                            color = Color.White,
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
