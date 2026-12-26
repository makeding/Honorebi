package com.beeregg2001.komorebi.data.api.jellyfin

import android.os.Build
import android.content.Context
import android.provider.Settings
import com.beeregg2001.komorebi.BuildConfig
import com.beeregg2001.komorebi.data.JellyfinSettingsSnapshot

/**
 * Direct Jellyfin server connection configuration.
 */
data class JellyfinServerConfig(
    val url: String = "",
    val userId: String = "",
    val accessToken: String = "",
    val deviceId: String = "",
    val enabled: Boolean = false,
) {
    val normalizedUrl: String
        get() = url.trim().trimEnd('/')

    val hasCredentials: Boolean
        get() = normalizedUrl.isNotBlank() && userId.isNotBlank() && accessToken.isNotBlank()

    val isReady: Boolean
        get() = enabled && hasCredentials
}

fun JellyfinSettingsSnapshot.toServerConfig(): JellyfinServerConfig = JellyfinServerConfig(
    url = url,
    userId = userId,
    accessToken = accessToken,
    deviceId = deviceId,
    enabled = enabled,
)

val JellyfinSettingsSnapshot.isReady: Boolean
    get() = toServerConfig().isReady

/**
 * Builds standard Jellyfin MediaBrowser Authorization headers without leaking credentials into URL queries.
 */
object JellyfinAuthHeader {
    const val HEADER_NAME = "Authorization"
    const val DEFAULT_CLIENT = "Honorebi"
    const val DEFAULT_DEVICE = "Android TV"
    const val DEFAULT_DEVICE_ID = "honorebi-android"
    private lateinit var applicationContext: Context

    fun initialize(context: Context) {
        applicationContext = context.applicationContext
    }

    fun build(
        deviceId: String,
        token: String? = null,
        client: String = DEFAULT_CLIENT,
        device: String = defaultDeviceName(),
        version: String = defaultAppVersion(),
    ): String {
        val safeClient = sanitize(client).ifBlank { DEFAULT_CLIENT }
        val safeDevice = sanitize(device).ifBlank { DEFAULT_DEVICE }
        val safeDeviceId = sanitize(deviceId).ifBlank { DEFAULT_DEVICE_ID }
        val safeVersion = sanitize(version).ifBlank { "1.0.0" }
        val safeToken = token?.let(::sanitize)?.takeIf { it.isNotBlank() }

        return buildString {
            append("MediaBrowser ")
            append("Client=\"").append(safeClient).append("\", ")
            append("Device=\"").append(safeDevice).append("\", ")
            append("DeviceId=\"").append(safeDeviceId).append("\", ")
            append("Version=\"").append(safeVersion).append("\"")
            if (safeToken != null) {
                append(", Token=\"").append(safeToken).append("\"")
            }
        }
    }

    fun build(config: JellyfinServerConfig): String =
        build(deviceId = config.deviceId, token = config.accessToken)

    private fun sanitize(value: String): String =
        value.replace("\"", "").replace("\r", "").replace("\n", "").trim()

    private fun defaultDeviceName(): String =
        (if (::applicationContext.isInitialized) Settings.Global.getString(applicationContext.contentResolver, Settings.Global.DEVICE_NAME) else null)
            ?.takeIf { it.isNotBlank() } ?: Build.MODEL?.takeIf { it.isNotBlank() } ?: DEFAULT_DEVICE

    private fun defaultAppVersion(): String =
        runCatching { BuildConfig.VERSION_NAME }.getOrNull()?.takeIf { it.isNotBlank() } ?: "1.0.0"
}
