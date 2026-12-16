@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.components

import android.app.Application
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyPress
import androidx.tv.material3.Button
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class TvCardActionsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun ignoreUnpairedConfirmKeyUp_preventsLongPressReleaseFromClosingNewlyFocusedOverlay() {
        var cardClicks = 0
        var overlayOpen by mutableStateOf(false)
        var closeClicks = 0

        compose.setContent {
            KomorebiTheme {
                val cardRequester = remember { FocusRequester() }
                val closeRequester = remember { FocusRequester() }

                LaunchedEffect(Unit) {
                    cardRequester.requestFocus()
                }
                LaunchedEffect(overlayOpen) {
                    if (overlayOpen) closeRequester.requestFocus()
                }

                if (!overlayOpen) {
                    Surface(
                        onClick = { cardClicks++ },
                        modifier = Modifier
                            .testTag("card")
                            .focusRequester(cardRequester)
                            .tvConfirmOrMenuAction(
                                onClick = { cardClicks++ },
                                onMenuAction = { overlayOpen = true },
                            ),
                    ) {
                        Text("Card")
                    }
                } else {
                    Row(modifier = Modifier.ignoreUnpairedConfirmKeyUp()) {
                        Button(
                            onClick = { closeClicks++ },
                            modifier = Modifier
                                .testTag("close")
                                .focusRequester(closeRequester),
                        ) {
                            Text("閉じる")
                        }
                    }
                }
            }
        }

        compose.waitForIdle()

        // Press and hold DPAD_CENTER past the 350ms long-press threshold
        compose.onNodeWithTag("card").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 0L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0)),
        )
        compose.mainClock.advanceTimeBy(450L)
        compose.waitForIdle()
        assertTrue(overlayOpen)

        // Key repeats while still holding and the subsequent KeyUp on the newly focused close button must NOT click it
        compose.onNodeWithTag("close").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 10L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 1)),
        )
        compose.onNodeWithTag("close").performKeyPress(
            KeyEvent(AndroidKeyEvent(0L, 20L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0)),
        )
        compose.waitForIdle()
        assertEquals(0, closeClicks)
        assertEquals(0, cardClicks)

        // A fresh press+release inside the overlay clicks the close button normally
        compose.onNodeWithTag("close").performKeyPress(
            KeyEvent(AndroidKeyEvent(30L, 30L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0)),
        )
        compose.onNodeWithTag("close").performKeyPress(
            KeyEvent(AndroidKeyEvent(30L, 40L, AndroidKeyEvent.ACTION_UP, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0)),
        )
        compose.waitForIdle()
        assertEquals(1, closeClicks)
    }
}
