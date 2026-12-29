package moe.huggy.honorebi.ui.input

import android.app.Application
import android.view.View
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.ui.components.CardActionDialog
import com.beeregg2001.komorebi.ui.components.CardActionItem
import com.beeregg2001.komorebi.ui.components.tvConfirmOrMenuAction
import com.beeregg2001.komorebi.ui.live.LivePlayerState
import com.beeregg2001.komorebi.ui.player.PlayerScreenOffOverlay
import com.beeregg2001.komorebi.ui.player.DataBroadcastingColorKey
import com.beeregg2001.komorebi.ui.player.DataBroadcastingInputState
import com.beeregg2001.komorebi.ui.setting.handleSettingBackKey
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import moe.huggy.honorebi.ui.display.hideExternalTvBars
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], qualifiers = "w960dp-h540dp-land-mdpi")
class RemoteInputComposeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var dialogWindow: Window? = null
    private val host = RemoteInputHost { window ->
        window.hideExternalTvBars()
        dialogWindow = window
    }

    private fun display(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.runOnUiThread { host.start(compose.activity.window) }
        compose.setContent {
            CompositionLocalProvider(LocalRemoteInputHost provides host) {
                KomorebiTheme {
                    Box(Modifier.remoteConfirmBoundary(host)) { content() }
                }
            }
        }
    }

    private fun send(action: RemoteInputDispatcher.() -> Unit) {
        compose.runOnIdle { host.dispatcher.action() }
        compose.waitForIdle()
    }

    @Suppress("DEPRECATION")
    @Test fun dpadMovesFocusAndLongPressDoesNotClickTheNewDialog() {
        val focus = FocusRequester()
        val menu = mutableStateOf(false)
        var clicks = 0
        var selected = 0
        var back = 0
        display {
            BackHandler { back++ }
            Row {
                Box(Modifier.size(64.dp).focusRequester(focus).focusable())
                Box(Modifier.size(64.dp).testTag("card").tvConfirmOrMenuAction(
                    onClick = { clicks++ }, onMenuAction = { menu.value = true },
                ).focusable())
            }
            LaunchedEffect(Unit) { focus.requestFocus() }
            if (menu.value) {
                CardActionDialog(
                    title = "Menu",
                    actions = listOf(CardActionItem("play", "Play", icon = Icons.Default.PlayArrow, onClick = { selected++ })),
                    onDismiss = { menu.value = false },
                )
            }
        }
        send { tap(RemoteKey.RIGHT) }
        compose.onNodeWithTag("card").assertIsFocused()
        send { tap(RemoteKey.CONFIRM) }
        send { press(RemoteKey.CONFIRM); cancel() }
        compose.mainClock.advanceTimeBy(400)
        assertFalse(menu.value)
        assertEquals(1, clicks)
        send { press(RemoteKey.CONFIRM) }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("home_action_play").assertIsFocused()
        compose.runOnIdle {
            val hidden = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            assertEquals(hidden, checkNotNull(dialogWindow).decorView.systemUiVisibility and hidden)
        }
        send { release(RemoteKey.CONFIRM) }
        assertEquals(0, selected)
        assertEquals(1, clicks)
        send { tap(RemoteKey.BACK) }
        assertFalse(menu.value)
        assertEquals(0, back)
        compose.onNodeWithTag("card").assertIsFocused()
    }

    @Test fun nestedMaterialDialogOwnsBackBeforeDialogAndSettings() {
        val outer = mutableStateOf(true)
        val inner = mutableStateOf(true)
        var back = 0
        val focus = FocusRequester()
        display {
            Box(Modifier.size(80.dp).focusRequester(focus).handleSettingBackKey { back++ }.focusable())
            LaunchedEffect(Unit) { focus.requestFocus() }
            if (outer.value) {
                RemoteDialog(onDismissRequest = { outer.value = false }) {
                    Box(Modifier.size(90.dp))
                    if (inner.value) {
                        RemoteAlertDialog(onDismissRequest = { inner.value = false }, confirmButton = {})
                    }
                }
            }
        }
        send { tap(RemoteKey.BACK) }
        assertEquals(false to true, inner.value to outer.value)
        send { tap(RemoteKey.BACK) }
        assertFalse(outer.value)
        assertEquals(0, back)
        send { press(RemoteKey.BACK); cancel() }
        assertEquals(0, back)
        send { tap(RemoteKey.BACK) }
        assertEquals(1, back)
    }

    @Test fun cancelDoesNotClickFocusedControl() {
        var clicks = 0
        val focus = FocusRequester()
        display {
            Box(Modifier.size(64.dp).focusRequester(focus).clickable { clicks++ })
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
        send { press(RemoteKey.CONFIRM); cancel() }
        assertEquals(0, clicks)
        send { tap(RemoteKey.CONFIRM) }
        assertEquals(1, clicks)
    }

    @Test fun screenOffConsumesWakeAndLivePlayerCancelsBackWithoutExiting() {
        val screenOff = mutableStateOf(true)
        val focus = FocusRequester()
        val channel = Channel("gr1", "gr011", "Test", "011", type = "GR",
            isWatchable = true, isDisplay = true, programPresent = null, programFollowing = null)
        var exits = 0
        var overlay = false
        display {
            val scope = rememberCoroutineScope()
            val scroll = rememberScrollState()
            val state = remember { LivePlayerState(compose.activity) }
            Box(Modifier.size(64.dp).focusRequester(focus).onKeyEvent {
                state.handleKeyEvent(
                    it, false, false, overlay, false, false, channel, emptyMap(), scroll, scope,
                    {}, { visible -> overlay = visible }, {}, {}, {}, {}, {}, { exits++ }, { exits++ },
                )
            }.focusable())
            if (screenOff.value) PlayerScreenOffOverlay(onDismiss = { screenOff.value = false })
            else LaunchedEffect(Unit) { focus.requestFocus() }
        }
        send { press(RemoteKey.CONFIRM) }
        assertFalse(screenOff.value)
        send { release(RemoteKey.CONFIRM) }
        assertFalse(overlay)
        send { press(RemoteKey.BACK); cancel() }
        compose.mainClock.advanceTimeBy(1500L)
        assertEquals(0, exits)
        send { tap(RemoteKey.BACK) }
        assertEquals(1, exits)
    }

    @Test fun dataBroadcastingReceivesDirectionsConfirmAndColorButNotCanceledRelease() {
        val state = DataBroadcastingInputState { false }
        val focus = FocusRequester()
        val keys = mutableListOf<String>()
        val colors = mutableListOf<DataBroadcastingColorKey>()
        display {
            val scope = rememberCoroutineScope()
            Box(Modifier.size(64.dp).focusRequester(focus).onKeyEvent {
                state.handleKeyEvent(it, scope, {}, {}, { color -> colors.add(color) }, { key -> keys.add(key) })
            }.focusable())
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
        send {
            tap(RemoteKey.UP)
            press(RemoteKey.CONFIRM)
            cancel()
            tap(RemoteKey.CONFIRM)
            press(RemoteKey.RED)
            cancel()
            tap(RemoteKey.BLUE)
        }
        assertEquals(listOf("up", "enter"), keys)
        assertEquals(listOf(DataBroadcastingColorKey.Blue), colors)
    }
}
