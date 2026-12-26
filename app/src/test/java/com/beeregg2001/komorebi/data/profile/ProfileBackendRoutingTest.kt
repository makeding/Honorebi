package com.beeregg2001.komorebi.data.profile

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.ConnectionHeader
import com.beeregg2001.komorebi.data.ConnectionHeaderProfile
import com.beeregg2001.komorebi.data.ConnectionHeaderProfiles
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.network.HeaderProfileBackends
import com.beeregg2001.komorebi.data.network.HeaderProfileSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ProfileBackendRoutingTest {

    @Before
    @After
    fun resetStores() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(context)
        val sessionStore = HonomiSessionStore(context)
        val repo = ProfileRepository(context, settings, sessionStore, ProfileAvatarManager(context, OkHttpClient()))
        repo.resetForTesting()
    }

    @Test
    fun customBackendServersNeverLeakSharedCfAccessHeadersWhileStatelessBackendsStayShared() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(context)
        val sessionStore = HonomiSessionStore(context)
        val profileRepo = ProfileRepository(
            context,
            settings,
            sessionStore,
            ProfileAvatarManager(context, OkHttpClient()),
        )

        settings.saveString(SettingsRepository.KONOMI_IP, "https://shared-tv.example")
        settings.saveString(SettingsRepository.KONOMI_PORT, "7000")
        settings.saveString(SettingsRepository.EDCB_IP, "192.168.1.20")
        settings.saveString(SettingsRepository.EDCB_HTTP_PORT, "5510")
        settings.saveString(SettingsRepository.MIRAKURUN_IP, "192.168.1.21")
        settings.saveString(SettingsRepository.MIRAKURUN_PORT, "40772")
        settings.saveString(SettingsRepository.EPGSTATION_IP, "192.168.1.22")
        settings.saveString(SettingsRepository.EPGSTATION_PORT, "8888")

        val baseConnection = settings.connectionSettings()
        settings.saveConnectionSettings(
            baseConnection.copy(
                headerProfiles = ConnectionHeaderProfiles(
                    profiles = listOf(
                        ConnectionHeaderProfile(
                            id = "cf-shared",
                            name = "Shared CF",
                            headers = listOf(
                                ConnectionHeader("CF-Access-Client-Id", "shared-id"),
                                ConnectionHeader("CF-Access-Client-Secret", "shared-secret"),
                            ),
                        ),
                        ConnectionHeaderProfile(
                            id = "cf-custom",
                            name = "Custom CF",
                            headers = listOf(
                                ConnectionHeader("X-Custom-Auth", "custom-secret"),
                            ),
                        ),
                    ),
                    assignments = mapOf(
                        HeaderProfileBackends.KONOMITV to "cf-shared",
                        HeaderProfileBackends.JELLYFIN to "cf-shared",
                        HeaderProfileBackends.EDCB to "cf-shared",
                        HeaderProfileBackends.MIRAKURUN to "cf-shared",
                        HeaderProfileBackends.EPGSTATION to "cf-shared",
                    ),
                ),
                jellyfin = baseConnection.jellyfin.copy(
                    enabled = false,
                    url = "https://shared-jf.example",
                ),
            ),
        )

        profileRepo.ensureInitialized()
        val ownerCfg = settings.cloudflareAccessConfiguration.value
        assertEquals(
            mapOf("CF-Access-Client-Id" to "shared-id", "CF-Access-Client-Secret" to "shared-secret"),
            ownerCfg.headerProfiles?.headersFor(HeaderProfileBackends.KONOMITV, "https://shared-tv.example:7000/api/channels"),
        )
        assertEquals(
            mapOf("CF-Access-Client-Id" to "shared-id", "CF-Access-Client-Secret" to "shared-secret"),
            ownerCfg.headerProfiles?.headersFor(HeaderProfileBackends.JELLYFIN, "https://shared-jf.example/Items"),
        )

        // Create child profile using custom KonomiTV & custom Jellyfin with NO customHeaderProfileId
        val child = profileRepo.createProfile("Guest")
        profileRepo.updateHonomiBackendConfig(
            profileId = child.id,
            useSharedServer = false,
            customIp = "https://third-party-tv.example",
            customPort = "8443",
            customHeaderProfileId = null,
        )
        profileRepo.updateJellyfinBackendConfig(
            profileId = child.id,
            useSharedServer = false,
            customUrl = "https://third-party-jf.example",
            customHeaderProfileId = null,
        )

        val switchToChild = profileRepo.activateProfile(child.id)
        assertTrue(switchToChild.konomiEndpointChanged)
        assertTrue(switchToChild.jellyfinEndpointChanged)

        val childCfg = settings.cloudflareAccessConfiguration.value
        assertEquals("https://third-party-tv.example:8443", childCfg.backendBaseUrl)
        assertEquals(
            emptyMap<String, String>(),
            childCfg.headerProfiles?.headersFor(HeaderProfileBackends.KONOMITV, "https://third-party-tv.example:8443/api/channels"),
        )
        assertEquals(emptyMap<String, String>(), childCfg.headersFor("https://third-party-tv.example:8443/api/channels"))
        assertEquals(
            emptyMap<String, String>(),
            childCfg.headerProfiles?.headersFor(HeaderProfileBackends.JELLYFIN, "https://third-party-jf.example/Items"),
        )
        assertEquals(emptyMap<String, String>(), childCfg.headersFor("https://third-party-jf.example/Items"))

        // Stateless backends MUST continue using shared header profile assignments
        assertEquals(
            mapOf("CF-Access-Client-Id" to "shared-id", "CF-Access-Client-Secret" to "shared-secret"),
            childCfg.headerProfiles?.headersFor(HeaderProfileBackends.EDCB, "http://192.168.1.20:5510/api/EnumEvent"),
        )
        assertEquals(
            mapOf("CF-Access-Client-Id" to "shared-id", "CF-Access-Client-Secret" to "shared-secret"),
            childCfg.headerProfiles?.headersFor(HeaderProfileBackends.MIRAKURUN, "http://192.168.1.21:40772/api/channels"),
        )
        assertEquals(
            mapOf("CF-Access-Client-Id" to "shared-id", "CF-Access-Client-Secret" to "shared-secret"),
            childCfg.headerProfiles?.headersFor(HeaderProfileBackends.EPGSTATION, "http://192.168.1.22:8888/api/channels"),
        )

        // Assigning an explicit customHeaderProfileId sends ONLY that custom profile's headers
        profileRepo.updateHonomiBackendConfig(
            profileId = child.id,
            useSharedServer = false,
            customIp = "https://third-party-tv.example",
            customPort = "8443",
            customHeaderProfileId = "cf-custom",
        )
        profileRepo.updateJellyfinBackendConfig(
            profileId = child.id,
            useSharedServer = false,
            customUrl = "https://third-party-jf.example",
            customHeaderProfileId = "cf-custom",
        )
        val explicitCfg = settings.cloudflareAccessConfiguration.value
        assertEquals(
            mapOf("X-Custom-Auth" to "custom-secret"),
            explicitCfg.headerProfiles?.headersFor(HeaderProfileBackends.KONOMITV, "https://third-party-tv.example:8443/api/channels"),
        )
        assertEquals(
            mapOf("X-Custom-Auth" to "custom-secret"),
            explicitCfg.headerProfiles?.headersFor(HeaderProfileBackends.JELLYFIN, "https://third-party-jf.example/Items"),
        )

        // Switching back to owner uses shared server & shared CF Access headers again
        val switchBack = profileRepo.activateProfile(DEFAULT_OWNER_PROFILE_ID)
        assertTrue(switchBack.konomiEndpointChanged)
        assertEquals("https://shared-tv.example:7000", settings.cloudflareAccessConfiguration.value.backendBaseUrl)
        assertEquals(
            mapOf("CF-Access-Client-Id" to "shared-id", "CF-Access-Client-Secret" to "shared-secret"),
            settings.cloudflareAccessConfiguration.value.headersFor("https://shared-tv.example:7000/api/channels"),
        )
    }

    @Test
    fun sameServerSwitchClearsZeroEndpointFlagsAndProjectUiPreferencesAndClearsSessionOnEndpointChange() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(context)
        val sessionStore = HonomiSessionStore(context)
        val profileRepo = ProfileRepository(
            context,
            settings,
            sessionStore,
            ProfileAvatarManager(context, OkHttpClient()),
        )
        settings.saveString(SettingsRepository.KONOMI_IP, "https://shared-tv.example")
        settings.saveString(SettingsRepository.KONOMI_PORT, "7000")
        settings.saveString(SettingsRepository.APP_THEME, "SPRING")
        profileRepo.ensureInitialized()

        val sibling = profileRepo.createProfile("Sibling")
        val sameServerSwitch = profileRepo.activateProfile(sibling.id)
        assertFalse(sameServerSwitch.konomiEndpointChanged)
        assertEquals("MONOTONE", settings.appTheme.first())

        settings.saveString(SettingsRepository.APP_THEME, "WINTER")
        profileRepo.activateProfile(DEFAULT_OWNER_PROFILE_ID)
        assertEquals("SPRING", settings.appTheme.first())

        profileRepo.activateProfile(sibling.id)
        assertEquals("WINTER", settings.appTheme.first())

        // Changing a profile's KonomiTV endpoint clears its stale session
        val siblingSession = HonomiSession("https://shared-tv.example:7000", "sib-tok", 9, "Sibling")
        sessionStore.save(siblingSession)
        val (_, endpointChanged) = profileRepo.updateHonomiBackendConfig(
            profileId = sibling.id,
            useSharedServer = false,
            customIp = "https://other-tv.example",
            customPort = "7000",
        )
        assertTrue(endpointChanged)
        assertNull(sessionStore.current())
        assertNull(profileRepo.activeProfile.value.honomiAccount.session)
    }

    @Test
    fun avatarManagerUsesProfileCredentialsAndRespectsCustomServerHeaderIsolation() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val server = MockWebServer()
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val pngStub = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "image/png")
                    .setBody(Buffer().write(pngStub)),
            )

            val manager = ProfileAvatarManager(context, OkHttpClient())
            val profile = UserProfile(
                id = "avatar-test",
                name = "AvatarUser",
                avatar = ProfileAvatarConfig(source = ProfileAvatarSource.AUTO),
                honomiAccount = ProfileHonomiAccount(
                    useSharedServer = false,
                    customIp = baseUrl,
                    customPort = server.port.toString(),
                    customHeaderProfileId = null,
                    session = HonomiSession(baseUrl, "profile-jwt-token", 3, "AvatarUser"),
                ),
            )
            val headerSettings = HeaderProfileSettings(
                profiles = listOf(
                    ConnectionHeaderProfile(
                        id = "shared-cf",
                        name = "Shared",
                        headers = listOf(ConnectionHeader("CF-Access-Client-Secret", "do-not-leak")),
                    ).let {
                        com.beeregg2001.komorebi.data.network.HeaderProfile(
                            id = it.id,
                            name = it.name,
                            headers = listOf(com.beeregg2001.komorebi.data.network.HeaderOverride("CF-Access-Client-Secret", "do-not-leak")),
                        )
                    },
                ),
                assignments = mapOf(HeaderProfileBackends.KONOMITV to "shared-cf"),
            )

            val result = manager.syncRemoteAvatar(
                profile = profile,
                sharedKonomiIp = "https://shared.example",
                sharedKonomiPort = "7000",
                sharedJellyfinUrl = "",
                headerProfiles = headerSettings,
            )

            assertTrue(result.updated)
            assertEquals("HONOMI", result.resolvedSource)
            assertTrue(manager.hasCachedAvatar(profile.id))

            val recorded = server.takeRequest()
            assertEquals("/api/users/me/icon", recorded.path)
            assertEquals("Bearer profile-jwt-token", recorded.getHeader("Authorization"))
            assertNull(recorded.getHeader("CF-Access-Client-Secret"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun avatarManagerFallsBackToJellyfinWithProfileCredentialsAndNoSharedHeaders() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val server = MockWebServer()
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val pngStub = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "image/png")
                    .setBody(Buffer().write(pngStub)),
            )

            val manager = ProfileAvatarManager(context, OkHttpClient())
            val profile = UserProfile(
                id = "avatar-jf-test",
                name = "JfUser",
                avatar = ProfileAvatarConfig(source = ProfileAvatarSource.AUTO),
                honomiAccount = ProfileHonomiAccount(session = null),
                jellyfinAccount = ProfileJellyfinAccount(
                    useSharedServer = false,
                    customUrl = baseUrl,
                    customHeaderProfileId = null,
                    enabled = true,
                    username = "jf-alice",
                    userId = "jf-uid-9",
                    accessToken = "jf-token-xyz",
                    deviceId = "jf-dev-9",
                ),
            )
            val headerSettings = HeaderProfileSettings(
                profiles = listOf(
                    com.beeregg2001.komorebi.data.network.HeaderProfile(
                        id = "shared-cf",
                        name = "Shared",
                        headers = listOf(
                            com.beeregg2001.komorebi.data.network.HeaderOverride(
                                "CF-Access-Client-Secret",
                                "do-not-leak",
                            ),
                        ),
                    ),
                ),
                assignments = mapOf(HeaderProfileBackends.JELLYFIN to "shared-cf"),
            )

            val result = manager.syncRemoteAvatar(
                profile = profile,
                sharedKonomiIp = "",
                sharedKonomiPort = "7000",
                sharedJellyfinUrl = "https://shared-jf.example",
                headerProfiles = headerSettings,
            )

            assertTrue(result.updated)
            assertEquals("JELLYFIN", result.resolvedSource)
            assertTrue(manager.hasCachedAvatar(profile.id))

            val recorded = server.takeRequest()
            assertEquals("/Users/jf-uid-9/Images/Primary?maxWidth=256&quality=90", recorded.path)
            assertTrue(recorded.getHeader("Authorization").orEmpty().contains("Token=\"jf-token-xyz\""))
            assertNull(recorded.getHeader("CF-Access-Client-Secret"))
        } finally {
            server.shutdown()
        }
    }
}
