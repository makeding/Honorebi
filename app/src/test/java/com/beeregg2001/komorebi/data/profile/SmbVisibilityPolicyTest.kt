package com.beeregg2001.komorebi.data.profile

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.ConnectionSmbSettings
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.util.SharedGson
import com.beeregg2001.komorebi.viewmodel.SmbServer
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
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
class SmbVisibilityPolicyTest {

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
    fun legacySmbJsonWithoutIsSharedDefaultsToSharedAndVisibleToAll() {
        val legacyJson = """[{"id":"nas-1","name":"NAS","ip":"192.168.1.10","port":"445","user":"u","password":"p"}]"""
        val type = object : TypeToken<List<SmbServer>>() {}.type
        val parsed: List<SmbServer> = SharedGson.instance.fromJson(legacyJson, type)

        val server = parsed.single()
        assertNull(server.isShared)
        assertTrue(server.effectiveShared)
        assertTrue(server.isVisibleTo(DEFAULT_OWNER_PROFILE_ID))
        assertTrue(server.isVisibleTo("child-1"))
    }

    @Test
    fun visibilityMatrixIsolatesPrivateServersPerProfile() {
        val shared = SmbServer("s1", "Shared", "192.168.1.10", "445", "", "", isShared = true, ownerProfileId = "default")
        val ownerPrivate = SmbServer("s2", "OwnerPriv", "192.168.1.11", "445", "", "", isShared = false, ownerProfileId = "default")
        val childPrivate = SmbServer("s3", "ChildPriv", "192.168.1.12", "445", "", "", isShared = false, ownerProfileId = "child")

        assertTrue(shared.isVisibleTo("default"))
        assertTrue(shared.isVisibleTo("child"))
        assertTrue(ownerPrivate.isVisibleTo("default"))
        assertFalse(ownerPrivate.isVisibleTo("child"))
        assertFalse(childPrivate.isVisibleTo("default"))
        assertTrue(childPrivate.isVisibleTo("child"))
    }

    @Test
    fun nonOwnerCannotMutateSharedSmbAndHiddenPrivateServersArePreservedOnSave() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(context)
        val sessionStore = HonomiSessionStore(context)
        val profileRepo = ProfileRepository(
            context,
            settings,
            sessionStore,
            ProfileAvatarManager(context, OkHttpClient()),
        )

        profileRepo.ensureInitialized()
        val child = profileRepo.createProfile("Child")

        // Owner creates one shared SMB and one private SMB
        settings.saveSmbServer(
            SmbServer("shared-1", "SharedNAS", "192.168.1.10", "445", "owner", "pass1", isShared = true, ownerProfileId = DEFAULT_OWNER_PROFILE_ID),
        )
        settings.saveSmbServer(
            SmbServer("owner-priv", "OwnerSecret", "192.168.1.20", "445", "owner", "pass2", isShared = false, ownerProfileId = DEFAULT_OWNER_PROFILE_ID),
        )
        assertEquals(2, settings.visibleSmbServers.first().size)

        // Switch to child: child sees only shared-1
        profileRepo.activateProfile(child.id)
        assertEquals(listOf("shared-1"), settings.visibleSmbServers.first().map { it.id })
        assertEquals(listOf("shared-1"), settings.connectionSettings().smbServers.map { it.id })

        // Non-owner cannot create shared SMB, edit shared SMB, or delete shared SMB without elevation
        assertTrue(
            runCatching {
                settings.saveSmbServer(
                    SmbServer("bad-shared", "Bad", "192.168.1.30", "445", "", "", isShared = true),
                )
            }.isFailure,
        )
        assertTrue(
            runCatching {
                settings.saveSmbServer(
                    SmbServer("shared-1", "Hijacked", "192.168.1.10", "445", "owner", "pass1", isShared = false),
                )
            }.isFailure,
        )
        assertTrue(runCatching { settings.deleteSmbServer("shared-1") }.isFailure)

