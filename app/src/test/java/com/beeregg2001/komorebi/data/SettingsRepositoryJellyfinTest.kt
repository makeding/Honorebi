package com.beeregg2001.komorebi.data

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class SettingsRepositoryJellyfinTest {

    @Test
    fun normalizeJellyfinUrlHandlesSchemesPortsAndInvalidInputs() {
        assertEquals("https://jf.example.com", ConnectionSourcePolicy.normalizeJellyfinUrl("https://jf.example.com/"))
        assertEquals("http://192.168.1.10:8096", ConnectionSourcePolicy.normalizeJellyfinUrl("192.168.1.10:8096/"))
        assertEquals("http://localhost:8096", ConnectionSourcePolicy.normalizeJellyfinUrl("localhost:8096"))
        assertEquals("https://media.example.com", ConnectionSourcePolicy.normalizeJellyfinUrl("media.example.com"))
        assertEquals("", ConnectionSourcePolicy.normalizeJellyfinUrl("   "))
        assertEquals("", ConnectionSourcePolicy.normalizeJellyfinUrl("https://bad host.example.com"))
        assertEquals("jf.example.com:8443", ConnectionSourcePolicy.jellyfinHostLabel("https://jf.example.com:8443/"))
        assertEquals("jf.example.com", ConnectionSourcePolicy.jellyfinHostLabel("https://jf.example.com/"))
    }

    @Test
    fun saveAndClearJellyfinCredentialsCoexistWithBackendTypeAndPersistDeviceId() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repo = SettingsRepository(context)
        repo.saveString(SettingsRepository.KONOMI_IP, "https://tv.example.test")
        repo.saveString(SettingsRepository.BACKEND_TYPE, "KONOMITV")

        val generatedDeviceId = repo.getOrCreateJellyfinDeviceId()
        assertTrue(generatedDeviceId.isNotBlank())
        assertEquals(generatedDeviceId, repo.getOrCreateJellyfinDeviceId())

        val saved = repo.saveJellyfinCredentials(
            url = "https://jf.example.test/",
            username = "alice",
            userId = "user-123",
            accessToken = "token-abc",
        )
        assertTrue(saved.isConfigured)
        assertEquals("https://jf.example.test", saved.url)
        assertEquals("alice", saved.username)
        assertEquals("user-123", saved.userId)
        assertEquals("token-abc", saved.accessToken)
        assertEquals(generatedDeviceId, saved.deviceId)
        assertEquals("KONOMITV", repo.backendType.first())

        repo.clearJellyfinCredentials()
        val cleared = repo.jellyfinSettings.first()
        assertFalse(cleared.enabled)
        assertFalse(cleared.isConfigured)
        assertEquals("", cleared.url)
        assertEquals("", cleared.username)
        assertEquals("", cleared.userId)
        assertEquals("", cleared.accessToken)
        assertEquals(generatedDeviceId, cleared.deviceId)
        assertEquals("KONOMITV", repo.backendType.first())
    }

    @Test
    fun saveConnectionSettingsSupportsJellyfinOnlyPreservesTokenAndClearsOnDisable() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repo = SettingsRepository(context)
        val initial = repo.connectionSettings()

        val saved = repo.saveConnectionSettings(
            initial.copy(
                jellyfin = ConnectionJellyfinSettings(
                    enabled = true,
                    url = "192.168.1.10:8096/",
                    username = "alice",
                    password = "ignored-plaintext-password",
                    apiToken = "secret-token",
                ),
            ),
            jellyfinUserId = "uid-1",
        )
        assertTrue(saved.jellyfin.enabled)
        assertEquals("http://192.168.1.10:8096", saved.jellyfin.url)
        assertEquals("alice", saved.jellyfin.username)
        assertTrue(saved.jellyfin.tokenConfigured)
        assertEquals(null, saved.jellyfin.apiToken)
        assertEquals(null, saved.jellyfin.password)
        assertEquals("secret-token", repo.jellyfinAccessToken.first())
        assertEquals("uid-1", repo.jellyfinUserId.first())

        val updated = repo.saveConnectionSettings(
            saved.copy(
                jellyfin = saved.jellyfin.copy(username = "alice2", apiToken = null),
            ),
        )
        assertTrue(updated.jellyfin.tokenConfigured)
        assertEquals("secret-token", repo.jellyfinAccessToken.first())
        assertEquals("uid-1", repo.jellyfinUserId.first())

        val cleared = repo.saveConnectionSettings(
            updated.copy(
                mainSystem = "TIF",
                jellyfin = ConnectionJellyfinSettings(enabled = false, url = ""),
            ),
        )
        assertFalse(cleared.jellyfin.enabled)
        assertFalse(cleared.jellyfin.tokenConfigured)
        assertEquals("", repo.jellyfinAccessToken.first())
        assertEquals("", repo.jellyfinUserId.first())
    }

    @Test
    fun saveJellyfinUrlNormalizesAndClearsCredentialsOnlyWhenUrlChanges() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val repo = SettingsRepository(context)
        repo.saveJellyfinCredentials(
            url = "https://jf1.example.test",
            username = "alice",
            userId = "u1",
            accessToken = "tok1",
        )

        val same = repo.saveJellyfinUrl("https://jf1.example.test/")
        assertTrue(same.isConfigured)
        assertEquals("https://jf1.example.test", same.url)
        assertEquals("tok1", same.accessToken)

        val changed = repo.saveJellyfinUrl("192.168.1.10:8096/")
        assertFalse(changed.enabled)
        assertFalse(changed.isConfigured)
        assertEquals("http://192.168.1.10:8096", changed.url)
        assertEquals("", changed.accessToken)
        assertEquals("", changed.userId)
        assertEquals("", changed.username)

        repo.saveJellyfinCredentials(
            url = "http://192.168.1.10:8096",
            username = "bob",
            userId = "u2",
            accessToken = "tok2",
        )
        repo.clearJellyfinCredentials(keepUrl = true)
        val loggedOut = repo.jellyfinSettings.first()
        assertFalse(loggedOut.enabled)
        assertEquals("http://192.168.1.10:8096", loggedOut.url)
        assertEquals("", loggedOut.accessToken)
        assertEquals("", loggedOut.username)
    }
}
