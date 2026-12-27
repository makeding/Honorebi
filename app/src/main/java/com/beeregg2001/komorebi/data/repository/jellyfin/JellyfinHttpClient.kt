package com.beeregg2001.komorebi.data.repository.jellyfin

import android.content.Context
import android.util.Log
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.LiveSessionBackendTarget
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinApiException
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal inline fun <T> runJellyfinRequest(block: () -> T): Result<T> =
    runCatching(block).onFailure { if (it is CancellationException) throw it }

internal class JellyfinHttpClient(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val gson: Gson,
) {
    fun defaultAuthErrorMessage(): String = context.getString(R.string.jellyfin_auth_failed)

    fun requireReadyConfig(config: JellyfinServerConfig): HttpUrl {
        if (!config.enabled) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_disabled))
        }
        val baseUrl = parseBaseUrl(config.normalizedUrl)
        if (config.userId.isBlank() || config.accessToken.isBlank()) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_missing_credentials))
        }
        return baseUrl
    }

    fun parseBaseUrl(rawUrl: String): HttpUrl {
        val trimmed = rawUrl.trim().trimEnd('/')
        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_server_url))
        if (parsed.scheme != "http" && parsed.scheme != "https") {
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_url_scheme))
        }
        return parsed
    }

    fun authorizedRequestBuilder(
        url: HttpUrl,
        baseUrl: HttpUrl,
        config: JellyfinServerConfig,
    ): Request.Builder {
        val origin = "${baseUrl.scheme}://${baseUrl.host}:${baseUrl.port}"
        return Request.Builder()
            .url(url)
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(LiveSessionBackendTarget::class.java, LiveSessionBackendTarget(origin))
            .header("Accept", "application/json")
            .header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(config))
    }

    fun unauthenticatedRequestBuilder(
        url: HttpUrl,
        baseUrl: HttpUrl,
        deviceId: String,
    ): Request.Builder {
        return Request.Builder()
            .url(url)
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.JELLYFIN))
            .tag(LiveSessionBackendTarget::class.java, LiveSessionBackendTarget(baseUrl.toString().trimEnd('/')))
            .header("Accept", "application/json")
            .header(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(deviceId = deviceId))
    }

    suspend fun <T> executeJson(
        request: Request,
        type: Class<T>,
        authErrorMessage: String = defaultAuthErrorMessage(),
    ): T {
        val body = executeRaw(request, authErrorMessage)
        return try {
            gson.fromJson(body, type)
                ?: throw JellyfinApiException(context.getString(R.string.jellyfin_empty_response))
        } catch (e: JellyfinApiException) {
            throw e
        } catch (e: Exception) {
            throw JellyfinApiException(context.getString(R.string.jellyfin_invalid_response), cause = e)
        }
    }

    suspend inline fun <reified T> executeJson(
        request: Request,
        authErrorMessage: String = defaultAuthErrorMessage(),
    ): T = executeJson(request, T::class.java, authErrorMessage)

    suspend fun executeRaw(
        request: Request,
        authErrorMessage: String = defaultAuthErrorMessage(),
    ): String = suspendCancellableCoroutine { continuation ->
        val call = okHttpClient.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!continuation.isActive) return
                continuation.resumeWithException(
                    JellyfinApiException(context.getString(R.string.jellyfin_connection_failed), cause = e),
                )
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { res ->
                    val rawBody = res.body?.string().orEmpty()
                    if (!res.isSuccessful) {
                        val detail = parseErrorDetail(rawBody)
                        runCatching {
                            Log.w(
                                "JellyfinClient",
                                "HTTP ${res.code} ${request.method} ${request.url.encodedPath} body=${rawBody.take(400)}",
                            )
                        }
                        val message = when (res.code) {
                            401 -> if (request.header(JellyfinAuthHeader.HEADER_NAME)?.contains("Token=\"") == true) {
                                context.getString(R.string.jellyfin_session_expired)
                            } else {
                                authErrorMessage
                            }
                            403 -> authErrorMessage
                            else -> detail?.let { "Jellyfin API HTTP ${res.code}: $it" }
                                ?: context.getString(R.string.jellyfin_http_error, res.code)
                        }
                        if (continuation.isActive) {
                            continuation.resumeWithException(
                                JellyfinApiException(message, statusCode = res.code),
                            )
                        }
                        return
                    }
                    if (continuation.isActive) {
                        continuation.resume(rawBody)
                    }
                }
            }
        })
    }

    fun parseErrorDetail(rawBody: String): String? {
        if (rawBody.isBlank()) return null
        val fromJson = runCatching {
            val obj = gson.fromJson(rawBody, JsonObject::class.java)
            listOf("Message", "message", "title", "error")
                .firstNotNullOfOrNull { key ->
                    obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() }
                }
        }.getOrNull()
        if (fromJson != null) return fromJson
        val trimmed = rawBody.trim()
        return if (trimmed.length <= 200 && !trimmed.startsWith("<")) trimmed else null
    }

    fun getItemImageUrl(
        config: JellyfinServerConfig,
        itemId: String,
        imageType: String = "Primary",
        maxWidth: Int = 480,
        maxHeight: Int = 720,
    ): String {
        val baseUrl = config.normalizedUrl.toHttpUrlOrNull() ?: return ""
        val cleanId = itemId.trim()
        if (cleanId.isBlank()) return ""
        val cleanType = imageType.trim().ifBlank { "Primary" }

        return baseUrl.newBuilder()
            .addPathSegments("Items/$cleanId/Images/$cleanType")
            .addQueryParameter("maxWidth", maxWidth.coerceAtLeast(1).toString())
            .addQueryParameter("maxHeight", maxHeight.coerceAtLeast(1).toString())
            .build()
            .toString()
    }

    fun getChannelLogoUrl(
        config: JellyfinServerConfig,
        upstreamId: String,
    ): String {
        val baseUrl = config.normalizedUrl.toHttpUrlOrNull() ?: return ""
        if (upstreamId.isBlank()) return ""

        return baseUrl.newBuilder()
            .addPathSegments("Items/$upstreamId/Images/Primary")
            .addQueryParameter("maxHeight", "256")
            .addQueryParameter("maxWidth", "256")
            .build()
            .toString()
    }

    companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
