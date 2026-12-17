@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalTestApi::class)

package com.beeregg2001.komorebi.ui.home.components

import android.app.Application
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.beeregg2001.komorebi.data.HomeQuickShortcut
import com.beeregg2001.komorebi.data.HomeQuickShortcuts
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w960dp-h540dp-land")
class HomeHeroDashboardTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun quickShortcutsGrid_rendersThreeDefaultTilesAndOneAddButton() {
        val slots = HomeQuickShortcuts.defaultSlots(isTif = false)
        val clicks = mutableListOf<Pair<Int, HomeQuickShortcut>>()
        val edits = mutableListOf<Int>()

        compose.setContent {
            KomorebiTheme {
                Box(modifier = Modifier.width(520.dp).height(168.dp)) {
                    QuickShortcutsGrid(
                        slots = slots,
                        lastWatchedChannelName = "NHK総合",
                        recentRecordingsCount = 12,
                        upcomingReserves = emptyList(),
                        timeFormat = "24H",
                        heroRequester = remember { FocusRequester() },
                        topBarRequester = remember { FocusRequester() },
                        tile0Requester = remember { FocusRequester() },
                        tile1Requester = remember { FocusRequester() },
                        tile2Requester = remember { FocusRequester() },
                        tile3Requester = remember { FocusRequester() },
                        onSlotClick = { idx, shortcut -> clicks += idx to shortcut },
                        onSlotEdit = { idx -> edits += idx },
                    )
                }
            }
        }

        compose.onNodeWithText("ライブ").assertIsDisplayed()
        compose.onNodeWithText("放送中").assertIsDisplayed()
        compose.onNodeWithText("録画リスト").assertIsDisplayed()
        compose.onNodeWithText("追加").assertIsDisplayed()

        // Add tile (slot 3) should be left-aligned identically to the tile directly above it (slot 1)
        val onAirLeft = compose.onNodeWithText("放送中").getBoundsInRoot().left.value
        val addLeft = compose.onNodeWithText("追加").getBoundsInRoot().left.value
        assertTrue(
            "Expected Add tile label left ($addLeft) to align with OnAir tile label left ($onAirLeft)",
            abs(addLeft - onAirLeft) < 1f,
        )

