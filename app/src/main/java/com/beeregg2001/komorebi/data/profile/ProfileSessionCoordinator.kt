package com.beeregg2001.komorebi.data.profile

import moe.huggy.honorebi.data.smb.SmbProfilePreferences
import android.content.Context
import android.util.Log
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.local.entity.SyncMetaEntity
import com.beeregg2001.komorebi.data.recordCacheIdentity
import com.beeregg2001.komorebi.data.repository.AppContentStore
import com.beeregg2001.komorebi.data.repository.CacheManager
import com.beeregg2001.komorebi.data.repository.ChannelLogoCache
import com.beeregg2001.komorebi.data.repository.EpgRepository
import com.beeregg2001.komorebi.data.repository.HomeSnapshotCache
import com.beeregg2001.komorebi.data.repository.KonomiRepository
import com.beeregg2001.komorebi.data.repository.LastChannelRepository
import com.beeregg2001.komorebi.data.repository.SmbWatchHistoryStore
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ProfileSwitchEvent(
    val fromProfileId: String,
    val toProfileId: String,
    val konomiServerChanged: Boolean,
    val startupTab: String,
)

@Singleton
class ProfileSessionCoordinator internal constructor(
    private val context: Context,
    private val profileRepository: ProfileRepository,
    private val settingsRepository: SettingsRepository,
    private val watchHistoryRepository: WatchHistoryRepository,
    private val lastChannelRepository: LastChannelRepository,
    private val smbWatchHistoryStore: SmbWatchHistoryStore,
    private val konomiRepository: KonomiRepository,
    private val homeSnapshotCache: HomeSnapshotCache,
    private val sessionStore: HonomiSessionStore,
    private val crossServerCacheCleaner: suspend () -> Unit,
    private val asyncScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        profileRepository: ProfileRepository,
        settingsRepository: SettingsRepository,
        watchHistoryRepository: WatchHistoryRepository,
        lastChannelRepository: LastChannelRepository,
        smbWatchHistoryStore: SmbWatchHistoryStore,
        konomiRepository: KonomiRepository,
        homeSnapshotCache: HomeSnapshotCache,
        sessionStore: HonomiSessionStore,
        appContentStore: AppContentStore,
        appDatabase: AppDatabase,
        channelLogoCache: ChannelLogoCache,
        epgRepository: EpgRepository,
        cacheManager: CacheManager,
    ) : this(
        context = context.applicationContext ?: context,
        profileRepository = profileRepository,
        settingsRepository = settingsRepository,
        watchHistoryRepository = watchHistoryRepository,
        lastChannelRepository = lastChannelRepository,
        smbWatchHistoryStore = smbWatchHistoryStore,
        konomiRepository = konomiRepository,
        homeSnapshotCache = homeSnapshotCache,
        sessionStore = sessionStore,
        crossServerCacheCleaner = {
            clearCrossServerCaches(
                appDatabase = appDatabase,
                cacheManager = cacheManager,
                epgRepository = epgRepository,
                channelLogoCache = channelLogoCache,
                appContentStore = appContentStore,
                settingsRepository = settingsRepository,
            )
        },
    )

    private val switchMutex = Mutex()

    private val _profileSwitchEvents = MutableSharedFlow<ProfileSwitchEvent>(extraBufferCapacity = 16)
    val profileSwitchEvents: SharedFlow<ProfileSwitchEvent> = _profileSwitchEvents.asSharedFlow()

    suspend fun initializeOnStartup(): Boolean = switchMutex.withLock {
        val registry = profileRepository.ensureInitialized()
        clearGuestProfileData()
        val activeId = registry.activeOrDefault()?.id ?: profileRepository.activeProfileId.value
        alignStoresToProfile(activeId)
        profileRepository.evaluateStartupGate()
    }

    suspend fun enterGuestMode(): ProfileSwitchEvent = switchMutex.withLock {
        clearGuestProfileData()
        val result = profileRepository.activateGuestProfile()
        alignStoresToProfile(GUEST_PROFILE_ID)
        if (result.konomiEndpointChanged) {
            crossServerCacheCleaner()
        }
        profileRepository.setProfileGateLocked(false)
        val startupTab = settingsRepository.startupTab.first()
        val event = ProfileSwitchEvent(
            fromProfileId = result.previousProfile.id,
            toProfileId = GUEST_PROFILE_ID,
            konomiServerChanged = result.konomiEndpointChanged,
            startupTab = startupTab,
        )
        _profileSwitchEvents.emit(event)
        event
    }

    suspend fun unlockStartupProfile(profileId: String) {
        val currentActiveId = profileRepository.activeProfileId.value
        if (profileId != currentActiveId) {
            switchToProfile(profileId)
        } else {
            launchBackgroundAvatarSync(profileId)
        }
        profileRepository.setProfileGateLocked(false)
    }

    suspend fun switchToProfile(targetProfileId: String): ProfileSwitchEvent = switchMutex.withLock {
        val result = profileRepository.activateProfile(targetProfileId)
        val fromProfileId = result.previousProfile.id
        val toProfileId = result.targetProfile.id

        if (fromProfileId == GUEST_PROFILE_ID) {
            clearGuestProfileData()
        }

        alignStoresToProfile(toProfileId)

        if (result.konomiEndpointChanged) {
            crossServerCacheCleaner()
        }

        val activeSession = result.targetProfile.honomiAccount.session ?: sessionStore.current()
        if (activeSession != null) {
            launchHonomiBackgroundSync()
        }

        val startupTab = settingsRepository.startupTab.first()
        val event = ProfileSwitchEvent(
            fromProfileId = fromProfileId,
            toProfileId = toProfileId,
            konomiServerChanged = result.konomiEndpointChanged,
            startupTab = startupTab,
        )
        _profileSwitchEvents.emit(event)
        launchBackgroundAvatarSync(toProfileId)
        event
    }

    suspend fun deleteProfileCascade(profileId: String): UserProfile = switchMutex.withLock {
        val beforeRegistry = profileRepository.registry.value
        val previousActiveId = profileRepository.activeProfileId.value
        val previousProfile = beforeRegistry.findProfile(previousActiveId)

        val deleted = profileRepository.deleteProfile(profileId)

        watchHistoryRepository.clearProfileData(profileId)
        lastChannelRepository.clearProfileData(profileId)
        smbWatchHistoryStore.clearProfileData(profileId)
        konomiRepository.clearProfileMylist(profileId)
        homeSnapshotCache.clearJellyfinFeed(profileId)
        SmbProfilePreferences.clear(context, profileId)

        val nextActiveId = profileRepository.activeProfileId.value
        if (previousActiveId == profileId && nextActiveId != previousActiveId) {
            alignStoresToProfile(nextActiveId)
            val afterRegistry = profileRepository.registry.value
            val nextProfile = profileRepository.activeProfile.value
            val konomiChanged = previousProfile != null && !endpointsEqual(
                previousProfile.honomiAccount.resolveEndpoint(
                    beforeRegistry.sharedKonomiIp,
                    beforeRegistry.sharedKonomiPort,
                ),
                nextProfile.honomiAccount.resolveEndpoint(
                    afterRegistry.sharedKonomiIp,
                    afterRegistry.sharedKonomiPort,
                ),
            )
            if (konomiChanged) {
                crossServerCacheCleaner()
            }
            if ((nextProfile.honomiAccount.session ?: sessionStore.current()) != null) {
                launchHonomiBackgroundSync()
            }
            val startupTab = settingsRepository.startupTab.first()
            _profileSwitchEvents.emit(
                ProfileSwitchEvent(
                    fromProfileId = previousActiveId,
                    toProfileId = nextActiveId,
                    konomiServerChanged = konomiChanged,
                    startupTab = startupTab,
                ),
            )
        }
        deleted
    }

    suspend fun updateHonomiBackendConfig(
        profileId: String,
        useSharedServer: Boolean,
        customIp: String = "",
        customPort: String = "7000",
        customHeaderProfileId: String? = null,
    ): Pair<UserProfile, Boolean> = switchMutex.withLock {
        val (updatedProfile, endpointChanged) = profileRepository.updateHonomiBackendConfig(
            profileId = profileId,
            useSharedServer = useSharedServer,
            customIp = customIp,
            customPort = customPort,
            customHeaderProfileId = customHeaderProfileId,
        )
        if (endpointChanged) {
            watchHistoryRepository.clearLocalHistoryForProfile(profileId)
            konomiRepository.clearProfileMylist(profileId)
            if (profileRepository.activeProfileId.value == profileId) {
                crossServerCacheCleaner()
                val startupTab = settingsRepository.startupTab.first()
                _profileSwitchEvents.emit(
                    ProfileSwitchEvent(
                        fromProfileId = profileId,
                        toProfileId = profileId,
                        konomiServerChanged = true,
                        startupTab = startupTab,
                    ),
                )
            }
        }
        updatedProfile to endpointChanged
    }

    suspend fun updateJellyfinBackendConfig(
        profileId: String,
        useSharedServer: Boolean,
        customUrl: String = "",
        customHeaderProfileId: String? = null,
    ): Pair<UserProfile, Boolean> = switchMutex.withLock {
        val (updatedProfile, urlChanged) = profileRepository.updateJellyfinBackendConfig(
            profileId = profileId,
            useSharedServer = useSharedServer,
            customUrl = customUrl,
            customHeaderProfileId = customHeaderProfileId,
        )
        if (urlChanged) {
            homeSnapshotCache.clearJellyfinFeed(profileId)
            if (profileRepository.activeProfileId.value == profileId) {
                val startupTab = settingsRepository.startupTab.first()
                _profileSwitchEvents.emit(
                    ProfileSwitchEvent(
                        fromProfileId = profileId,
                        toProfileId = profileId,
                        konomiServerChanged = false,
                        startupTab = startupTab,
                    ),
                )
            }
        }
        updatedProfile to urlChanged
    }

    private suspend fun clearGuestProfileData() {
        watchHistoryRepository.clearProfileData(GUEST_PROFILE_ID)
        lastChannelRepository.clearProfileData(GUEST_PROFILE_ID)
        smbWatchHistoryStore.clearProfileData(GUEST_PROFILE_ID)
        konomiRepository.clearProfileMylist(GUEST_PROFILE_ID)
        homeSnapshotCache.clearJellyfinFeed(GUEST_PROFILE_ID)
        SmbProfilePreferences.clear(context, GUEST_PROFILE_ID)
    }

    private fun alignStoresToProfile(profileId: String) {
        watchHistoryRepository.switchProfile(profileId)
        lastChannelRepository.switchProfile(profileId)
        smbWatchHistoryStore.switchProfile(profileId)
        konomiRepository.switchProfile(profileId)
    }

    internal fun launchWatchHistorySync() {
        asyncScope.launch {
            try {
                watchHistoryRepository.syncWithServer()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Watch history server sync failed", t)
            }
        }
    }

    private fun launchHonomiBackgroundSync() {
        launchWatchHistorySync()
        asyncScope.launch {
            try {
                konomiRepository.refreshMylist()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Mylist refresh after profile switch failed", t)
            }
        }
    }

    private fun launchBackgroundAvatarSync(profileId: String) {
        asyncScope.launch {
            try {
                profileRepository.syncRemoteAvatar(profileId)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Background avatar sync failed for $profileId", t)
            }
        }
    }

    private fun endpointsEqual(a: Pair<String, String>, b: Pair<String, String>): Boolean =
        formatKonomiOrigin(a.first, a.second) == formatKonomiOrigin(b.first, b.second)

    private fun formatKonomiOrigin(ip: String, port: String): String {
        val cleanIp = ip.trim()
        if (cleanIp.isEmpty() || cleanIp == ConnectionSourcePolicy.KONOMI_PLACEHOLDER) return ""
        return UrlBuilder.formatBaseUrl(cleanIp, port.trim().ifBlank { "7000" }, "https")
    }

    companion object {
        private const val TAG = "ProfileSessionCoord"

        internal suspend fun clearCrossServerCaches(
            appDatabase: AppDatabase,
            cacheManager: CacheManager,
            epgRepository: EpgRepository,
            channelLogoCache: ChannelLogoCache,
            appContentStore: AppContentStore,
            settingsRepository: SettingsRepository,
        ) {
            withContext(Dispatchers.IO) {
                runCatching { appDatabase.recordedProgramDao().clearAll() }
                runCatching {
                    appDatabase.syncMetaDao().upsert(
                        SyncMetaEntity(
                            id = 1,
                            lastSyncedPage = 0,
                            lastSyncedAt = 0L,
                            isInitialBuildCompleted = false,
                        ),
                    )
                }
                runCatching { appDatabase.epgDao().clearAll() }
                runCatching { appDatabase.epgCacheDao().clearAll() }
                runCatching { cacheManager.clearEpgCache() }
                runCatching { cacheManager.clearChannelLogoCache() }
            }
            epgRepository.clearMemoryCache()
            channelLogoCache.clear()
            appContentStore.clearForServerSwitch()
            val nextOwner = settingsRepository.connectionSettings().recordCacheIdentity()
            if (nextOwner != null) {
                settingsRepository.setRecordCacheOwner(nextOwner)
            }
        }
    }
}
