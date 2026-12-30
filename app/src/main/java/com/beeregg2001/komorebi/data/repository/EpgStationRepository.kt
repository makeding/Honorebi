package com.beeregg2001.komorebi.data.repository

import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationApi
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationChannel
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationConfig
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationDataMapper
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationDataMapper.playbackFile
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationDataMapper.toEpgChannelWrappers
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationDataMapper.toRecordedProgram
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationDataMapper.toReservationCondition
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationDataMapper.toReserveItem
import com.beeregg2001.komorebi.data.model.ArchivedComment
import com.beeregg2001.komorebi.data.model.ChannelApiResponse
import com.beeregg2001.komorebi.data.model.EpgChannelWrapper
import com.beeregg2001.komorebi.data.model.RecordedApiResponse
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.ReservationCondition
import com.beeregg2001.komorebi.data.model.ReservationConditionAddRequest
import com.beeregg2001.komorebi.data.model.ReservationConditionUpdateRequest
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.data.model.ReserveRequest
import com.beeregg2001.komorebi.data.model.StreamQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EpgStationRepository private constructor(
    private val api: EpgStationApi,
    private val baseUrlProvider: suspend () -> String,
    private val nowProvider: () -> Long,
    private val preferOriginal: suspend () -> Boolean,
) : LiveProvider, RecordProvider, ReserveProvider, EpgProvider {

    @Inject
    constructor(
        api: EpgStationApi,
        settingsRepository: SettingsRepository,
    ) : this(
        api = api,
        baseUrlProvider = {
            val ip = settingsRepository.epgStationIp.first()
            if (ip.isBlank()) {
                ""
            } else {
                val port = settingsRepository.epgStationPort.first()
                UrlBuilder.formatBaseUrl(ip, port, "http")
            }
        },
        nowProvider = System::currentTimeMillis,
        preferOriginal = { settingsRepository.preferOriginalMpegTs.first() == "ON" },
    )

    companion object {
        private const val PAGE_SIZE = 30
        private const val LIVE_SCHEDULE_WINDOW_MS = 6L * 60L * 60L * 1000L
        private const val DEFAULT_EPG_WINDOW_MS = 24L * 60L * 60L * 1000L
        private const val EPG_LOOKBACK_MS = 60L * 60L * 1000L

        internal fun createForTest(
            api: EpgStationApi,
            baseUrlProvider: suspend () -> String,
            nowProvider: () -> Long = System::currentTimeMillis,
            preferOriginal: suspend () -> Boolean = { false },
        ): EpgStationRepository = EpgStationRepository(api, baseUrlProvider, nowProvider, preferOriginal)
    }

    @Volatile
    private var cachedChannels: List<EpgStationChannel> = emptyList()

    @Volatile
    private var cachedConfig: EpgStationConfig? = null

    private suspend fun requireBaseUrl(): String {
        val baseUrl = baseUrlProvider().trimEnd('/')
        if (baseUrl.isBlank()) {
            throw IllegalStateException("EPGStation の接続先が設定されていません。")
        }
        return baseUrl
    }

    private suspend fun getChannelMap(forceRefresh: Boolean = false): Map<Long, EpgStationChannel> {
        val list = if (forceRefresh || cachedChannels.isEmpty()) {
            runCatching { api.getChannels() }
                .onSuccess { cachedChannels = it }
                .onFailure { if (it is CancellationException) throw it }
                .getOrElse { cachedChannels }
        } else {
            cachedChannels
        }
        return list.associateBy { it.id }
    }

    suspend fun getLiveStreamQualities(): List<StreamQuality> {
        val config = api.getConfig().also { cachedConfig = it }
        return config.streamConfig?.live?.ts?.m2ts.orEmpty().mapIndexed { index, mode ->
            StreamQuality(label = mode.name, value = index.toString(), isRawTs = mode.isUnconverted)
        }
    }

    private suspend fun resolveLiveStreamMode(quality: String): Int {
        quality.toIntOrNull()?.let { return it.coerceAtLeast(0) }
        val config = cachedConfig ?: runCatching { api.getConfig() }
            .onSuccess { cachedConfig = it }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
        val modes = config?.streamConfig?.live?.ts?.m2ts.orEmpty()
        val matchedIndex = modes.indexOfFirst { it.name.equals(quality, ignoreCase = true) }
        return if (matchedIndex >= 0) matchedIndex else 0
    }

    private fun scheduleTypes(selected: String? = null) =
        listOf("GR", "GR-ALT", "BS", "CS", "SKY", "BS4K").associateWith { type ->
            selected == null || type.removeSuffix("-ALT").equals(selected, ignoreCase = true)
        }

    private fun normalizeChannelId(channelId: String): String =
        channelId.removePrefix("epgstation_")

    // ========================================================================
    // LiveProvider
    // ========================================================================

    override suspend fun getChannels(): ChannelApiResponse = coroutineScope {
        val now = nowProvider()
        val channelsDeferred = async { api.getChannels() }
        val schedulesDeferred = async {
            runCatching {
                api.getSchedules(
                    startAt = now,
                    endAt = now + LIVE_SCHEDULE_WINDOW_MS,
                    types = scheduleTypes(),
                    isHalfWidth = false,
                )
            }.onFailure { if (it is CancellationException) throw it }
                .getOrElse {
                    runCatching { api.getBroadcastingSchedules(isHalfWidth = false) }
                        .onFailure { err -> if (err is CancellationException) throw err }
                        .getOrDefault(emptyList())
                }
        }
        val channels = channelsDeferred.await().also { cachedChannels = it }
        val schedules = schedulesDeferred.await()
        EpgStationDataMapper.toChannelApiResponse(channels, schedules, now)
    }

    override suspend fun getLiveStreamUrl(
        channelId: String,
        quality: String,
        streamNumber: Int,
    ): String {
        val baseUrl = requireBaseUrl()
        val normalizedId = normalizeChannelId(channelId)
        val mode = resolveLiveStreamMode(quality)
        return "$baseUrl/api/streams/live/$normalizedId/m2ts?mode=$mode"
    }

    override suspend fun getChannelLogoUrl(channelId: String): String {
        val baseUrl = baseUrlProvider().trimEnd('/')
        if (baseUrl.isBlank()) return ""
        val normalizedId = normalizeChannelId(channelId)
        return "$baseUrl/api/channels/$normalizedId/logo"
    }

    // ========================================================================
    // RecordProvider
    // ========================================================================

    override suspend fun getRecordedPrograms(
        page: Int,
        order: String,
        channelId: String?,
        genre: String?,
    ): RecordedApiResponse = coroutineScope {
        val baseUrl = baseUrlProvider().trimEnd('/')
        val offset = (page - 1).coerceAtLeast(0) * PAGE_SIZE
        val reverse = order.equals("asc", ignoreCase = true)
        val parsedChannelId = channelId?.let(::normalizeChannelId)?.toLongOrNull()
        val genreCode = EpgStationDataMapper.resolveMajorGenreCode(genre)

        val channelsDeferred = async { getChannelMap() }
        val recordedDeferred = async {
            api.getRecordedPrograms(
                isHalfWidth = false,
                offset = offset,
                limit = PAGE_SIZE,
                reverse = reverse,
                channelId = parsedChannelId,
                genre = genreCode,
            )
        }
        val channels = channelsDeferred.await()
        val response = recordedDeferred.await()
        val original = preferOriginal()
        RecordedApiResponse(
            total = response.total,
            recordedPrograms = response.records.map { it.toRecordedProgram(channels, baseUrl, original) },
        )
    }

    override suspend fun getRecordedProgram(videoId: Int): Result<RecordedProgram> = try {
        val baseUrl = baseUrlProvider().trimEnd('/')
        coroutineScope {
            val channelsDeferred = async { getChannelMap() }
            val itemDeferred = async { api.getRecordedProgram(videoId, isHalfWidth = false) }
            val channels = channelsDeferred.await()
            val item = itemDeferred.await()
            Result.success(item.toRecordedProgram(channels, baseUrl, preferOriginal()))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception("録画番組詳細の取得に失敗しました。\n[詳細]: ${e.message}", e))
    }

    override suspend fun searchRecordedPrograms(
        keyword: String,
        page: Int,
        order: String,
    ): RecordedApiResponse = coroutineScope {
        val baseUrl = baseUrlProvider().trimEnd('/')
        val offset = (page - 1).coerceAtLeast(0) * PAGE_SIZE
        val reverse = order.equals("asc", ignoreCase = true)

        val channelsDeferred = async { getChannelMap() }
        val recordedDeferred = async {
            api.getRecordedPrograms(
                isHalfWidth = false,
                offset = offset,
                limit = PAGE_SIZE,
                reverse = reverse,
                keyword = keyword.takeIf { it.isNotBlank() },
            )
        }
        val channels = channelsDeferred.await()
        val response = recordedDeferred.await()
        val original = preferOriginal()
        RecordedApiResponse(
            total = response.total,
            recordedPrograms = response.records.map { it.toRecordedProgram(channels, baseUrl, original) },
        )
    }

    override suspend fun getRecordStreamUrl(
        videoId: Int,
        quality: String,
        sessionId: String,
        offsetSeconds: Double,
        isRecording: Boolean,
    ): String {
        val baseUrl = requireBaseUrl()
        val item = api.getRecordedProgram(videoId, isHalfWidth = false)
        val file = item.playbackFile(getChannelMap(), preferOriginal())
            ?: throw IOException("EPGStation に再生可能な録画ファイルがありません。")
        val url = "$baseUrl/api/videos/${file.id}"
        return if (file.type == "ts") "$url?isDownload=true" else url
    }

    override suspend fun getStreamQualities(): List<StreamQuality> =
        listOf(StreamQuality.originalMpegTs())

    override suspend fun getArchivedJikkyo(videoId: Int): Result<List<ArchivedComment>> =
        Result.success(emptyList())

    @UnstableApi
    override suspend fun keepAlive(videoId: Int, quality: String, sessionId: String) {
        // Direct HTTP Range playback via /api/videos/{videoFileId} does not use a server session.
    }

    override suspend fun getTiledThumbnailUrl(videoId: Int): String? = null

    // ========================================================================
    // ReserveProvider
    // ========================================================================

    override suspend fun getReserves(): Result<List<ReserveItem>> = try {
        val now = nowProvider()
        coroutineScope {
            val channelsDeferred = async { getChannelMap() }
            val reservesDeferred = async { api.getReserves(limit = 1000, isHalfWidth = false) }
            val channels = channelsDeferred.await()
            val response = reservesDeferred.await()
            Result.success(response.reserves.map { it.toReserveItem(channels, now) })
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception("予約一覧の取得に失敗しました。\n[詳細]: ${e.message}", e))
    }

    override suspend fun addReserve(request: ReserveRequest): Result<Unit> = try {
        val payload = EpgStationDataMapper.toAddReserveRequest(request)
        val response = api.addReserve(payload)
        if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code()} ${response.errorBody()?.string().orEmpty()}".trim())
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception("予約の追加に失敗しました。\n[詳細]: ${e.message}", e))
    }

    override suspend fun updateReserve(reservationId: Int, request: ReserveRequest): Result<Unit> = try {
        val payload = EpgStationDataMapper.toUpdateReserveRequest(request)
        val response = api.updateReserve(reservationId, payload)
        if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code()} ${response.errorBody()?.string().orEmpty()}".trim())
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception("予約の更新に失敗しました。\n[詳細]: ${e.message}", e))
    }

    override suspend fun deleteReservation(reservationId: Int): Result<Unit> = try {
        val response = api.deleteReserve(reservationId)
        if (!response.isSuccessful && response.code() != 404) {
            throw IOException("HTTP ${response.code()} ${response.errorBody()?.string().orEmpty()}".trim())
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception("予約の削除に失敗しました。\n[詳細]: ${e.message}", e))
    }

    override suspend fun getReservationConditions(): Result<List<ReservationCondition>> = try {
        coroutineScope {
            val channelsDeferred = async { getChannelMap() }
            val rulesDeferred = async { api.getRules(limit = 1000) }
            val channels = channelsDeferred.await()
            val response = rulesDeferred.await()
            Result.success(response.rules.map { it.toReservationCondition(channels) })
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception("自動録画ルールの取得に失敗しました。\n[詳細]: ${e.message}", e))
    }

    override suspend fun addReservationCondition(request: ReservationConditionAddRequest): Result<Unit> = try {
        val channels = getChannelMap().values.toList()
        val payload = EpgStationDataMapper.toRuleAddRequest(request, channels)
        val response = api.addRule(payload)
        if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code()} ${response.errorBody()?.string().orEmpty()}".trim())
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception("自動録画ルールの追加に失敗しました。\n[詳細]: ${e.message}", e))
    }

    override suspend fun updateReservationCondition(
        conditionId: Int,
        request: ReservationConditionUpdateRequest,
    ): Result<ReservationCondition> = try {
        val channelsById = getChannelMap()
        val payload = EpgStationDataMapper.toRuleUpdateRequest(request, channelsById.values.toList())
        val response = api.updateRule(conditionId, payload)
        if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code()} ${response.errorBody()?.string().orEmpty()}".trim())
        }
        val updated = api.getRule(conditionId)
        Result.success(updated.toReservationCondition(channelsById))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception("自動録画ルールの更新に失敗しました。\n[詳細]: ${e.message}", e))
    }

    override suspend fun deleteReservationCondition(conditionId: Int): Result<Unit> = try {
        val response = api.deleteRule(conditionId)
        if (!response.isSuccessful && response.code() != 404) {
            throw IOException("HTTP ${response.code()} ${response.errorBody()?.string().orEmpty()}".trim())
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception("自動録画ルールの削除に失敗しました。\n[詳細]: ${e.message}", e))
    }

    // ========================================================================
    // EpgProvider
    // ========================================================================

    override suspend fun getEpgPrograms(
        startTime: String?,
        endTime: String?,
        channelType: String?,
    ): List<EpgChannelWrapper> {
        val now = nowProvider()
        val startMs = EpgStationDataMapper.parseIsoToEpochMs(startTime) ?: (now - EPG_LOOKBACK_MS)
        val endMs = EpgStationDataMapper.parseIsoToEpochMs(endTime) ?: (startMs + DEFAULT_EPG_WINDOW_MS)
        val schedules = api.getSchedules(
            startAt = startMs,
            endAt = endMs,
            isHalfWidth = false,
            types = scheduleTypes(channelType),
        )
        return toEpgChannelWrappers(schedules, channelType)
    }

    override suspend fun getPinnedEpgPrograms(pinnedChannelIds: String): List<EpgChannelWrapper> {
        val ids = pinnedChannelIds.split(",")
            .map { normalizeChannelId(it.trim()) }
            .filter { it.isNotEmpty() }
            .toSet()
        if (ids.isEmpty()) return emptyList()
        return getEpgPrograms().filter { it.channel.id in ids }
    }
}
