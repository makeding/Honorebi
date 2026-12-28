@file:OptIn(ExperimentalTestApi::class)

package com.beeregg2001.komorebi.ui.main

import android.app.Application
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import com.beeregg2001.komorebi.data.remote.JellyfinRemoteCommand
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w960dp-h540dp-land-mdpi")
class JellyfinRemoteMessageDialogTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun rendersHeaderBodyTimeoutBarAndDismissesOnCloseClick() {
        var dismissed = false
        compose.setContent {
            KomorebiTheme {
                JellyfinRemoteMessageDialog(
                    messageId = 1L,
                    message = JellyfinRemoteCommand.Message(
                        title = "サーバーメンテナンス",
                        text = "10分後に再起動します。",
                        timeoutMs = 10_000L,
                    ),
                    onDismiss = { dismissed = true },
                )
            }
        }

        compose.mainClock.advanceTimeBy(120L)
        compose.waitForIdle()

        compose.onNodeWithTag("jellyfin_remote_message_eyebrow").assertExists()
        compose.onNodeWithTag("jellyfin_remote_message_title").assertTextEquals("サーバーメンテナンス")
        compose.onNodeWithTag("jellyfin_remote_message_body").assertTextEquals("10分後に再起動します。")
        compose.onNodeWithTag("jellyfin_remote_message_timeout_bar").assertExists()
        compose.onNodeWithTag("jellyfin_remote_message_ok").assertIsFocused()

        // Unpaired confirm KeyUp must not accidentally dismiss the message.
        compose.onNodeWithTag("jellyfin_remote_message_ok").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 20L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0)),
        )
        compose.waitForIdle()
        assertFalse(dismissed)

        compose.onNodeWithTag("jellyfin_remote_message_ok").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(dismissed)
    }

    @Test
    fun blankTitleUsesDefaultTitleAndBlankBodyHidesBodyBoxAndTimeoutBar() {
        var dismissed = false
        compose.setContent {
            KomorebiTheme {
                JellyfinRemoteMessageDialog(
                    messageId = 2L,
                    message = JellyfinRemoteCommand.Message(
                        title = "   ",
                        text = "",
                        timeoutMs = null,
                    ),
                    onDismiss = { dismissed = true },
                )
            }
        }

        compose.mainClock.advanceTimeBy(120L)
        compose.waitForIdle()

        compose.onNodeWithTag("jellyfin_remote_message_eyebrow").assertDoesNotExist()
        compose.onNodeWithTag("jellyfin_remote_message_title").assertExists()
        compose.onNodeWithTag("jellyfin_remote_message_body").assertDoesNotExist()
        compose.onNodeWithTag("jellyfin_remote_message_timeout_bar").assertDoesNotExist()

        compose.onNodeWithTag("jellyfin_remote_message_ok").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 10L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_BACK, 0)),
        )
        compose.onNodeWithTag("jellyfin_remote_message_ok").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 30L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_BACK, 0)),
        )
        compose.waitForIdle()
        assertTrue(dismissed)
    }

    @Test
    fun longMessageShowsScrollHintAndAcceptsDpadScroll() {
        val longBody = (1..40).joinToString("\n") { "お知らせ行 $it: メンテナンスの詳細案内テキストです。" }
        compose.setContent {
            KomorebiTheme {
                JellyfinRemoteMessageDialog(
                    messageId = 3L,
                    message = JellyfinRemoteCommand.Message(
                        title = "長時間のお知らせ",
                        text = longBody,
                        timeoutMs = 0L,
                    ),
                    onDismiss = {},
                )
            }
        }

        compose.mainClock.advanceTimeBy(120L)
        compose.waitForIdle()

        compose.onNodeWithTag("jellyfin_remote_message_scroll_hint").assertExists()
        compose.onNodeWithTag("jellyfin_remote_message_timeout_bar").assertDoesNotExist()
        compose.onNodeWithTag("jellyfin_remote_message_ok").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 10L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_DOWN, 0)),
        )
        compose.waitForIdle()
        compose.onNodeWithTag("jellyfin_remote_message_ok").assertIsFocused()
    }
}
