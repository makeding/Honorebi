package com.beeregg2001.komorebi.viewmodel

import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.interceptor.BackendApiException

/** Request identity fences feedback as well as data when a recording is changed. */
data class ProgramDetailRequest(val programId: Int? = null, val loading: Boolean = false, val error: String? = null)

fun programDetailFailureMessage(context: android.content.Context, error: Throwable): String = when (error) {
    is kotlinx.coroutines.TimeoutCancellationException, is java.net.SocketTimeoutException ->
        context.getString(R.string.video_detail_timeout)
    is BackendApiException ->
        context.getString(R.string.video_detail_backend_error, error.safeCode, error.status)
    is retrofit2.HttpException -> context.getString(R.string.video_detail_http_error, error.code())
    is java.io.IOException -> context.getString(R.string.video_detail_network_error)
    else -> context.getString(R.string.video_detail_read_error)
}
