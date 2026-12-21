package com.beeregg2001.komorebi.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeQuickShortcutTest {
    @org.junit.Test
    fun channelSlotsPersistIndependently() {
        val first = HomeQuickShortcuts.updateRawSlot(null, 0, HomeQuickShortcut.CHANNEL, "gr011", false)
        val second = HomeQuickShortcuts.updateRawSlot(first, 3, HomeQuickShortcut.CHANNEL, "bs101", false)
        val edited = HomeQuickShortcuts.updateRawSlot(second, 1, HomeQuickShortcut.EPG, null, false)
        assertEquals(listOf("gr011", null, null, "bs101"), HomeQuickShortcuts.channelIds(edited))
        assertEquals(HomeQuickShortcut.CHANNEL, HomeQuickShortcuts.parseRawSlots(edited)[3])
    }

    @Test
    fun defaultSlots_standardBackendHasThreeDefaultTilesAndOneAddSlot() {
        val slots = HomeQuickShortcuts.defaultSlots(isTif = false)
        assertEquals(4, slots.size)
        assertEquals(
            listOf(
                HomeQuickShortcut.LIVE,
                HomeQuickShortcut.ON_AIR,
                HomeQuickShortcut.RECORDINGS,
                null,
            ),
            slots,
        )
    }

    @Test
    fun defaultSlots_tifBackendHasThreeTifSupportedTilesAndOneAddSlot() {
        val slots = HomeQuickShortcuts.defaultSlots(isTif = true)
        assertEquals(4, slots.size)
        assertEquals(
            listOf(
                HomeQuickShortcut.LIVE,
                HomeQuickShortcut.EPG,
                HomeQuickShortcut.VIDEO,
                null,
            ),
            slots,
        )
    }

    @Test
    fun serializeAndResolveSlots_roundTripsCustomAndEmptySlots() {
        val custom = listOf(
            HomeQuickShortcut.EPG,
            null,
            HomeQuickShortcut.SETTINGS,
            HomeQuickShortcut.NOTIFICATIONS,
        )
        val json = HomeQuickShortcuts.serializeSlots(custom)
        val resolved = HomeQuickShortcuts.resolveSlots(
            rawJson = json,
            isTif = false,
            hideAppsTab = false,
            showInputSource = false,
        )
        assertEquals(custom, resolved)
    }

    @Test
    fun resolveSlots_filtersUnavailableShortcutsToNullWithoutBreakingOtherSlots() {
        val custom = listOf(
            HomeQuickShortcut.APPS,
            HomeQuickShortcut.TV_INPUTS,
            HomeQuickShortcut.ON_AIR,
            HomeQuickShortcut.SETTINGS,
        )
        val json = HomeQuickShortcuts.serializeSlots(custom)

        val resolvedStandardHiddenApps = HomeQuickShortcuts.resolveSlots(
            rawJson = json,
            isTif = false,
            hideAppsTab = true,
            showInputSource = false,
        )
        assertEquals(
            listOf(
                null,
                null,
                HomeQuickShortcut.ON_AIR,
                HomeQuickShortcut.SETTINGS,
            ),
            resolvedStandardHiddenApps,
        )

        val resolvedTif = HomeQuickShortcuts.resolveSlots(
            rawJson = json,
            isTif = true,
            hideAppsTab = false,
            showInputSource = true,
        )
        assertEquals(
            listOf(
                HomeQuickShortcut.APPS,
                HomeQuickShortcut.TV_INPUTS,
                null,
                HomeQuickShortcut.SETTINGS,
            ),
            resolvedTif,
        )
    }

    @Test
    fun parseRawSlots_fallsBackToDefaultsOnBlankOrMalformedJson() {
        assertEquals(
            HomeQuickShortcuts.defaultSlots(isTif = false),
            HomeQuickShortcuts.parseRawSlots(null, isTif = false),
        )
        assertEquals(
            HomeQuickShortcuts.defaultSlots(isTif = false),
            HomeQuickShortcuts.parseRawSlots("not-json", isTif = false),
        )
        assertEquals(
            HomeQuickShortcuts.defaultSlots(isTif = false),
            HomeQuickShortcuts.parseRawSlots("[\"LIVE\"]", isTif = false),
        )
    }

    @Test
    fun updateSlot_replacesOnlyTargetSlot() {
        val initial = HomeQuickShortcuts.defaultSlots(isTif = false)
        val updated = HomeQuickShortcuts.updateSlot(initial, 3, HomeQuickShortcut.EPG)
        assertEquals(
            listOf(
                HomeQuickShortcut.LIVE,
                HomeQuickShortcut.ON_AIR,
                HomeQuickShortcut.RECORDINGS,
                HomeQuickShortcut.EPG,
            ),
            updated,
        )

        val cleared = HomeQuickShortcuts.updateSlot(updated, 1, null)
        assertNull(cleared[1])
        assertEquals(HomeQuickShortcut.LIVE, cleared[0])
        assertEquals(HomeQuickShortcut.RECORDINGS, cleared[2])
        assertEquals(HomeQuickShortcut.EPG, cleared[3])
    }

    @Test
    fun availableShortcuts_respectsEnvironmentFlags() {
        val tifNoAppsNoInput = HomeQuickShortcuts.availableShortcuts(
            isTif = true,
            hideAppsTab = true,
            showInputSource = false,
        )
        assertFalse(HomeQuickShortcut.ON_AIR in tifNoAppsNoInput)
        assertFalse(HomeQuickShortcut.RESERVE in tifNoAppsNoInput)
        assertFalse(HomeQuickShortcut.APPS in tifNoAppsNoInput)
        assertFalse(HomeQuickShortcut.TV_INPUTS in tifNoAppsNoInput)
        assertTrue(HomeQuickShortcut.EPG in tifNoAppsNoInput)
        assertTrue(HomeQuickShortcut.JELLYFIN_LIBRARY in tifNoAppsNoInput)
        assertTrue(HomeQuickShortcut.SETTINGS in tifNoAppsNoInput)
    }

    @Test
    fun jellyfinLibraryShortcut_roundTripsAndHasExpectedLabels() {
        assertEquals(com.beeregg2001.komorebi.R.string.shortcut_jellyfin_library_title, HomeQuickShortcut.JELLYFIN_LIBRARY.titleRes)
        assertEquals(com.beeregg2001.komorebi.R.string.shortcut_jellyfin_library_description, HomeQuickShortcut.JELLYFIN_LIBRARY.descriptionRes)

        val custom = listOf(
            HomeQuickShortcut.LIVE,
            HomeQuickShortcut.JELLYFIN_LIBRARY,
            null,
            HomeQuickShortcut.SETTINGS,
        )
        val json = HomeQuickShortcuts.serializeSlots(custom)
        val resolved = HomeQuickShortcuts.resolveSlots(
            rawJson = json,
            isTif = true,
            hideAppsTab = true,
            showInputSource = false,
        )
        assertEquals(custom, resolved)
    }

    @Test
    fun resolveSlots_fallsBackToSlotDefaultWhenSavedKeyIsRemoved() {
        val resolvedFromSlot3 = HomeQuickShortcuts.resolveSlots(
            rawJson = "[\"LIVE\",\"ON_AIR\",\"RECORDINGS\",\"AI_CONCIERGE\"]",
            isTif = false,
            hideAppsTab = false,
            showInputSource = false,
        )
        assertEquals(
            listOf(
                HomeQuickShortcut.LIVE,
                HomeQuickShortcut.ON_AIR,
                HomeQuickShortcut.RECORDINGS,
                null,
            ),
            resolvedFromSlot3,
        )

        val resolvedFromSlot0 = HomeQuickShortcuts.resolveSlots(
            rawJson = "[\"AI_CONCIERGE\",\"ON_AIR\",\"RECORDINGS\",null]",
            isTif = false,
            hideAppsTab = false,
            showInputSource = false,
        )
        assertEquals(
            listOf(
                HomeQuickShortcut.LIVE,
                HomeQuickShortcut.ON_AIR,
                HomeQuickShortcut.RECORDINGS,
                null,
            ),
            resolvedFromSlot0,
        )
    }
}
