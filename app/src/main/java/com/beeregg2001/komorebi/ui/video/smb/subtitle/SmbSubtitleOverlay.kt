package com.beeregg2001.komorebi.ui.video.smb.subtitle

import android.view.accessibility.CaptioningManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import moe.huggy.honorebi.ui.mobile.LocalMobilePlayer
import kotlin.math.roundToInt

private val VERTICAL_ROTATE_CHARS = setOf(
    'ー', '―', '—', '…', '‥', '～', '〜',
    '（', '）', '「', '」', '『', '』', '【', '】',
    '〈', '〉', '《', '》', '［', '］', '｛', '｝',
    '(', ')', '[', ']', '{', '}', '-', '=',
)

internal data class ResolvedSystemCaptionStyle(
    val enabled: Boolean,
    val foregroundColor: Color?,
    val backgroundColor: Color?,
    val edgeType: Int,
    val edgeColor: Color?,
    val fontScale: Float,
)

@Composable
internal fun rememberSystemCaptionStyle(): ResolvedSystemCaptionStyle {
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
    subtitleStyle: SmbSubtitleStyle = SmbSubtitleStyle.OUTLINE,
    subtitleSize: SmbSubtitleSize = SmbSubtitleSize.MEDIUM,
    avoidanceObstacles: List<Rect>,
    avoidanceProgress: Float,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    val mobile = LocalMobilePlayer.current
    if (mobile?.mini == true) return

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
    val bottomLiftDp = if (mobile == null && obstacleTopPx != null && avoidanceProgress > 0f) {
        with(density) {
            val liftPx = (1080f - obstacleTopPx).coerceAtLeast(0f) * avoidanceProgress
            liftPx.toDp().coerceIn(0.dp, 180.dp)
        }
    } else {
        0.dp
    }

    val (positionedCues, gridCues) = activeCues.partition {
        it.posXFraction != null && it.posYFraction != null
    }
    val cuesByCell = gridCues.groupBy { it.verticalAlign to it.horizontalAlign }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val viewportScale = if (mobile != null) {
            (maxHeight.value / 540f).coerceIn(0.42f, 1f)
        } else {
            1f
        }
        // Standard 3x3 alignment grid
        cuesByCell.forEach { (cell, cellCues) ->
            val (vAlign, hAlign) = cell
            val boxAlignment = when (vAlign) {
                SmbSubtitleVerticalAlign.TOP -> when (hAlign) {
                    SmbSubtitleHorizontalAlign.LEFT -> Alignment.TopStart
                    SmbSubtitleHorizontalAlign.CENTER -> Alignment.TopCenter
                    SmbSubtitleHorizontalAlign.RIGHT -> Alignment.TopEnd
                }
                SmbSubtitleVerticalAlign.MIDDLE -> when (hAlign) {
                    SmbSubtitleHorizontalAlign.LEFT -> Alignment.CenterStart
                    SmbSubtitleHorizontalAlign.CENTER -> Alignment.Center
                    SmbSubtitleHorizontalAlign.RIGHT -> Alignment.CenterEnd
                }
                SmbSubtitleVerticalAlign.BOTTOM -> when (hAlign) {
                    SmbSubtitleHorizontalAlign.LEFT -> Alignment.BottomStart
                    SmbSubtitleHorizontalAlign.CENTER -> Alignment.BottomCenter
                    SmbSubtitleHorizontalAlign.RIGHT -> Alignment.BottomEnd
                }
            }
            val columnAlign = when (hAlign) {
                SmbSubtitleHorizontalAlign.LEFT -> Alignment.Start
                SmbSubtitleHorizontalAlign.CENTER -> Alignment.CenterHorizontally
                SmbSubtitleHorizontalAlign.RIGHT -> Alignment.End
            }
            val baseBottomPadding = (if (subtitleStyle == SmbSubtitleStyle.ARIB) 48f else 36f) * viewportScale
            val topPadding = (36f * viewportScale).dp
            val horizontalPadding = (48f * viewportScale).dp
            val cellPadding = when (vAlign) {
                SmbSubtitleVerticalAlign.TOP -> Modifier.padding(top = topPadding, start = horizontalPadding, end = horizontalPadding)
                SmbSubtitleVerticalAlign.MIDDLE -> Modifier.padding(horizontal = horizontalPadding)
                SmbSubtitleVerticalAlign.BOTTOM -> Modifier.padding(bottom = baseBottomPadding.dp + bottomLiftDp, start = horizontalPadding, end = horizontalPadding)
            }
            SubtitleCueStack(
                cues = cellCues,
                subtitleStyle = subtitleStyle,
                subtitleSize = subtitleSize,
                systemStyle = systemStyle,
                viewportScale = viewportScale,
                horizontalAlignment = columnAlign,
                modifier = Modifier
                    .align(boxAlignment)
                    .then(cellPadding),
            )
        }

        // Explicitly positioned (\pos) cues anchored via PlayResX / PlayResY
        positionedCues.forEach { cue ->
            val posX = cue.posXFraction ?: return@forEach
            val posY = cue.posYFraction ?: return@forEach
            Box(
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        val anchorX = (constraints.maxWidth * posX).roundToInt()
                        val anchorY = (constraints.maxHeight * posY).roundToInt()
                        val offsetX = when (cue.horizontalAlign) {
                            SmbSubtitleHorizontalAlign.LEFT -> anchorX
                            SmbSubtitleHorizontalAlign.CENTER -> anchorX - (placeable.width / 2)
                            SmbSubtitleHorizontalAlign.RIGHT -> anchorX - placeable.width
                        }.coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
                        val offsetY = when (cue.verticalAlign) {
                            SmbSubtitleVerticalAlign.TOP -> anchorY
                            SmbSubtitleVerticalAlign.MIDDLE -> anchorY - (placeable.height / 2)
                            SmbSubtitleVerticalAlign.BOTTOM -> anchorY - placeable.height
                        }.coerceIn(0, (constraints.maxHeight - placeable.height).coerceAtLeast(0))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            placeable.placeRelative(offsetX, offsetY)
                        }
                    },
            ) {
                SubtitleCueItem(
                    cue = cue,
                    subtitleStyle = subtitleStyle,
                    subtitleSize = subtitleSize,
                    systemStyle = systemStyle,
                    viewportScale = viewportScale,
                )
            }
        }
    }
}

