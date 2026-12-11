package com.beeregg2001.komorebi.ui.focus

import androidx.compose.runtime.withFrameNanos

/**
 * Compose の次の描画フレーム（レイアウト / マウント完了後）まで待機する。
 *
 * 固定ミリ秒の `delay(...)` の代わりにフレーム同期で待機することで、
 * 高速な端末では無駄な待ち時間を省き、低速な 32-bit TV 端末でも
 * コンポジションとレイアウト完了後にフォーカス要求を行えるようにする。
 */
suspend fun awaitNextFrame(frames: Int = 1) {
    require(frames >= 0) { "frames must be >= 0, was $frames" }
    repeat(frames) {
        withFrameNanos { }
    }
}
