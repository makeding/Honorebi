package com.beeregg2001.komorebi.media

import android.media.AudioManager
import android.os.Build
import com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Abstraction over Android [AudioManager] stream-volume operations so remote volume logic
 * (direct set vs. HDMI-CEC-safe key stepping) can be tested deterministically.
 */
interface SystemVolumeBackend {
    val minVolume: Int
    val maxVolume: Int
    val currentVolume: Int
    val isMuted: Boolean
    val isVolumeFixed: Boolean

    fun adjustVolume(direction: Int)
    fun setVolume(index: Int)
}

class AndroidSystemVolumeBackend(
    private val audioManager: AudioManager,
) : SystemVolumeBackend {
    override val minVolume: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
        } else {
            0
        }

    override val maxVolume: Int
        get() = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    override val currentVolume: Int
        get() = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

    override val isMuted: Boolean
        get() = audioManager.isStreamMute(AudioManager.STREAM_MUSIC)

    override val isVolumeFixed: Boolean
        get() = audioManager.isVolumeFixed

    override fun adjustVolume(direction: Int) {
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            direction,
            AudioManager.FLAG_SHOW_UI,
        )
    }

    override fun setVolume(index: Int) {
        audioManager.setStreamVolume(
            AudioManager.STREAM_MUSIC,
            index,
            AudioManager.FLAG_SHOW_UI,
        )
    }
}

/**
 * Unified remote volume controller shared by HonomiTV Cast and Jellyfin Remote Control.
 *
 * - In [RemoteVolumeControlMode.DIRECT], target volume requests apply immediately via `setStreamVolume`.
 * - In [RemoteVolumeControlMode.VOLUME_KEYS], `setStreamVolume` is never called; target volume
 *   requests automatically step `adjustStreamVolume` (`ADJUST_RAISE` / `ADJUST_LOWER`) with pacing
 *   suitable for HDMI-CEC devices, stopping as soon as the target is reached, hardware stalls, or
 *   the planned step budget is exhausted (preventing infinite loops on pure CEC passthrough boxes
 *   where `getStreamVolume()` remains constant).
 */
