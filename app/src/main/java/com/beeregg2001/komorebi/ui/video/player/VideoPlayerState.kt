package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.R

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.ui.player.PlayerCropState
import com.beeregg2001.komorebi.ui.player.RecordedPlayerCropInputProfile
import com.beeregg2001.komorebi.ui.player.handleDirectAdjustKey

data class ChapterInfo(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val isCm: Boolean,
    val isMarkerOnly: Boolean = false, // trueなら「区間」ではなく「点（マーカー）」として扱う
    val label: String = ""             // UIに表示するチャプター名（例: "Aパート", "oxA" など）
)

internal const val MANUAL_CM_SKIP_WINDOW_MS = 10_000L

internal fun shouldDismissManualCmSkipPrompt(
    keyCode: Int,
    isActionDown: Boolean,
    promptActive: Boolean
): Boolean = isActionDown && promptActive &&
    keyCode != NativeKeyEvent.KEYCODE_DPAD_CENTER &&
    keyCode != NativeKeyEvent.KEYCODE_ENTER

internal val CmSkipMode.displayLabel: Int
    get() = when (this) {
        CmSkipMode.OFF -> R.string.video_cm_skip_off
        CmSkipMode.MANUAL -> R.string.video_cm_skip_manual
        CmSkipMode.AUTO -> R.string.video_cm_skip_auto
    }

internal fun manualCmSkipTargetMs(
    mode: CmSkipMode,
    currentPositionMs: Long,
    chapters: List<ChapterInfo>,
    interactionBlocked: Boolean = false
): Long? {
    if (mode != CmSkipMode.MANUAL || interactionBlocked) return null
    return chapters.firstOrNull { chapter ->
        chapter.isCm &&
            currentPositionMs >= chapter.startTimeMs &&
            currentPositionMs < minOf(
                chapter.endTimeMs,
                chapter.startTimeMs + MANUAL_CM_SKIP_WINDOW_MS
            )
    }?.endTimeMs
}

internal fun manualCmSkipChapterTargetMs(
    mode: CmSkipMode,
    currentPositionMs: Long,
    chapters: List<ChapterInfo>,
    interactionBlocked: Boolean = false
): Long? {
    if (mode != CmSkipMode.MANUAL || interactionBlocked) return null
    return chapters.firstOrNull {
        it.isCm && currentPositionMs >= it.startTimeMs && currentPositionMs < it.endTimeMs
    }?.endTimeMs
}

@Stable
class VideoPlayerState {
    // 再生設定
    var currentAudioMode by mutableStateOf(AudioMode.MAIN)
    var currentSpeed by mutableFloatStateOf(1.0f)
    var currentQuality by mutableStateOf(StreamQuality("", ""))
    var isSubtitleEnabled by mutableStateOf(false)
    var isCommentEnabled by mutableStateOf(false)

    val crop = PlayerCropState()
    var playbackOffsetMs by mutableLongStateOf(0L)
    var pendingSeekPositionMs by mutableStateOf<Long?>(null)

    var isPlayerPlaying by mutableStateOf(true)

    var indicatorState by mutableStateOf<IndicatorState?>(null)

    var lastInteractionTime by mutableLongStateOf(0L)
    var isSeekBarFocused by mutableStateOf(false)
    var quickSeekStepMs by mutableLongStateOf(30_000L)
    var manualCmSkipPromptSuppressed by mutableStateOf(false)
    var manualCmSkipPromptRestartUntilMs by mutableLongStateOf(0L)
    var manualCmSkipPromptInteractionSequence by mutableIntStateOf(0)

    var wasPlayingBeforeSceneSearch = false
    var downKeyDownTime = 0L
    var isDownKeyLongPressed = false
    private var suppressDownKeyUp = false

    internal val directionalSeek = RecordedDirectionalSeek()
    private val mediaKeys = RecordedMediaKeys()

    internal fun resetMediaKeys() = mediaKeys.reset()

    // ★ 新規追加: クイックシーク状態の追跡
    var isQuickSeeking by mutableStateOf(false)

    fun togglePlayPause(isPlaying: Boolean) {
        isPlayerPlaying = !isPlaying
        indicatorState = if (isPlaying) {
            IndicatorState(icon = Icons.Default.Pause, label = R.string.video_pause)
        } else {
            IndicatorState(icon = Icons.Default.PlayArrow, label = R.string.video_play)
        }
    }

