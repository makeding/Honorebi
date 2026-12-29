package com.beeregg2001.komorebi.viewmodel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeRefreshTest {
    @Test fun remountUsesTheSameWindowButRecoveryRefreshesImmediately() = runBlocking {
        var now = 0L
        val refresh = HomeRefresh(this) { now }
        var calls = 0
        refresh.start(true) { calls++ }
        yield()
        now = 299_999
        refresh.start(true) { calls++ }
        yield()
        assertEquals(1, calls)
        now++
        refresh.start(true) { calls++ }
        yield()
        refresh.start(false) { calls++ }
        yield()
        assertEquals(3, calls)
    }

    @Test fun switchingOwnerCancelsOldWorkWithoutClearingNewLoadingState() = runBlocking {
        val refresh = HomeRefresh(this) { 0L }
        var cancelled = false
        refresh.start(true) {
            try { awaitCancellation() } finally { cancelled = true }
        }
        yield()
        refresh.start(false) { error("parallel refresh") }
        refresh.invalidate()
        val done = CompletableDeferred<Unit>()
        refresh.start(true) { done.await() }
        yield()
        assertTrue(cancelled)
        assertTrue(refresh.isLoading.value)
        done.complete(Unit)
        yield()
        assertFalse(refresh.isLoading.value)
    }
}
