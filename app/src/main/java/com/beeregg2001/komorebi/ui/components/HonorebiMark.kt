package com.beeregg2001.komorebi.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.painterResource
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.theme.SeasonalEasterEgg
import com.beeregg2001.komorebi.ui.theme.SeasonalEvent

/**
 * Honorebi のブランドマークを表示する共通コンポーザブル。
 * 季節イベント期間中は右上に限定アクセント (サンタ帽・みかん・赤鬼面) を重ねて表示する。
 */
@Composable
fun HonorebiMark(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    seasonalEvent: SeasonalEvent = SeasonalEasterEgg.currentEvent(),
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.honorebi_mark),
            contentDescription = contentDescription,
            modifier = Modifier.fillMaxSize(),
        )
        if (seasonalEvent != SeasonalEvent.NONE) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                when (seasonalEvent) {
                    SeasonalEvent.CHRISTMAS -> drawChristmasHat()
                    SeasonalEvent.NEW_YEAR -> drawNewYearMikan()
                    SeasonalEvent.SETSUBUN -> drawSetsubunAkaOniMask()
                    SeasonalEvent.NONE -> Unit
                }
            }
        }
    }
}

private fun DrawScope.drawChristmasHat() {
    val w = size.width
    val h = size.height
    val hatCenter = Offset(w * 0.72f, h * 0.25f)

    withTransform({
        rotate(degrees = 20f, pivot = hatCenter)
    }) {
        val brimWidth = w * 0.44f
        val brimHeight = h * 0.11f
        val brimLeft = hatCenter.x - brimWidth * 0.5f
        val brimTop = hatCenter.y - brimHeight * 0.2f

        // Drop shadow under the hat brim for depth against the mascot.
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.22f),
            topLeft = Offset(brimLeft, brimTop + h * 0.02f),
            size = Size(brimWidth, brimHeight),
            cornerRadius = CornerRadius(brimHeight * 0.5f, brimHeight * 0.5f),
        )

        // Red felt cone drooping slightly to the right.
        val conePath = Path().apply {
            moveTo(brimLeft + brimWidth * 0.08f, brimTop + brimHeight * 0.25f)
            quadraticTo(
                hatCenter.x - w * 0.02f,
                hatCenter.y - h * 0.28f,
                hatCenter.x + w * 0.18f,
                hatCenter.y - h * 0.21f,
            )
            quadraticTo(
                hatCenter.x + w * 0.23f,
                hatCenter.y - h * 0.17f,
                hatCenter.x + w * 0.24f,
                hatCenter.y - h * 0.09f,
            )
            quadraticTo(
                hatCenter.x + w * 0.14f,
                hatCenter.y - h * 0.08f,
                brimLeft + brimWidth * 0.92f,
                brimTop + brimHeight * 0.25f,
            )
            close()
        }
        drawPath(
            path = conePath,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFFF4D4D), Color(0xFFD32F2F), Color(0xFFB71C1C)),
                start = Offset(brimLeft, hatCenter.y - h * 0.24f),
                end = Offset(brimLeft + brimWidth, brimTop),
            ),
        )

        // Fluffy white fur brim.
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFFFFFFF), Color(0xFFE6ECF5)),
                startY = brimTop,
                endY = brimTop + brimHeight,
            ),
            topLeft = Offset(brimLeft, brimTop),
            size = Size(brimWidth, brimHeight),
            cornerRadius = CornerRadius(brimHeight * 0.5f, brimHeight * 0.5f),
        )

        // White pom-pom at the drooping tip.
        val pomCenter = Offset(hatCenter.x + w * 0.24f, hatCenter.y - h * 0.07f)
        val pomRadius = w * 0.065f
        drawCircle(
            color = Color.Black.copy(alpha = 0.18f),
            radius = pomRadius,
            center = pomCenter + Offset(0f, h * 0.015f),
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFFFF), Color(0xFFE2E8F0)),
                center = pomCenter - Offset(pomRadius * 0.25f, pomRadius * 0.25f),
                radius = pomRadius * 1.4f,
            ),
            radius = pomRadius,
            center = pomCenter,
        )
    }
}

