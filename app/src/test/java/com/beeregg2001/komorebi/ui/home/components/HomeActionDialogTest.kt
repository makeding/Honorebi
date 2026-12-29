@file:OptIn(ExperimentalTestApi::class)

package com.beeregg2001.komorebi.ui.home.components

import com.beeregg2001.komorebi.ui.components.CardActionDialog
import com.beeregg2001.komorebi.ui.components.CardActionItem
import com.beeregg2001.komorebi.ui.components.CardActionRole
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.KonomiProgram
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [28], qualifiers = "w960dp-h540dp-land-mdpi")
class HomeActionDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun homeActionDialog_rendersActionsAndInvokesCallbacks() {
        var seriesClicked = false
        var dismissed = false
        compose.setContent {
            KomorebiTheme {
                CardActionDialog(
                    title = "葬送のフリーレン 第28話",
                    subtitle = "テスト局 · 3/22(金)",
                    actions = listOf(
                        CardActionItem(
                            id = "play",
                            label = "再生する",
                            icon = Icons.Default.PlayArrow,
                            role = CardActionRole.PRIMARY,
                            onClick = {},
                        ),
                        CardActionItem(
                            id = "series",
                            label = "シリーズを見る",
                            subtitle = "葬送のフリーレン",
                            icon = Icons.Default.VideoLibrary,
                            onClick = { seriesClicked = true },
                        ),
                    ),
                    onDismiss = { dismissed = true },
                )
            }
        }

        compose.mainClock.advanceTimeBy(120L)
        compose.waitForIdle()

        compose.onNodeWithText("葬送のフリーレン 第28話").assertExists()
        compose.onNodeWithText("テスト局 · 3/22(金)").assertExists()

        // Unpaired DPAD_CENTER KeyUp from long-press must not trigger primary action.
        compose.onNodeWithTag("home_action_play").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 20L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0)),
        )
        compose.waitForIdle()
        assertFalse(dismissed)

        compose.onNodeWithTag("home_action_series").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(seriesClicked)

        compose.onNodeWithTag("home_action_close").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(dismissed)
    }

    @Test
    fun watchHistoryActionDialog_showsSeriesButtonWhenProvided() {
        var openSeriesClicked = false
        val history = KonomiHistoryProgram(
            program = KonomiProgram(
                id = "101",
                title = "葬送のフリーレン 第1話",
                description = "",
                detail = null,
                start_time = "2026-01-01T00:00:00+09:00",
                end_time = "2026-01-01T00:30:00+09:00",
                channel_id = "gr01",
            ),
            playback_position = 120.0,
            last_watched_at = "2026-01-01T01:00:00+09:00",
        )
        compose.setContent {
            KomorebiTheme {
                WatchHistoryActionDialog(
                    history = history,
                    onPlay = {},
                    onDelete = {},
                    onClearAll = {},
                    onOpenSeries = { openSeriesClicked = true },
                    seriesLabel = "シリーズを見る",
                    onDismiss = {},
                )
            }
        }

        compose.mainClock.advanceTimeBy(120L)
        compose.waitForIdle()

        compose.onNodeWithText("シリーズを見る").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(openSeriesClicked)
    }
}
