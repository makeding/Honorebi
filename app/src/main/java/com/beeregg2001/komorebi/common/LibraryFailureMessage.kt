package com.beeregg2001.komorebi.common

import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.interceptor.BackendApiException
import java.io.IOException
import java.net.SocketTimeoutException

fun libraryFailureMessage(context: android.content.Context, error: Throwable): String = when (error) {
    is SocketTimeoutException, is kotlinx.coroutines.TimeoutCancellationException ->
        context.getString(R.string.video_error_timeout)
    is BackendApiException -> "${error.reason}（${error.safeCode} / HTTP ${error.status}）"
    is retrofit2.HttpException -> context.getString(R.string.video_error_http, error.code())
    is jcifs.smb.SmbAuthException -> context.getString(R.string.video_error_smb_auth)
    is jcifs.smb.SmbException -> context.getString(R.string.video_error_smb, error.ntStatus.toUInt().toString(16).uppercase())
    is java.io.FileNotFoundException -> context.getString(R.string.video_error_not_found)
    is IOException -> context.getString(R.string.video_error_network)
    else -> context.getString(R.string.video_error_read)
}
