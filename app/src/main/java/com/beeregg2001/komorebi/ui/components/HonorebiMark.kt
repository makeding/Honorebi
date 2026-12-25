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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.painterResource
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.theme.SeasonalEasterEgg

/**
 * Honorebi のブランドマークを表示する共通コンポーザブル。
 * クリスマス期間中は右上の角にサンタ帽を重ねて表示する。
 */
@Composable
fun HonorebiMark(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    showChristmasHat: Boolean = SeasonalEasterEgg.isChristmasSeason(),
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
        if (showChristmasHat) {
            Canvas(modifier = Modifier.fillMaxSize()) {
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
        }
    }
}