        // Short click on tile 0 triggers click action, not edit
        compose.onNodeWithTag("home_shortcut_tile_0").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(0 to HomeQuickShortcut.LIVE), clicks)
        assertTrue(edits.isEmpty())

        // Short click on add slot (tile 3) triggers edit for slot 3
        compose.onNodeWithTag("home_shortcut_tile_3").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf(3), edits)
    }

    @Test
    fun quickShortcutsGrid_supportsLongPressAndMenuEditOnAllFourTiles() {
        val slots = listOf(
            HomeQuickShortcut.LIVE,
            HomeQuickShortcut.ON_AIR,
            HomeQuickShortcut.RECORDINGS,
            HomeQuickShortcut.EPG,
        )
        val clicks = mutableListOf<Pair<Int, HomeQuickShortcut>>()
        val edits = mutableListOf<Int>()
        lateinit var tileRequesters: List<FocusRequester>

        compose.setContent {
            KomorebiTheme {
                val r0 = remember { FocusRequester() }
                val r1 = remember { FocusRequester() }
                val r2 = remember { FocusRequester() }
                val r3 = remember { FocusRequester() }
                tileRequesters = listOf(r0, r1, r2, r3)

                Box(modifier = Modifier.width(520.dp).height(168.dp)) {
                    QuickShortcutsGrid(
                        slots = slots,
                        lastWatchedChannelName = null,
                        recentRecordingsCount = 0,
                        upcomingReserves = emptyList(),
                        timeFormat = "24H",
                        heroRequester = remember { FocusRequester() },
                        topBarRequester = remember { FocusRequester() },
                        tile0Requester = r0,
                        tile1Requester = r1,
                        tile2Requester = r2,
                        tile3Requester = r3,
                        onSlotClick = { idx, shortcut -> clicks += idx to shortcut },
                        onSlotEdit = { idx -> edits += idx },
                    )
                }
            }
        }

        compose.waitForIdle()

        // Long-press DPAD_CENTER on tile 0..3 triggers edit without firing click
        for (slotIdx in 0..3) {
            compose.runOnIdle { tileRequesters[slotIdx].requestFocus() }
            compose.waitForIdle()
            compose.onNodeWithTag("home_shortcut_tile_$slotIdx").performKeyPress(
                KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0)),
            )
            compose.mainClock.advanceTimeBy(450L)
            compose.onNodeWithTag("home_shortcut_tile_$slotIdx").performKeyPress(
                KeyEvent(AndroidKeyEvent(0L, 450L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0)),
            )
            compose.waitForIdle()
        }

        assertEquals(listOf(0, 1, 2, 3), edits)
        assertTrue(clicks.isEmpty())

        // MENU key also opens edit
        compose.runOnIdle { tileRequesters[1].requestFocus() }
        compose.waitForIdle()
        compose.onNodeWithTag("home_shortcut_tile_1").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_MENU, 0)),
        )
        compose.onNodeWithTag("home_shortcut_tile_1").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 10L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_MENU, 0)),
        )
        compose.waitForIdle()
        assertEquals(listOf(0, 1, 2, 3, 1), edits)
    }

    @Test
    fun editDialog_ignoresUnpairedLongPressReleaseAndAppliesSelectionOrClear() {
        var slots by mutableStateOf(HomeQuickShortcuts.defaultSlots(isTif = false))
        var editingSlot by mutableStateOf<Int?>(null)
        lateinit var tile0Requester: FocusRequester
        lateinit var tile3Requester: FocusRequester

        compose.setContent {
            KomorebiTheme {
                tile0Requester = remember { FocusRequester() }
                val r1 = remember { FocusRequester() }
                val r2 = remember { FocusRequester() }
                tile3Requester = remember { FocusRequester() }
                LaunchedEffect(Unit) { tile0Requester.requestFocus() }

                Box(modifier = Modifier.width(520.dp).height(168.dp)) {
                    QuickShortcutsGrid(
                        slots = slots,
                        lastWatchedChannelName = null,
                        recentRecordingsCount = 0,
                        upcomingReserves = emptyList(),
                        timeFormat = "24H",
                        heroRequester = remember { FocusRequester() },
                        topBarRequester = remember { FocusRequester() },
                        tile0Requester = tile0Requester,
                        tile1Requester = r1,
                        tile2Requester = r2,
                        tile3Requester = tile3Requester,
                        onSlotClick = { _, _ -> },
                        onSlotEdit = { editingSlot = it },
                    )
                }

                editingSlot?.let { slotIdx ->
                    HomeShortcutEditDialog(
                        slotIndex = slotIdx,
                        currentShortcut = slots[slotIdx],
                        allSlots = slots,
                        availableShortcuts = HomeQuickShortcuts.availableShortcuts(
                            isTif = false,
                            hideAppsTab = false,
                            showInputSource = false,
                        ),
                        showResetDefaults = slots != HomeQuickShortcuts.defaultSlots(isTif = false),
                        onSelectShortcut = { selected ->
                            slots = HomeQuickShortcuts.updateSlot(slots, slotIdx, selected)
                            editingSlot = null
                        },
                        onClearSlot = {
                            slots = HomeQuickShortcuts.updateSlot(slots, slotIdx, null)
                            editingSlot = null
                        },
                        onResetDefaults = {
                            slots = HomeQuickShortcuts.defaultSlots(isTif = false)
                            editingSlot = null
                        },
                        onDismiss = { editingSlot = null },
                    )
                }
            }
        }

        compose.waitForIdle()

        // Long-press tile 0 to open dialog, then release key while dialog has focus
        compose.onNodeWithTag("home_shortcut_tile_0").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0)),
        )
        compose.mainClock.advanceTimeBy(450L)
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(120L)
        compose.waitForIdle()

        assertEquals(0, editingSlot)
        compose.onNodeWithTag("shortcut_option_LIVE").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 20L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0)),
        )
        compose.waitForIdle()
        // Unpaired KeyUp must NOT have selected LIVE and closed the dialog
        assertEquals(0, editingSlot)

        // Select EPG to replace slot 0
        compose.onNodeWithTag("shortcut_option_EPG").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertNull(editingSlot)
        assertEquals(HomeQuickShortcut.EPG, slots[0])

        // Open slot 3 (add button) and assign SETTINGS
        compose.onNodeWithTag("home_shortcut_tile_3").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(3, editingSlot)
        compose.onNodeWithTag("shortcut_options_list")
            .performScrollToNode(hasTestTag("shortcut_option_SETTINGS"))
        compose.onNodeWithTag("shortcut_option_SETTINGS").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertEquals(HomeQuickShortcut.SETTINGS, slots[3])

        // Re-open slot 3 and clear it back to Add button
        compose.runOnIdle { tile3Requester.requestFocus() }
        compose.waitForIdle()
        compose.onNodeWithTag("home_shortcut_tile_3").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_MENU, 0)),
        )
        compose.onNodeWithTag("home_shortcut_tile_3").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 10L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_MENU, 0)),
        )
        compose.waitForIdle()
        assertEquals(3, editingSlot)
        compose.onNodeWithTag("shortcut_edit_clear")
            .requestFocus()
            .performKeyInput {
                keyDown(Key.DirectionCenter)
                keyUp(Key.DirectionCenter)
            }
        compose.waitForIdle()
        assertNull(slots[3])

        // Re-open slot 0 and reset to defaults
        compose.runOnIdle { tile0Requester.requestFocus() }
        compose.waitForIdle()
        compose.onNodeWithTag("home_shortcut_tile_0").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_MENU, 0)),
        )
        compose.onNodeWithTag("home_shortcut_tile_0").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 10L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_MENU, 0)),
        )
        compose.waitForIdle()
        assertEquals(0, editingSlot)
        compose.onNodeWithTag("shortcut_edit_reset")
            .requestFocus()
            .performKeyInput {
                keyDown(Key.DirectionCenter)
                keyUp(Key.DirectionCenter)
            }
        compose.waitForIdle()
        assertEquals(HomeQuickShortcuts.defaultSlots(isTif = false), slots)
    }
}
