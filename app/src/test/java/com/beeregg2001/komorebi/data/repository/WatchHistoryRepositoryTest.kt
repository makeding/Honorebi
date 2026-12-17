package com.beeregg2001.komorebi.data.repository

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.KonomiApi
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
        val entries = ConcurrentHashMap<Int, WatchHistoryEntity>()
        private val flow = MutableStateFlow<List<WatchHistoryEntity>>(emptyList())

        private fun publish() {
            flow.value = entries.values.sortedByDescending { it.watchedAt }
        }

        override suspend fun insertOrUpdate(history: WatchHistoryEntity) {
            entries[history.id] = history
            publish()
        }

        override suspend fun insertOrUpdateAll(histories: List<WatchHistoryEntity>) {
            histories.forEach { entries[it.id] = it }
            publish()
        }

        override fun getAllHistory(): Flow<List<WatchHistoryEntity>> = flow

        override suspend fun getAllHistoryOnce(): List<WatchHistoryEntity> =
            entries.values.sortedByDescending { it.watchedAt }

        override suspend fun getById(id: Int): WatchHistoryEntity? = entries[id]

        override suspend fun getByIds(ids: List<Int>): List<WatchHistoryEntity> =
            ids.mapNotNull { entries[it] }

        override suspend fun deleteById(id: Int) {
            entries.remove(id)
            publish()
        }

        override suspend fun clearAll() {
            entries.clear()
            publish()
        }
    }

    private class FakeLastChannelDao : LastChannelDao {
        override suspend fun deleteByNetworkAndServiceId(networkId: Long, serviceId: Long) = Unit
        override suspend fun deleteByChannelId(channelId: String) = Unit
        override suspend fun insert(entity: LastChannelEntity) = Unit
        override fun getLastChannels(): Flow<List<LastChannelEntity>> = MutableStateFlow(emptyList())
        override fun getLastChannelsForBackend(tif: Boolean): Flow<List<LastChannelEntity>> =
            MutableStateFlow(emptyList())
        override suspend fun clearAll() = Unit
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
}
