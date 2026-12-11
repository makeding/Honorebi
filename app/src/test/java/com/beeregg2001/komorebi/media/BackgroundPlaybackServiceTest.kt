package com.beeregg2001.komorebi.media

import android.app.Application
import android.content.Intent
import com.beeregg2001.komorebi.ui.main.AppWakeState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class BackgroundPlaybackServiceTest {

    @After
    fun tearDown() {
        BackgroundPlaybackService.onStopRequested = null
        BackgroundPlaybackService.onTogglePlayPauseRequested = null
    }

    @Test
    fun actionStopInvokesOnStopRequestedBeforeClearingPendingForegroundState() {
        val context = RuntimeEnvironment.getApplication()
        val controller = Robolectric.buildService(BackgroundPlaybackService::class.java).create()
        val service = controller.get()

        val stateMachineField = BackgroundPlaybackService::class.java.getDeclaredField("stateMachine").apply {
            isAccessible = true
        }
        val stateMachine = stateMachineField.get(null) as BackgroundPlaybackServiceStateMachine
        stateMachine.onStopActionHandled()
        stateMachine.onSyncRequested(
            active = true,
            state = BackgroundPlaybackNotificationState(title = "NHK", subtitle = "News", isPlaying = true),
        )
        assertTrue(stateMachine.isAwaitingForegroundStart())

        var awaitingDuringCallback: Boolean? = null
        BackgroundPlaybackService.onStopRequested = {
            awaitingDuringCallback = stateMachine.isAwaitingForegroundStart()
        }

        val stopIntent = Intent(context, BackgroundPlaybackService::class.java).apply {
            action = "com.beeregg2001.komorebi.action.BG_PLAYBACK_STOP"
        }
        service.onStartCommand(stopIntent, 0, 1)

        assertEquals(true, awaitingDuringCallback)
        assertFalse(stateMachine.isAwaitingForegroundStart())
    }

    @Test
    fun appWakeStateInteractiveFlowMirrorsInteractiveUpdates() {
        val wakeState = AppWakeState()
        assertTrue(wakeState.isInteractive)
        assertTrue(wakeState.isInteractiveFlow.value)

        wakeState.isInteractive = false
        wakeState._isInteractiveFlow.value = false
        assertFalse(wakeState.isInteractiveFlow.value)
    }
}
