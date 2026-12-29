package com.beeregg2001.komorebi.common

import android.util.Log
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay

/**
 * FocusRequesterがノードにアタッチされていない、または初期化されていない状態での
 * requestFocus() 呼び出しによるクラッシュを防止するための拡張関数です。
 */
fun FocusRequester.safeRequestFocus(tag: String = "KomorebiFocus"): Boolean {
    return try {
        val granted = this.requestFocus()
        if (!granted) {
            Log.w(tag, "Focus request was rejected by the current focus tree.")
        }
        granted
    } catch (e: IllegalStateException) {
        // ノードがアタッチされていない場合は警告をログに出力し、クラッシュを回避します
        Log.w(tag, "FocusRequester is not initialized or not attached to the layout. Ignoring request.")
        false
    }
}

/**
 * Frame-synced focus request that retries on consecutive Compose frames (`withFrameNanos`)
 * rather than polling with fixed `delay()` calls.
 */
suspend fun FocusRequester.requestFocusOnNextFrames(
    tag: String = "KomorebiFocus",
    maxFrames: Int = 6,
    isCurrent: () -> Boolean = { true },
): Boolean {
    for (frame in 0 until maxFrames) {
        if (!isCurrent()) return false
        try {
            if (this.requestFocus()) {
                if (frame > 0) Log.i(tag, "Focus attached on frame ${frame + 1}.")
                return true
            }
        } catch (_: IllegalStateException) {
            // Node not attached yet; wait for the next frame.
        }
        if (frame < maxFrames - 1) {
            withFrameNanos { }
        }
    }
    Log.w(tag, "Focus request not granted after $maxFrames frames.")
    return false
}

/**
 * ★追加: 非同期処理(LaunchedEffect内)で使用するための強化版。
 * ノードがアタッチされるまで一定回数リトライします。
 * 10,000件規模のリストで描画が遅延する場合に非常に有効です。
 */
suspend fun FocusRequester.safeRequestFocusWithRetry(
    tag: String = "KomorebiFocus",
    maxRetries: Int = 5,
    delayMillis: Long = 100,
    isCurrent: () -> Boolean = { true },
): Boolean {
    for (i in 0 until maxRetries) {
        if (!isCurrent()) return false
        try {
            if (this.requestFocus()) {
                if (i > 0) Log.i(tag, "Focus successfully attached after ${i + 1} attempts.")
                return true
            }
            if (i == maxRetries - 1) {
                Log.e(tag, "Final attempt failed: focus request was rejected after $maxRetries attempts.")
            } else {
                Log.w(tag, "Focus request rejected, retrying... (${i + 1}/$maxRetries)")
                delay(delayMillis)
            }
        } catch (e: IllegalStateException) {
            if (i == maxRetries - 1) {
                Log.e(tag, "Final attempt failed: FocusRequester not attached after $maxRetries attempts.")
            } else {
                Log.w(tag, "FocusRequester not attached, retrying... (${i + 1}/$maxRetries)")
                delay(delayMillis)
            }
        }
    }
    return false
}
