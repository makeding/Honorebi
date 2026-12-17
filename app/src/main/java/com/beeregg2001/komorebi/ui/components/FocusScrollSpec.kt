package com.beeregg2001.komorebi.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.data.FocusScrollMode

val LocalFocusScrollMode = staticCompositionLocalOf { FocusScrollMode.SAFE_MARGIN }

@OptIn(ExperimentalFoundationApi::class)
val LocalPlatformBringIntoViewSpec = staticCompositionLocalOf<BringIntoViewSpec?> { null }

internal fun calculateSafeMarginScrollDistance(
    offset: Float,
    size: Float,
    containerSize: Float,
    topSafeInsetPx: Float,
    bottomSafeInsetPx: Float,
): Float {
    if (containerSize <= 0f) return 0f
    val minStart = topSafeInsetPx.coerceIn(0f, containerSize)
    val maxEnd = (containerSize - bottomSafeInsetPx).coerceIn(minStart, containerSize)
    val availableSpan = maxEnd - minStart
    if (size >= availableSpan) {
        return when {
            offset < minStart -> offset - minStart
            offset + size > maxEnd && offset > minStart ->
                (offset + size - maxEnd).coerceAtMost(offset - minStart)
            else -> 0f
        }
    }
    return when {
        offset < minStart -> offset - minStart
        offset + size > maxEnd -> (offset + size) - maxEnd
        else -> 0f
    }
}

internal fun calculateHybridPivotScrollDistance(
    offset: Float,
    size: Float,
    containerSize: Float,
    topSafeInsetPx: Float,
    bottomSafeInsetPx: Float,
    isAtTop: Boolean,
    pivotFraction: Float = 0.28f,
): Float {
    if (containerSize <= 0f) return 0f
    val minStart = topSafeInsetPx.coerceIn(0f, containerSize)
    val maxEnd = (containerSize - bottomSafeInsetPx).coerceIn(minStart, containerSize)
    if (isAtTop && offset >= minStart && offset + size <= maxEnd) {
        return 0f
    }
    val rawPivot = (containerSize * pivotFraction).coerceAtLeast(minStart)
    val maxPivotForBottom = (maxEnd - size).coerceAtLeast(minStart)
    val targetLeading = rawPivot.coerceAtMost(maxPivotForBottom)
    return offset - targetLeading
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProvideVerticalFocusScrollSpec(
    isAtTop: () -> Boolean,
    topSafeInset: Dp = 0.dp,
    bottomSafeInset: Dp = 0.dp,
    mode: FocusScrollMode = LocalFocusScrollMode.current,
    content: @Composable () -> Unit,
) {
    val platformSpec = LocalPlatformBringIntoViewSpec.current ?: LocalBringIntoViewSpec.current
    val density = LocalDensity.current
    val topSafeInsetPx = with(density) { topSafeInset.toPx() }
    val bottomSafeInsetPx = with(density) { bottomSafeInset.toPx() }
    val currentIsAtTop by rememberUpdatedState(isAtTop)

    val activeSpec = remember(mode, platformSpec, topSafeInsetPx, bottomSafeInsetPx) {
        when (mode) {
            FocusScrollMode.SYSTEM_DEFAULT -> platformSpec
            FocusScrollMode.SAFE_MARGIN -> object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float = calculateSafeMarginScrollDistance(
                    offset = offset,
                    size = size,
                    containerSize = containerSize,
                    topSafeInsetPx = topSafeInsetPx,
                    bottomSafeInsetPx = bottomSafeInsetPx,
                )
            }
            FocusScrollMode.HYBRID_PIVOT -> object : BringIntoViewSpec {
                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float,
                ): Float = calculateHybridPivotScrollDistance(
                    offset = offset,
                    size = size,
                    containerSize = containerSize,
                    topSafeInsetPx = topSafeInsetPx,
                    bottomSafeInsetPx = bottomSafeInsetPx,
                    isAtTop = currentIsAtTop(),
                )
            }
        }
    }

    CompositionLocalProvider(
        LocalPlatformBringIntoViewSpec provides platformSpec,
        LocalBringIntoViewSpec provides activeSpec,
        content = content,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProvidePlatformBringIntoViewSpec(
    content: @Composable () -> Unit,
) {
    val platformSpec = LocalPlatformBringIntoViewSpec.current
    if (platformSpec != null) {
        CompositionLocalProvider(
            LocalBringIntoViewSpec provides platformSpec,
            content = content,
        )
    } else {
        content()
    }
}
