package moe.huggy.honorebi.device

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.InputDevice
import android.view.KeyEvent

/** Device capabilities select the root. Window dimensions only affect its layout. */
internal fun Context.isTelevisionDevice(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        packageManager.hasSystemFeature("amazon.hardware.fire_tv")

internal fun KeyEvent.isPhysicalDpad(): Boolean =
    isFromSource(InputDevice.SOURCE_DPAD) && deviceId >= 0 && device?.isVirtual == false &&
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER -> true
            else -> false
        }
