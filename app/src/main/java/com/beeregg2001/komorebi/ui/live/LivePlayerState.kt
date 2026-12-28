package com.beeregg2001.komorebi.ui.live

import android.content.Context
import com.beeregg2001.komorebi.R
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.ui.player.LivePlayerCropInputProfile
import com.beeregg2001.komorebi.ui.player.PlayerCropMode
import com.beeregg2001.komorebi.ui.player.PlayerCropState
import com.beeregg2001.komorebi.ui.player.handleDirectAdjustKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class SignalMetadata(
    val videoRes: String = "-",
    val videoCodec: String = "-",
    val videoBitrate: String = "-",
    val verticalFreq: String = "-",
    val audioCodec: String = "-",
    val audioChannels: String = "-",
    val audioSampleRate: String = "-",
    val bufferDuration: String = "-",
    val droppedFrames: String = "0"
)

@Stable
class LivePlayerState(
    val context: Context
) {
    var currentAudioMode by mutableStateOf(AudioMode.MAIN)

    // ★ 修正: initialQuality 引数に頼らず、空の状態で安全に初期化する
    var currentQuality by mutableStateOf(
        StreamQuality(
            label = context.getString(R.string.live_loading),
            value = "",
            isRawTs = false
        )
    )
    var currentStreamSource by mutableStateOf(StreamSource.KONOMITV)

    var isEdcbDirect by mutableStateOf(false)

    var playerError by mutableStateOf<String?>(null)
    var isPlayerPlaying by mutableStateOf(false)
    var sseStatus by mutableStateOf("Standby")
    var sseDetail by mutableStateOf(context.getString(R.string.appstrings_sse_connecting))
    var dualSseStatus by mutableStateOf("Standby")
    var dualSseDetail by mutableStateOf(context.getString(R.string.appstrings_sse_connecting))

    var retryKey by mutableIntStateOf(0)
    var isSignalInfoVisible by mutableStateOf(false)

    var isDualDisplayMode by mutableStateOf(false)
    var activeDualPlayerIndex by mutableIntStateOf(0)
    var dualRightChannel by mutableStateOf<Channel?>(null)

    var leftScreenWeight by mutableFloatStateOf(1f)
    var rightScreenWeight by mutableFloatStateOf(1f)

    var isCenterLongPressHandled by mutableStateOf(false)
    var lastInteractionTime by mutableLongStateOf(System.currentTimeMillis())

    var backKeyDownTime by mutableLongStateOf(0L)
    var isBackKeyLongPressed by mutableStateOf(false)
    private var backLongPressJob: Job? = null
    var previousStreamSource by mutableStateOf<StreamSource?>(null)

    val crop = PlayerCropState()

    fun cancelPendingBackLongPress() {
        backLongPressJob?.cancel()
        backLongPressJob = null
    }

    fun toggleDualScreenSize() {
        if (activeDualPlayerIndex == 0) {
            if (leftScreenWeight == 1f && rightScreenWeight == 1f) {
                leftScreenWeight = 0.6f
                rightScreenWeight = 1.4f
            } else if (leftScreenWeight < 1f) {
                leftScreenWeight = 1.4f
                rightScreenWeight = 0.6f
            } else {
                leftScreenWeight = 1f
                rightScreenWeight = 1f
            }
        } else {
            if (rightScreenWeight == 1f && leftScreenWeight == 1f) {
                rightScreenWeight = 0.6f
                leftScreenWeight = 1.4f
            } else if (rightScreenWeight < 1f) {
                rightScreenWeight = 1.4f
                leftScreenWeight = 0.6f
            } else {
                rightScreenWeight = 1f
                leftScreenWeight = 1f
            }
        }
    }

    fun retry() {
        playerError = null
        retryKey++
    }

    fun handleKeyEvent(
        keyEvent: KeyEvent,
        isSubMenuOpen: Boolean,
        isMiniListOpen: Boolean,
        showOverlay: Boolean,
        isManualOverlay: Boolean,
        isPinnedOverlay: Boolean,
        currentChannelItem: Channel,
        groupedChannels: Map<String, List<Channel>>,
        scrollState: ScrollState,
        scope: CoroutineScope,
        onChannelSelect: (Channel) -> Unit,
        onShowOverlayChange: (Boolean) -> Unit,
        onManualOverlayChange: (Boolean) -> Unit,
        onPinnedOverlayChange: (Boolean) -> Unit,
        onSubMenuToggle: (Boolean) -> Unit,
        onMiniListToggle: (Boolean) -> Unit,
        onShowToast: (String) -> Unit,
        onPiPRequested: () -> Unit,
        onBackPressed: () -> Unit,
    ): Boolean {
        if (crop.mode == PlayerCropMode.DIRECT_ADJUST) {
            return crop.handleDirectAdjustKey(
                keyCode = keyEvent.nativeKeyEvent.keyCode,
                isActionDown = keyEvent.type == KeyEventType.KeyDown,
                profile = LivePlayerCropInputProfile
            )
        }

        if (crop.mode == PlayerCropMode.MENU) {
            cancelPendingBackLongPress()
            return false
        }

        if ((this.playerError != null && !isDualDisplayMode) || isSubMenuOpen || isMiniListOpen) {
            cancelPendingBackLongPress()
            return false
        }

        val keyCode = keyEvent.nativeKeyEvent.keyCode
        val isActionDown = keyEvent.type == KeyEventType.KeyDown
        val isActionUp = keyEvent.type == KeyEventType.KeyUp
        val repeatCount = keyEvent.nativeKeyEvent.repeatCount

        if (isActionDown) {
            this.lastInteractionTime = System.currentTimeMillis()
        }

        // Physical CH+/CH− keys are the only channel navigation controls on some TV remotes.
        // Recorded playback assigns them to speed, but Live must move within the current group.
        if (keyCode == android.view.KeyEvent.KEYCODE_CHANNEL_UP ||
            keyCode == android.view.KeyEvent.KEYCODE_CHANNEL_DOWN
        ) {
            if (!isActionDown || repeatCount > 0 || isDualDisplayMode) return true
            val group = groupedChannels.values.firstOrNull { list ->
                list.any { it.id == currentChannelItem.id }
            } ?: return true
            val index = group.indexOfFirst { it.id == currentChannelItem.id }
            if (index < 0 || group.isEmpty()) return true
            val nextIndex = if (keyCode == android.view.KeyEvent.KEYCODE_CHANNEL_UP) {
                (index + 1) % group.size
            } else {
                (index - 1 + group.size) % group.size
            }
            onManualOverlayChange(false)
            onPinnedOverlayChange(false)
            onShowOverlayChange(false)
            onChannelSelect(group[nextIndex])
            return true
        }

        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || keyCode == android.view.KeyEvent.KEYCODE_ENTER) {
            if (isActionDown) {
                if (keyEvent.nativeKeyEvent.repeatCount > 0 && !isCenterLongPressHandled) {
                    isCenterLongPressHandled = true
                    return true
                }
                return true
            } else if (isActionUp) {
                if (isCenterLongPressHandled) {
                    isCenterLongPressHandled = false
                    return true
                } else {
                    if (this.isDualDisplayMode) {
                        this.toggleDualScreenSize()
                        return true
                    }
                    if (showOverlay) {
                        onShowOverlayChange(false)
                        onManualOverlayChange(false)
                        onPinnedOverlayChange(true)
                    } else if (isPinnedOverlay) {
                        onPinnedOverlayChange(false)
                    } else {
                        onShowOverlayChange(true)
                        onManualOverlayChange(true)
                        onPinnedOverlayChange(false)
                    }
                    return true
                }
            }
        }

        if (keyCode == android.view.KeyEvent.KEYCODE_BACK || keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) {
            if (this.isDualDisplayMode) {
                cancelPendingBackLongPress()
                if (isActionDown) {
                    if (repeatCount == 0) {
                        backKeyDownTime = System.currentTimeMillis()
                    }
                    return true
                } else if (isActionUp) {
                    if (backKeyDownTime > 0) {
                        this.isDualDisplayMode = false
                        this.leftScreenWeight = 1f
                        this.rightScreenWeight = 1f
                        this.previousStreamSource?.let {
                            this.currentStreamSource = it
                            this.previousStreamSource = null
                        }
                    }
                    backKeyDownTime = 0L
                    return true
                }
                return true
            }

            if (isActionDown) {
                if (repeatCount == 0) {
                    cancelPendingBackLongPress()
                    backKeyDownTime = System.currentTimeMillis()
                    isBackKeyLongPressed = false
                    backLongPressJob = scope.launch {
                        delay(BACK_LONG_PRESS_TIMEOUT_MS)
                        if (backKeyDownTime > 0L && !isBackKeyLongPressed) {
                            isBackKeyLongPressed = true
                            onPiPRequested()
                        }
                    }
                }
                return true
            } else if (isActionUp) {
                cancelPendingBackLongPress()
                val shouldHandleNormalBack = backKeyDownTime > 0L && !isBackKeyLongPressed
                backKeyDownTime = 0L
                isBackKeyLongPressed = false
                if (shouldHandleNormalBack) {
                    if (showOverlay || isPinnedOverlay) {
                        onShowOverlayChange(false)
                        onManualOverlayChange(false)
                        onPinnedOverlayChange(false)
                    } else if (isSignalInfoVisible) {
                        isSignalInfoVisible = false
                    } else {
                        onBackPressed()
                    }
                }
                return true
            }
        }

        if (!isActionDown) return false

        if (!isMiniListOpen) {
            if (this.isDualDisplayMode) {
                if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT || keyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT) {
                    this.activeDualPlayerIndex =
                        if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) 0 else 1
                    return true
                }
            } else {
                val currentGroupList =
                    groupedChannels.values.find { list -> list.any { it.id == currentChannelItem.id } }
                if (currentGroupList != null) {
                    val currentIndex =
                        currentGroupList.indexOfFirst { it.id == currentChannelItem.id }
                    if (currentIndex != -1) {
                        when (keyCode) {
                            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                                onManualOverlayChange(false)
                                onPinnedOverlayChange(false)
                                onShowOverlayChange(false)
                                onChannelSelect(currentGroupList[if (currentIndex > 0) currentIndex - 1 else currentGroupList.size - 1])
                                return true
                            }

                            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                onManualOverlayChange(false)
                                onPinnedOverlayChange(false)
                                onShowOverlayChange(false)
                                onChannelSelect(currentGroupList[if (currentIndex < currentGroupList.size - 1) currentIndex + 1 else 0])
                                return true
                            }
                        }
                    }
                }
            }
        }

        when (keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                if (showOverlay && isManualOverlay && scrollState.value > 0) {
                    scope.launch {
                        scrollState.animateScrollTo((scrollState.value - 200).coerceAtLeast(0))
                    }
                    return true
                }
                if (repeatCount > 0) return true
                onShowOverlayChange(false)
                onManualOverlayChange(false)
                onPinnedOverlayChange(false)
                onSubMenuToggle(true)
                return true
            }

            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (showOverlay && isManualOverlay) {
                    if (scrollState.value < scrollState.maxValue) {
                        scope.launch {
                            scrollState.animateScrollTo(
                                (scrollState.value + 200).coerceAtMost(scrollState.maxValue)
                            )
                        }
                        return true
                    }
                    if (repeatCount > 0) return true
                    onShowOverlayChange(false)
                    onManualOverlayChange(false)
                    onPinnedOverlayChange(false)
                    onMiniListToggle(true)
                    return true
                }
                if (!isDualDisplayMode && repeatCount > 0) return true
                if (!isDualDisplayMode && !showOverlay && !isPinnedOverlay) {
                    onManualOverlayChange(false)
                    onShowOverlayChange(true)
                    return true
                }
                if (!isDualDisplayMode || (!showOverlay && !isPinnedOverlay)) {
                    onShowOverlayChange(false)
                    onMiniListToggle(true)
                    return true
                }
            }
        }
        return false
    }

    companion object {
        internal const val BACK_LONG_PRESS_TIMEOUT_MS = 500L
    }

}

@Composable
fun rememberLivePlayerState(
    context: Context
): LivePlayerState {
    val state = remember {
        LivePlayerState(context)
    }
    DisposableEffect(state) {
        onDispose { state.cancelPendingBackLongPress() }
    }
    return state
}
