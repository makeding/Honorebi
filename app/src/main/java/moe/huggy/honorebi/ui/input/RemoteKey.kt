package moe.huggy.honorebi.ui.input

import android.view.KeyEvent

internal enum class RemoteKey(val code: Int) {
    UP(KeyEvent.KEYCODE_DPAD_UP),
    DOWN(KeyEvent.KEYCODE_DPAD_DOWN),
    LEFT(KeyEvent.KEYCODE_DPAD_LEFT),
    RIGHT(KeyEvent.KEYCODE_DPAD_RIGHT),
    CONFIRM(KeyEvent.KEYCODE_DPAD_CENTER),
    BACK(KeyEvent.KEYCODE_BACK),
    MENU(KeyEvent.KEYCODE_MENU),
    INFO(KeyEvent.KEYCODE_INFO),
    GUIDE(KeyEvent.KEYCODE_GUIDE),
    DVR(KeyEvent.KEYCODE_DVR),
    TV(KeyEvent.KEYCODE_TV),
    INPUT(KeyEvent.KEYCODE_TV_INPUT),
    DATA(KeyEvent.KEYCODE_TV_DATA_SERVICE),
    CHANNEL_UP(KeyEvent.KEYCODE_CHANNEL_UP),
    CHANNEL_DOWN(KeyEvent.KEYCODE_CHANNEL_DOWN),
    PAGE_UP(KeyEvent.KEYCODE_PAGE_UP),
    PAGE_DOWN(KeyEvent.KEYCODE_PAGE_DOWN),
    BLUE(KeyEvent.KEYCODE_PROG_BLUE),
    RED(KeyEvent.KEYCODE_PROG_RED),
    GREEN(KeyEvent.KEYCODE_PROG_GREEN),
    YELLOW(KeyEvent.KEYCODE_PROG_YELLOW),
    DIGIT_0(KeyEvent.KEYCODE_0),
    DIGIT_1(KeyEvent.KEYCODE_1),
    DIGIT_2(KeyEvent.KEYCODE_2),
    DIGIT_3(KeyEvent.KEYCODE_3),
    DIGIT_4(KeyEvent.KEYCODE_4),
    DIGIT_5(KeyEvent.KEYCODE_5),
    DIGIT_6(KeyEvent.KEYCODE_6),
    DIGIT_7(KeyEvent.KEYCODE_7),
    DIGIT_8(KeyEvent.KEYCODE_8),
    DIGIT_9(KeyEvent.KEYCODE_9),
    PLAY(KeyEvent.KEYCODE_MEDIA_PLAY),
    PAUSE(KeyEvent.KEYCODE_MEDIA_PAUSE),
    PLAY_PAUSE(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE),
    STOP(KeyEvent.KEYCODE_MEDIA_STOP),
    PREVIOUS(KeyEvent.KEYCODE_MEDIA_PREVIOUS),
    NEXT(KeyEvent.KEYCODE_MEDIA_NEXT),
    FAST_FORWARD(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD),
    REWIND(KeyEvent.KEYCODE_MEDIA_REWIND),
    RECORD(KeyEvent.KEYCODE_MEDIA_RECORD),
}

internal fun isConfirmKey(code: Int): Boolean =
    code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER

internal fun isConfirmOrNumpadEnter(code: Int): Boolean =
    isConfirmKey(code) || code == KeyEvent.KEYCODE_NUMPAD_ENTER

internal fun isBackOrEscape(code: Int): Boolean =
    code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE

internal fun KeyEvent.isScreensaverMediaKey(): Boolean = when (keyCode) {
    KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP,
    KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND,
    KeyEvent.KEYCODE_MEDIA_RECORD -> true
    else -> false
}