        // Non-owner creating SMB with isShared=null forces private ownership
        settings.saveSmbServer(
            SmbServer("child-priv", "ChildNAS", "192.168.1.40", "445", "kid", "pw-kid", isShared = null),
        )
        val childVisible = settings.visibleSmbServers.first()
        assertEquals(setOf("shared-1", "child-priv"), childVisible.map { it.id }.toSet())
        val savedChildSmb = childVisible.first { it.id == "child-priv" }
        assertEquals(false, savedChildSmb.isShared)
        assertEquals(child.id, savedChildSmb.ownerProfileId)

        // Child saves connection settings (e.g. via Web Setup): owner's hidden private SMB MUST be preserved
        val currentSnapshot = settings.connectionSettings()
        settings.saveConnectionSettings(
            currentSnapshot.copy(
                mainSystem = "TIF",
                smbServers = currentSnapshot.smbServers + ConnectionSmbSettings(
                    id = "child-web",
                    name = "ChildWeb",
                    ip = "192.168.1.41",
                    port = "445",
                    user = "kid",
                    password = "pw2",
                ),
            ),
        )
        val allAfterChildSave = settings.allSmbServers.first()
        assertEquals(
            setOf("shared-1", "owner-priv", "child-priv", "child-web"),
            allAfterChildSave.map { it.id }.toSet(),
        )
        assertEquals("pass2", allAfterChildSave.first { it.id == "owner-priv" }.password)
        assertEquals(false, allAfterChildSave.first { it.id == "child-web" }.isShared)
        assertEquals(child.id, allAfterChildSave.first { it.id == "child-web" }.ownerProfileId)

        // Elevated owner mode allows child session to create/delete shared SMB when authorized
        settings.saveSmbServer(
            SmbServer("elevated-shared", "FamilyNAS", "192.168.1.50", "445", "", "", isShared = true),
            isOwnerOrElevated = true,
        )
        assertTrue(settings.allSmbServers.first().any { it.id == "elevated-shared" && it.effectiveShared })
        settings.deleteSmbServer("elevated-shared", isOwnerOrElevated = true)
        assertTrue(settings.allSmbServers.first().none { it.id == "elevated-shared" })

        // Switch back to owner: child's private SMBs are hidden from owner, owner's private SMB is visible
        profileRepo.activateProfile(DEFAULT_OWNER_PROFILE_ID)
        assertEquals(
            setOf("shared-1", "owner-priv"),
            settings.visibleSmbServers.first().map { it.id }.toSet(),
        )

        // Owner creating a new private SMB via setup-web (isShared=false, ownerProfileId=null)
        // must assign ownerProfileId to the active owner profile instead of leaving it orphaned/invisible.
        val ownerSnapshot = settings.connectionSettings()
        settings.saveConnectionSettings(
            ownerSnapshot.copy(
                mainSystem = "TIF",
                smbServers = ownerSnapshot.smbServers + ConnectionSmbSettings(
                    id = "owner-web-priv",
                    name = "OwnerWebPriv",
                    ip = "192.168.1.60",
                    port = "445",
                    user = "owner",
                    password = "pw3",
                    isShared = false,
                    ownerProfileId = null,
                ),
            ),
        )
        val ownerVisibleAfterWebSave = settings.visibleSmbServers.first()
        val savedOwnerWebPriv = ownerVisibleAfterWebSave.firstOrNull { it.id == "owner-web-priv" }
        assertEquals(DEFAULT_OWNER_PROFILE_ID, savedOwnerWebPriv?.ownerProfileId)
        assertEquals(false, savedOwnerWebPriv?.isShared)
        assertTrue(savedOwnerWebPriv?.isVisibleTo(DEFAULT_OWNER_PROFILE_ID) == true)
        assertFalse(savedOwnerWebPriv?.isVisibleTo(child.id) == true)
    }
}
