package com.beeregg2001.komorebi.ui.video.player

import android.os.SystemClock
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRecoveryDecision
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRecoveryGate
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedNetworkRetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Coordinates recorded playback network recovery retries, stream session renewal
 * offline re-parking, and one-shot first-READY fence reporting outside Compose.
 */
internal class RecordedPlaybackRecoveryCoordinator(
    val networkRecoveryGate: RecordedNetworkRecoveryGate,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
) {
    var hasReportedProgramReady: Boolean = false
        private set

    fun shouldParkOnFailure(
        retry: RecordedNetworkRetry = RecordedNetworkRetry.RenewStreamSession,
        isNetworkAvailable: Boolean,
        onWaitingChanged: (Boolean) -> Unit,
    ): Boolean {
        val waitForNetwork = networkRecoveryGate.onFailure(
            retry = retry,
            networkAvailable = isNetworkAvailable,
        ) == RecordedNetworkRecoveryDecision.WaitForNetwork
        if (waitForNetwork) {
            onWaitingChanged(true)
        }
        return waitForNetwork
    }

    suspend fun tryRenewOrPark(
        isNetworkAvailable: Boolean,
        onWaitingChanged: (Boolean) -> Unit,
        onRenewSession: suspend () -> Boolean,
    ): Boolean {
        if (
            shouldParkOnFailure(
                retry = RecordedNetworkRetry.RenewStreamSession,
                isNetworkAvailable = isNetworkAvailable,
                onWaitingChanged = onWaitingChanged,
            )
        ) {
            return true
        }
        return onRenewSession()
    }

    suspend fun handleNetworkChanged(
        isNetworkAvailable: Boolean,
        isFenceAccepted: () -> Boolean,
        isNetworkCurrentlyAvailable: () -> Boolean,
        onRetryInitialUrl: () -> Unit,
        onRepreparePlayer: suspend () -> Unit,
        onRenewSession: suspend () -> Boolean,
        onWaitingChanged: (Boolean) -> Unit,
        onTerminalSessionRenewalFailure: () -> Unit,
    ) {
        when (val decision = networkRecoveryGate.onNetworkChanged(isNetworkAvailable)) {
            is RecordedNetworkRecoveryDecision.Retry -> when (decision.operation) {
                RecordedNetworkRetry.ResolveInitialUrl -> onRetryInitialUrl()
                RecordedNetworkRetry.RepreparePlayer -> {
                    delayFn(REPREPARE_RETRY_DELAY_MS)
                    if (!isFenceAccepted()) return
                    onRepreparePlayer()
                    onWaitingChanged(false)
                }
                RecordedNetworkRetry.RenewStreamSession -> {
                    // The old playlist may have expired while offline. Mint a
                    // fresh session instead of preparing the stale URL.
                    delayFn(RENEW_SESSION_RETRY_DELAY_MS)
                    if (!isFenceAccepted()) return
                    var renewed = onRenewSession()
                    if (!renewed && isFenceAccepted() && isNetworkCurrentlyAvailable()) {
                        delayFn(RENEW_SESSION_SECOND_RETRY_DELAY_MS)
                        if (!isFenceAccepted()) return
                        renewed = onRenewSession()
                    }
                    if (!renewed) {
                        if (!isNetworkCurrentlyAvailable()) {
                            networkRecoveryGate.onFailure(
                                RecordedNetworkRetry.RenewStreamSession,
                                networkAvailable = false,
                            )
                        } else {
                            onWaitingChanged(false)
                            if (isFenceAccepted()) {
                                onTerminalSessionRenewalFailure()
                            }
                        }
                    } else {
                        onWaitingChanged(false)
                    }
                }
            }
            else -> Unit
        }
    }

    /**
     * Reports the first READY transition for a valid playback token and active fence.
     * Returns true only when this call triggers the one-shot report.
     */
    fun reportReadyOnce(
        hasToken: Boolean,
        isFenceAccepted: Boolean,
        onFirstReady: () -> Unit,
    ): Boolean {
        if (hasReportedProgramReady || !hasToken || !isFenceAccepted) {
            return false
        }
        hasReportedProgramReady = true
        networkRecoveryGate.onReady()
        onFirstReady()
        return true
    }

    fun resetReady() {
        hasReportedProgramReady = false
    }

    companion object {
        const val REPREPARE_RETRY_DELAY_MS = 500L
        const val RENEW_SESSION_RETRY_DELAY_MS = 500L
        const val RENEW_SESSION_SECOND_RETRY_DELAY_MS = 1_000L
    }
}

/**
 * Debounces and serializes Raw MMTS seek commits on top of [RawMmtsSeekCoordinator],
 * allowing deterministic unit testing outside Compose.
 */
internal class RawMmtsSeekScheduler(
    val coordinator: RawMmtsSeekCoordinator = RawMmtsSeekCoordinator(),
    private val debounceMs: Long = RAW_MMTS_SEEK_DEBOUNCE_MS,
    private val minSettleMs: Long = RAW_MMTS_SEEK_MIN_SETTLE_MS,
    private val settleTimeoutMs: Long = RAW_MMTS_SEEK_SETTLE_TIMEOUT_MS,
    private val pollIntervalMs: Long = 50L,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
    private val elapsedRealtimeMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private var pendingCommitJob: Job? = null

    fun request(positionMs: Long) {
        coordinator.request(positionMs)
    }

    fun scheduleCommit(
        scope: CoroutineScope,
        onActiveTargetChanged: (Long?) -> Unit,
        onSeekTarget: (Long) -> Unit,
    ) {
        pendingCommitJob?.cancel()
        lateinit var launchedJob: Job
        launchedJob = scope.launch {
            try {
                delayFn(debounceMs)
                coordinator.beginNext()?.let { targetMs ->
                    onActiveTargetChanged(targetMs)
                    onSeekTarget(targetMs)
                }
            } finally {
                if (pendingCommitJob === launchedJob) {
                    pendingCommitJob = null
                }
            }
        }
        pendingCommitJob = launchedJob
    }

    suspend fun awaitSettle(
        activeTargetMs: Long,
        isActive: () -> Boolean,
        isPlaybackSettled: () -> Boolean,
        onTimeout: (Long) -> Unit,
        onScheduleNext: () -> Unit,
        onSettledNoMore: (Long) -> Unit,
    ) {
        val startedAt = elapsedRealtimeMs()
        delayFn(minSettleMs)
        while (isActive()) {
            if (isPlaybackSettled()) break
            if (elapsedRealtimeMs() - startedAt >= settleTimeoutMs) {
                onTimeout(activeTargetMs)
                break
            }
            delayFn(pollIntervalMs)
        }

        val hasQueuedTarget = coordinator.finish(activeTargetMs)
        if (hasQueuedTarget) {
            onScheduleNext()
        } else {
            onSettledNoMore(activeTargetMs)
        }
    }

    fun cancelAndReset() {
        pendingCommitJob?.cancel()
        pendingCommitJob = null
        coordinator.reset()
    }
}
