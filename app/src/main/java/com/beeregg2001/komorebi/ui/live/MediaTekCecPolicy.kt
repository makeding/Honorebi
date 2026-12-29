package com.beeregg2001.komorebi.ui.live

import android.view.KeyEvent

internal fun usesMediaTekCec(servicePackage: String?, hdmi: Boolean, parentId: String?): Boolean =
    servicePackage == "com.mediatek.tis" && hdmi && parentId != null

/** Back and Menu have their own gesture handling before this passthrough. */
internal fun isCecPassthroughKey(code: Int): Boolean = when (code) {
    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_TV_INPUT,
    KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
    KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_SOFT_SLEEP,
    KeyEvent.KEYCODE_TV_POWER -> false
    else -> true
}
