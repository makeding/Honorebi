package com.beeregg2001.komorebi.data.profile

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.KonomiApi
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.local.entity.EpgCacheEntity
import com.beeregg2001.komorebi.data.local.entity.EpgChannelEntity
import com.beeregg2001.komorebi.data.local.entity.EpgProgramEntity
import com.beeregg2001.komorebi.data.local.entity.LastChannelEntity
import com.beeregg2001.komorebi.data.local.entity.RecordedProgramEntity
import com.beeregg2001.komorebi.data.local.entity.SyncMetaEntity
import com.beeregg2001.komorebi.data.local.entity.WatchHistoryEntity
import com.beeregg2001.komorebi.data.repository.AppContentStore
import com.beeregg2001.komorebi.data.repository.CacheManager
import com.beeregg2001.komorebi.data.repository.ChannelLogoCache
import com.beeregg2001.komorebi.data.repository.DtvProviderProxy
import com.beeregg2001.komorebi.data.repository.EpgRepository
import com.beeregg2001.komorebi.data.repository.HomeSnapshotCache
import com.beeregg2001.komorebi.data.repository.KonomiRepository
import com.beeregg2001.komorebi.data.repository.LastChannelRepository
import com.beeregg2001.komorebi.data.repository.LiveProvider
import com.beeregg2001.komorebi.data.repository.NHKExclusionRepository
import com.beeregg2001.komorebi.data.repository.RecordProvider
import com.beeregg2001.komorebi.data.repository.SmbWatchHistoryStore
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import com.beeregg2001.komorebi.data.repository.edcb.EdcbEpgCacheManager
import com.beeregg2001.komorebi.ui.video.smb.SmbItem
import com.beeregg2001.komorebi.util.SharedGson
import com.beeregg2001.komorebi.viewmodel.ProfileViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class ProfileSessionCoordinatorTest {

    private lateinit var context: Application
    private lateinit var server: MockWebServer
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var sessionStore: HonomiSessionStore
    private lateinit var profileRepo: ProfileRepository
    private lateinit var watchHistoryRepo: WatchHistoryRepository
    private lateinit var lastChannelRepo: LastChannelRepository
    private lateinit var smbStore: SmbWatchHistoryStore
    private lateinit var konomiRepo: KonomiRepository
    private lateinit var homeSnapshotCache: HomeSnapshotCache
    private lateinit var coordinatorScope: CoroutineScope
    private lateinit var crossServerClearedCount: AtomicInteger
    private lateinit var coordinator: ProfileSessionCoordinator

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("watch-history") -> MockResponse().setBody("""{"items":[]}""")
                    path.contains("settings/client") -> MockResponse().setBody("""{"mylist":[],"last_synced_at":1.0}""")
                    else -> MockResponse().setResponseCode(200).setBody("{}")
                }
            }
        }
        server.start()

        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settings = SettingsRepository(context)
        sessionStore = HonomiSessionStore(context)
        val avatarManager = ProfileAvatarManager(context, OkHttpClient())
        profileRepo = ProfileRepository(context, settings, sessionStore, avatarManager)
        profileRepo.resetForTesting()

        val api = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(OkHttpClient())
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(KonomiApi::class.java)

        konomiRepo = KonomiRepository(api, settings, sessionStore, context)
        watchHistoryRepo = WatchHistoryRepository(
            apiService = api,
            watchHistoryDao = db.watchHistoryDao(),
            lastChannelDao = db.lastChannelDao(),
            konomiRepository = konomiRepo,
            sessionStore = sessionStore,
            settingsRepository = settings,
            context = context,
        )
        lastChannelRepo = LastChannelRepository(db.lastChannelDao())
        smbStore = SmbWatchHistoryStore(context)
        homeSnapshotCache = HomeSnapshotCache(context)
        coordinatorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        crossServerClearedCount = AtomicInteger(0)

        coordinator = ProfileSessionCoordinator(
            context = context,
            profileRepository = profileRepo,
            settingsRepository = settings,
            watchHistoryRepository = watchHistoryRepo,
            lastChannelRepository = lastChannelRepo,
            smbWatchHistoryStore = smbStore,
            konomiRepository = konomiRepo,
            homeSnapshotCache = homeSnapshotCache,
            sessionStore = sessionStore,
            crossServerCacheCleaner = { crossServerClearedCount.incrementAndGet() },
            asyncScope = coordinatorScope,
        )
    }

    @After
    fun tearDown() = runBlocking {
        coordinatorScope.cancel()
        smbStore.clearProfileData(DEFAULT_OWNER_PROFILE_ID)
        konomiRepo.clearProfileMylist(DEFAULT_OWNER_PROFILE_ID)
        profileRepo.resetForTesting()
        db.close()
        server.shutdown()
    }

    @Test
    fun initializeOnStartup_alignsStoresAndEvaluatesGate() = runBlocking {
        profileRepo.ensureInitialized()
        val second = profileRepo.createProfile("Kids")
        profileRepo.activateProfile(second.id)

        // Reset stores to default to verify initializeOnStartup aligns them to activeProfile (second)
        watchHistoryRepo.switchProfile(DEFAULT_OWNER_PROFILE_ID)
        lastChannelRepo.switchProfile(DEFAULT_OWNER_PROFILE_ID)
        smbStore.switchProfile(DEFAULT_OWNER_PROFILE_ID)

        val locked = coordinator.initializeOnStartup()
        assertTrue(locked)
        assertTrue(profileRepo.isProfileGateLocked.value)
        assertEquals(second.id, watchHistoryRepo.activeProfileId.value)
        assertEquals(second.id, lastChannelRepo.activeProfileId.value)

        coordinator.unlockStartupProfile(DEFAULT_OWNER_PROFILE_ID)
        assertFalse(profileRepo.isProfileGateLocked.value)
        assertEquals(DEFAULT_OWNER_PROFILE_ID, profileRepo.activeProfileId.value)
        assertEquals(DEFAULT_OWNER_PROFILE_ID, watchHistoryRepo.activeProfileId.value)
        assertEquals(DEFAULT_OWNER_PROFILE_ID, lastChannelRepo.activeProfileId.value)
    }

    @Test
    fun switchToProfile_sameServerSkipsCrossServerClearAndEmitsStartupTab() = runBlocking {
        settings.saveString(SettingsRepository.KONOMI_IP, "https://shared.example.test")
        settings.saveString(SettingsRepository.KONOMI_PORT, "7000")
        settings.saveString(SettingsRepository.STARTUP_TAB, "録画番組")
        profileRepo.ensureInitialized()

        val kid = profileRepo.createProfile("Kids")
        val events = mutableListOf<ProfileSwitchEvent>()
        val collectJob = launch(Dispatchers.Unconfined) {
            coordinator.profileSwitchEvents.collect { events.add(it) }
        }
        try {
            val event = coordinator.switchToProfile(kid.id)
            assertEquals(DEFAULT_OWNER_PROFILE_ID, event.fromProfileId)
            assertEquals(kid.id, event.toProfileId)
            assertFalse(event.konomiServerChanged)
            assertEquals("ホーム", event.startupTab)
            assertEquals(0, crossServerClearedCount.get())
            assertEquals(1, events.size)
            assertEquals(event, events.single())
        } finally {
            collectJob.cancel()
        }
    }

    @Test
    fun switchToProfile_differentKonomiEndpointClearsCrossServerCachesAndUpdatesOwner() = runBlocking {
        settings.saveString(SettingsRepository.KONOMI_IP, "https://server-a.example.test")
        settings.saveString(SettingsRepository.KONOMI_PORT, "7000")
        profileRepo.ensureInitialized()

        val kid = profileRepo.createProfile("Kids")
        profileRepo.updateHonomiBackendConfig(
            profileId = kid.id,
            useSharedServer = false,
            customIp = "https://server-b.example.test",
            customPort = "7001",
        )

        val liveProvider = Proxy.newProxyInstance(
            LiveProvider::class.java.classLoader,
            arrayOf(LiveProvider::class.java),
        ) { _, method, _ ->
            if (method.name == "getChannelLogoUrl") "" else error("unused")
        } as LiveProvider
        val recordProvider = Proxy.newProxyInstance(
            RecordProvider::class.java.classLoader,
            arrayOf(RecordProvider::class.java),
        ) { _, _, _ -> error("unused") } as RecordProvider
        val dtvProxy = DtvProviderProxy(
            settingsRepository = settings,
            konomiRepository = dagger.Lazy { konomiRepo },
            mirakurunLiveRepository = dagger.Lazy { error("unused") },
            mirakurunEpgRepository = dagger.Lazy { error("unused") },
            epgStationRepository = dagger.Lazy { error("unused") },
            edcbLiveRepository = dagger.Lazy { error("unused") },
            edcbRecordRepository = dagger.Lazy { error("unused") },
            edcbReserveRepository = dagger.Lazy { error("unused") },
            edcbEpgRepository = dagger.Lazy { error("unused") },
            tifRepository = dagger.Lazy { error("unused") },
            jellyfinClientRepository = dagger.Lazy { error("unused") },
        )
        val nhkExclusion = NHKExclusionRepository(settings)
        val appContentStore = AppContentStore(
            liveProvider = liveProvider,
            recordProvider = recordProvider,
            settingsRepository = settings,
            nhkExclusionRepository = nhkExclusion,
            scope = coordinatorScope,
            ioDispatcher = Dispatchers.IO,
            elapsedRealtime = { 0L },
        )
        val logoCache = ChannelLogoCache(liveProvider, settings)
        val epgRepo = EpgRepository(context, dtvProxy, settings, db.epgCacheDao(), SharedGson.instance)
        val cacheManager = CacheManager(context, db, EdcbEpgCacheManager(settings), logoCache)

        // Seed Room caches that should be wiped on KonomiTV server change
        db.recordedProgramDao().upsertAll(
            listOf(
                RecordedProgramEntity(
                    id = 10,
                    title = "Old Server Show",
                    startTime = "2026-01-01T00:00:00+09:00",
                    endTime = "2026-01-01T00:30:00+09:00",
                    videoDuration = 1800.0,
                    hasKeyFrames = true,
                    isRecording = false,
                    playbackPosition = 0.0,
                    channelId = "gr01",
                    channelType = "GR",
                    channelName = "CH1",
                    genres = null,
                ),
            ),
        )
        db.syncMetaDao().upsert(SyncMetaEntity(id = 1, lastSyncedPage = 4, lastSyncedAt = 999L, isInitialBuildCompleted = true))
        db.epgDao().insertEpgData(
            listOf(
                EpgChannelEntity(
                    id = "gr01",
                    displayChannelId = "gr01",
                    networkId = 1,
                    serviceId = 1,
                    transportStreamId = 1,
                    remoconId = 1,
                    channelNumber = "1",
                    type = "GR",
                    name = "CH1",
                    jikkyoForce = null,
                    isSubchannel = false,
                    isRadiochannel = false,
                    isWatchable = true,
                ),
            ),
            listOf(
                EpgProgramEntity(
                    id = "p1",
                    channelId = "gr01",
                    networkId = 1,
                    serviceId = 1,
                    eventId = 1,
                    title = "Title",
                    description = "",
                    extended = null,
                    detailJson = null,
                    startTime = "2026-01-01T00:00:00+09:00",
                    endTime = "2026-01-01T00:30:00+09:00",
                    startTimeEpoch = 1L,
                    endTimeEpoch = 2L,
                    duration = 1800,
                    isFree = true,
                    genresJson = null,
                    videoType = null,
                    audioType = null,
                    audioSamplingRate = null,
                ),
            ),
        )
        db.epgCacheDao().insertOrUpdate(EpgCacheEntity("GR", "{}", 100L))

        val realCacheCoordinator = ProfileSessionCoordinator(
            context = context,
            profileRepository = profileRepo,
            settingsRepository = settings,
            watchHistoryRepository = watchHistoryRepo,
            lastChannelRepository = lastChannelRepo,
            smbWatchHistoryStore = smbStore,
            konomiRepository = konomiRepo,
            homeSnapshotCache = homeSnapshotCache,
            sessionStore = sessionStore,
            crossServerCacheCleaner = {
                ProfileSessionCoordinator.clearCrossServerCaches(
                    appDatabase = db,
                    cacheManager = cacheManager,
                    epgRepository = epgRepo,
                    channelLogoCache = logoCache,
                    appContentStore = appContentStore,
                    settingsRepository = settings,
                )
            },
            asyncScope = coordinatorScope,
        )

        val event = realCacheCoordinator.switchToProfile(kid.id)
        assertTrue(event.konomiServerChanged)
        assertTrue(db.recordedProgramDao().getAllPrograms().isEmpty())
        assertEquals(0, db.syncMetaDao().getSyncMeta()?.lastSyncedPage)
        assertFalse(db.syncMetaDao().getSyncMeta()?.isInitialBuildCompleted ?: true)
        assertTrue(db.epgDao().getAllChannels().isEmpty())
        assertNull(db.epgCacheDao().getCache("GR"))
        val cacheOwner = settings.recordCacheOwner.first()
        assertNotNull(cacheOwner)
        assertTrue(cacheOwner!!.contains("server-b.example.test"))
    }

    @Test
    fun deleteProfileCascade_clearsAllPerProfileStoresAndSmbPrefs() = runBlocking {
        profileRepo.ensureInitialized()
        val kid = profileRepo.createProfile("Kids")

        // Populate data under kid profile
        coordinator.switchToProfile(kid.id)
        watchHistoryRepo.saveToLocalHistory(
            WatchHistoryEntity(
                id = 55,
                title = "Kid Show",
                description = "",
                detailJson = null,
                startTime = "2026-01-01T00:00:00+09:00",
                endTime = "2026-01-01T00:30:00+09:00",
                duration = 1800.0,
                videoId = 55,
                playbackPosition = 42.0,
                watchedAt = 1_000L,
                tileColumns = 1,
                tileRows = 1,
                tileInterval = 1.0,
                tileWidth = 160,
                tileHeight = 90,
            ),
        )
        lastChannelRepo.saveLastChannel(
            LastChannelEntity(
                channelId = "gr011",
                name = "NHK",
                type = "GR",
                channelNumber = "011",
                networkId = 1L,
                serviceId = 1L,
                updatedAt = 1_000L,
            ),
        )
        smbStore.saveProgress(SmbItem("show.mp4", "smb://nas/show.mp4", false, 100L, 1L), 20_000L, 60_000L)
        konomiRepo.addToMylist(77)
        val jfConfig = JellyfinServerConfig(enabled = true, url = "https://jf.example", userId = "u", accessToken = "t", deviceId = "d")
        homeSnapshotCache.saveJellyfinFeed(jfConfig, listOf(JellyfinVodItem(id = "j1", name = "Vod", type = "Movie")), emptyList(), emptyList(), profileId = kid.id)
        context.getSharedPreferences("smb_prefs", Context.MODE_PRIVATE).edit().putStringSet("pinned_paths_${kid.id}", setOf("smb://nas/kids/")).commit()
        context.getSharedPreferences("smb_search_history_pref", Context.MODE_PRIVATE).edit().putString("smb_history_list_${kid.id}", """["anime"]""").commit()

        coordinator.switchToProfile(DEFAULT_OWNER_PROFILE_ID)
        coordinator.deleteProfileCascade(kid.id)

        assertNull(profileRepo.registry.value.findProfile(kid.id))
        assertTrue(db.watchHistoryDao().getAllHistoryOnce(kid.id).isEmpty())
        assertTrue(db.lastChannelDao().getLastChannels(kid.id).first().isEmpty())
        smbStore.switchProfile(kid.id)
        assertTrue(smbStore.historyFlow.value.isEmpty())
        konomiRepo.switchProfile(kid.id)
        assertTrue(konomiRepo.mylistEntries.value.isEmpty())
        assertNull(homeSnapshotCache.loadJellyfinFeed(jfConfig, kid.id))
        assertNull(context.getSharedPreferences("smb_prefs", Context.MODE_PRIVATE).getStringSet("pinned_paths_${kid.id}", null))
        assertNull(context.getSharedPreferences("smb_search_history_pref", Context.MODE_PRIVATE).getString("smb_history_list_${kid.id}", null))
    }

    @Test
    fun updateHonomiBackendConfig_clearsProfileLocalHistoryAndMylistOnEndpointChange() = runBlocking {
        settings.saveString(SettingsRepository.KONOMI_IP, "https://server-a.example.test")
        settings.saveString(SettingsRepository.KONOMI_PORT, "7000")
        profileRepo.ensureInitialized()

        watchHistoryRepo.saveToLocalHistory(
            WatchHistoryEntity(
                id = 88,
                title = "Show A",
                description = "",
                detailJson = null,
                startTime = "2026-01-01T00:00:00+09:00",
                endTime = "2026-01-01T00:30:00+09:00",
                duration = 1800.0,
                videoId = 88,
                playbackPosition = 30.0,
                watchedAt = 1_000L,
                tileColumns = 1,
                tileRows = 1,
                tileInterval = 1.0,
                tileWidth = 160,
                tileHeight = 90,
            ),
        )
        konomiRepo.addToMylist(88)
        sessionStore.save(HonomiSession("https://server-a.example.test:7000", "tok", 1, "owner"))

        val (_, changed) = coordinator.updateHonomiBackendConfig(
            profileId = DEFAULT_OWNER_PROFILE_ID,
            useSharedServer = false,
            customIp = "https://server-c.example.test",
            customPort = "7000",
        )
        assertTrue(changed)
        assertTrue(db.watchHistoryDao().getAllHistoryOnce(DEFAULT_OWNER_PROFILE_ID).isEmpty())
        assertTrue(konomiRepo.mylistEntries.value.isEmpty())
        assertEquals(1, crossServerClearedCount.get())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun profileViewModel_pinCooldownAndOwnerElevationBehaveCorrectly() = runBlocking {
        profileRepo.ensureInitialized()
        profileRepo.updateProfile(
            profileId = DEFAULT_OWNER_PROFILE_ID,
            pinUpdate = ProfilePinUpdate.Set("1234"),
        )
        val kid = profileRepo.createProfile("Kids", rawPin = "5678")
        coordinator.switchToProfile(kid.id)

        val store = ViewModelStore()
        val vm = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                    ProfileViewModel(
                        profileRepository = profileRepo,
                        sessionCoordinator = coordinator,
                        avatarManager = ProfileAvatarManager(context, OkHttpClient()),
                    ) as T
            },
        )[ProfileViewModel::class.java]
        try {
            ShadowLooper.runUiThreadTasks()

            assertFalse(vm.canModifyOwnerProtected())
            assertFalse(vm.verifyOwnerPinForElevation("0000"))
            assertFalse(vm.canModifyOwnerProtected())
            assertTrue(vm.verifyOwnerPinForElevation("1234"))
            assertTrue(vm.canModifyOwnerProtected())

            vm.clearOwnerElevation()
            assertFalse(vm.canModifyOwnerProtected())

            // 5 consecutive failures trigger 15-second cooldown
            repeat(4) {
                assertFalse(vm.verifyPin(kid.id, "0000"))
                ShadowLooper.runUiThreadTasks()
                assertEquals(0, vm.uiState.value.pinCooldownRemainingSec)
            }
            assertFalse(vm.verifyPin(kid.id, "0000"))
            ShadowLooper.runUiThreadTasks()
            assertEquals(ProfileViewModel.PIN_COOLDOWN_SECONDS, vm.uiState.value.pinCooldownRemainingSec)

            // During cooldown even the correct PIN is rejected
            assertFalse(vm.verifyPin(kid.id, "5678"))
        } finally {
            store.clear()
            ShadowLooper.runUiThreadTasks()
        }
    }
}
