package com.beeregg2001.komorebi.ui.home.components

import com.beeregg2001.komorebi.ui.video.jellyfin.JellyfinItemActionDialog
import android.app.Application
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.KonomiProgram
import com.beeregg2001.komorebi.ui.home.FocusMemory
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "ja-rJP-w960dp-h540dp-land")
class WatchHistoryActionDialogTest {
    @get:Rule val compose = createComposeRule()

    private fun sampleHistory() = KonomiHistoryProgram(
        program = KonomiProgram(
            id = "42",
            title = "生徒会にも穴はある！【規制解除版】 #11",
            description = "",
            detail = null,
            start_time = "2026-12-22T23:30:00+09:00",
            end_time = "2026-12-23T00:00:00+09:00",
            channel_id = "gr001",
        ),
        playback_position = 1454.0,
        last_watched_at = "2026-12-23T00:10:00+09:00",
        channel = null,
    )

    @Test fun historyMenuUsesVerticalActionsWithPlaybackFocused() {
        compose.setContent {
            KomorebiTheme {
                WatchHistoryActionDialog(
                    history = sampleHistory(),
                    onPlay = {},
                    onDelete = {},
                    onClearAll = {},
                    onOpenSeries = null,
                    onDismiss = {},
                )
            }
        }
        compose.mainClock.advanceTimeBy(150)
        compose.onNodeWithTag("home_action_play").assertIsFocused()
        var previousBottom = 0f
        listOf("続きから再生", "この履歴を削除", "全履歴を削除", "閉じる").forEach { label ->
            val node = compose.onNodeWithText(label)
            node.assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue(bounds.top.value >= previousBottom)
            previousBottom = bounds.bottom.value
            assertTrue("$label should not wrap vertically (height=${bounds.bottom - bounds.top})", (bounds.bottom - bounds.top).value < 65f)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun continueJellyfinCardLongPressAndMenuOpenActionsWithoutPlaying() {
        val item = JellyfinVodItem(id = "42", name = "Movie", type = "Movie")
        val entry = ContinueWatchingEntry.Jellyfin(item)
        val memory = FocusMemory()
        val menu = mutableStateOf<ContinueWatchingEntry?>(null)
        var plays = 0
        var focusId = ""
        compose.setContent {
            KomorebiTheme {
                WatchHistorySection(
                    entries = listOf(entry), recentRecordings = emptyList(),
                    konomiIp = "", konomiPort = "", sectionId = "history", focusMemory = memory,
                    onHistoryClick = {}, onJellyfinClick = { plays++ },
                    onEntryFocused = { _, id -> focusId = id },
                    onEntryLongClick = { menu.value = it },
                )
                (menu.value as? ContinueWatchingEntry.Jellyfin)?.let { target ->
                    JellyfinItemActionDialog(
                        item = target.item, onPlay = { plays++ }, onOpenSeries = {},
                        onDismiss = {
                            menu.value = null
                            memory.remember(0, "history", target.stableId)
                        },
                    )
                }
            }
        }
        val card = compose.onNodeWithText("Movie")
        card.requestFocus()
        assertEquals("jf:42", focusId)
        card.performKeyPress(KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_CENTER)))
        compose.mainClock.advanceTimeBy(550)
        val play = compose.onNodeWithTag("home_action_play")
        play.assertIsFocused().performKeyPress(KeyEvent(AndroidKeyEvent(AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_DPAD_CENTER)))
        assertEquals(0, plays)
        play.performKeyInput { pressKey(Key.Back) }
        card.assertIsFocused().performKeyInput { pressKey(Key.Menu) }
        compose.mainClock.advanceTimeBy(150)
        play.assertIsFocused()
        assertEquals(0, plays)
    }

    @Test fun seriesButtonInvokesOpenSeriesCallback() {
        var seriesClicks = 0
        compose.setContent {
            KomorebiTheme {
                WatchHistoryActionDialog(
                    history = sampleHistory(),
                    onPlay = {},
                    onDelete = {},
                    onClearAll = {},
                    onOpenSeries = { seriesClicks++ },
                    seriesLabel = "シリーズを見る",
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("シリーズを見る").assertIsDisplayed().requestFocus().performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        assertEquals(1, seriesClicks)
    }
}
