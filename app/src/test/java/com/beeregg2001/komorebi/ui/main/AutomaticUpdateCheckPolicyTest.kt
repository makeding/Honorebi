package com.beeregg2001.komorebi.ui.main

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticUpdateCheckPolicyTest {

    @Test
    fun initialDelayWaitsPastWakeGraceOnWakeAndUsesShortSettleOnRecovery() {
        assertEquals(STARTUP_UPDATE_CHECK_DELAY_MS, automaticUpdateInitialDelayMillis(wakeGeneration = 0, isNetworkRecovery = false))
        assertTrue(WAKE_UPDATE_CHECK_DELAY_MS > WAKE_DISCONNECT_GRACE_MS)
        assertEquals(WAKE_UPDATE_CHECK_DELAY_MS, automaticUpdateInitialDelayMillis(wakeGeneration = 1, isNetworkRecovery = false))
        assertEquals(NETWORK_RECOVERY_UPDATE_CHECK_DELAY_MS, automaticUpdateInitialDelayMillis(wakeGeneration = 0, isNetworkRecovery = true))
        assertEquals(NETWORK_RECOVERY_UPDATE_CHECK_DELAY_MS, automaticUpdateInitialDelayMillis(wakeGeneration = 1, isNetworkRecovery = true))
    }

    @Test
    fun coldStartWaitsForStartupGateThenChecksOnceOnSuccess() = runBlocking {
        val events = mutableListOf<String>()
        val succeeded = runAutomaticUpdateCheckWithRetry(
            wakeGeneration = 0,
            isNetworkRecovery = false,
            waitForStartupGate = { events.add("gate") },
            delayMillis = { events.add("delay:$it") },
            performCheck = {
                events.add("check")
                true
            },
        )
        assertTrue(succeeded)
        assertEquals(listOf("gate", "delay:$STARTUP_UPDATE_CHECK_DELAY_MS", "check"), events)
    }

    @Test
    fun wakeRetriesTransientNetworkFailuresUntilSuccess() = runBlocking {
        val events = mutableListOf<String>()
        var attempts = 0
        val succeeded = runAutomaticUpdateCheckWithRetry(
            wakeGeneration = 1,
            isNetworkRecovery = false,
            waitForStartupGate = { events.add("gate") },
            delayMillis = { events.add("delay:$it") },
            performCheck = {
                attempts++
                events.add("check:$attempts")
                attempts == 2
            },
            retryDelaysMs = listOf(10_000L, 30_000L),
        )
        assertTrue(succeeded)
        assertEquals(
            listOf(
                "delay:$WAKE_UPDATE_CHECK_DELAY_MS",
                "check:1",
                "delay:10000",
                "check:2",
            ),
            events,
        )
    }

    @Test
    fun stopsAfterConfiguredRetriesWhenNetworkStaysUnreachable() = runBlocking {
        val events = mutableListOf<String>()
        val succeeded = runAutomaticUpdateCheckWithRetry(
            wakeGeneration = 2,
            isNetworkRecovery = true,
            waitForStartupGate = { events.add("gate") },
            delayMillis = { events.add("delay:$it") },
            performCheck = {
                events.add("check")
                false
            },
            retryDelaysMs = listOf(10_000L, 30_000L),
        )
        assertFalse(succeeded)
        assertEquals(
            listOf(
                "delay:$NETWORK_RECOVERY_UPDATE_CHECK_DELAY_MS",
                "check",
                "delay:10000",
                "check",
                "delay:30000",
                "check",
            ),
            events,
        )
    }
}
