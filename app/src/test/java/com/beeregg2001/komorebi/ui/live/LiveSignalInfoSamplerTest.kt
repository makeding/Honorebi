package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.media.live.LiveSignalInfoSampler
import com.beeregg2001.komorebi.media.live.SignalMetadata

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveSignalInfoSamplerTest {
    @Test
    fun doesNotStartPollingWhenNoRuntimeActive() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var ticks = 0
            val sampler = LiveSignalInfoSampler(
                scope = scope,
                hasActiveRuntime = { false },
                sampleMetadata = { SignalMetadata(videoRes = "1920 x 1080") },
                onPollTick = { ticks++ },
                nowElapsedMs = { 1_000L },
                isOnMainThread = { true },
                mainDispatcher = Dispatchers.Unconfined,
            )

            sampler.ensurePolling()
            assertFalse(sampler.isPolling)
            assertEquals(0, ticks)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun pollsHealthAndStopsWhenIdleOrInactive() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var active = true
            var now = 1_000L
            val ticks = mutableListOf<Long>()
            var samples = 0
            val gate = CompletableDeferred<Unit>()
            var pollIterations = 0

            val sampler = LiveSignalInfoSampler(
                scope = scope,
                hasActiveRuntime = { active },
                sampleMetadata = {
                    samples++
                    SignalMetadata(videoRes = "1920 x 1080", droppedFrames = samples.toString())
                },
                onPollTick = { ticks.add(it) },
                nowElapsedMs = { now },
                isOnMainThread = { true },
                mainDispatcher = Dispatchers.Unconfined,
                delayFn = {
                    pollIterations++
                    now += 1_000L
                    if (pollIterations == 2) {
                        active = false
                    } else {
                        gate.await()
                    }
                },
            )

            sampler.ensurePolling()
            assertTrue(sampler.isPolling)
            assertEquals(listOf(1_000L), ticks)
            assertEquals(0, samples) // disabled by default

            // Enable triggers immediate sample on main thread.
            sampler.setEnabled(true)
            assertEquals(1, samples)
            assertEquals("1920 x 1080", sampler.signalInfo.value.videoRes)
            assertEquals("1", sampler.signalInfo.value.droppedFrames)

            // stopPollingIfIdle while still active must NOT stop polling.
            sampler.stopPollingIfIdle()
            assertTrue(sampler.isPolling)

            // Advance second iteration where runtime becomes inactive.
            gate.complete(Unit)
            assertEquals(listOf(1_000L, 2_000L), ticks)
            assertEquals(2, samples)
            assertFalse(sampler.isPolling)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun stopPollingIfIdleCancelsActiveJobWhenRuntimeGone() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var active = true
            val gate = CompletableDeferred<Unit>()
            val sampler = LiveSignalInfoSampler(
                scope = scope,
                hasActiveRuntime = { active },
                sampleMetadata = { null },
                onPollTick = { },
                nowElapsedMs = { 0L },
                isOnMainThread = { true },
                mainDispatcher = Dispatchers.Unconfined,
                delayFn = { gate.await() },
            )

            sampler.ensurePolling()
            assertTrue(sampler.isPolling)

            active = false
            sampler.stopPollingIfIdle()
            assertFalse(sampler.isPolling)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun setEnabledOffMainThreadDispatchesSampleOntoMainDispatcher() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var samples = 0
            val sampler = LiveSignalInfoSampler(
                scope = scope,
                hasActiveRuntime = { false },
                sampleMetadata = {
                    samples++
                    SignalMetadata(audioCodec = "AAC-LATM")
                },
                onPollTick = { },
                nowElapsedMs = { 0L },
                isOnMainThread = { false },
                mainDispatcher = Dispatchers.Unconfined,
            )

            sampler.setEnabled(true)
            assertEquals(1, samples)
            assertEquals("AAC-LATM", sampler.signalInfo.value.audioCodec)
        } finally {
            scope.cancel()
        }
    }
}
