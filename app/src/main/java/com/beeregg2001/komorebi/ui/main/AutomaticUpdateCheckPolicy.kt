package com.beeregg2001.komorebi.ui.main

internal const val STARTUP_UPDATE_CHECK_DELAY_MS = 5_000L
internal const val WAKE_UPDATE_CHECK_DELAY_MS = WAKE_DISCONNECT_GRACE_MS + 1_000L
internal const val NETWORK_RECOVERY_UPDATE_CHECK_DELAY_MS = 2_000L
internal val AUTOMATIC_UPDATE_RETRY_DELAYS_MS = listOf(10_000L, 30_000L)

/**
 * Computes the settle delay before an automatic update check runs.
 *
 * - Cold start (`wakeGeneration == 0`) waits [STARTUP_UPDATE_CHECK_DELAY_MS] after the startup gate.
 * - Wake transitions wait past [WAKE_DISCONNECT_GRACE_MS] so NIC/Wi-Fi bring-up and grace-window
 *   disconnections settle before issuing a network request.
 * - Explicit network recovery (returning from offline or physical link/DNS restoration) uses
 *   [NETWORK_RECOVERY_UPDATE_CHECK_DELAY_MS] so DHCP/DNS finishes settling first.
 */
internal fun automaticUpdateInitialDelayMillis(
    wakeGeneration: Int,
    isNetworkRecovery: Boolean,
): Long = when {
    isNetworkRecovery -> NETWORK_RECOVERY_UPDATE_CHECK_DELAY_MS
    wakeGeneration > 0 -> WAKE_UPDATE_CHECK_DELAY_MS
    else -> STARTUP_UPDATE_CHECK_DELAY_MS
}

internal suspend fun runAutomaticUpdateCheckWithRetry(
    wakeGeneration: Int,
    isNetworkRecovery: Boolean,
    waitForStartupGate: suspend () -> Unit,
    delayMillis: suspend (Long) -> Unit,
    performCheck: suspend () -> Boolean,
    retryDelaysMs: List<Long> = AUTOMATIC_UPDATE_RETRY_DELAYS_MS,
): Boolean {
    if (wakeGeneration == 0) {
        waitForStartupGate()
    }
    delayMillis(automaticUpdateInitialDelayMillis(wakeGeneration, isNetworkRecovery))
    if (performCheck()) return true
    for (retryDelayMs in retryDelaysMs) {
        delayMillis(retryDelayMs)
        if (performCheck()) return true
    }
    return false
}
