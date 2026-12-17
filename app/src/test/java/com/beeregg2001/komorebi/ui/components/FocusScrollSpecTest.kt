package com.beeregg2001.komorebi.ui.components

import com.beeregg2001.komorebi.data.FocusScrollMode
import org.junit.Assert.assertEquals
import org.junit.Test

class FocusScrollSpecTest {

    @Test
    fun focusScrollModeDefaultsToSafeMarginAndParsesKnownValues() {
        assertEquals(FocusScrollMode.SAFE_MARGIN, FocusScrollMode.fromPreference(null))
        assertEquals(FocusScrollMode.SAFE_MARGIN, FocusScrollMode.fromPreference("UNKNOWN"))
        assertEquals(FocusScrollMode.SAFE_MARGIN, FocusScrollMode.fromPreference("SAFE_MARGIN"))
        assertEquals(FocusScrollMode.HYBRID_PIVOT, FocusScrollMode.fromPreference("HYBRID_PIVOT"))
        assertEquals(FocusScrollMode.SYSTEM_DEFAULT, FocusScrollMode.fromPreference("SYSTEM_DEFAULT"))
    }

    @Test
    fun safeMarginDoesNotScrollWhenHomeHeroOrQuickAppsStripIsInsideSafeZone() {
        val containerSize = 1080f
        val topSafeInset = 152f
        val bottomSafeInset = 128f

        // Hero card: [152, 488]
        assertEquals(
            0f,
            calculateSafeMarginScrollDistance(
                offset = 152f,
                size = 336f,
                containerSize = containerSize,
                topSafeInsetPx = topSafeInset,
                bottomSafeInsetPx = bottomSafeInset,
            ),
            0.01f,
        )

        // Quick Apps Strip: [520, 612]
        assertEquals(
            0f,
            calculateSafeMarginScrollDistance(
                offset = 520f,
                size = 92f,
                containerSize = containerSize,
                topSafeInsetPx = topSafeInset,
                bottomSafeInsetPx = bottomSafeInset,
            ),
            0.01f,
        )
    }

    @Test
    fun safeMarginScrollsMinimalDistanceWhenItemExtendsBeyondSafeBounds() {
        val containerSize = 1080f
        val topSafeInset = 152f
        val bottomSafeInset = 128f // maxEnd = 952f

        // Extending past bottom edge: 724 + 272 = 996 > 952 -> +44f
        assertEquals(
            44f,
            calculateSafeMarginScrollDistance(
                offset = 724f,
                size = 272f,
                containerSize = containerSize,
                topSafeInsetPx = topSafeInset,
                bottomSafeInsetPx = bottomSafeInset,
            ),
            0.01f,
        )

        // Clipped behind top edge: 80 < 152 -> -72f
        assertEquals(
            -72f,
            calculateSafeMarginScrollDistance(
                offset = 80f,
                size = 272f,
                containerSize = containerSize,
                topSafeInsetPx = topSafeInset,
                bottomSafeInsetPx = bottomSafeInset,
            ),
            0.01f,
        )
    }

    @Test
    fun safeMarginHandlesOversizedItemAndZeroContainerGracefully() {
        assertEquals(
            0f,
            calculateSafeMarginScrollDistance(
                offset = 100f,
                size = 200f,
                containerSize = 0f,
                topSafeInsetPx = 152f,
                bottomSafeInsetPx = 128f,
            ),
            0.01f,
        )

        // availableSpan = 952 - 152 = 800; item size = 900 -> cap scroll to align top at minStart
        assertEquals(
            48f,
            calculateSafeMarginScrollDistance(
                offset = 200f,
                size = 900f,
                containerSize = 1080f,
                topSafeInsetPx = 152f,
                bottomSafeInsetPx = 128f,
            ),
            0.01f,
        )
    }

    @Test
    fun hybridPivotKeepsTopViewportPinnedUntilFocusLeavesSafeZone() {
        val containerSize = 1080f
        val topSafeInset = 152f
        val bottomSafeInset = 128f // maxEnd = 952f

        // At top, focusing Quick Apps Strip stays at 0f
        assertEquals(
            0f,
            calculateHybridPivotScrollDistance(
                offset = 520f,
                size = 92f,
                containerSize = containerSize,
                topSafeInsetPx = topSafeInset,
                bottomSafeInsetPx = bottomSafeInset,
                isAtTop = true,
            ),
            0.01f,
        )

        // Moving below maxEnd scrolls to 28% pivot (302.4f)
        assertEquals(
            724f - 302.4f,
            calculateHybridPivotScrollDistance(
                offset = 724f,
                size = 272f,
                containerSize = containerSize,
                topSafeInsetPx = topSafeInset,
                bottomSafeInsetPx = bottomSafeInset,
                isAtTop = true,
            ),
            0.01f,
        )

        // Already at pivot while scrolled -> 0f (no horizontal focus jitter)
        assertEquals(
            0f,
            calculateHybridPivotScrollDistance(
                offset = 302.4f,
                size = 272f,
                containerSize = containerSize,
                topSafeInsetPx = topSafeInset,
                bottomSafeInsetPx = bottomSafeInset,
                isAtTop = false,
            ),
            0.01f,
        )
    }
}
