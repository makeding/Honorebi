package com.beeregg2001.komorebi.ui.home.components

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.KonomiProgram
import com.beeregg2001.komorebi.data.model.RecordedChannel
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w960dp-h540dp-land")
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
        channel = RecordedChannel(
            id = "gr001",
            name = "AT-X",
            channelNumber = "333",
            type = "CS",
            networkId = 4,
            serviceId = 333,
            isPaid = true,
        ),
    )

    @Test fun fourActionButtonsRenderWithoutVerticalWrapping() {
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
        listOf("閉じる", "続きから再生", "この履歴を削除", "全履歴を削除").forEach { label ->
            val node = compose.onNodeWithText(label)
            node.assertIsDisplayed()
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue("$label should not wrap vertically (height=${bounds.bottom - bounds.top})", (bounds.bottom - bounds.top).value < 40f)
        }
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
