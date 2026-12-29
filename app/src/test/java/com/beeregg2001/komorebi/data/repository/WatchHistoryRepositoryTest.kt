package com.beeregg2001.komorebi.data.repository

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.KonomiApi
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.local.dao.LastChannelDao
import com.beeregg2001.komorebi.data.local.dao.WatchHistoryDao
import com.beeregg2001.komorebi.data.local.entity.LastChannelEntity
import com.beeregg2001.komorebi.data.local.entity.WatchHistoryEntity
import com.beeregg2001.komorebi.data.model.RecordedChannel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import com.beeregg2001.komorebi.data.model.WatchedHistoryItem
import com.beeregg2001.komorebi.data.model.WatchedHistoryPayload
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.ConcurrentHashMap

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class WatchHistoryRepositoryTest {

    private class FakeWatchHistoryDao : WatchHistoryDao {
        private val entries = ConcurrentHashMap<Pair<String, Int>, WatchHistoryEntity>()
        private val flow = MutableStateFlow<List<WatchHistoryEntity>>(emptyList())

        private fun publish() {
            flow.value = entries.values.sortedByDescending { it.watchedAt }
        }

        override suspend fun insertOrUpdate(history: WatchHistoryEntity) {
            entries[history.profileId to history.id] = history
            publish()
        }

        override suspend fun insertOrUpdateAll(histories: List<WatchHistoryEntity>) {
            histories.forEach { entries[it.profileId to it.id] = it }
            publish()
        }

        override fun getAllHistory(profileId: String): Flow<List<WatchHistoryEntity>> =
            flow.map { list ->
                list.filter { it.profileId == profileId }
            }

        override suspend fun getAllHistoryOnce(profileId: String): List<WatchHistoryEntity> =
            entries.values.filter { it.profileId == profileId }.sortedByDescending { it.watchedAt }

        override suspend fun getById(id: Int, profileId: String): WatchHistoryEntity? =
            entries[profileId to id]

        override suspend fun getByIds(ids: List<Int>, profileId: String): List<WatchHistoryEntity> =
            ids.mapNotNull { entries[profileId to it] }

        override suspend fun deleteById(id: Int, profileId: String) {
            entries.remove(profileId to id)
            publish()
        }

        override suspend fun clearForProfile(profileId: String) {
            entries.keys.removeAll { it.first == profileId }
            publish()
        }

        override suspend fun clearAll() {
            entries.clear()
            publish()
        }
    }

    private class FakeLastChannelDao : LastChannelDao {
        val entries = mutableListOf<LastChannelEntity>()

        override suspend fun deleteByNetworkAndServiceId(
            networkId: Long,
            serviceId: Long,
            profileId: String,
        ) {
            entries.removeAll {
                it.profileId == profileId && !it.channelId.startsWith("tif:") &&
                    it.networkId == networkId && it.serviceId == serviceId
            }
        }

        override suspend fun deleteByChannelId(channelId: String, profileId: String) {
            entries.removeAll { it.profileId == profileId && it.channelId == channelId }
        }

        override suspend fun insert(entity: LastChannelEntity) {
            entries.add(entity)
        }

        override fun getLastChannels(profileId: String): Flow<List<LastChannelEntity>> =
            MutableStateFlow(entries.filter { it.profileId == profileId })

        override fun getLastChannelsForBackend(
            tif: Boolean,
            profileId: String,
        ): Flow<List<LastChannelEntity>> = MutableStateFlow(
            entries.filter {
                it.profileId == profileId &&
                    ((tif && it.channelId.startsWith("tif:")) || (!tif && !it.channelId.startsWith("tif:")))
            }
        )

        override suspend fun clearForProfile(profileId: String) {
            entries.removeAll { it.profileId == profileId }
        }

        override suspend fun clearAll() {
            entries.clear()
        }
    }

    private lateinit var server: MockWebServer
    private lateinit var api: KonomiApi
    private lateinit var dao: FakeWatchHistoryDao
    private lateinit var sessionStore: HonomiSessionStore
    private lateinit var repo: WatchHistoryRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val baseUrl = server.url("/").toString().trimEnd('/')
        val okHttp = OkHttpClient.Builder().build()
        api = Retrofit.Builder()
            .baseUrl("$baseUrl/")
            .client(okHttp)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(KonomiApi::class.java)

        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(context)
        dao = FakeWatchHistoryDao()
        sessionStore = HonomiSessionStore(context)
        sessionStore.save(HonomiSession(origin = baseUrl, token = "test-token", userId = 1, userName = "tester"))
        val konomiRepo = KonomiRepository(api, settings, sessionStore, context)
        repo = WatchHistoryRepository(
            apiService = api,
            watchHistoryDao = dao,
            lastChannelDao = FakeLastChannelDao(),
            konomiRepository = konomiRepo,
            sessionStore = sessionStore,
            settingsRepository = settings,
            context = context,
        )
    }

    @After
    fun tearDown() {
        sessionStore.clear()
        server.shutdown()
    }

    private fun entity(id: Int, pos: Double = 120.0, watchedAt: Long = 10_000L) = WatchHistoryEntity(
        id = id,
        title = "Program $id",
        description = "",
        detailJson = null,
        startTime = "2026-12-01T00:00:00+09:00",
        endTime = "2026-12-01T00:30:00+09:00",
        duration = 1800.0,
        videoId = id,
        playbackPosition = pos,
        watchedAt = watchedAt,
    )

    @Test
    fun deleteWatchHistoryDeletesLocallyAndSyncsDeleteToServer() = runBlocking {
        dao.insertOrUpdate(entity(101))
        dao.insertOrUpdate(entity(102))

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"items":[{"video_id":102,"last_playback_position":120.0,"created_at":10.0,"updated_at":10.0}]}""",
            ),
        )

        repo.deleteWatchHistory(101)

        assertNull(dao.getById(101))
        assertEquals(102, dao.getById(102)?.id)
        val recorded = server.takeRequest()
        assertEquals("DELETE", recorded.method)
        assertTrue(recorded.path!!.endsWith("/api/settings/client/watched-history/101"))
    }

    @Test
    fun refreshHistoryFromApiRemovesItemsDeletedOnServer() = runBlocking {
        dao.insertOrUpdate(entity(201))
        dao.insertOrUpdate(entity(202))

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"items":[{"video_id":202,"last_playback_position":120.0,"created_at":10.0,"updated_at":10.0}]}""",
            ),
        )

        repo.refreshHistoryFromApi()

        assertNull(dao.getById(201))
        assertEquals(202, dao.getById(202)?.id)
    }

    @Test
    fun offlineDeleteIsPreservedAcrossRefreshUntilFlushedToServer() = runBlocking {
        dao.insertOrUpdate(entity(301))
        dao.insertOrUpdate(entity(302))

        // First DELETE fails offline (503)
        server.enqueue(MockResponse().setResponseCode(503))
        repo.deleteWatchHistory(301)
        assertNull(dao.getById(301))

        // On reconnect, refreshHistoryFromApi flushes pending DELETE before fetching GET
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"items":[{"video_id":302,"last_playback_position":120.0,"created_at":10.0,"updated_at":10.0}]}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"items":[{"video_id":302,"last_playback_position":120.0,"created_at":10.0,"updated_at":10.0}]}""",
            ),
        )

        repo.refreshHistoryFromApi()

        val firstReq = server.takeRequest() // failed DELETE
        val secondReq = server.takeRequest() // flushed DELETE
        val thirdReq = server.takeRequest() // GET
        assertEquals("DELETE", firstReq.method)
        assertEquals("DELETE", secondReq.method)
        assertTrue(secondReq.path!!.endsWith("/api/settings/client/watched-history/301"))
        assertEquals("GET", thirdReq.method)
        assertNull(dao.getById(301))
        assertEquals(302, dao.getById(302)?.id)
    }

    @Test
    fun `clearWatchHistory with includeCloud false clears local only without calling DELETE`() = kotlinx.coroutines.test.runTest {
        dao.insertOrUpdate(entity(401))
        val result = repo.clearWatchHistory(includeCloud = false)
        assertTrue(result.isSuccess)
        assertNull(dao.getById(401))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `clearWatchHistory with includeCloud true clears local and calls DELETE`() = kotlinx.coroutines.test.runTest {
        dao.insertOrUpdate(entity(402))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"items":[]}"""))

        val result = repo.clearWatchHistory(includeCloud = true)
        assertTrue(result.isSuccess)
        assertNull(dao.getById(402))
        val req = server.takeRequest()
        assertEquals("DELETE", req.method)
        assertTrue(req.path!!.endsWith("/api/settings/client/watched-history"))
    }

    @Test
    fun delayedHomeHistoryCannotReadOrOverwriteTheNewProfile() = runBlocking {
        val owner = repo.activeProfileId.value
        dao.insertOrUpdate(entity(501, pos = 10.0).copy(profileId = owner))
        dao.insertOrUpdate(entity(501, pos = 99.0).copy(profileId = "child"))
        repo.switchProfile("child")
        val old = repo.getHistoryEntitiesByIds(listOf(501), owner).single()
        assertEquals(10.0, old.playbackPosition, 0.01)
        repo.saveAllToLocalHistory(listOf(old.copy(playbackPosition = 20.0)), owner)
        assertEquals(99.0, dao.getById(501, "child")!!.playbackPosition, 0.01)
        assertEquals(10.0, dao.getById(501, owner)!!.playbackPosition, 0.01)
    }

    @Test
    fun `switchProfile isolates local history and clearProfileData removes only target profile`() = runBlocking {
        dao.insertOrUpdate(entity(501, pos = 10.0).copy(profileId = "default"))
        dao.insertOrUpdate(entity(501, pos = 99.0).copy(profileId = "child"))
        dao.insertOrUpdate(entity(502, pos = 42.0).copy(profileId = "child"))

        assertEquals(listOf(501), dao.getAllHistoryOnce("default").map { it.id })
        assertEquals(10.0, repo.getHistoryEntityById(501)?.playbackPosition ?: -1.0, 0.01)

        repo.switchProfile("child")
        assertEquals(99.0, repo.getHistoryEntityById(501)?.playbackPosition ?: -1.0, 0.01)
        assertEquals(42.0, repo.getHistoryEntityById(502)?.playbackPosition ?: -1.0, 0.01)

        repo.clearProfileData("child")
        assertTrue(dao.getAllHistoryOnce("child").isEmpty())
        assertEquals(1, dao.getAllHistoryOnce("default").size)
        assertEquals(10.0, dao.getById(501, "default")?.playbackPosition ?: -1.0, 0.01)
    }

    @Test
    fun `enqueueWatchHistorySave captures profileId at call time and switchProfile does not leak`() = runBlocking {
        val program = RecordedProgram(
            id = 601,
            title = "Delayed Save Program",
            description = "",
            detail = null,
            startTime = "2026-12-01T00:00:00+09:00",
            endTime = "2026-12-01T00:30:00+09:00",
            duration = 1800.0,
            isPartiallyRecorded = false,
            playbackPosition = 0.0,
            recordedVideo = RecordedVideo(
                id = 601,
                status = "Recorded",
                filePath = "/tmp/test.ts",
                recordingStartTime = "2026-12-01T00:00:00+09:00",
                recordingEndTime = "2026-12-01T00:30:00+09:00",
                duration = 1800.0,
                containerFormat = "MPEG-TS",
                videoCodec = "MPEG2",
                audioCodec = "AAC",
                hasKeyFrames = true,
            ),
        )

        repo.enqueueWatchHistorySave(program, 250.0, 1800.0)
        repo.switchProfile("other")

        // Give IO dispatcher a moment to complete or cancel any pending save job
        kotlinx.coroutines.delay(150)

        assertNull(dao.getById(601, "other"))
    }

    @Test
    fun `konomiRepository mylist migrates legacy entries and isolates per profile`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val prefs = context.getSharedPreferences("komorebi_mylist", android.content.Context.MODE_PRIVATE)
        prefs.edit()
            .clear()
            .putString("entries", """[{"type":"RecordedProgram","id":77,"created_at":123.0}]""")
            .commit()

        val settings = SettingsRepository(context)
        val localRepo = KonomiRepository(api, settings, sessionStore, context)

        assertEquals(listOf(77), localRepo.mylistEntries.value.map { it.id })
        org.junit.Assert.assertFalse(prefs.contains("entries"))
        assertTrue(prefs.contains("entries_default"))

        localRepo.switchProfile("child")
        assertTrue(localRepo.mylistEntries.value.isEmpty())
        assertNull(localRepo.currentUser.value)

        sessionStore.clear()
        localRepo.addToMylist(88)
        assertEquals(listOf(88), localRepo.mylistEntries.value.map { it.id })

        localRepo.switchProfile("default")
        assertEquals(listOf(77), localRepo.mylistEntries.value.map { it.id })

        localRepo.clearProfileMylist("child")
        localRepo.switchProfile("child")
        assertTrue(localRepo.mylistEntries.value.isEmpty())

        localRepo.switchProfile("default")
        assertEquals(listOf(77), localRepo.mylistEntries.value.map { it.id })
    }

    @Test
    fun `homeSnapshotCache isolates jellyfin feed per profile`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val cache = HomeSnapshotCache(context)
        cache.clearJellyfinFeed("default")
        cache.clearJellyfinFeed("child")

        val defaultConfig = JellyfinServerConfig(
            url = "http://jellyfin.local:8096",
            userId = "user-default",
            accessToken = "token-default",
            deviceId = "dev-default",
            enabled = true,
        )
        val childConfig = JellyfinServerConfig(
            url = "http://jellyfin.local:8096",
            userId = "user-child",
            accessToken = "token-child",
            deviceId = "dev-child",
            enabled = true,
        )

        val defaultItem = JellyfinVodItem(id = "jf-1", name = "Default Movie", type = "Movie")
        val childItem = JellyfinVodItem(id = "jf-2", name = "Child Cartoon", type = "Movie")

        cache.saveJellyfinFeed(defaultConfig, listOf(defaultItem), emptyList(), emptyList(), profileId = "default")
        cache.saveJellyfinFeed(childConfig, listOf(childItem), emptyList(), emptyList(), profileId = "child")

        assertEquals(listOf("jf-1"), cache.loadJellyfinFeed(defaultConfig, "default")?.resumeItems?.map { it.id })
        assertEquals(listOf("jf-2"), cache.loadJellyfinFeed(childConfig, "child")?.resumeItems?.map { it.id })
        assertNull(cache.loadJellyfinFeed(childConfig, "default"))

        cache.clearJellyfinFeed("child")
        assertNull(cache.loadJellyfinFeed(childConfig, "child"))
        assertEquals(listOf("jf-1"), cache.loadJellyfinFeed(defaultConfig, "default")?.resumeItems?.map { it.id })
    }
}
