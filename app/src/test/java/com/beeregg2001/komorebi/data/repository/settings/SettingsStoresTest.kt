package com.beeregg2001.komorebi.data.repository.settings

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.HomeSectionVisibility
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.account.KomorebiAccount
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.model.BackendConfig
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.data.profile.ProfileHonomiAccount
import com.beeregg2001.komorebi.data.profile.ProfileJellyfinAccount
import com.beeregg2001.komorebi.data.profile.ProfileRegistry
import com.beeregg2001.komorebi.data.profile.ProfileUiPreferences
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.viewmodel.SmbServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class SettingsStoresTest {

    private lateinit var context: Application
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        repository = SettingsRepository(context)
        repository.clearForTesting()
    }

    @Test
    fun connectionStoreManagesSmbOwnershipUrlsAndJellyfinSessionExpiry() = runBlocking {
        val ownerShared = SmbServer(
            id = "smb-shared",
            name = "NAS",
            ip = "192.168.1.10",
            port = "445",
            user = "admin",
            password = "pw",
            isShared = true,
            ownerProfileId = "owner",
        )
        repository.saveSmbServer(ownerShared, isOwnerOrElevated = true)

        // Member cannot edit or delete shared SMB
        try {
            repository.saveSmbServer(ownerShared.copy(name = "Renamed"), isOwnerOrElevated = false)
            fail("Expected IllegalArgumentException when non-owner edits shared SMB")
        } catch (_: IllegalArgumentException) {
        }
        try {
            repository.deleteSmbServer("smb-shared", isOwnerOrElevated = false)
            fail("Expected IllegalArgumentException when non-owner deletes shared SMB")
        } catch (_: IllegalArgumentException) {
        }

        // Member private SMB is forced private, owned by the active profile, and removed on profile deletion
        val memberProfile = UserProfile(id = "member-1", name = "Member", isOwner = false)
        repository.applyProfileProjection(memberProfile, ProfileRegistry(activeProfileId = "member-1", profiles = listOf(memberProfile)))
        val memberPrivate = SmbServer(
            id = "smb-member",
            name = "Private",
            ip = "192.168.1.20",
            port = "445",
            user = "u",
            password = "p",
            isShared = null,
            ownerProfileId = "spoofed-other",
        )
        repository.saveSmbServer(memberPrivate, isOwnerOrElevated = false)
        val savedMember = repository.allSmbServers.first().first { it.id == "smb-member" }
        assertEquals(false, savedMember.isShared)
        assertEquals("member-1", savedMember.ownerProfileId)
        assertEquals(2, repository.allSmbServers.first().size)
        repository.deletePrivateSmbServersForProfile("member-1")
        assertEquals(listOf("smb-shared"), repository.allSmbServers.first().map { it.id })

        // URL and backend config helpers
        repository.saveString(SettingsRepository.EDCB_IP, "https://edcb.example.test/")
        repository.saveString(SettingsRepository.EDCB_PORT, "4510")
        repository.saveString(SettingsRepository.EDCB_HTTP_PORT, "5511")
        assertEquals("https://edcb.example.test:5511", repository.getEdcbFullUrl())
        assertEquals("https://edcb.example.test:4510", repository.getStreamSourceUrl(StreamSource.EDCB))
        assertEquals(
            BackendConfig.Edcb("https://edcb.example.test/", "4510"),
            repository.getBackendConfig(StreamSource.EDCB),
        )

        // Jellyfin session expiry only triggers when both origin and auth header match
        val saved = repository.saveJellyfinCredentials(
            url = "https://jf.example.test",
            username = "alice",
            userId = "u1",
            accessToken = "tok1",
            deviceId = "dev1",
        )
        val auth = JellyfinAuthHeader.build(saved.toServerConfig())
        repository.expireJellyfinSession(auth, "https://other.example.test:443")
        assertEquals("tok1", repository.jellyfinAccessToken.first())
        repository.expireJellyfinSession("wrong-auth", "https://jf.example.test:443")
        assertEquals("tok1", repository.jellyfinAccessToken.first())
        repository.expireJellyfinSession(auth, "https://jf.example.test:443")
        assertEquals("", repository.jellyfinAccessToken.first())
        assertTrue(repository.expiredSessions.first().first)
    }

    @Test
    fun profileProjectionStoreProjectsAndCapturesUiAndBackendPreferences() = runBlocking {
        val dedicated = UserProfile(
            id = "p-kid",
            name = "Kid",
            isOwner = false,
            honomiAccount = ProfileHonomiAccount(
                useSharedServer = false,
                customIp = "https://kid-tv.example.test",
                customPort = "7443",
            ),
            jellyfinAccount = ProfileJellyfinAccount(
                useSharedServer = false,
                customUrl = "https://kid-jf.example.test",
                enabled = true,
                username = "kid",
                userId = "u-kid",
                accessToken = "tok-kid",
                deviceId = "dev-kid",
            ),
            preferences = ProfileUiPreferences(
                appTheme = "SPRING_LIGHT",
                startupTab = "ビデオ",
                homeSectionVisibility = HomeSectionVisibility(showHistory = false),
                hideAppsTab = true,
            ),
        )
        val registry = ProfileRegistry(
            profiles = listOf(dedicated),
            activeProfileId = dedicated.id,
            sharedKonomiIp = "https://shared-tv.example.test",
            sharedKonomiPort = "7000",
            sharedJellyfinUrl = "https://shared-jf.example.test",
        )

        repository.applyProfileProjection(dedicated, registry)
        assertEquals("https://kid-tv.example.test", repository.konomiIp.first())
        assertEquals("7443", repository.konomiPort.first())
        assertEquals("https://kid-jf.example.test", repository.jellyfinUrl.first())
        assertEquals("tok-kid", repository.jellyfinAccessToken.first())
        assertEquals("p-kid", repository.activeProfileIdFlow.first())

        val captured = repository.captureCurrentProfileUiPreferences()
        assertEquals("SPRING_LIGHT", captured.appTheme)
        assertEquals("ビデオ", captured.startupTab)
        assertEquals(false, captured.homeSectionVisibility?.showHistory)
        assertEquals(true, captured.hideAppsTab)

        val seed = repository.readLegacyProfileMigrationSeed()
        assertEquals("https://kid-tv.example.test", seed.konomiIp)
        assertTrue(seed.hasConfiguredSettings)
    }

    @Test
    fun accountRecoveryStoreRestoresAndDiscardsSavedAccountState() = runBlocking {
        KomorebiAccount(context).update(create = true) {
            it.copy(
                settings = mapOf(
                    "backend_type" to "KONOMITV",
                    "konomi_ip" to "https://restored.example.test",
                    "konomi_port" to "7001",
                    "jellyfin_enabled" to "true",
                    "jellyfin_url" to "https://restored-jf.example.test",
                ),
            )
        }
        val summary = repository.readRecoverableAccountSummary()
        assertTrue(summary.connectionLabels.isNotEmpty())

        repository.restoreFromSystemAccount()
        assertEquals("https://restored.example.test", repository.konomiIp.first())
        assertEquals("7001", repository.konomiPort.first())
        assertTrue(repository.jellyfinEnabled.first())
        assertFalse(repository.isPendingAccountRecovery.first())

        repository.discardSystemAccountAndStartFresh()
        assertTrue(repository.readRecoverableAccountSummary().connectionLabels.isEmpty())
    }
}
