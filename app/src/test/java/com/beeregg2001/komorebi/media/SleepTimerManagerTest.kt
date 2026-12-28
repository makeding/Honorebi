package com.beeregg2001.komorebi.media

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerManagerTest {

    @Test
    fun `cycles through presets and end-of-program back to off`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val manager = SleepTimerManager(scope, tickIntervalMs = 60_000L)
            assertEquals(SleepTimerMode.OFF, manager.state.value.mode)

            manager.cyclePreset()
            assertEquals(SleepTimerMode.MINUTES, manager.state.value.mode)
            assertEquals(15, manager.state.value.selectedMinutes)

            manager.cyclePreset()
            assertEquals(30, manager.state.value.selectedMinutes)

            manager.cyclePreset()
            assertEquals(60, manager.state.value.selectedMinutes)

            manager.cyclePreset()
            assertEquals(90, manager.state.value.selectedMinutes)

            manager.cyclePreset()
            assertEquals(SleepTimerMode.END_OF_PROGRAM, manager.state.value.mode)

            manager.cyclePreset()
            assertEquals(SleepTimerMode.OFF, manager.state.value.mode)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `notifyContentEnded triggers expiry only in END_OF_PROGRAM mode`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val manager = SleepTimerManager(scope, tickIntervalMs = 60_000L)
            assertFalse(manager.notifyContentEnded())

            manager.setMinutes(15)
            assertFalse(manager.notifyContentEnded())

            manager.setEndOfProgram()
            val expired = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(1_000L) { manager.expiredEvents.first() }
            }
            assertTrue(manager.notifyContentEnded())
            assertEquals(SleepTimerMode.OFF, manager.state.value.mode)
            expired.await()
        } finally {
            scope.cancel()
        }
    }
}
