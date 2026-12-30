package com.beeregg2001.komorebi.data.api.interceptor

import com.beeregg2001.komorebi.data.api.OfflineBackendTarget
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

class OfflineBackendTargetTest {
    @Test fun downloadStaysOnItsOriginalServerAfterConfigurationChanges() {
        val original = MockWebServer()
        val replacement = MockWebServer()
        original.start()
        replacement.start()
        val client = OkHttpClient.Builder().addInterceptor(BackendOriginInterceptor {
            CloudflareAccessConfiguration(backendBaseUrl = replacement.url("/").toString())
        }).build()
        try {
            original.enqueue(MockResponse().setBody("ok"))
            val request = Request.Builder().url(original.url("/api/streams/video/42/720p/offline-stream"))
                .tag(OfflineBackendTarget::class.java, OfflineBackendTarget(original.url("/").toString(), "profile"))
                .build()
            client.newCall(request).execute().close()
            assertEquals("/api/streams/video/42/720p/offline-stream", original.takeRequest(2, TimeUnit.SECONDS)!!.path)
            assertEquals(0, replacement.requestCount)
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
            original.close()
            replacement.close()
        }
    }
}