@Composable
private fun SubtitleCueStack(
    cues: List<SmbSubtitleCue>,
    subtitleStyle: SmbSubtitleStyle,
    subtitleSize: SmbSubtitleSize,
    systemStyle: ResolvedSystemCaptionStyle?,
    viewportScale: Float = 1f,
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        cues.forEach { cue ->
            SubtitleCueItem(
                cue = cue,
                subtitleStyle = subtitleStyle,
                subtitleSize = subtitleSize,
                systemStyle = systemStyle,
                viewportScale = viewportScale,
            )
        }
    }
}

@Composable
private fun SubtitleCueItem(
    cue: SmbSubtitleCue,
    subtitleStyle: SmbSubtitleStyle,
    subtitleSize: SmbSubtitleSize,
    systemStyle: ResolvedSystemCaptionStyle?,
    viewportScale: Float = 1f,
) {
    val primaryColor = cue.primaryColorArgb?.let(::Color) ?: Color.White
    val outlineColor = cue.outlineColorArgb?.let(::Color) ?: Color.Black
    val sysScale = if (subtitleStyle == SmbSubtitleStyle.SYSTEM && systemStyle?.enabled == true) {
        systemStyle.fontScale
    } else {
        1f
    }
    val effectiveScale = sysScale * subtitleStyle.fontScale * cue.fontScale * viewportScale
    val textAlign = when (cue.horizontalAlign) {
        SmbSubtitleHorizontalAlign.LEFT -> TextAlign.Start
        SmbSubtitleHorizontalAlign.CENTER -> TextAlign.Center
        SmbSubtitleHorizontalAlign.RIGHT -> TextAlign.End
    }
    val decoration = when {
        cue.isUnderline && cue.isStrikeOut -> TextDecoration.combine(
            listOf(TextDecoration.Underline, TextDecoration.LineThrough),
        )
        cue.isUnderline -> TextDecoration.Underline
        cue.isStrikeOut -> TextDecoration.LineThrough
        else -> TextDecoration.None
    }
    val baseStyle = TextStyle(
        fontSize = (subtitleSize.fontSizeSp * effectiveScale).sp,
        lineHeight = (subtitleSize.lineHeightSp * effectiveScale).sp,
        fontWeight = if (cue.isBold) FontWeight.Bold else FontWeight.Medium,
        fontStyle = if (cue.isItalic) FontStyle.Italic else FontStyle.Normal,
        textDecoration = decoration,
        textAlign = textAlign,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both,
        ),
    )
    // ASS positive \frz rotates counter-clockwise; Compose rotationZ is clockwise.
    val rotationModifier = if (cue.rotationZDeg != 0f) {
        Modifier.graphicsLayer { rotationZ = -cue.rotationZDeg }
    } else {
        Modifier
    }

    Box(modifier = rotationModifier, contentAlignment = Alignment.Center) {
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
                            CueGlyphText(cue, edgeColor, baseStyle.copy(drawStyle = Stroke(width = 4f)))
                            CueGlyphText(cue, fgColor, baseStyle)
                        }
                    }
                    CaptioningManager.CaptionStyle.EDGE_TYPE_DROP_SHADOW -> {
                        Box(modifier = bgModifier, contentAlignment = Alignment.Center) {
                            CueGlyphText(
                                cue = cue,
                                color = fgColor,
                                style = baseStyle.copy(
                                    shadow = Shadow(
                                        color = edgeColor.copy(alpha = 0.85f),
                                        offset = Offset(1.5f, 1.5f),
                                        blurRadius = 3f,
                                    ),
                                ),
                            )
                        }
                    }
                    else -> {
                        Box(modifier = bgModifier, contentAlignment = Alignment.Center) {
                            CueGlyphText(cue, fgColor, baseStyle)
                        }
                    }
                }
            }
            SmbSubtitleStyle.PLAIN -> {
                CueGlyphText(cue, primaryColor, baseStyle)
            }
            SmbSubtitleStyle.OUTLINE -> {
                Box(contentAlignment = Alignment.Center) {
                    CueGlyphText(
                        cue = cue,
                        color = outlineColor,
                        style = baseStyle.copy(
                            drawStyle = Stroke(width = 6f),
                            shadow = Shadow(color = Color.Black.copy(alpha = 0.85f), blurRadius = 6f),
                        ),
                    )
                    CueGlyphText(cue, primaryColor, baseStyle)
                }
            }
            SmbSubtitleStyle.ARIB -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.56f), RoundedCornerShape(2.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    CueGlyphText(
                        cue = cue,
                        color = Color.Black,
                        style = baseStyle.copy(
                            drawStyle = Stroke(width = 4f),
                            shadow = Shadow(color = Color.Black, blurRadius = 2f),
                        ),
                    )
                    CueGlyphText(cue, Color.White, baseStyle)
                }
            }
            SmbSubtitleStyle.BOX -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    CueGlyphText(
                        cue = cue,
                        color = primaryColor,
                        style = baseStyle.copy(
                            shadow = Shadow(color = Color.Black, blurRadius = 4f),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun CueGlyphText(
    cue: SmbSubtitleCue,
    color: Color,
    style: TextStyle,
) {
    if (!cue.isVertical) {
        Text(text = cue.text, color = color, style = style)
        return
    }
    // Vertical CJK writing: columns ordered right-to-left, characters top-to-bottom.
    val columns = remember(cue.text) { cue.text.split('\n').reversed() }
    val charStyle = style.copy(lineHeight = style.fontSize * 1.05f, textAlign = TextAlign.Center)
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        columns.forEach { columnText ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                columnText.forEach { ch ->
                    val glyphModifier = if (ch in VERTICAL_ROTATE_CHARS) {
                        Modifier.graphicsLayer { rotationZ = 90f }
                    } else {
                        Modifier
                    }
                    Text(
                        text = ch.toString(),
                        color = color,
                        style = charStyle,
                        maxLines = 1,
                        softWrap = false,
                        modifier = glyphModifier,
                    )
                }
            }
        }
    }
}