class RemoteVolumeController(
    private val backend: SystemVolumeBackend,
    private val scope: CoroutineScope,
    private val modeProvider: () -> RemoteVolumeControlMode,
    private val stepDelayMs: Long = DEFAULT_STEP_DELAY_MS,
    private val onVolumeChanged: (volumePercent: Int, isMuted: Boolean) -> Unit = { _, _ -> },
) {
    private data class UntrackedVolume(
        val baseObserved: Int,
        val estimatedIndex: Int,
    )

    private var rampJob: Job? = null
    private var untrackedVolume: UntrackedVolume? = null

    fun currentVolumePercent(): Int {
        val min = backend.minVolume
        val max = backend.maxVolume
        val index = effectiveCurrentIndex(backend.currentVolume)
        return indexToPercent(index, min, max)
    }

    fun isMuted(): Boolean = backend.isMuted

    fun cancelPendingRamp() {
        rampJob?.cancel()
        rampJob = null
    }

    private fun notifyVolumeChanged() {
        onVolumeChanged(currentVolumePercent(), isMuted())
    }

    fun volumeUp() {
        cancelPendingRamp()
        val before = backend.currentVolume
        val effectiveBefore = effectiveCurrentIndex(before)
        backend.adjustVolume(AudioManager.ADJUST_RAISE)
        updateUntrackedAfterManualStep(
            beforeObserved = before,
            afterObserved = backend.currentVolume,
            expectedIndex = (effectiveBefore + 1).coerceIn(backend.minVolume, backend.maxVolume),
            movedAwayFromBoundary = effectiveBefore < backend.maxVolume,
        )
        notifyVolumeChanged()
    }

    fun volumeDown() {
        cancelPendingRamp()
        val before = backend.currentVolume
        val effectiveBefore = effectiveCurrentIndex(before)
        backend.adjustVolume(AudioManager.ADJUST_LOWER)
        updateUntrackedAfterManualStep(
            beforeObserved = before,
            afterObserved = backend.currentVolume,
            expectedIndex = (effectiveBefore - 1).coerceIn(backend.minVolume, backend.maxVolume),
            movedAwayFromBoundary = effectiveBefore > backend.minVolume,
        )
        notifyVolumeChanged()
    }

    fun toggleMute() {
        cancelPendingRamp()
        backend.adjustVolume(AudioManager.ADJUST_TOGGLE_MUTE)
        notifyVolumeChanged()
    }

    fun mute() {
        cancelPendingRamp()
        backend.adjustVolume(AudioManager.ADJUST_MUTE)
        notifyVolumeChanged()
    }

    fun unmute() {
        cancelPendingRamp()
        backend.adjustVolume(AudioManager.ADJUST_UNMUTE)
        notifyVolumeChanged()
    }

    fun setVolumePercent(percent: Int) {
        cancelPendingRamp()
        val clampedPercent = percent.coerceIn(0, 100)
        val min = backend.minVolume
        val max = backend.maxVolume
        if (max <= min) return
        val targetIndex = percentToIndex(clampedPercent, min, max)

        when (modeProvider()) {
            RemoteVolumeControlMode.DIRECT -> {
                untrackedVolume = null
                backend.setVolume(targetIndex)
                if (clampedPercent > 0 && backend.isMuted) {
                    backend.adjustVolume(AudioManager.ADJUST_UNMUTE)
                }
                notifyVolumeChanged()
            }

            RemoteVolumeControlMode.VOLUME_KEYS -> {
                rampJob = scope.launch {
                    stepToTargetIndex(
                        targetIndex = targetIndex,
                        targetPercent = clampedPercent,
                        min = min,
                        max = max,
                    )
                }
            }
        }
    }

    private suspend fun stepToTargetIndex(
        targetIndex: Int,
        targetPercent: Int,
        min: Int,
        max: Int,
    ) {
        if (targetPercent > 0 && backend.isMuted) {
            backend.adjustVolume(AudioManager.ADJUST_UNMUTE)
            delay(stepDelayMs)
        }

        val initialObserved = backend.currentVolume
        val startIndex = effectiveCurrentIndex(initialObserved)
        val initialDelta = targetIndex - startIndex
        if (initialDelta == 0) {
            notifyVolumeChanged()
            return
        }

        val raising = initialDelta > 0
        val direction = if (raising) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        val plannedSteps = abs(initialDelta)
        val maxSteps = (max - min).coerceAtLeast(1)

        var observedChanged = false
        var previousObserved = initialObserved
        var consecutiveStallsAfterChange = 0
        var stepsExecuted = 0

        while (stepsExecuted < maxSteps) {
            val currentObserved = backend.currentVolume
            if (currentObserved != initialObserved) {
                observedChanged = true
                untrackedVolume = null
            }

            if (observedChanged) {
                if (raising && currentObserved >= targetIndex) break
                if (!raising && currentObserved <= targetIndex) break
                if (stepsExecuted > 0 && currentObserved == previousObserved) {
                    consecutiveStallsAfterChange++
                    if (consecutiveStallsAfterChange >= MAX_CONSECUTIVE_STALLS) break
                } else {
                    consecutiveStallsAfterChange = 0
                }
            } else if (stepsExecuted >= plannedSteps) {
                break
            }

            previousObserved = currentObserved
            backend.adjustVolume(direction)
            stepsExecuted++

            val afterStep = backend.currentVolume
            if (afterStep != initialObserved) {
                observedChanged = true
                untrackedVolume = null
                if ((raising && afterStep >= targetIndex) || (!raising && afterStep <= targetIndex)) {
                    break
                }
            } else if (!observedChanged) {
                val estimated = (startIndex + if (raising) stepsExecuted else -stepsExecuted)
                    .coerceIn(min, max)
                untrackedVolume = UntrackedVolume(
                    baseObserved = initialObserved,
                    estimatedIndex = estimated,
                )
                if (stepsExecuted >= plannedSteps) {
                    break
                }
            }

            delay(stepDelayMs)
        }

        notifyVolumeChanged()
    }

    private fun effectiveCurrentIndex(observed: Int): Int {
        val tracked = untrackedVolume
        if (tracked != null && observed == tracked.baseObserved) {
            return tracked.estimatedIndex
        }
        if (tracked != null) {
            untrackedVolume = null
        }
        return observed
    }

    private fun updateUntrackedAfterManualStep(
        beforeObserved: Int,
        afterObserved: Int,
        expectedIndex: Int,
        movedAwayFromBoundary: Boolean,
    ) {
        if (afterObserved != beforeObserved) {
            untrackedVolume = null
            return
        }
        val existing = untrackedVolume
        if (existing != null && existing.baseObserved == beforeObserved) {
            untrackedVolume = existing.copy(estimatedIndex = expectedIndex)
        } else if (movedAwayFromBoundary) {
            untrackedVolume = UntrackedVolume(
                baseObserved = beforeObserved,
                estimatedIndex = expectedIndex,
            )
        }
    }

    companion object {
        const val DEFAULT_STEP_DELAY_MS = 100L
        private const val MAX_CONSECUTIVE_STALLS = 2

        fun percentToIndex(percent: Int, min: Int, max: Int): Int {
            val clamped = percent.coerceIn(0, 100)
            if (max <= min) return min
            return (min + ((max - min) * clamped / 100.0).roundToInt()).coerceIn(min, max)
        }

        fun indexToPercent(index: Int, min: Int, max: Int): Int {
            if (max <= min) return 0
            return (((index - min).coerceIn(0, max - min) * 100.0) / (max - min))
                .roundToInt()
                .coerceIn(0, 100)
        }
    }
}
