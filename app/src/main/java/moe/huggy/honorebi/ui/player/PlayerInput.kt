package moe.huggy.honorebi.ui.player

import android.view.KeyEvent

internal fun isPlayerConfirmKey(code: Int): Boolean =
    code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
        code == KeyEvent.KEYCODE_NUMPAD_ENTER
