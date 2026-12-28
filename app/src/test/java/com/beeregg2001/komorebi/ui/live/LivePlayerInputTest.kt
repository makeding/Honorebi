package com.beeregg2001.komorebi.ui.live

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.input.key.KeyEvent
import com.beeregg2001.komorebi.data.model.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [28])
class LivePlayerInputTest {
    private val channel = Channel("gr1", "gr011", "Test", "011", type = "GR",
        isWatchable = true, isDisplay = true, programPresent = null, programFollowing = null)
    private val state = LivePlayerState(RuntimeEnvironment.getApplication())
    private var overlay = false
    private var manual = false
    private var pinned = false
    private var menu = false
    private var browser = false
    private var channelSelections = 0
    private var selectedChannel: Channel? = null
    private var exits = 0

    private fun key(code: Int, repeat: Int = 0, action: Int = AndroidKeyEvent.ACTION_DOWN): Boolean =
        state.handleKeyEvent(
            KeyEvent(AndroidKeyEvent(0, 0, action, code, repeat)), menu, browser, overlay, manual, pinned,
            channel, mapOf("GR" to listOf(channel)), ScrollState(0), CoroutineScope(Job().apply { cancel() }),
            { selectedChannel = it; channelSelections++ }, { overlay = it }, { manual = it }, { pinned = it },
            { menu = it }, { browser = it }, {}, {}, { exits++ },
        )

    @Test fun downShowsUiThenOpensBrowserWithoutLongPressSkippingSteps() {
        assertTrue(key(AndroidKeyEvent.KEYCODE_DPAD_DOWN))
        assertTrue(overlay)
        assertFalse(manual)
        assertFalse(browser)
        assertTrue(key(AndroidKeyEvent.KEYCODE_DPAD_DOWN, repeat = 1))
        assertFalse(browser)
        key(AndroidKeyEvent.KEYCODE_DPAD_DOWN, action = AndroidKeyEvent.ACTION_UP)
        assertTrue(key(AndroidKeyEvent.KEYCODE_DPAD_DOWN))
        assertTrue(browser)
        assertFalse(overlay)
        assertEquals(0, channelSelections)
    }

    @Test fun upOpensMenuImmediatelyFromEveryInformationStateAndDisplayMode() {
        for (dualDisplay in listOf(false, true)) {
            for ((showOverlay, isManual, isPinned) in listOf(
                Triple(false, false, false),
                Triple(true, false, false),
                Triple(true, true, false),
                Triple(true, false, true),
                Triple(false, false, true),
            )) {
                state.isDualDisplayMode = dualDisplay
                overlay = showOverlay
                manual = isManual
                pinned = isPinned
                menu = false
                assertTrue(key(AndroidKeyEvent.KEYCODE_DPAD_UP))
                assertTrue(menu)
                assertFalse(overlay)
                assertFalse(manual)
                assertFalse(pinned)
                assertFalse(browser)
                assertEquals(0, channelSelections)
            }
        }
    }

    @Test fun upDoesNotStealPanelInputOrReopenMenuOnRepeatOrKeyUp() {
        menu = true
        assertFalse(key(AndroidKeyEvent.KEYCODE_DPAD_UP))
        menu = false
        browser = true
        assertFalse(key(AndroidKeyEvent.KEYCODE_DPAD_UP))
        browser = false
        state.playerError = "Error"
        assertFalse(key(AndroidKeyEvent.KEYCODE_DPAD_UP))
        state.playerError = null
        assertTrue(key(AndroidKeyEvent.KEYCODE_DPAD_UP, repeat = 1))
        assertFalse(menu)
        assertFalse(key(AndroidKeyEvent.KEYCODE_DPAD_UP, action = AndroidKeyEvent.ACTION_UP))
        assertFalse(menu)
    }

    @Test fun backClosesFirstFeedbackWithoutExitingPlayback() {
        key(AndroidKeyEvent.KEYCODE_DPAD_DOWN)
        key(AndroidKeyEvent.KEYCODE_BACK)
        key(AndroidKeyEvent.KEYCODE_BACK, action = AndroidKeyEvent.ACTION_UP)
        assertFalse(overlay)
        assertEquals(0, exits)
    }

    @Test fun channelPlusMinusNavigateLiveGroupAndIgnoreKeyRepeat() {
        val second = channel.copy(id = "gr2", displayChannelId = "gr012", channelNumber = "012")
        val group = mapOf("GR" to listOf(channel, second))
        fun press(code: Int, repeat: Int = 0): Boolean {
            val current = selectedChannel ?: channel
            return state.handleKeyEvent(
            KeyEvent(AndroidKeyEvent(0, 0, AndroidKeyEvent.ACTION_DOWN, code, repeat)),
            menu, browser, overlay, manual, pinned, current, group, ScrollState(0),
            CoroutineScope(Job().apply { cancel() }), { selectedChannel = it; channelSelections++ },
            { overlay = it }, { manual = it }, { pinned = it }, { menu = it }, { browser = it },
            {}, {}, { exits++ },
        )
        }

        assertTrue(press(AndroidKeyEvent.KEYCODE_CHANNEL_UP))
        assertEquals(second.id, selectedChannel?.id)
        assertTrue(press(AndroidKeyEvent.KEYCODE_CHANNEL_DOWN))
        assertEquals(channel.id, selectedChannel?.id)
        assertTrue(press(AndroidKeyEvent.KEYCODE_CHANNEL_DOWN, repeat = 1))
        assertEquals(2, channelSelections)
    }

