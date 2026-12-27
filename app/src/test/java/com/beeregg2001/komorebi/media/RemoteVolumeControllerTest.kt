package com.beeregg2001.komorebi.media

import android.media.AudioManager
import com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteVolumeControllerTest {

    private class FakeSystemVolumeBackend(
        override val minVolume: Int = 0,
        override val maxVolume: Int = 15,
        @JvmField var volume: Int = 5,
        var muted: Boolean = false,
        override val isVolumeFixed: Boolean = false,
        var stepSize: Int = 1,
        var updatesObservedVolume: Boolean = true,
        var ceilingVolume: Int = maxVolume,
    ) : SystemVolumeBackend {
        val adjustCalls = mutableListOf<Int>()
        val setCalls = mutableListOf<Int>()

        override val currentVolume: Int
            get() = volume

        override val isMuted: Boolean
            get() = muted

        override fun adjustVolume(direction: Int) {
            adjustCalls.add(direction)
            when (direction) {
                AudioManager.ADJUST_RAISE -> {
                    muted = false
                    if (updatesObservedVolume) {
                        volume = (volume + stepSize).coerceAtMost(minOf(maxVolume, ceilingVolume))
                    }
                }
                AudioManager.ADJUST_LOWER -> {
                    if (updatesObservedVolume) {
                        volume = (volume - stepSize).coerceAtLeast(minVolume)
                    }
                }
                AudioManager.ADJUST_TOGGLE_MUTE -> muted = !muted
                AudioManager.ADJUST_MUTE -> muted = true
                AudioManager.ADJUST_UNMUTE -> muted = false
            }
        }

        override fun setVolume(index: Int) {
            setCalls.add(index)
            volume = index.coerceIn(minVolume, maxVolume)
            if (volume > minVolume) muted = false
        }
    }

    @Test
    fun defaultPreferenceModeIsDirect() {
        assertEquals(RemoteVolumeControlMode.DIRECT, RemoteVolumeControlMode.fromPreference(null))
        assertEquals(RemoteVolumeControlMode.DIRECT, RemoteVolumeControlMode.fromPreference("UNKNOWN"))
        assertEquals(RemoteVolumeControlMode.VOLUME_KEYS, RemoteVolumeControlMode.fromPreference("VOLUME_KEYS"))
        assertEquals(RemoteVolumeControlMode.DIRECT, RemoteVolumeControlMode.fromPreference("DIRECT"))
    }

    @Test
    fun directModeSetsStreamVolumeImmediately() = runTest {
        val backend = FakeSystemVolumeBackend(minVolume = 0, maxVolume = 20, volume = 4)
        val notifications = mutableListOf<Pair<Int, Boolean>>()
        val controller = RemoteVolumeController(
            backend = backend,
            scope = this,
            modeProvider = { RemoteVolumeControlMode.DIRECT },
            stepDelayMs = 100L,
            onVolumeChanged = { level, muted -> notifications.add(level to muted) },
        )

        controller.setVolumePercent(75)

        assertEquals(listOf(15), backend.setCalls)
        assertTrue(backend.adjustCalls.isEmpty())
        assertEquals(15, backend.volume)
        assertEquals(listOf(75 to false), notifications)
    }

    @Test
    fun volumeKeysModeStepsGraduallyWithoutCallingSetVolume() = runTest {
        val backend = FakeSystemVolumeBackend(minVolume = 0, maxVolume = 15, volume = 5)
        val controller = RemoteVolumeController(
            backend = backend,
            scope = this,
            modeProvider = { RemoteVolumeControlMode.VOLUME_KEYS },
            stepDelayMs = 100L,
        )

        // 80% of 15 = 12 => 7 raise steps from 5
        controller.setVolumePercent(80)
        runCurrent()
        assertEquals(1, backend.adjustCalls.size)
        assertEquals(6, backend.volume)

        advanceTimeBy(300L)
        runCurrent()
        assertEquals(4, backend.adjustCalls.size)
        assertEquals(9, backend.volume)

        advanceUntilIdle()
        assertTrue(backend.setCalls.isEmpty())
        assertEquals(7, backend.adjustCalls.size)
        assertTrue(backend.adjustCalls.all { it == AudioManager.ADJUST_RAISE })
        assertEquals(12, backend.volume)
    }

    @Test
    fun volumeKeysModeStepsDownAndStopsEarlyForMultiStepHardware() = runTest {
        val backend = FakeSystemVolumeBackend(
            minVolume = 0,
            maxVolume = 100,
            volume = 40,
            stepSize = 5,
        )
        val controller = RemoteVolumeController(
            backend = backend,
            scope = this,
            modeProvider = { RemoteVolumeControlMode.VOLUME_KEYS },
            stepDelayMs = 100L,
        )

        controller.setVolumePercent(25)
        advanceUntilIdle()

        assertTrue(backend.setCalls.isEmpty())
        assertEquals(3, backend.adjustCalls.size)
        assertTrue(backend.adjustCalls.all { it == AudioManager.ADJUST_LOWER })
        assertEquals(25, backend.volume)
    }

    @Test
    fun volumeKeysModeDoesNotInfiniteLoopOnPureCecConstantVolumeAndTracksRelativeTargets() = runTest {
        val backend = FakeSystemVolumeBackend(
            minVolume = 0,
            maxVolume = 15,
            volume = 15,
            updatesObservedVolume = false,
        )
        val controller = RemoteVolumeController(
            backend = backend,
            scope = this,
            modeProvider = { RemoteVolumeControlMode.VOLUME_KEYS },
            stepDelayMs = 100L,
        )

        // 60% of 15 = 9 => 6 LOWER steps from 15
        controller.setVolumePercent(60)
        advanceUntilIdle()
        assertEquals(6, backend.adjustCalls.size)
        assertTrue(backend.adjustCalls.all { it == AudioManager.ADJUST_LOWER })
        assertEquals(60, controller.currentVolumePercent())

        // Subsequent drag up to 80% (12) should send 3 RAISE steps instead of LOWER from 15!
        backend.adjustCalls.clear()
        controller.setVolumePercent(80)
        advanceUntilIdle()
        assertEquals(3, backend.adjustCalls.size)
        assertTrue(backend.adjustCalls.all { it == AudioManager.ADJUST_RAISE })
        assertEquals(80, controller.currentVolumePercent())
    }

    @Test
    fun volumeKeysModeStopsWhenHardwareStallsAtCeiling() = runTest {
        val backend = FakeSystemVolumeBackend(
            minVolume = 0,
            maxVolume = 20,
            volume = 8,
            ceilingVolume = 10,
        )
        val controller = RemoteVolumeController(
            backend = backend,
            scope = this,
            modeProvider = { RemoteVolumeControlMode.VOLUME_KEYS },
            stepDelayMs = 100L,
        )

        controller.setVolumePercent(100)
        advanceUntilIdle()

        // 8->9, 9->10, then stalls at 10 and stops well before 20 steps
        assertEquals(10, backend.volume)
        assertTrue("Expected early stop on stall, got ${backend.adjustCalls.size}", backend.adjustCalls.size <= 5)
    }

    @Test
    fun newSetVolumeOrManualKeyCancelsPreviousRamp() = runTest {
        val backend = FakeSystemVolumeBackend(minVolume = 0, maxVolume = 20, volume = 0)
        val controller = RemoteVolumeController(
            backend = backend,
            scope = this,
            modeProvider = { RemoteVolumeControlMode.VOLUME_KEYS },
            stepDelayMs = 100L,
        )

        controller.setVolumePercent(100) // target 20
        runCurrent()
        advanceTimeBy(200L)
        runCurrent()
        assertEquals(3, backend.volume)

        // Retarget downwards to 10% (index 2)
        controller.setVolumePercent(10)
        advanceUntilIdle()
        assertEquals(2, backend.volume)

        // Start another ramp and cancel it with toggleMute()
        controller.setVolumePercent(100)
        runCurrent()
        assertEquals(3, backend.volume)
        controller.toggleMute()
        advanceUntilIdle()
        assertTrue(backend.muted)
        assertEquals(3, backend.volume)
    }

    @Test
    fun volumeKeysModeUnmutesBeforeSteppingWhenTargetIsPositive() = runTest {
        val backend = FakeSystemVolumeBackend(minVolume = 0, maxVolume = 10, volume = 5, muted = true)
        val controller = RemoteVolumeController(
            backend = backend,
            scope = this,
            modeProvider = { RemoteVolumeControlMode.VOLUME_KEYS },
            stepDelayMs = 100L,
        )

        controller.setVolumePercent(50)
        advanceUntilIdle()

        assertFalse(backend.muted)
        assertEquals(listOf(AudioManager.ADJUST_UNMUTE), backend.adjustCalls)
    }
}
