package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRecoveryDecision
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRecoveryGate
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRetry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordedPlaybackRecoveryCoordinatorTest {

    @Test
    fun networkRecovery_resolveInitialUrl_retriesImmediatelyWithoutDelay() = runBlocking {
        val gate = RecordedNetworkRecoveryGate(initiallyAvailable = false)
        gate.onFailure(RecordedNetworkRetry.ResolveInitialUrl, networkAvailable = false)
        val delays = mutableListOf<Long>()
        val coordinator = RecordedPlaybackRecoveryCoordinator(gate, delayFn = { delays.add(it) })

        var initialUrlRetried = 0
        coordinator.handleNetworkChanged(
            isNetworkAvailable = true,
            isFenceAccepted = { true },
            isNetworkCurrentlyAvailable = { true },
            onRetryInitialUrl = { initialUrlRetried++ },
            onRepreparePlayer = { error("unexpected reprepare") },
            onRenewSession = { error("unexpected renew") },
            onWaitingChanged = { error("unexpected waiting change") },
            onTerminalSessionRenewalFailure = { error("unexpected terminal failure") },
        )

        assertEquals(1, initialUrlRetried)
        assertTrue(delays.isEmpty())
    }

    @Test
    fun networkRecovery_repreparePlayer_waitsThenPreparesAndClearsWaiting() = runBlocking {
        val gate = RecordedNetworkRecoveryGate(initiallyAvailable = false)
        gate.onFailure(RecordedNetworkRetry.RepreparePlayer, networkAvailable = false)
        val delays = mutableListOf<Long>()
        val events = mutableListOf<String>()
        val coordinator = RecordedPlaybackRecoveryCoordinator(gate, delayFn = { delays.add(it) })

        coordinator.handleNetworkChanged(
            isNetworkAvailable = true,
            isFenceAccepted = { true },
            isNetworkCurrentlyAvailable = { true },
            onRetryInitialUrl = { error("unexpected initial url retry") },
            onRepreparePlayer = { events.add("reprepare") },
            onRenewSession = { error("unexpected renew") },
            onWaitingChanged = { events.add("waiting:$it") },
            onTerminalSessionRenewalFailure = { error("unexpected terminal failure") },
        )

        assertEquals(listOf(500L), delays)
        assertEquals(listOf("reprepare", "waiting:false"), events)
    }

    @Test
    fun networkRecovery_repreparePlayer_abortsWhenFenceRejectedAfterDelay() = runBlocking {
        val gate = RecordedNetworkRecoveryGate(initiallyAvailable = false)
        gate.onFailure(RecordedNetworkRetry.RepreparePlayer, networkAvailable = false)
        var fenceAccepted = true
        var reprepared = false
        var waitingChanged = false
        val coordinator = RecordedPlaybackRecoveryCoordinator(
            gate,
            delayFn = { fenceAccepted = false },
        )

        coordinator.handleNetworkChanged(
            isNetworkAvailable = true,
            isFenceAccepted = { fenceAccepted },
            isNetworkCurrentlyAvailable = { true },
            onRetryInitialUrl = {},
            onRepreparePlayer = { reprepared = true },
            onRenewSession = { false },
            onWaitingChanged = { waitingChanged = true },
            onTerminalSessionRenewalFailure = {},
        )

        assertFalse(reprepared)
        assertFalse(waitingChanged)
    }

    @Test
    fun networkRecovery_renewSession_succeedsOnSecondAttemptWhileOnline() = runBlocking {
        val gate = RecordedNetworkRecoveryGate(initiallyAvailable = false)
        gate.onFailure(RecordedNetworkRetry.RenewStreamSession, networkAvailable = false)
        val delays = mutableListOf<Long>()
        val waitingUpdates = mutableListOf<Boolean>()
        var attempts = 0
        var terminalFailures = 0
        val coordinator = RecordedPlaybackRecoveryCoordinator(gate, delayFn = { delays.add(it) })

        coordinator.handleNetworkChanged(
            isNetworkAvailable = true,
            isFenceAccepted = { true },
            isNetworkCurrentlyAvailable = { true },
            onRetryInitialUrl = {},
            onRepreparePlayer = {},
            onRenewSession = {
                attempts++
                attempts == 2
            },
            onWaitingChanged = { waitingUpdates.add(it) },
            onTerminalSessionRenewalFailure = { terminalFailures++ },
        )

        assertEquals(2, attempts)
        assertEquals(listOf(500L, 1_000L), delays)
        assertEquals(listOf(false), waitingUpdates)
        assertEquals(0, terminalFailures)
    }

    @Test
    fun networkRecovery_renewSession_failsTwiceWhileOnline_reportsTerminalFailure() = runBlocking {
        val gate = RecordedNetworkRecoveryGate(initiallyAvailable = false)
        gate.onFailure(RecordedNetworkRetry.RenewStreamSession, networkAvailable = false)
        val delays = mutableListOf<Long>()
        val waitingUpdates = mutableListOf<Boolean>()
        var attempts = 0
        var terminalFailures = 0
        val coordinator = RecordedPlaybackRecoveryCoordinator(gate, delayFn = { delays.add(it) })

        coordinator.handleNetworkChanged(
            isNetworkAvailable = true,
            isFenceAccepted = { true },
            isNetworkCurrentlyAvailable = { true },
            onRetryInitialUrl = {},
            onRepreparePlayer = {},
            onRenewSession = {
                attempts++
                false
            },
            onWaitingChanged = { waitingUpdates.add(it) },
            onTerminalSessionRenewalFailure = { terminalFailures++ },
        )

        assertEquals(2, attempts)
        assertEquals(listOf(500L, 1_000L), delays)
        assertEquals(listOf(false), waitingUpdates)
        assertEquals(1, terminalFailures)
    }

    @Test
    fun networkRecovery_renewSession_failsWhileOffline_reparksWithoutTerminalFailure() = runBlocking {
        val gate = RecordedNetworkRecoveryGate(initiallyAvailable = false)
        gate.onFailure(RecordedNetworkRetry.RenewStreamSession, networkAvailable = false)
        var onlineNow = true
        var attempts = 0
        val waitingUpdates = mutableListOf<Boolean>()
        var terminalFailures = 0
        val coordinator = RecordedPlaybackRecoveryCoordinator(gate, delayFn = {})

        coordinator.handleNetworkChanged(
            isNetworkAvailable = true,
            isFenceAccepted = { true },
            isNetworkCurrentlyAvailable = { onlineNow },
            onRetryInitialUrl = {},
            onRepreparePlayer = {},
            onRenewSession = {
                attempts++
                onlineNow = false
                false
            },
            onWaitingChanged = { waitingUpdates.add(it) },
            onTerminalSessionRenewalFailure = { terminalFailures++ },
        )

        assertEquals(1, attempts)
        assertTrue(waitingUpdates.isEmpty())
        assertEquals(0, terminalFailures)
        // Re-parked gate must emit RenewStreamSession again on the next online edge.
        assertEquals(
            RecordedNetworkRecoveryDecision.Retry(RecordedNetworkRetry.RenewStreamSession),
            gate.onNetworkChanged(true),
        )
    }

    @Test
    fun networkRecovery_renewSession_fenceRejectionPreventsSecondRetryAndTerminalFailure() = runBlocking {
        val gate = RecordedNetworkRecoveryGate(initiallyAvailable = false)
        gate.onFailure(RecordedNetworkRetry.RenewStreamSession, networkAvailable = false)
        var fenceAccepted = true
        var attempts = 0
        var terminalFailures = 0
        val coordinator = RecordedPlaybackRecoveryCoordinator(gate, delayFn = {})

        coordinator.handleNetworkChanged(
            isNetworkAvailable = true,
            isFenceAccepted = { fenceAccepted },
            isNetworkCurrentlyAvailable = { true },
            onRetryInitialUrl = {},
            onRepreparePlayer = {},
            onRenewSession = {
                attempts++
                fenceAccepted = false
                false
            },
            onWaitingChanged = {},
            onTerminalSessionRenewalFailure = { terminalFailures++ },
        )

        assertEquals(1, attempts)
        assertEquals(0, terminalFailures)
    }

    @Test
    fun tryRenewOrPark_parksOfflineWithoutCallingRenew_andRenewsWhenOnline() = runBlocking {
        val offlineGate = RecordedNetworkRecoveryGate(initiallyAvailable = false)
        val offlineCoordinator = RecordedPlaybackRecoveryCoordinator(offlineGate, delayFn = {})
        val offlineWaiting = mutableListOf<Boolean>()
        var offlineRenewCalls = 0

        val offlineResult = offlineCoordinator.tryRenewOrPark(
            isNetworkAvailable = false,
            onWaitingChanged = { offlineWaiting.add(it) },
            onRenewSession = {
                offlineRenewCalls++
                true
            },
        )
        assertTrue(offlineResult)
        assertEquals(0, offlineRenewCalls)
        assertEquals(listOf(true), offlineWaiting)

        val onlineGate = RecordedNetworkRecoveryGate(initiallyAvailable = true)
        val onlineCoordinator = RecordedPlaybackRecoveryCoordinator(onlineGate, delayFn = {})
        val onlineWaiting = mutableListOf<Boolean>()
        var onlineRenewCalls = 0

        val onlineResult = onlineCoordinator.tryRenewOrPark(
            isNetworkAvailable = true,
            onWaitingChanged = { onlineWaiting.add(it) },
            onRenewSession = {
                onlineRenewCalls++
                false
            },
        )
        assertFalse(onlineResult)
        assertEquals(1, onlineRenewCalls)
        assertTrue(onlineWaiting.isEmpty())
    }

    @Test
    fun reportReadyOnce_isIdempotentAndRejectsNullTokenOrRejectedFence() {
        val gate = RecordedNetworkRecoveryGate(initiallyAvailable = false)
        gate.onFailure(RecordedNetworkRetry.RepreparePlayer, networkAvailable = false)
        val coordinator = RecordedPlaybackRecoveryCoordinator(gate, delayFn = {})
        var reportCount = 0

        assertFalse(coordinator.reportReadyOnce(hasToken = false, isFenceAccepted = true) { reportCount++ })
        assertFalse(coordinator.reportReadyOnce(hasToken = true, isFenceAccepted = false) { reportCount++ })
        assertFalse(coordinator.hasReportedProgramReady)
        assertEquals(0, reportCount)

        assertTrue(coordinator.reportReadyOnce(hasToken = true, isFenceAccepted = true) { reportCount++ })
        assertTrue(coordinator.hasReportedProgramReady)
        assertEquals(1, reportCount)

        assertFalse(coordinator.reportReadyOnce(hasToken = true, isFenceAccepted = true) { reportCount++ })
        assertEquals(1, reportCount)
        // onReady() cleared any pending retry in the gate.
        assertEquals(RecordedNetworkRecoveryDecision.None, gate.onNetworkChanged(true))
    }

    @Test
    fun rawMmtsSeekScheduler_debouncesRapidRequestsIntoSingleLatestCommit() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val delays = mutableListOf<Long>()
        val activeTargets = mutableListOf<Long?>()
        val seekTargets = mutableListOf<Long>()
        val scheduler = RawMmtsSeekScheduler(
            debounceMs = 300L,
            delayFn = {
                delays.add(it)
                gate.await()
            },
        )

        scheduler.request(10_000L)
        scheduler.scheduleCommit(
            scope = this,
            onActiveTargetChanged = { activeTargets.add(it) },
            onSeekTarget = { seekTargets.add(it) },
        )
        scheduler.request(42_000L)
        scheduler.scheduleCommit(
            scope = this,
            onActiveTargetChanged = { activeTargets.add(it) },
            onSeekTarget = { seekTargets.add(it) },
        )

        gate.complete(Unit)
        // Allow launched coroutine to run to completion.
        kotlinx.coroutines.yield()
        kotlinx.coroutines.yield()

        assertEquals(listOf(42_000L), activeTargets)
        assertEquals(listOf(42_000L), seekTargets)
    }

    @Test
    fun rawMmtsSeekScheduler_awaitSettleSchedulesQueuedTargetOrClearsWhenDone() = runBlocking {
        var clockMs = 0L
        var settledChecks = 0
        val delays = mutableListOf<Long>()
        val scheduler = RawMmtsSeekScheduler(
            minSettleMs = 150L,
            settleTimeoutMs = 1_000L,
            pollIntervalMs = 50L,
            delayFn = {
                delays.add(it)
                clockMs += it
            },
            elapsedRealtimeMs = { clockMs },
        )

        scheduler.request(15_000L)
        assertEquals(15_000L, scheduler.coordinator.beginNext())
        scheduler.request(30_000L)

        var scheduledNext = false
        var settledNoMoreTarget: Long? = null
        var timedOutTarget: Long? = null
        scheduler.awaitSettle(
            activeTargetMs = 15_000L,
            isActive = { true },
            isPlaybackSettled = {
                settledChecks++
                settledChecks >= 2
            },
            onTimeout = { timedOutTarget = it },
            onScheduleNext = { scheduledNext = true },
            onSettledNoMore = { settledNoMoreTarget = it },
        )

        assertTrue(scheduledNext)
        assertNull(settledNoMoreTarget)
        assertNull(timedOutTarget)
        assertEquals(listOf(150L, 50L), delays)

        // Now begin the queued target and let it time out without another queued seek.
        assertEquals(30_000L, scheduler.coordinator.beginNext())
        scheduledNext = false
        scheduler.awaitSettle(
            activeTargetMs = 30_000L,
            isActive = { true },
            isPlaybackSettled = { false },
            onTimeout = { timedOutTarget = it },
            onScheduleNext = { scheduledNext = true },
            onSettledNoMore = { settledNoMoreTarget = it },
        )

        assertFalse(scheduledNext)
        assertEquals(30_000L, timedOutTarget)
        assertEquals(30_000L, settledNoMoreTarget)
        assertNull(scheduler.coordinator.pendingPositionMs())
    }

    @Test
    fun rawMmtsSeekScheduler_cancelAndResetCancelsPendingDebounceAndClearsQueue() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var committed = false
        val scheduler = RawMmtsSeekScheduler(
            debounceMs = 300L,
            delayFn = { gate.await() },
        )

        scheduler.request(20_000L)
        scheduler.scheduleCommit(
            scope = this,
            onActiveTargetChanged = { committed = true },
            onSeekTarget = { committed = true },
        )
        kotlinx.coroutines.yield()
        scheduler.cancelAndReset()
        gate.complete(Unit)
        kotlinx.coroutines.yield()
        kotlinx.coroutines.yield()

        assertFalse(committed)
        assertNull(scheduler.coordinator.pendingPositionMs())
    }
}
