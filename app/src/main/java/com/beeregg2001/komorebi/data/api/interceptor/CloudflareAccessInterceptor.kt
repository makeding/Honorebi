package com.beeregg2001.komorebi.data.api.interceptor

import com.beeregg2001.komorebi.data.SettingsRepository
import okhttp3.Interceptor
import okhttp3.Response
import javax.inject.Inject
import javax.inject.Singleton
import com.beeregg2001.komorebi.data.network.HeaderProfileBackend

private data class AppliedProfileHeaders(val names: Set<String>)

/** Adds Access headers only after the backend URL rewrite has selected a trusted origin. */
@Singleton
class CloudflareAccessInterceptor @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val snapshot = request.tag(CloudflareAccessConfiguration::class.java)
            ?: settingsRepository.awaitCloudflareAccessConfigurationBlocking()
        val backend = request.tag(HeaderProfileBackend::class.java)?.id
        val headers = if (backend != null && snapshot.headerProfiles != null)
            snapshot.headerProfiles.headersFor(backend, request.url.toString())
        else snapshot.headersFor(request.url.toString())
        val scoped = request.newBuilder().apply {
            tag(CloudflareAccessConfiguration::class.java, snapshot)
            request.tag(AppliedProfileHeaders::class.java)?.names?.forEach { removeHeader(it) }
            headers.forEach { (name, value) -> header(name, value) }
            tag(AppliedProfileHeaders::class.java, AppliedProfileHeaders(headers.keys))
        }.build()
        return chain.proceed(scoped)
    }
}
