package com.beeregg2001.komorebi.data.api.interceptor

import com.beeregg2001.komorebi.data.api.LiveSessionBackendTarget
import com.beeregg2001.komorebi.data.api.HistorySyncBackendTarget
import com.beeregg2001.komorebi.data.api.OfflineBackendTarget
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends

/** Ordinary API calls follow settings; a live session keeps its creation origin. */
class BackendOriginInterceptor(private val configuration: () -> CloudflareAccessConfiguration) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val snapshot = configuration()
        val base = (request.tag(HistorySyncBackendTarget::class.java)?.baseUrl
            ?: request.tag(OfflineBackendTarget::class.java)?.baseUrl
            ?: request.tag(LiveSessionBackendTarget::class.java)?.baseUrl
            ?: snapshot.backendBaseUrl).toHttpUrlOrNull() ?: request.url
        val url = request.url.newBuilder().scheme(base.scheme).host(base.host).port(base.port).build()
        return chain.proceed(request.newBuilder().url(url)
            .tag(HeaderProfileBackend::class.java, HeaderProfileBackend(HeaderProfileBackends.KONOMITV))
            .tag(CloudflareAccessConfiguration::class.java, snapshot).build())
    }
}
