package moe.huggy.honorebi.ui.input

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.Window
import com.beeregg2001.komorebi.ui.live.isCecPassthroughKey
import com.beeregg2001.komorebi.ui.screensaver.handleScreensaverKey
import com.beeregg2001.komorebi.ui.video.player.RecordedDirectionalSeek
import com.beeregg2001.komorebi.ui.video.player.RecordedMediaKeys
import java.util.concurrent.TimeUnit.MILLISECONDS
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class RemoteInputDispatcherTest {
    private val host = RemoteInputHost()
    private val input = host.dispatcher
    private val looper = shadowOf(Looper.getMainLooper())
    private val timeout = ViewConfiguration.getKeyRepeatTimeout().toLong()
    private val interval = ViewConfiguration.getKeyRepeatDelay().toLong()

    private fun window(receive: (KeyEvent) -> Boolean): Window {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        return activity.window.apply {
            callback = object : Window.Callback by activity {
                override fun dispatchKeyEvent(event: KeyEvent) = receive(event)
            }
        }
    }

    @Test fun repeatsUseOneMonotonicPressAndStopAtRelease() {
        val events = mutableListOf<KeyEvent>()
        host.start(window { events.add(it) })
        input.press(RemoteKey.RIGHT)
        assertFalse(input.press(RemoteKey.RIGHT))
        assertFalse(input.release(RemoteKey.LEFT))
        looper.idleFor(timeout + interval, MILLISECONDS)
        input.release(RemoteKey.RIGHT)
        looper.idleFor(timeout, MILLISECONDS)
        assertEquals(listOf(0, 1, 2, 0), events.map { it.repeatCount })
        assertEquals(listOf(false, true, false, false), events.map { it.isLongPress })
        assertEquals(KeyEvent.ACTION_UP, events.last().action)
        assertTrue(events.all { it.downTime == events.first().downTime && it.source == InputDevice.SOURCE_DPAD })
        assertTrue(events.zipWithNext().all { (a, b) -> a.eventTime <= b.eventTime })
    }

    @Test fun obscuredOrStoppedWindowsNeverLeakAReleaseOrRepeat() {
        val events = mutableListOf<KeyEvent>()
        val modal = mutableListOf<KeyEvent>()
        val top = mutableListOf<KeyEvent>()
        val main = window { events.add(it) }
        val dialog = window { modal.add(it); false }
        val nested = window { top.add(it) }
        host.start(main)
        input.press(RemoteKey.CONFIRM)
        host.showDialog(dialog)
        assertTrue(events.last().isCanceled)
        assertFalse(input.release(RemoteKey.CONFIRM))
        assertFalse(input.tap(RemoteKey.BACK))
        assertEquals(2, events.size)
        host.showDialog(nested)
        input.press(RemoteKey.UP)
        host.dismissDialog(dialog)
        input.release(RemoteKey.UP)
        assertFalse(top.last().isCanceled)
        input.press(RemoteKey.DOWN)
        host.dismissDialog(nested)
        assertTrue(top.last().isCanceled)
        input.press(RemoteKey.MENU)
        host.stop()
        looper.idleFor(timeout * 2, MILLISECONDS)
        assertFalse(input.tap(RemoteKey.CONFIRM))
        assertTrue(events.last().isCanceled)
        assertEquals(4, events.size)
        assertEquals(2, modal.size)
        assertEquals(4, top.size)
    }

    @Test fun screenCallbackChangesDoNotWakeAndThenActivateTheUnderlyingPlayer() {
        val player = mutableListOf<KeyEvent>()
        val media = mutableListOf<KeyEvent>()
        val main = window { player.add(it) }
        host.start(main)
        val original = main.callback
        var dismissed = 0
        main.callback = object : Window.Callback by original {
            override fun dispatchKeyEvent(event: KeyEvent) = handleScreensaverKey(
                event, { dismissed++; main.callback = original }, { media.add(it) },
            )
        }
        input.tap(RemoteKey.PLAY_PAUSE)
        input.press(RemoteKey.CONFIRM)
        looper.idleFor(timeout * 2, MILLISECONDS)
        input.release(RemoteKey.CONFIRM)
        assertEquals(1, dismissed)
        assertEquals(listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP), media.map { it.action })
        assertTrue(player.isEmpty())
        input.tap(RemoteKey.CONFIRM)
        assertEquals(2, player.size)
    }

    @Test fun cecRoutesCompleteNavigationPairsButRetainsMenuBackAndInput() {
        val forwarded = mutableListOf<KeyEvent>()
        host.start(window { event ->
            isCecPassthroughKey(event.keyCode).also { if (it) forwarded += event }
        })
        for (key in listOf(RemoteKey.RIGHT, RemoteKey.MENU, RemoteKey.INPUT, RemoteKey.BACK, RemoteKey.CONFIRM)) {
            input.tap(key)
        }
        assertEquals(listOf(RemoteKey.RIGHT, RemoteKey.CONFIRM).flatMap { listOf(it.code, it.code) },
            forwarded.map { it.keyCode })
        assertEquals(listOf(0, 1, 0, 1), forwarded.map { it.action })
    }

    @Test fun cancelDiscardsSeekAndTransportRatherThanCommittingThem() {
        val seek = RecordedDirectionalSeek()
        val media = RecordedMediaKeys()
        val actions = mutableListOf<RecordedMediaKeys.Action>()
        val positions = mutableListOf<Long>()
        host.start(window { event ->
            if (!media.handle(event, false) { actions.add(it) }) {
                seek.handle(event, 1_000L, 60_000L, 10_000L) { positions.add(it) }
            }
            true
        })
        input.press(RemoteKey.RIGHT)
        assertTrue(seek.isHolding)
        input.cancel()
        assertFalse(seek.isHolding)
        input.press(RemoteKey.PLAY_PAUSE)
        input.cancel()
        assertTrue(positions.isEmpty())
        assertTrue(actions.isEmpty())
        input.tap(RemoteKey.RIGHT)
        input.tap(RemoteKey.PLAY_PAUSE)
        assertEquals(listOf(11_000L), positions)
        assertEquals(listOf(RecordedMediaKeys.Action.TOGGLE), actions)
    }
}
