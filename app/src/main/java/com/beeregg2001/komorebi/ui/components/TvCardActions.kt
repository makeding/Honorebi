package com.beeregg2001.komorebi.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import moe.huggy.honorebi.ui.input.isConfirmKey
import moe.huggy.honorebi.ui.input.LocalRemoteInputHost
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val CARD_LONG_PRESS_MS = 350L

/**
 * Attaches TV remote long-press confirm (DPAD_CENTER / ENTER) and MENU key handling
 * so cards and rows can open secondary action menus without conflicting with short clicks
 * or directional navigation.
 */
fun Modifier.tvConfirmOrMenuAction(
    onClick: () -> Unit,
    onMenuAction: (() -> Unit)?,
): Modifier {
    if (onMenuAction == null) return this
    return composed {
        val scope = rememberCoroutineScope()
        val input = LocalRemoteInputHost.current?.dispatcher
        val currentOnClick by rememberUpdatedState(onClick)
        val currentOnMenuAction by rememberUpdatedState(onMenuAction)
        var confirmPressed by remember { mutableStateOf(false) }
        var consumedLongPress by remember { mutableStateOf(false) }
        var longPressJob by remember { mutableStateOf<Job?>(null) }

        this
            .onFocusChanged {
                if (!it.isFocused && !it.hasFocus) {
                    longPressJob?.cancel()
                    confirmPressed = false
                    consumedLongPress = false
                }
            }
            .onPreviewKeyEvent { event ->
                val keyCode = event.nativeKeyEvent.keyCode
                val isConfirmKey = isConfirmKey(keyCode)
                when {
                    isConfirmKey &&
                        event.type == KeyEventType.KeyDown &&
                        event.nativeKeyEvent.repeatCount == 0 -> {
                        confirmPressed = true
                        consumedLongPress = false
                        longPressJob?.cancel()
                        input?.onConfirmCancel(event.nativeKeyEvent) {
                            longPressJob?.cancel()
                            confirmPressed = false
                            consumedLongPress = false
                        }
                        longPressJob = scope.launch {
                            delay(CARD_LONG_PRESS_MS)
                            if (confirmPressed) {
                                consumedLongPress = true
                                currentOnMenuAction()
                            }
                        }
                        true
                    }

                    isConfirmKey && event.type == KeyEventType.KeyDown -> true

                    isConfirmKey && event.type == KeyEventType.KeyUp -> {
                        longPressJob?.cancel()
                        val wasLongPress = consumedLongPress
                        confirmPressed = false
                        consumedLongPress = false
                        if (!wasLongPress && !event.nativeKeyEvent.isCanceled) {
                            currentOnClick()
                        }
                        true
                    }

                    keyCode == AndroidKeyEvent.KEYCODE_MENU &&
                        event.type == KeyEventType.KeyDown -> true

                    keyCode == AndroidKeyEvent.KEYCODE_MENU &&
                        event.type == KeyEventType.KeyUp -> {
                        longPressJob?.cancel()
                        confirmPressed = false
                        consumedLongPress = false
                        if (!event.nativeKeyEvent.isCanceled) currentOnMenuAction()
                        true
                    }

                    else -> false
                }
            }
    }
}

/**
 * Consumes DPAD_CENTER / ENTER KeyUp events (and key-repeat KeyDown events) when the
 * initial KeyDown(repeatCount == 0) did not occur inside this subtree.
 * Prevents releasing a long-press confirm key from immediately clicking a newly opened
 * dialog or overlay button after focus moves into it.
 */
fun Modifier.ignoreUnpairedConfirmKeyUp(): Modifier = composed {
    var sawConfirmKeyDown by remember { mutableStateOf(false) }

    this
        .onFocusChanged {
            if (!it.hasFocus) {
                sawConfirmKeyDown = false
            }
        }
        .onPreviewKeyEvent { event ->
            if (!isConfirmKey(event.nativeKeyEvent.keyCode)) return@onPreviewKeyEvent false

            when (event.type) {
                KeyEventType.KeyDown -> {
                    if (event.nativeKeyEvent.repeatCount == 0) {
                        sawConfirmKeyDown = true
                        false
                    } else {
                        !sawConfirmKeyDown
                    }
                }

                KeyEventType.KeyUp -> {
                    if (sawConfirmKeyDown) {
                        sawConfirmKeyDown = false
                        event.nativeKeyEvent.isCanceled
                    } else {
                        true
                    }
                }

                else -> false
            }
        }
}