private fun DrawScope.drawNewYearMikan() {
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.72f, h * 0.28f)
    val rx = w * 0.155f
    val ry = h * 0.132f

    withTransform({
        rotate(degrees = 10f, pivot = center)
    }) {
        // Soft shadow underneath the tangerine.
        drawOval(
            color = Color.Black.copy(alpha = 0.24f),
            topLeft = Offset(center.x - rx * 0.92f, center.y + ry * 0.45f),
            size = Size(rx * 1.84f, ry * 0.70f),
        )

        // Plump tangerine body.
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFCA28), Color(0xFFFF8F00), Color(0xFFE65100)),
                center = Offset(center.x - rx * 0.28f, center.y - ry * 0.30f),
                radius = rx * 1.55f,
            ),
            topLeft = Offset(center.x - rx, center.y - ry),
            size = Size(rx * 2f, ry * 2f),
        )

        // Subtle glossy highlight on upper-left cheek.
        drawOval(
            color = Color.White.copy(alpha = 0.32f),
            topLeft = Offset(center.x - rx * 0.56f, center.y - ry * 0.62f),
            size = Size(rx * 0.52f, ry * 0.34f),
        )

        val stemTop = Offset(center.x, center.y - ry * 0.92f)

        // Right leaf (larger, bright green).
        val rightLeaf = Path().apply {
            moveTo(stemTop.x, stemTop.y)
            quadraticTo(
                stemTop.x + rx * 0.58f,
                stemTop.y - ry * 0.78f,
                stemTop.x + rx * 1.12f,
                stemTop.y - ry * 0.28f,
            )
            quadraticTo(
                stemTop.x + rx * 0.58f,
                stemTop.y + ry * 0.08f,
                stemTop.x,
                stemTop.y,
            )
            close()
        }
        drawPath(
            path = rightLeaf,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF81C784), Color(0xFF2E7D32)),
                start = stemTop,
                end = Offset(stemTop.x + rx * 1.1f, stemTop.y - ry * 0.3f),
            ),
        )

        // Left smaller leaf for balance.
        val leftLeaf = Path().apply {
            moveTo(stemTop.x, stemTop.y)
            quadraticTo(
                stemTop.x - rx * 0.42f,
                stemTop.y - ry * 0.62f,
                stemTop.x - rx * 0.76f,
                stemTop.y - ry * 0.16f,
            )
            quadraticTo(
                stemTop.x - rx * 0.34f,
                stemTop.y + ry * 0.08f,
                stemTop.x,
                stemTop.y,
            )
            close()
        }
        drawPath(
            path = leftLeaf,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF66BB6A), Color(0xFF1B5E20)),
                start = stemTop,
                end = Offset(stemTop.x - rx * 0.76f, stemTop.y - ry * 0.16f),
            ),
        )

        // Calyx / stem nub.
        drawCircle(
            color = Color(0xFF1B5E20),
            radius = rx * 0.18f,
            center = Offset(stemTop.x, stemTop.y + ry * 0.06f),
        )
    }
}

