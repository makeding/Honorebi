package moe.huggy.honorebi.ui.input

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.Window
import androidx.annotation.MainThread

/** One virtual remote. Hardware keys continue to enter through Android's window dispatch. */
@MainThread
internal class RemoteInputDispatcher(private val target: () -> Window.Callback?) {
    private val handler = Handler(Looper.getMainLooper())
    private var held: Press? = null

    private inner class Press(val key: RemoteKey, val owner: Window.Callback) : Runnable {
        private val downTime = SystemClock.uptimeMillis()
        private var repeats = 0
        var cancelConfirm: (() -> Unit)? = null
        var dispatching: KeyEvent? = null

        fun send(action: Int, flags: Int = 0): Boolean {
            val event = KeyEvent(
                downTime, SystemClock.uptimeMillis(), action, key.code,
                if (action == KeyEvent.ACTION_DOWN) repeats else 0,
                0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, InputDevice.SOURCE_DPAD,
            )
            dispatching = event
            return try {
                owner.dispatchKeyEvent(event)
            } finally {
                dispatching = null
            }
        }

        override fun run() {
            if (held !== this) return
            if (target() !== owner) {
                cancel()
                return
            }
            repeats++
            send(KeyEvent.ACTION_DOWN, if (repeats == 1) KeyEvent.FLAG_LONG_PRESS else 0)
            if (held === this) handler.postDelayed(this, ViewConfiguration.getKeyRepeatDelay().toLong())
        }
    }

    fun press(key: RemoteKey): Boolean {
        if (held?.key == key) return false
        cancel()
        val press = Press(key, target() ?: return false)
        held = press
        val handled = press.send(KeyEvent.ACTION_DOWN)
        if (held === press) handler.postDelayed(press, ViewConfiguration.getKeyRepeatTimeout().toLong())
        return handled
    }

    fun release(key: RemoteKey): Boolean {
        val press = held ?: return false
        if (press.key != key) return false
        return finish(press, canceled = target() !== press.owner)
    }

    fun tap(key: RemoteKey): Boolean {
        if (held?.key == key) return false
        val down = press(key)
        return release(key) || down
    }

    fun cancel() {
        held?.let { finish(it, canceled = true) }
    }

    // A Compose clickable treats even a FLAG_CANCELED confirmation up as a click.
    // Bind cleanup to the actual down owner instead of sending up to the current focus.
    internal fun onConfirmCancel(event: KeyEvent, cleanup: () -> Unit) {
        val press = held ?: return
        if (press.key == RemoteKey.CONFIRM && press.dispatching === event) press.cancelConfirm = cleanup
    }

    private fun finish(press: Press, canceled: Boolean): Boolean {
        held = null
        handler.removeCallbacks(press)
        if (canceled && press.cancelConfirm != null) {
            press.cancelConfirm?.invoke()
            return true
        }
        return press.send(KeyEvent.ACTION_UP, if (canceled) KeyEvent.FLAG_CANCELED else 0)
    }
}
