package com.beeregg2001.komorebi.media.session

import androidx.media3.datasource.HttpDataSource

internal fun Throwable.httpResponseCodeOrNull(): Int? {
    var cause: Throwable? = this
    while (cause != null) {
        if (cause is HttpDataSource.InvalidResponseCodeException) {
            return cause.responseCode
        }
        cause = cause.cause
    }
    return null
}

internal fun Throwable.hasHttpResponseCode(responseCode: Int): Boolean =
    httpResponseCodeOrNull() == responseCode

/** How a caller-owned, bounded recovery policy wants this player error handled. */
sealed interface PlayerErrorRecovery {
    /** The caller renewed/reported the error and no further player action is safe. */
    data object Handled : PlayerErrorRecovery
    /** Keep the existing delayed Media3 reprepare path. */
    data object Reprepare : PlayerErrorRecovery
    /** Use the legacy recovery behavior for ordinary (non-switching) playback. */
    data object UseDefault : PlayerErrorRecovery
}