private fun DrawScope.drawSetsubunAkaOniMask() {
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.74f, h * 0.25f)
    val rx = w * 0.165f
    val ry = h * 0.15f

    withTransform({
        rotate(degrees = 18f, pivot = center)
    }) {
        // Soft drop shadow behind the festival mask.
        drawOval(
            color = Color.Black.copy(alpha = 0.25f),
            topLeft = Offset(center.x - rx, center.y - ry + h * 0.02f),
            size = Size(rx * 2f, ry * 2f),
        )

        // Two golden-yellow oni horns protruding from the top.
        fun drawHorn(sign: Float) {
            val baseX = center.x + sign * rx * 0.42f
            val baseY = center.y - ry * 0.72f
            val tipX = center.x + sign * rx * 0.64f
            val tipY = center.y - ry * 1.56f
            val hornPath = Path().apply {
                moveTo(baseX - rx * 0.20f, baseY + ry * 0.08f)
                quadraticTo(
                    center.x + sign * rx * 0.50f,
                    center.y - ry * 1.24f,
                    tipX,
                    tipY,
                )
                quadraticTo(
                    center.x + sign * rx * 0.64f,
                    center.y - ry * 1.04f,
                    baseX + rx * 0.20f,
                    baseY + ry * 0.08f,
                )
                close()
            }
            drawPath(
                path = hornPath,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFFEE58), Color(0xFFF9A825)),
                    startY = tipY,
                    endY = baseY,
                ),
            )
            // Classic dark stripe across the horn.
            drawLine(
                color = Color(0xFF4E342E),
                start = Offset(baseX - rx * 0.10f, baseY - ry * 0.28f),
                end = Offset(baseX + rx * 0.16f, baseY - ry * 0.22f),
                strokeWidth = (w * 0.018f).coerceAtLeast(1f),
                cap = StrokeCap.Round,
            )
        }
        drawHorn(-1f)
        drawHorn(1f)

        // Red oni mask face.
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFF5252), Color(0xFFD32F2F), Color(0xFF9A0007)),
                center = Offset(center.x - rx * 0.2f, center.y - ry * 0.25f),
                radius = rx * 1.5f,
            ),
            topLeft = Offset(center.x - rx, center.y - ry),
            size = Size(rx * 2f, ry * 2f),
        )

        // Curly hair puffs along the forehead.
        val hairColor = Color(0xFF3E2723)
        val puffRadius = rx * 0.24f
        drawCircle(hairColor, puffRadius, Offset(center.x - rx * 0.44f, center.y - ry * 0.72f))
        drawCircle(hairColor, puffRadius * 1.08f, Offset(center.x, center.y - ry * 0.80f))
        drawCircle(hairColor, puffRadius, Offset(center.x + rx * 0.44f, center.y - ry * 0.72f))

        // Fierce-cute angled eyebrows.
        val browStroke = (w * 0.024f).coerceAtLeast(1.2f)
        drawLine(
            color = Color(0xFF212121),
            start = Offset(center.x - rx * 0.56f, center.y - ry * 0.26f),
            end = Offset(center.x - rx * 0.14f, center.y - ry * 0.10f),
            strokeWidth = browStroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = Color(0xFF212121),
            start = Offset(center.x + rx * 0.56f, center.y - ry * 0.26f),
            end = Offset(center.x + rx * 0.14f, center.y - ry * 0.10f),
            strokeWidth = browStroke,
            cap = StrokeCap.Round,
        )

        // Bright golden eyes with pupils.
        val eyeRadius = rx * 0.16f
        val leftEye = Offset(center.x - rx * 0.34f, center.y + ry * 0.04f)
        val rightEye = Offset(center.x + rx * 0.34f, center.y + ry * 0.04f)
        drawCircle(Color(0xFFFFF59D), eyeRadius, leftEye)
        drawCircle(Color(0xFFFFF59D), eyeRadius, rightEye)
        drawCircle(Color(0xFF1A1A1A), eyeRadius * 0.52f, leftEye)
        drawCircle(Color(0xFF1A1A1A), eyeRadius * 0.52f, rightEye)

        // Grinning mouth with two tiny white fangs.
        val mouthStroke = (w * 0.022f).coerceAtLeast(1.1f)
        val mouthPath = Path().apply {
            moveTo(center.x - rx * 0.42f, center.y + ry * 0.44f)
            quadraticTo(
                center.x,
                center.y + ry * 0.66f,
                center.x + rx * 0.42f,
                center.y + ry * 0.44f,
            )
        }
        drawPath(
            path = mouthPath,
            color = Color(0xFF212121),
            style = Stroke(width = mouthStroke, cap = StrokeCap.Round),
        )
        fun drawFang(sign: Float) {
            val fx = center.x + sign * rx * 0.24f
            val fy = center.y + ry * 0.48f
            val fangPath = Path().apply {
                moveTo(fx - rx * 0.08f, fy)
                lineTo(fx, fy - ry * 0.22f)
                lineTo(fx + rx * 0.08f, fy)
                close()
            }
            drawPath(path = fangPath, color = Color.White)
        }
        drawFang(-1f)
        drawFang(1f)
    }
}
