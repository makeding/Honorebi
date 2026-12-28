package com.beeregg2001.komorebi.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class SettingsRepositoryAccessSnapshotTest {
    @Test fun firstSynchronousReadReturnsPersistedProfile() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val writer = SettingsRepository(context)
        writer.saveString(SettingsRepository.KONOMI_IP, "https://tv.example.test")
        writer.saveString(SettingsRepository.KONOMI_PORT, "8443")
        val settings = writer.connectionSettings().copy(headerProfiles = ConnectionHeaderProfiles(
            profiles = listOf(ConnectionHeaderProfile("access", "Access", listOf(ConnectionHeader("X-Test", "secret")))),
            assignments = mapOf("KONOMITV" to "access"),
        ))
        writer.saveConnectionSettings(settings)
        val reader = SettingsRepository(context)
        assertEquals(mapOf("X-Test" to "secret"), reader.awaitCloudflareAccessConfiguration().headersFor("https://tv.example.test:8443/api/channels"))
        assertEquals("https://tv.example.test:8443", reader.cloudflareAccessConfiguration.value.backendBaseUrl)
        assertEquals("https://tv.example.test:8443", reader.awaitCloudflareAccessConfigurationBlocking().backendBaseUrl)
    }
}
