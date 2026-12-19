package com.beeregg2001.komorebi.data.api.interceptor

import com.beeregg2001.komorebi.data.network.HeaderProfileConfiguration
import com.beeregg2001.komorebi.data.network.HeaderProfileTarget
import com.beeregg2001.komorebi.data.network.legacyCloudflareProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareAccessPolicyTest {
    private val configuration = CloudflareAccessConfiguration(headerProfiles = HeaderProfileConfiguration(
        legacyCloudflareProfile("client-id", "client-secret"),
        listOf(HeaderProfileTarget("KONOMITV", "https://tv.example.test:443")),
    ))

    @Test fun `migrated token remains available across HTTPS ports on configured host`() {
        val headers = mapOf(
            CloudflareAccessConfiguration.CLIENT_ID_HEADER to "client-id",
            CloudflareAccessConfiguration.CLIENT_SECRET_HEADER to "client-secret",
        )
        assertEquals(headers, configuration.headersFor("https://tv.example.test/api/v1/channels"))
        assertEquals(headers, configuration.headersFor("https://tv.example.test:8443/api/v1/channels"))
        assertTrue(configuration.headersFor("http://tv.example.test/api").isEmpty())
        assertTrue(configuration.headersFor("https://other.example.test/api").isEmpty())
    }
}
