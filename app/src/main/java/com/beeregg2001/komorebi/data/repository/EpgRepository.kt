package com.beeregg2001.komorebi.data.repository

import android.content.Context
import android.os.Build
import android.content.pm.PackageManager
import com.beeregg2001.komorebi.data.repository.tif.TifInput
import androidx.annotation.OptIn
import androidx.annotation.RequiresApi
import androidx.media3.common.util.Log
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.data.local.dao.EpgCacheDao
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.local.entity.EpgCacheEntity
import com.beeregg2001.komorebi.data.model.EpgChannel
import com.beeregg2001.komorebi.data.model.EpgChannelWrapper
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class EpgSearchResultItem(
    val program: EpgProgram,
    val channel: EpgChannel
)

@Singleton
class EpgRepository @Inject constructor(
    @ApplicationContext private val context: Context, // ★ 追加: キャッシュディレクトリを使用するためContextを注入
    private val epgProvider: DtvProviderProxy,
    private val settingsRepository: SettingsRepository,
    private val epgCacheDao: EpgCacheDao,
    private val gson: Gson
) {
    private val memoryCache = ConcurrentHashMap<String, List<EpgChannelWrapper>>()
    private val cacheGeneration = AtomicLong()
    private val cacheWriteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cacheWriteJobs = ConcurrentHashMap<String, Job>()
    private val cacheWriteMutexes = ConcurrentHashMap<String, Mutex>()

    fun clearMemoryCache() {
        cacheGeneration.incrementAndGet()
        memoryCache.clear()
        cacheWriteJobs.values.forEach { it.cancel() }
        cacheWriteJobs.clear()
    }

    // ==========================================
    // ★ 高速ファイルキャッシュ処理
    // ==========================================

    @OptIn(UnstableApi::class)
    private suspend fun saveToFileCache(
        channelType: String,
        channels: List<EpgChannelWrapper>,
        expectedGeneration: Long? = null
    ) = withContext(Dispatchers.IO) {
        val mutex = cacheWriteMutexes.computeIfAbsent(channelType) { Mutex() }
        mutex.withLock {
            try {
                if (expectedGeneration != null && cacheGeneration.get() != expectedGeneration) return@withLock
                val cacheFile = java.io.File(context.cacheDir, "epg_cache_${channelType}.json.gz")
                val tempFile = java.io.File(context.cacheDir, "epg_cache_${channelType}.json.gz.tmp.${System.nanoTime()}")
                try {
                    // 直接GZIP圧縮しながら一時ファイルへ書き込む（Base64のオーバーヘッドを削減）
                    java.io.FileOutputStream(tempFile).use { fos ->
                        GZIPOutputStream(fos).use { gzip ->
                            val jsonString = gson.toJson(channels)
                            gzip.write(jsonString.toByteArray(Charsets.UTF_8))
                        }
                    }
                    if (expectedGeneration != null && cacheGeneration.get() != expectedGeneration) {
                        tempFile.delete()
                        return@withLock
                    }
                    if (!tempFile.renameTo(cacheFile)) {
                        tempFile.copyTo(cacheFile, overwrite = true)
                        tempFile.delete()
                    }
                } catch (e: Throwable) {
                    tempFile.delete()
                    throw e
                }

                if (expectedGeneration != null && cacheGeneration.get() != expectedGeneration) return@withLock
                // DBにはメタデータと「FILE_BASED」という文字列だけを保存して2MB制限を回避
                epgCacheDao.insertOrUpdate(
                    EpgCacheEntity(
                        channelType = channelType,
                        dataJson = "FILE_BASED",
                        updatedAt = System.currentTimeMillis()
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("EPG", "File Cache Save Error for $channelType", e)
            }
        }
    }

    @OptIn(UnstableApi::class)
    private suspend fun readFromFileCache(channelType: String): List<EpgChannelWrapper>? = withContext(Dispatchers.IO) {
        try {
            val entity = try {
                epgCacheDao.getCache(channelType)
            } catch (e: android.database.sqlite.SQLiteException) {
                // 古い巨大なBLOBがDBに残っていてクラッシュした場合、握りつぶして新規取得させる
                Log.w("EPG", "Huge legacy DB blob found for $channelType. Ignoring to force refresh.", e)
                return@withContext null
            }

            if (entity == null) return@withContext null

            val cacheFile = java.io.File(context.cacheDir, "epg_cache_${channelType}.json.gz")
            if (!cacheFile.exists()) return@withContext null

            // ファイルから解凍しながら直接文字列として読み込む
            val jsonString = java.io.FileInputStream(cacheFile).use { fis ->
                GZIPInputStream(fis).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }

            val listType = object : TypeToken<List<EpgChannelWrapper>>() {}.type
            return@withContext gson.fromJson(jsonString, listType)

        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("EPG", "File Cache Read Error for $channelType", e)
            return@withContext null
        }
    }

    // ==========================================

    private fun normalizeForSearch(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFKC)
        return normalized.lowercase()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun searchFuturePrograms(
        query: String = "",
        genre: String? = null,
        dateStr: String? = null,
        isLiveOnly: Boolean = false,
        channelName: String? = null
    ): List<EpgSearchResultItem> {
        if (context.checkSelfPermission(TifInput.READ_LISTINGS_PERMISSION) != PackageManager.PERMISSION_GRANTED &&
            memoryCache.values.any { list -> list.any { it.channel.id.startsWith("tif:") } }
        ) {
            memoryCache.clear()
            return emptyList()
        }

        val isOrSearch = query.contains(",") || query.contains("、")
        val delimiters = if (isOrSearch) Regex("[,、]+") else Regex("[\\s]+")
        val keywords =
            query.split(delimiters).map { normalizeForSearch(it.trim()) }.filter { it.isNotBlank() }

        if (keywords.isEmpty() && genre.isNullOrBlank() && dateStr.isNullOrBlank() && channelName.isNullOrBlank() && !isLiveOnly) {
            return emptyList()
        }

        val results = mutableListOf<EpgSearchResultItem>()
        val nowMs = System.currentTimeMillis()

        val targetTvDate = try {
            dateStr?.takeIf { it.isNotBlank() }?.let {
                java.time.LocalDate.parse(it.replace("/", "-"))
            }
        } catch (e: Exception) {
            null
        }

        memoryCache.values.flatten().forEach { wrapper ->
            if (!channelName.isNullOrBlank() && !wrapper.channel.name.contains(
                    channelName,
                    ignoreCase = true
                )
            ) {
                return@forEach
            }

            wrapper.programs.forEach { prog ->
                try {
                    val startTimeMs =
                        OffsetDateTime.parse(prog.start_time).toInstant().toEpochMilli()
                    if (startTimeMs > nowMs) {

                        if (targetTvDate != null) {
                            val startDt = OffsetDateTime.parse(prog.start_time)
                            val base = startDt.withHour(4).withMinute(0).withSecond(0).withNano(0)
                            val tvDate = if (startDt.hour < 4) base.minusDays(1)
                                .toLocalDate() else base.toLocalDate()
                            if (tvDate != targetTvDate) return@forEach
                        }

                        if (!genre.isNullOrBlank()) {
                            val matchGenre = (prog.genres?.any {
                                it.major.contains(genre) || it.middle.contains(genre)
                            } == true) || prog.title.contains(genre)
                            if (!matchGenre) return@forEach
                        }

                        if (isLiveOnly) {
                            val detailText =
                                prog.detail?.entries?.joinToString(" ") { "${it.key} ${it.value}" }
                                    ?: ""
                            val title = prog.title ?: ""
                            val desc = prog.description ?: ""
                            val matchLive =
                                title.contains("[生]") || title.contains("【生】") || title.contains("生中継") || title.contains(
                                    "生放送"
                                ) || title.contains("LIVE", ignoreCase = true) ||
                                        desc.contains("生中継") || desc.contains("生放送") || detailText.contains(
                                    "生中継"
                                ) || detailText.contains("生放送")
                            if (!matchLive) return@forEach
                        }

                        if (keywords.isNotEmpty()) {
                            val detailText =
                                prog.detail?.entries?.joinToString(" ") { "${it.key} ${it.value}" }
                                    ?: ""
                            val combinedDesc =
                                "${wrapper.channel.name} ${prog.title} ${prog.description} $detailText"
                            val normalizedDesc = normalizeForSearch(combinedDesc)

                            val isMatch = if (isOrSearch) {
                                keywords.any { k -> normalizedDesc.contains(k) }
                            } else {
                                keywords.all { k -> normalizedDesc.contains(k) }
                            }
                            if (!isMatch) return@forEach
                        }

                        results.add(EpgSearchResultItem(prog, wrapper.channel))
                    }
                } catch (e: Exception) { /* ignore */
                }
            }
        }

        return results.sortedBy {
            try {
                OffsetDateTime.parse(it.program.start_time).toInstant().toEpochMilli()
            } catch (e: Exception) {
                0L
            }
        }
    }

    fun hasCacheForType(channelType: String): Boolean {
        return memoryCache.containsKey(channelType)
    }

    @OptIn(UnstableApi::class)
    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun fetchAndCacheEpgDataSilently(
        startTime: OffsetDateTime,
        endTime: OffsetDateTime,
        channelType: String
    ) {
        val backend = settingsRepository.backendType.first()
        val generation = cacheGeneration.get()
        val provider = epgProvider.getEpgProvider(backend)
        if (backend == "TIF") {
            val channels = provider.getEpgPrograms(startTime.toString(), endTime.toString(), channelType)
            if (cacheGeneration.get() == generation && settingsRepository.backendType.first() == backend) memoryCache[channelType] = channels
            return
        }
        if (hasCacheForType(channelType)) return

        var isFreshCacheAvailable = false

        // ★修正: DBではなくファイルから読み込む
        val cachedData = readFromFileCache("${backend}_${channelType}")
        if (cacheGeneration.get() != generation) return
        if (cachedData != null) {
            memoryCache[channelType] = cachedData

            val oneDayLater = System.currentTimeMillis() + (24 * 60 * 60 * 1000)
            val isFresh = cachedData.flatMap { it.programs }.any {
                try {
                    OffsetDateTime.parse(it.start_time).toInstant().toEpochMilli() > oneDayLater
                } catch (e: Exception) {
                    false
                }
            }

            if (isFresh) {
                isFreshCacheAvailable = true
            }
        }

        if (isFreshCacheAvailable) return

        try {
            val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
            val startStr = startTime.format(formatter)
            val endStr = endTime.format(formatter)

            val channels = provider.getEpgPrograms(
                startTime = startStr,
                endTime = endStr,
                channelType = channelType
            )
            if (cacheGeneration.get() != generation || settingsRepository.backendType.first() != backend) return
            memoryCache[channelType] = channels

            // ★修正: ファイルへ保存する
            saveToFileCache("${backend}_${channelType}", channels)

        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("EPG", "Silent Fetch Error for $channelType", e)
        }
    }

    @OptIn(UnstableApi::class)
    @RequiresApi(Build.VERSION_CODES.O)
    fun getEpgDataStream(
        startTime: OffsetDateTime,
        endTime: OffsetDateTime,
        channelType: String
    ): Flow<Result<List<EpgChannelWrapper>>> = flow {

        val backend = settingsRepository.backendType.first()
        val generation = cacheGeneration.get()
        val provider = epgProvider.getEpgProvider(backend)
        if (backend == "TIF") {
            try {
                val channels = provider.getEpgPrograms(startTime.toString(), endTime.toString(), channelType)
                if (cacheGeneration.get() != generation || settingsRepository.backendType.first() != backend) return@flow
                memoryCache[channelType] = channels
                emit(Result.success(channels))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (cacheGeneration.get() != generation) return@flow
                memoryCache.clear()
                emit(Result.failure(e))
            }
            return@flow
        }
        memoryCache[channelType]?.let { emit(Result.success(it)) }

        if (memoryCache[channelType] == null) {
            // ★修正: DBではなくファイルから読み込む
            val cachedData = readFromFileCache("${backend}_${channelType}")
            if (cacheGeneration.get() != generation) return@flow
            if (cachedData != null) {
                memoryCache[channelType] = cachedData
                emit(Result.success(cachedData))
            }
        }

        try {
            val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
            val startStr = startTime.format(formatter)
            val endStr = endTime.format(formatter)

            val channels = provider.getEpgPrograms(
                startTime = startStr,
                endTime = endStr,
                channelType = channelType
            )

            if (cacheGeneration.get() != generation || settingsRepository.backendType.first() != backend) return@flow
            memoryCache[channelType] = channels
            emit(Result.success(channels))

            val cacheKey = "${backend}_${channelType}"
            val writeJob = cacheWriteScope.launch(start = CoroutineStart.LAZY) {
                try {
                    // ★修正: ファイルへ保存する
                    saveToFileCache(cacheKey, channels, generation)
                } finally {
                    cacheWriteJobs.remove(cacheKey, coroutineContext[Job])
                }
            }
            cacheWriteJobs.put(cacheKey, writeJob)?.cancel()
            writeJob.start()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e("EPG", "Fetch Error: $startTime to $endTime", e)
            if (memoryCache[channelType] == null) emit(Result.failure(e))
        }
    }

    @OptIn(UnstableApi::class)
    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun fetchEpgData(
        startTime: OffsetDateTime,
        endTime: OffsetDateTime,
        channelType: String? = null
    ): Result<List<EpgChannelWrapper>> {
        return try {
            val formatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
            val startStr = startTime.format(formatter)
            val endStr = endTime.format(formatter)

            val channels = epgProvider.getEpgPrograms(
                startTime = startStr,
                endTime = endStr,
                channelType = channelType
            )
            Result.success(channels)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("EPG", "Fetch Error: $startTime to $endTime", e)
            Result.failure(e)
        }
    }

    suspend fun fetchPinnedChannels(pinnedIds: List<String>): Result<List<EpgChannelWrapper>> {
        return try {
            val channels = epgProvider.getPinnedEpgPrograms(pinnedIds.joinToString(","))
            Result.success(channels)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
