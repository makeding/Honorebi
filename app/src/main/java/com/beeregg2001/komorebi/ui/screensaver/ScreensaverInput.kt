package com.beeregg2001.komorebi.ui.screensaver

import android.view.KeyEvent
import moe.huggy.honorebi.ui.input.isScreensaverMediaKey

/** A dialog owns focus, so explicitly route transport keys to the system MediaSession. */
internal fun handleScreensaverKey(
    event: KeyEvent,
    onDismiss: () -> Unit,
    dispatchMediaKey: (KeyEvent) -> Unit,
): Boolean {
    if (event.isScreensaverMediaKey()) dispatchMediaKey(event)
    else if (event.action == KeyEvent.ACTION_DOWN) onDismiss()
    // The dismissal key must not also activate the paused player's controls.
    return true
}
