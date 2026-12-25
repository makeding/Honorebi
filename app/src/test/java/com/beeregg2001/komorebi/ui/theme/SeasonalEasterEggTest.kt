package com.beeregg2001.komorebi.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.Month

class SeasonalEasterEggTest {
    @Test
    fun `isChristmasSeason returns true only on Dec 24 to 26`() {
        assertFalse(SeasonalEasterEgg.isChristmasSeason(LocalDate.of(2026, Month.DECEMBER, 23)))
        assertTrue(SeasonalEasterEgg.isChristmasSeason(LocalDate.of(2026, Month.DECEMBER, 24)))
        assertTrue(SeasonalEasterEgg.isChristmasSeason(LocalDate.of(2026, Month.DECEMBER, 25)))
        assertTrue(SeasonalEasterEgg.isChristmasSeason(LocalDate.of(2026, Month.DECEMBER, 26)))
        assertFalse(SeasonalEasterEgg.isChristmasSeason(LocalDate.of(2026, Month.DECEMBER, 27)))
        assertFalse(SeasonalEasterEgg.isChristmasSeason(LocalDate.of(2026, Month.JANUARY, 1)))
    }
}
