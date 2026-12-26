package com.beeregg2001.komorebi.data.profile

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.HomeSection
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.account.KomorebiAccount
import com.beeregg2001.komorebi.data.account.shouldPromptAccountRecovery
import com.beeregg2001.komorebi.data.account.summarizeRecoverableAccount
import com.beeregg2001.komorebi.data.auth.HonomiAuthRepository
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.util.SharedGson
import com.beeregg2001.komorebi.viewmodel.SmbServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ProfileRepositoryTest {

    @Before
    @After
    fun resetStores() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(context)
        val sessionStore = HonomiSessionStore(context)
        val repo = ProfileRepository(context, settings, sessionStore, ProfileAvatarManager(context, OkHttpClient()))
        repo.resetForTesting()
        sessionStore.clearHistoryOwner(DEFAULT_OWNER_PROFILE_ID)
    }

    private fun createDeps(): Triple<SettingsRepository, HonomiSessionStore, ProfileRepository> {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(context)
        val sessionStore = HonomiSessionStore(context)
        val avatarManager = ProfileAvatarManager(context, OkHttpClient())
        val repo = ProfileRepository(context, settings, sessionStore, avatarManager)
        return Triple(settings, sessionStore, repo)
    }

    @Test
    fun legacySingleUserDataMigratesLosslesslyIntoDefaultOwnerProfile() = runBlocking {
        val (settings, sessionStore, profileRepo) = createDeps()
        val legacySession = HonomiSession("https://tv.example.test:7000", "jwt-owner", 7, "taro")
        settings.saveString(SettingsRepository.KONOMI_IP, "https://tv.example.test")
        settings.saveString(SettingsRepository.KONOMI_PORT, "7000")
        settings.saveJellyfinCredentials(
            url = "https://jf.example.test",
            username = "taro-jf",
            userId = "jf-u1",
            accessToken = "jf-tok1",
            deviceId = "dev-owner",
        )
        settings.saveString(SettingsRepository.APP_THEME, "AUTUMN")
        settings.saveString(SettingsRepository.STARTUP_TAB, "録画番組")
        settings.setHomeSectionEnabled(HomeSection.JELLYFIN_VIDEOS, true)
        settings.saveBoolean(SettingsRepository.HIDE_APPS_TAB, true)
        settings.saveString(
            SettingsRepository.SMB_SERVER_LIST,
            """[{"id":"nas-1","name":"NAS","ip":"192.168.1.50","port":"445","user":"alice","password":"pw"}]""",
        )
        sessionStore.save(legacySession)
        sessionStore.markHistoryOwner(legacySession)

        val registry = profileRepo.ensureInitialized()
        assertEquals(1, registry.profiles.size)
        val owner = registry.profiles.single()
        assertEquals(DEFAULT_OWNER_PROFILE_ID, owner.id)
        assertTrue(owner.isOwner)
        assertEquals("taro", owner.name)
        assertEquals(legacySession, owner.honomiAccount.session)
        assertTrue(owner.honomiAccount.useSharedServer)
        assertTrue(owner.jellyfinAccount.isConfigured)
        assertEquals("taro-jf", owner.jellyfinAccount.username)
        assertEquals("dev-owner", owner.jellyfinAccount.deviceId)
        assertEquals("AUTUMN", owner.preferences.appTheme)
        assertEquals("録画番組", owner.preferences.startupTab)
        assertEquals(true, owner.preferences.homeSectionVisibility?.showJellyfinVideos)
        assertEquals(true, owner.preferences.hideAppsTab)
        assertEquals("https://tv.example.test", registry.sharedKonomiIp)
        assertEquals("7000", registry.sharedKonomiPort)
        assertEquals("https://jf.example.test", registry.sharedJellyfinUrl)
        assertEquals(DEFAULT_OWNER_PROFILE_ID, registry.activeProfileId)

        val normalizedSmb = settings.allSmbServers.first().single()
        assertEquals(true, normalizedSmb.isShared)
        assertEquals(DEFAULT_OWNER_PROFILE_ID, normalizedSmb.ownerProfileId)
        assertEquals("https://tv.example.test:7000|7", sessionStore.historyOwner(DEFAULT_OWNER_PROFILE_ID))
    }

    @Test
    fun startupGateDecisionMatrixMatchesPlanRules() {
        val ownerNoPin = UserProfile(id = DEFAULT_OWNER_PROFILE_ID, name = "Owner", isOwner = true)
        val ownerWithPin = ownerNoPin.copy(pin = ProfilePinHasher.hash("1234"))
        val childNoPin = UserProfile(id = "child", name = "Child", isOwner = false)
        val childWithPin = childNoPin.copy(pin = ProfilePinHasher.hash("5678"))

        assertFalse(shouldShowStartupGate(ProfileRegistry(profiles = listOf(ownerNoPin))))
        assertTrue(shouldShowStartupGate(ProfileRegistry(profiles = listOf(ownerWithPin))))

        assertTrue(
            shouldShowStartupGate(
                ProfileRegistry(
                    profiles = listOf(ownerNoPin, childNoPin),
                    activeProfileId = ownerNoPin.id,
                    startupBehavior = ProfileStartupBehavior.ASK_WHEN_MULTIPLE,
                ),
            ),
        )
        assertFalse(
            shouldShowStartupGate(
                ProfileRegistry(
                    profiles = listOf(ownerWithPin, childNoPin),
                    activeProfileId = childNoPin.id,
                    startupBehavior = ProfileStartupBehavior.AUTO_ENTER_LAST,
                ),
            ),
        )
        assertTrue(
            shouldShowStartupGate(
                ProfileRegistry(
                    profiles = listOf(ownerNoPin, childWithPin),
                    activeProfileId = childWithPin.id,
                    startupBehavior = ProfileStartupBehavior.AUTO_ENTER_LAST,
                ),
            ),
        )
    }

    @Test
    fun profileCrudConstraintsSwitchIsolationAndCleanupWorkCorrectly() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val (settings, sessionStore, profileRepo) = createDeps()
        val authRepo = HonomiAuthRepository(settings, sessionStore, OkHttpClient(), SharedGson.instance)

        val ownerSession = HonomiSession("https://tv.example.test:7000", "tok-owner", 1, "Owner")
        sessionStore.save(ownerSession)
        profileRepo.ensureInitialized()

        val child = profileRepo.createProfile("Kids", rawPin = "2468")
        assertFalse(child.isOwner)
        assertTrue(child.hasPin)
        assertTrue(child.jellyfinAccount.deviceId.isNotBlank())
        assertTrue(profileRepo.verifyPin(child.id, "2468"))
        assertFalse(profileRepo.verifyPin(child.id, "0000"))

        val updatedChild = profileRepo.updateProfile(
            profileId = child.id,
            name = "Junior",
            pinUpdate = ProfilePinUpdate.Set("9999"),
        )
        assertEquals("Junior", updatedChild.name)
        assertTrue(profileRepo.verifyPin(child.id, "9999"))
        assertFalse(profileRepo.verifyPin(child.id, "2468"))

        // Switch to child: active Honomi session should clear without clobbering owner's saved session
        profileRepo.activateProfile(child.id)
        assertEquals(child.id, profileRepo.activeProfileId.value)
        assertNull(sessionStore.current())
        assertNull(authRepo.session.value)
        assertEquals(ownerSession, profileRepo.registry.value.findProfile(DEFAULT_OWNER_PROFILE_ID)?.honomiAccount?.session)

        // Child logs in to their own HonomiTV session & adds a private SMB + avatar cache
        val childSession = HonomiSession("https://tv.example.test:7000", "tok-child", 2, "Junior")
        sessionStore.save(childSession)
        sessionStore.markHistoryOwner(childSession)
        assertEquals(childSession, authRepo.session.value)
        settings.saveSmbServer(SmbServer("child-smb", "ChildNAS", "192.168.1.99", "445", "u", "p"))
        val avatarFile = ProfileAvatarManager(context, OkHttpClient()).avatarFile(child.id)
        avatarFile.parentFile?.mkdirs()
        avatarFile.writeBytes(byteArrayOf(1, 2, 3))

        // Switch back to owner: owner session restores cleanly; child's session stays saved
        profileRepo.activateProfile(DEFAULT_OWNER_PROFILE_ID)
        assertEquals(ownerSession, sessionStore.current())
        assertEquals(ownerSession, authRepo.session.value)
        assertEquals(
            childSession,
            profileRepo.registry.value.findProfile(child.id)?.honomiAccount?.session,
        )

        // Cannot delete owner
        val deleteOwnerFailed = runCatching { profileRepo.deleteProfile(DEFAULT_OWNER_PROFILE_ID) }.isFailure
        assertTrue(deleteOwnerFailed)

        // Deleting child removes private SMB, cached avatar, and history owner
        profileRepo.deleteProfile(child.id)
        assertNull(profileRepo.registry.value.findProfile(child.id))
        assertTrue(settings.allSmbServers.first().none { it.id == "child-smb" })
        assertFalse(avatarFile.exists())
        assertNull(sessionStore.historyOwner(child.id))
    }

    @Test
    fun transferOwnershipGuaranteesSingleOwnerAndAccountRecoveryRestoresAllProfiles() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val (settings, sessionStore, profileRepo) = createDeps()
        profileRepo.ensureInitialized()
        val second = profileRepo.createProfile("Family", rawPin = "1357")
        profileRepo.transferOwnership(second.id)

        val updated = profileRepo.registry.value
        assertEquals(1, updated.profiles.count { it.isOwner })
        assertTrue(updated.findProfile(second.id)!!.isOwner)
        assertFalse(updated.findProfile(DEFAULT_OWNER_PROFILE_ID)!!.isOwner)

        val record = KomorebiAccount(context).read()
        assertNotNull(record)
        assertTrue(shouldPromptAccountRecovery(hasConfiguredSettingsInStore = false, record = record))
        val summary = summarizeRecoverableAccount(record)
        assertEquals(2, summary.profileCount)
        assertTrue(summary.connectionLabels.any { it.contains("プロフィール 2 件") })

        // Verify restoreFromSystemAccount restores multi-profile registry
        settings.restoreFromSystemAccount()
        val reloadedRepo = ProfileRepository(
            context,
            SettingsRepository(context),
            HonomiSessionStore(context),
            ProfileAvatarManager(context, OkHttpClient()),
        )
        val restored = reloadedRepo.ensureInitialized()
        assertEquals(2, restored.profiles.size)
        assertNotEquals(null, restored.findProfile(second.id))
    }
}
