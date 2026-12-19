package com.beeregg2001.komorebi.data.api.interceptor

import com.beeregg2001.komorebi.data.network.HeaderProfileConfiguration

/** Network configuration shared by API, image, WebSocket and streaming requests. */
data class CloudflareAccessConfiguration(
    val backendBaseUrl: String = "",
    val headerProfiles: HeaderProfileConfiguration? = null,
) {
    fun headersFor(url: String): Map<String, String> = headerProfiles?.headersFor(url).orEmpty()

    companion object {
        const val CLIENT_ID_HEADER = "CF-Access-Client-Id"
        const val CLIENT_SECRET_HEADER = "CF-Access-Client-Secret"

    }
}
