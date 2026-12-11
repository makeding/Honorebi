package com.beeregg2001.komorebi.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

/**
 * Lightweight shared pulse alpha for TV skeleton placeholders.
 * Uses a single alpha tween instead of linear-gradient shaders to stay fast on 32-bit TVs.
 */
@Composable
fun rememberSkeletonPulseAlpha(): Float {
    val transition = rememberInfiniteTransition(label = "skeletonPulse")
    val alpha by transition.animateFloat(
        initialValue = 0.07f,
        targetValue = 0.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
    return alpha
}

@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    alpha: Float = rememberSkeletonPulseAlpha(),
    shape: Shape = RoundedCornerShape(8.dp),
) {
    val colors = KomorebiTheme.colors
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.textPrimary.copy(alpha = alpha)),
    )
}

@Composable
fun LiveListSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 24.dp, start = 48.dp, end = 48.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Genre chip strip placeholder
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(5) { idx ->
                SkeletonBox(
                    modifier = Modifier
                        .width(if (idx == 0) 76.dp else 96.dp)
                        .height(30.dp),
                    alpha = pulse,
                    shape = RoundedCornerShape(16.dp),
                )
            }
        }
        // Channel group rows
        repeat(2) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SkeletonBox(
                    modifier = Modifier
                        .width(120.dp)
                        .height(20.dp),
                    alpha = pulse,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(4) {
                        Column(
                            modifier = Modifier.width(210.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SkeletonBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f),
                                alpha = pulse,
                                shape = RoundedCornerShape(10.dp),
                            )
                            SkeletonBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.85f)
                                    .height(14.dp),
                                alpha = pulse,
                            )
                            SkeletonBox(
                                modifier = Modifier
                                    .fillMaxWidth(0.55f)
                                    .height(12.dp),
                                alpha = pulse,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReserveListSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 6.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(7) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(KomorebiTheme.colors.surface.copy(alpha = 0.45f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SkeletonBox(
                    modifier = Modifier
                        .width(96.dp)
                        .height(20.dp),
                    alpha = pulse,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth(0.65f)
                            .height(16.dp),
                        alpha = pulse,
                    )
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth(0.38f)
                            .height(12.dp),
                        alpha = pulse,
                    )
                }
                SkeletonBox(
                    modifier = Modifier
                        .width(64.dp)
                        .height(22.dp),
                    alpha = pulse,
                    shape = RoundedCornerShape(6.dp),
                )
            }
        }
    }
}

@Composable
fun EpgGridSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(KomorebiTheme.colors.background)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Channel headers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(modifier = Modifier.width(48.dp))
            repeat(6) {
                SkeletonBox(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp),
                    alpha = pulse,
                    shape = RoundedCornerShape(6.dp),
                )
            }
        }
        // Time column + program cells
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(48.dp)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                repeat(6) {
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        alpha = pulse,
                        shape = RoundedCornerShape(6.dp),
                    )
                }
            }
            repeat(6) { col ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val weights = when (col % 3) {
                        0 -> listOf(1.2f, 0.8f, 1.5f, 1.0f)
                        1 -> listOf(0.7f, 1.6f, 1.0f, 1.2f)
                        else -> listOf(1.4f, 1.0f, 0.9f, 1.2f)
                    }
                    weights.forEach { w ->
                        SkeletonBox(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(w),
                            alpha = pulse,
                            shape = RoundedCornerShape(6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EpgSearchResultsSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(6) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(KomorebiTheme.colors.surface.copy(alpha = 0.45f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                SkeletonBox(
                    modifier = Modifier
                        .width(108.dp)
                        .height(18.dp),
                    alpha = pulse,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(16.dp),
                        alpha = pulse,
                    )
                    SkeletonBox(
                        modifier = Modifier
                            .fillMaxWidth(0.4f)
                            .height(12.dp),
                        alpha = pulse,
                    )
                }
            }
        }
    }
}

@Composable
fun SeriesEpisodeMatrixSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(128.dp)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBox(
                    modifier = Modifier
                        .width(136.dp)
                        .height(44.dp),
                    alpha = pulse,
                )
                repeat(4) {
                    SkeletonBox(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        alpha = pulse,
                    )
                }
            }
        }
    }
}

@Composable
fun RecordDetailSkeleton(modifier: Modifier = Modifier) {
    val pulse = rememberSkeletonPulseAlpha()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SkeletonBox(modifier = Modifier.fillMaxWidth(0.92f).height(13.dp), alpha = pulse)
        SkeletonBox(modifier = Modifier.fillMaxWidth(0.85f).height(13.dp), alpha = pulse)
        SkeletonBox(modifier = Modifier.fillMaxWidth(0.62f).height(13.dp), alpha = pulse)
    }
}