    @Test fun manualDetailsAndSpecialModesKeepTheirInputOwnership() {
        overlay = true
        manual = true
        key(AndroidKeyEvent.KEYCODE_DPAD_DOWN)
        assertFalse(browser)
        assertTrue(manual)
        overlay = false
        manual = false
        state.isDualDisplayMode = true
        key(AndroidKeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(browser)
        assertFalse(overlay)
        browser = false
        state.isDualDisplayMode = false
        state.playerError = "Error"
        assertFalse(key(AndroidKeyEvent.KEYCODE_DPAD_DOWN))
        assertFalse(overlay)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun backLongPressTriggersPipWithoutKeyRepeatEventsAndSuppressesNormalBack() = runTest {
        var pipCalls = 0
        fun send(action: Int, repeat: Int = 0): Boolean = state.handleKeyEvent(
            KeyEvent(AndroidKeyEvent(0, 0, action, AndroidKeyEvent.KEYCODE_BACK, repeat)),
            menu, browser, overlay, manual, pinned,
            channel, mapOf("GR" to listOf(channel)), ScrollState(0), this,
            { selectedChannel = it; channelSelections++ }, { overlay = it }, { manual = it }, { pinned = it },
            { menu = it }, { browser = it }, {}, { pipCalls++ }, { exits++ },
        )

        assertTrue(send(AndroidKeyEvent.ACTION_DOWN, repeat = 0))
        advanceTimeBy(LivePlayerState.BACK_LONG_PRESS_TIMEOUT_MS - 1L)
        runCurrent()
        assertEquals(0, pipCalls)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, pipCalls)

        // Releasing Back after PiP fired must not trigger normal Back.
        assertTrue(send(AndroidKeyEvent.ACTION_UP))
        assertEquals(0, exits)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun backReleaseBeforeLongPressTimerCancelsPipAndExecutesNormalBack() = runTest {
        var pipCalls = 0
        fun send(action: Int): Boolean = state.handleKeyEvent(
            KeyEvent(AndroidKeyEvent(0, 0, action, AndroidKeyEvent.KEYCODE_BACK, 0)),
            menu, browser, overlay, manual, pinned,
            channel, mapOf("GR" to listOf(channel)), ScrollState(0), this,
            { selectedChannel = it; channelSelections++ }, { overlay = it }, { manual = it }, { pinned = it },
            { menu = it }, { browser = it }, {}, { pipCalls++ }, { exits++ },
        )

        assertTrue(send(AndroidKeyEvent.ACTION_DOWN))
        advanceTimeBy(LivePlayerState.BACK_LONG_PRESS_TIMEOUT_MS - 50L)
        runCurrent()
        assertTrue(send(AndroidKeyEvent.ACTION_UP))

        assertEquals(1, exits)
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(0, pipCalls)
    }

    @Test fun manualOverlayAllowsUpScrollWhenScrolledAndOpensSubMenuAtTop() {
        overlay = true
        manual = true
        val scrolledState = ScrollState(initial = 150)

        val handledScrolled = state.handleKeyEvent(
            KeyEvent(AndroidKeyEvent(0, 0, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_UP, 0)),
            menu, browser, overlay, manual, pinned,
            channel, mapOf("GR" to listOf(channel)), scrolledState, CoroutineScope(Job().apply { cancel() }),
            { selectedChannel = it; channelSelections++ }, { overlay = it }, { manual = it }, { pinned = it },
            { menu = it }, { browser = it }, {}, {}, { exits++ },
        )
        assertTrue(handledScrolled)
        assertFalse(menu)
        assertTrue(overlay)
        assertTrue(manual)

        val atTopState = ScrollState(initial = 0)
        val handledTop = state.handleKeyEvent(
            KeyEvent(AndroidKeyEvent(0, 0, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_UP, 0)),
            menu, browser, overlay, manual, pinned,
            channel, mapOf("GR" to listOf(channel)), atTopState, CoroutineScope(Job().apply { cancel() }),
            { selectedChannel = it; channelSelections++ }, { overlay = it }, { manual = it }, { pinned = it },
            { menu = it }, { browser = it }, {}, {}, { exits++ },
        )
        assertTrue(handledTop)
        assertTrue(menu)
        assertFalse(overlay)
        assertFalse(manual)
    }

    @Test fun manualOverlayDownOpensChannelListAtBottomOrNonOverflow() {
        overlay = true
        manual = true
        val nonOverflowScroll = ScrollState(initial = 0).apply {
            val field = ScrollState::class.java.getDeclaredField("_maxValueState")
            field.isAccessible = true
            @Suppress("UNCHECKED_CAST")
            (field.get(this) as androidx.compose.runtime.MutableIntState).intValue = 0
        }

        // Key repeat at bottom must not open channel list accidentally.
        assertTrue(
            state.handleKeyEvent(
                KeyEvent(AndroidKeyEvent(0, 0, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_DOWN, 1)),
                menu, browser, overlay, manual, pinned,
                channel, mapOf("GR" to listOf(channel)), nonOverflowScroll, CoroutineScope(Job().apply { cancel() }),
                { selectedChannel = it; channelSelections++ }, { overlay = it }, { manual = it }, { pinned = it },
                { menu = it }, { browser = it }, {}, {}, { exits++ },
            )
        )
        assertFalse(browser)

        // Fresh press at bottom opens channel list and dismisses overlay.
        assertTrue(
            state.handleKeyEvent(
                KeyEvent(AndroidKeyEvent(0, 0, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_DOWN, 0)),
                menu, browser, overlay, manual, pinned,
                channel, mapOf("GR" to listOf(channel)), nonOverflowScroll, CoroutineScope(Job().apply { cancel() }),
                { selectedChannel = it; channelSelections++ }, { overlay = it }, { manual = it }, { pinned = it },
                { menu = it }, { browser = it }, {}, {}, { exits++ },
            )
        )
        assertTrue(browser)
        assertFalse(overlay)
        assertFalse(manual)
    }
}