    fun handleKeyEvent(
        keyEvent: KeyEvent,
        isPiPMode: Boolean,
        isModern: Boolean,
        showControls: Boolean,
        isSubOverlayOpen: Boolean,
        chapters: List<ChapterInfo>,
        canOpenSceneSearch: Boolean,
        totalDurationMs: Long,
        getCurrentPositionMs: () -> Long,
        performSeek: (Long) -> Unit,
        triggerSeekingPreview: () -> Unit,
        onShowControlsChange: (Boolean) -> Unit,
        onPiPRequested: () -> Unit,
        onBackPressed: () -> Unit,
        onSceneSearchToggle: (Boolean) -> Unit,
        onSettingsMenuToggle: () -> Unit,
        onChapterListToggle: (Boolean) -> Unit,
        onSubMenuToggle: (Boolean) -> Unit,
        onQuickMenuRequested: () -> Unit = {},
        exoPlayerIsPlaying: Boolean,
        onPause: () -> Unit,
        onPlay: () -> Unit,
        onSkipPreviousChapter: () -> Unit,
        onSkipNextChapter: () -> Unit,
        onSpeedUp: () -> Unit = {},
        onSpeedDown: () -> Unit = {}
    ): Boolean {
        if (isPiPMode) { directionalSeek.cancel(); resetMediaKeys(); suppressDownKeyUp = false; return false }
        val keyCode = keyEvent.nativeKeyEvent.keyCode
        val isActionDown = keyEvent.nativeKeyEvent.action == NativeKeyEvent.ACTION_DOWN
        val isActionUp = keyEvent.nativeKeyEvent.action == NativeKeyEvent.ACTION_UP
        val isHorizontal = keyCode == NativeKeyEvent.KEYCODE_DPAD_LEFT ||
            keyCode == NativeKeyEvent.KEYCODE_DPAD_RIGHT
        if (!isHorizontal) directionalSeek.cancel()
        if (keyCode != NativeKeyEvent.KEYCODE_DPAD_DOWN) suppressDownKeyUp = false

        fun openModernSettingsMenu(): Boolean {
            if (isActionDown) {
                onShowControlsChange(true)
                onSettingsMenuToggle()
            }
            return true
        }

        // ★ 安全装置: UIが非表示になったら必ずクイックシークモードを解除する
        if (!showControls) {
            isQuickSeeking = false
        }

        if (crop.mode == PlayerCropMode.DIRECT_ADJUST) {
            directionalSeek.cancel()
            resetMediaKeys()
            return crop.handleDirectAdjustKey(
                keyCode = keyCode,
                isActionDown = isActionDown,
                profile = RecordedPlayerCropInputProfile,
            )
        }

        if (isSubOverlayOpen) { directionalSeek.cancel(); resetMediaKeys(); suppressDownKeyUp = false; return false }

        if (keyCode == NativeKeyEvent.KEYCODE_DPAD_DOWN && suppressDownKeyUp) {
            if (isActionUp) suppressDownKeyUp = false
            return true
        }

        // CH+/CH- で再生速度を変更 (1.0 → 1.25 → 1.5 → 1.75 → 2.0 → 0.8)
        if (keyCode == NativeKeyEvent.KEYCODE_CHANNEL_UP || keyCode == NativeKeyEvent.KEYCODE_CHANNEL_DOWN) {
            if (isActionDown && keyEvent.nativeKeyEvent.repeatCount == 0) {
                if (keyCode == NativeKeyEvent.KEYCODE_CHANNEL_UP) onSpeedUp() else onSpeedDown()
            }
            return true
        }

        if (mediaKeys.handle(keyEvent.nativeKeyEvent, chapters.isNotEmpty()) { action ->
            onShowControlsChange(true)
            when (action) {
                RecordedMediaKeys.Action.PLAY -> if (!exoPlayerIsPlaying) {
                    togglePlayPause(false)
                    onPlay()
                }
                RecordedMediaKeys.Action.PAUSE -> if (exoPlayerIsPlaying) {
                    togglePlayPause(true)
                    onPause()
                }
                RecordedMediaKeys.Action.TOGGLE -> {
                    togglePlayPause(exoPlayerIsPlaying)
                    if (exoPlayerIsPlaying) onPause() else onPlay()
                }
                RecordedMediaKeys.Action.PREVIOUS -> onSkipPreviousChapter()
                RecordedMediaKeys.Action.NEXT -> onSkipNextChapter()
                RecordedMediaKeys.Action.BACK, RecordedMediaKeys.Action.FORWARD -> {
                    val base = pendingSeekPositionMs ?: getCurrentPositionMs()
                    val delta = if (action == RecordedMediaKeys.Action.BACK) -10_000L else 30_000L
                    performSeek((base + delta).coerceIn(0L, totalDurationMs.takeIf { it > 0 } ?: Long.MAX_VALUE))
                    triggerSeekingPreview()
                }
            }
        }) return true

        if (keyCode == NativeKeyEvent.KEYCODE_BACK || keyCode == NativeKeyEvent.KEYCODE_ESCAPE) {
            if (isActionDown) {
                if (showControls) {
                    onShowControlsChange(false)
                    isQuickSeeking = false // 手動で閉じた時も解除
                } else {
                    onBackPressed()
                }
            }
            return true
        }

        // UI非表示時の安全装置
        if (!showControls) {
            if (keyCode == NativeKeyEvent.KEYCODE_DPAD_UP) {
                if (isActionDown) {
                    if (isModern) {
                        openModernSettingsMenu()
                    } else {
                        onQuickMenuRequested()
                        onSubMenuToggle(true)
                    }
                }
                return true
            }

            if (keyCode == NativeKeyEvent.KEYCODE_DPAD_CENTER || keyCode == NativeKeyEvent.KEYCODE_ENTER) {
                if (isActionDown) {
                    return true
                } else if (isActionUp) {
                    onShowControlsChange(true)
                    togglePlayPause(exoPlayerIsPlaying)
                    if (exoPlayerIsPlaying) onPause() else onPlay()
                    return true
                }
            }

            if (keyCode == NativeKeyEvent.KEYCODE_DPAD_DOWN) {
                if (isActionDown && keyEvent.nativeKeyEvent.repeatCount == 0) {
                    suppressDownKeyUp = true
                    onShowControlsChange(true)
                }
                return true
            }
        }

        // Own key-up even if focus changed during a quick-seek gesture. Ordinary button
        // navigation remains with Compose; only the focused track or quick-seek owns left/right.
        if (isHorizontal && (directionalSeek.isHolding || !isModern || !showControls ||
                isQuickSeeking || isSeekBarFocused)) {
            if (isActionDown && keyEvent.nativeKeyEvent.repeatCount == 0 && totalDurationMs > 0L) {
                if (!isSeekBarFocused) {
                    isQuickSeeking = true
                    indicatorState = if (keyCode == NativeKeyEvent.KEYCODE_DPAD_RIGHT) {
                        IndicatorState(Icons.Default.FastForward, R.string.video_fast_forward)
                    } else IndicatorState(Icons.Default.FastRewind, R.string.video_rewind)
                }
                onShowControlsChange(true)
            }
            directionalSeek.handle(
                keyEvent.nativeKeyEvent,
                pendingSeekPositionMs ?: getCurrentPositionMs(),
                totalDurationMs,
                if (isSeekBarFocused) 10_000L else quickSeekStepMs,
                performSeek,
            )
            if (directionalSeek.isHolding || isActionUp) triggerSeekingPreview()
            return true
        }

        // ★ モダンUI表示時のフォーカスとクイックシークの制御
        if (isModern && showControls) {
            if (keyCode == NativeKeyEvent.KEYCODE_DPAD_UP) {
                return openModernSettingsMenu()
            }

            if (isQuickSeeking) {
                // クイックシーク中に別のナビゲーションキー（上下決定）が押されたら、
                // モードを解除してCompose側に処理（フォーカス移動やボタン押下）を譲る
                if (keyCode in listOf(
                        NativeKeyEvent.KEYCODE_DPAD_UP,
                        NativeKeyEvent.KEYCODE_DPAD_DOWN,
                        NativeKeyEvent.KEYCODE_DPAD_CENTER,
                        NativeKeyEvent.KEYCODE_ENTER
                    )
                ) {
                    if (isActionDown) {
                        isQuickSeeking = false
                    }
                    return false
                }
            }

            if (!isQuickSeeking) {
                // クイックシーク中でなければ、ナビゲーションキーはすべてCompose（UI操作）に譲る
                if (keyCode in listOf(
                        NativeKeyEvent.KEYCODE_DPAD_LEFT,
                        NativeKeyEvent.KEYCODE_DPAD_RIGHT,
                        NativeKeyEvent.KEYCODE_DPAD_UP,
                        NativeKeyEvent.KEYCODE_DPAD_DOWN,
                        NativeKeyEvent.KEYCODE_DPAD_CENTER,
                        NativeKeyEvent.KEYCODE_ENTER
                    )
                ) {
                    return false
                }
            }
        }

        // -----------------------------------------------------------
        // 以下の処理は、UI表示中（または左右キー押下時）にのみ到達します
        // -----------------------------------------------------------

        if (keyCode == NativeKeyEvent.KEYCODE_DPAD_DOWN) {
            if (isActionUp) {
                onShowControlsChange(true)
                if (canOpenSceneSearch) {
                    onSceneSearchToggle(true)
                }
            }
            return true
        }

        if (keyCode == NativeKeyEvent.KEYCODE_DPAD_UP) {
            val isChapterMode = !isModern || !showControls
            if (!isChapterMode) return false
            if (isActionDown) {
                onShowControlsChange(true)
                if (!isModern) {
                    onQuickMenuRequested()
                    onSubMenuToggle(true)
                }
            }
            return true
        }

        if (keyCode == NativeKeyEvent.KEYCODE_DPAD_CENTER || keyCode == NativeKeyEvent.KEYCODE_ENTER) {
            if (isActionDown) {
                return true
            } else if (isActionUp) {
                onShowControlsChange(true)
                togglePlayPause(exoPlayerIsPlaying)
                if (exoPlayerIsPlaying) onPause() else onPlay()
                return true
            }
        }

        return false
    }
}

@Composable
fun rememberVideoPlayerState(): VideoPlayerState {
    return remember { VideoPlayerState() }
}
