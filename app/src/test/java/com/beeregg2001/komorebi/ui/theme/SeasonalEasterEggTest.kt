package com.beeregg2001.komorebi.ui.theme

import org.junit.Assert.assertEquals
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

    @Test
    fun `isNewYearSeason returns true on Dec 31 through Jan 7`() {
        assertFalse(SeasonalEasterEgg.isNewYearSeason(LocalDate.of(2026, Month.DECEMBER, 30)))
        assertTrue(SeasonalEasterEgg.isNewYearSeason(LocalDate.of(2026, Month.DECEMBER, 31)))
        assertTrue(SeasonalEasterEgg.isNewYearSeason(LocalDate.of(2027, Month.JANUARY, 1)))
        assertTrue(SeasonalEasterEgg.isNewYearSeason(LocalDate.of(2027, Month.JANUARY, 7)))
        assertFalse(SeasonalEasterEgg.isNewYearSeason(LocalDate.of(2027, Month.JANUARY, 8)))
    }

    @Test
    fun `isSetsubunSeason returns true on Feb 2 through Feb 4`() {
        assertFalse(SeasonalEasterEgg.isSetsubunSeason(LocalDate.of(2027, Month.FEBRUARY, 1)))
        assertTrue(SeasonalEasterEgg.isSetsubunSeason(LocalDate.of(2027, Month.FEBRUARY, 2)))
        assertTrue(SeasonalEasterEgg.isSetsubunSeason(LocalDate.of(2027, Month.FEBRUARY, 3)))
        assertTrue(SeasonalEasterEgg.isSetsubunSeason(LocalDate.of(2027, Month.FEBRUARY, 4)))
        assertFalse(SeasonalEasterEgg.isSetsubunSeason(LocalDate.of(2027, Month.FEBRUARY, 5)))
    }

    @Test
    fun `currentEvent resolves each seasonal window`() {
        assertEquals(SeasonalEvent.CHRISTMAS, SeasonalEasterEgg.currentEvent(LocalDate.of(2026, Month.DECEMBER, 25)))
        assertEquals(SeasonalEvent.NEW_YEAR, SeasonalEasterEgg.currentEvent(LocalDate.of(2026, Month.DECEMBER, 31)))
        assertEquals(SeasonalEvent.NEW_YEAR, SeasonalEasterEgg.currentEvent(LocalDate.of(2027, Month.JANUARY, 1)))
        assertEquals(SeasonalEvent.SETSUBUN, SeasonalEasterEgg.currentEvent(LocalDate.of(2027, Month.FEBRUARY, 3)))
        assertEquals(SeasonalEvent.NONE, SeasonalEasterEgg.currentEvent(LocalDate.of(2026, Month.DECEMBER, 30)))
    }
}
