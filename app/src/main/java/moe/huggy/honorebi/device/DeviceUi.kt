package moe.huggy.honorebi.device

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.InputDevice
import android.view.KeyEvent
import com.beeregg2001.komorebi.notification.KomorebiNotificationListenerService
import com.beeregg2001.komorebi.ui.screensaver.ScreensaverDreamService

/** Device capabilities select the root. Window dimensions only affect its layout. */
internal fun Context.isTelevisionDevice(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        packageManager.hasSystemFeature("amazon.hardware.fire_tv")

/** Manifest component flags cannot use UI-mode resources. Only a TV enables these defaults. */
internal fun Context.enableTelevisionComponents() {
    val components = listOf(
        ComponentName(this, "moe.huggy.honorebi.TelevisionHome"),
        ComponentName(this, ScreensaverDreamService::class.java),
        ComponentName(this, KomorebiNotificationListenerService::class.java),
    )
    for (component in components) {
        if (packageManager.getComponentEnabledSetting(component) == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
            packageManager.setComponentEnabledSetting(
                component, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP,
            )
        }
    }
}

internal fun KeyEvent.isPhysicalDpad(): Boolean =
    isFromSource(InputDevice.SOURCE_DPAD) && deviceId >= 0 && device?.isVirtual == false &&
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER -> true
            else -> false
        }
