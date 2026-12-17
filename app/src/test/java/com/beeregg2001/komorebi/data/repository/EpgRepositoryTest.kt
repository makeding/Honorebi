package com.beeregg2001.komorebi.data.repository

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.local.dao.EpgCacheDao
import com.beeregg2001.komorebi.data.local.entity.EpgCacheEntity
import com.beeregg2001.komorebi.data.model.EpgChannel
import com.beeregg2001.komorebi.data.model.EpgChannelWrapper
import com.google.gson.Gson
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Singleton
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class EpgRepositoryTest {

    private class FakeEpgCacheDao : EpgCacheDao {
        val entries = ConcurrentHashMap<String, EpgCacheEntity>()

        override suspend fun insertOrUpdate(cache: EpgCacheEntity) {
            entries[cache.channelType] = cache
        }

        override suspend fun getCache(channelType: String): EpgCacheEntity? = entries[channelType]

        override suspend fun clearAll() {
            entries.clear()
        }
    }

    private fun createRepository(dao: FakeEpgCacheDao = FakeEpgCacheDao()): Pair<EpgRepository, File> {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(context)
        val proxy = DtvProviderProxy(
            settingsRepository = settings,
            konomiRepository = dagger.Lazy { error("unused") },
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
        return EpgRepository(context, proxy, settings, dao, Gson()) to context.cacheDir
    }

    @Test
    fun repositoryIsAnnotatedAsSingleton() {
        assertTrue(EpgRepository::class.java.isAnnotationPresent(Singleton::class.java))
    }

    @Test
    fun concurrentFileCacheWritesSerializeCleanlyWithoutTempFileLeaks() = runBlocking {
        val dao = FakeEpgCacheDao()
        val (repo, cacheDir) = createRepository(dao)
        val channelType = "EDCB_GR_CONCURRENT"
        val saveMethod = EpgRepository::class.java.getDeclaredMethod(
            "saveToFileCache",
            String::class.java,
            List::class.java,
            java.lang.Long::class.java,
            Continuation::class.java,
        ).apply { isAccessible = true }
        val readMethod = EpgRepository::class.java.getDeclaredMethod(
            "readFromFileCache",
            String::class.java,
            Continuation::class.java,
        ).apply { isAccessible = true }

        val payloads = (1..8).map { index ->
            listOf(
                EpgChannelWrapper(
                    channel = EpgChannel(
                        id = "GR$index",
                        display_channel_id = "gr$index",
                        type = "GR",
                        name = "Channel $index",
                    ),
                    programs = emptyList(),
                ),
            )
        }

        payloads.map { payload ->
            async {
                suspendCoroutineUninterceptedOrReturn<Any?> { cont ->
                    saveMethod.invoke(repo, channelType, payload, null, cont)
                }
            }
        }.awaitAll()

        val tempFiles = cacheDir.listFiles { _, name ->
            name.startsWith("epg_cache_${channelType}.json.gz.tmp.")
        }.orEmpty()
        assertTrue("Expected no leftover .tmp files, found ${tempFiles.map { it.name }}", tempFiles.isEmpty())
        assertEquals("FILE_BASED", dao.getCache(channelType)?.dataJson)

        @Suppress("UNCHECKED_CAST")
        val decoded = suspendCoroutineUninterceptedOrReturn<List<EpgChannelWrapper>?> { cont ->
            readMethod.invoke(repo, channelType, cont)
        }
        assertNotNull(decoded)
        assertEquals(1, decoded!!.size)
        assertTrue(decoded.single().channel.name.startsWith("Channel "))
    }

    @Test
    fun clearMemoryCacheFencesStaleGenerationWrites() = runBlocking {
        val dao = FakeEpgCacheDao()
        val (repo, cacheDir) = createRepository(dao)
        val channelType = "EDCB_BS_FENCE"
        File(cacheDir, "epg_cache_${channelType}.json.gz").delete()

        val genField = EpgRepository::class.java.getDeclaredField("cacheGeneration").apply {
            isAccessible = true
        }
        val staleGeneration = (genField.get(repo) as java.util.concurrent.atomic.AtomicLong).get()
        repo.clearMemoryCache()

        val saveMethod = EpgRepository::class.java.getDeclaredMethod(
            "saveToFileCache",
            String::class.java,
            List::class.java,
            java.lang.Long::class.java,
            Continuation::class.java,
        ).apply { isAccessible = true }

        val payload = listOf(
            EpgChannelWrapper(
                channel = EpgChannel(
                    id = "BS1",
                    display_channel_id = "bs1",
                    type = "BS",
                    name = "Stale BS",
                ),
                programs = emptyList(),
            ),
        )
        suspendCoroutineUninterceptedOrReturn<Any?> { cont ->
            saveMethod.invoke(repo, channelType, payload, java.lang.Long.valueOf(staleGeneration), cont)
        }

        assertEquals(null, dao.getCache(channelType))
        assertTrue(!File(cacheDir, "epg_cache_${channelType}.json.gz").exists())
    }
}
