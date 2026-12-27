package com.beeregg2001.komorebi.data.repository

import android.util.Log
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinChannelMergePolicy
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinChannelOwnership
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinClientRepository
// ★ 追加: 分割された新しいEDCBリポジトリ群をインポート
import com.beeregg2001.komorebi.data.repository.edcb.EdcbLiveRepository
import com.beeregg2001.komorebi.data.repository.edcb.EdcbRecordRepository
import com.beeregg2001.komorebi.data.repository.edcb.EdcbReserveRepository
import com.beeregg2001.komorebi.data.repository.edcb.EdcbEpgRepository
import com.beeregg2001.komorebi.data.repository.tif.TifRepository
import com.beeregg2001.komorebi.data.repository.mirakurun.MirakurunEpgRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeoutException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * ユーザーの設定（SettingsRepository）に応じて、リクエストを適切なバックエンド（Repository）に
 * 動的にルーティングする「代理人（Proxy）」クラスです。
 */
@Singleton
class DtvProviderProxy @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val konomiRepository: dagger.Lazy<KonomiRepository>,
    private val mirakurunLiveRepository: dagger.Lazy<MirakurunLiveRepository>,
    private val mirakurunEpgRepository: dagger.Lazy<MirakurunEpgRepository>,
    private val epgStationRepository: dagger.Lazy<EpgStationRepository>,
    // ★ 修正: 旧 EdcbRepository を削除し、分割した4つのRepositoryをInjectする
    private val edcbLiveRepository: dagger.Lazy<EdcbLiveRepository>,
    private val edcbRecordRepository: dagger.Lazy<EdcbRecordRepository>,
    private val edcbReserveRepository: dagger.Lazy<EdcbReserveRepository>,
    private val edcbEpgRepository: dagger.Lazy<EdcbEpgRepository>,
    private val tifRepository: dagger.Lazy<TifRepository>,
    private val jellyfinClientRepository: dagger.Lazy<JellyfinClientRepository>,
) : LiveProvider, RecordProvider, ReserveProvider, EpgProvider, OnAirProvider {

    private val channelOwnership = ConcurrentHashMap<String, JellyfinChannelOwnership>()

    @Volatile
    internal var directJellyfinChannelsTimeoutMs: Long = DIRECT_JELLYFIN_CHANNELS_TIMEOUT_MS

    internal fun ownershipFor(channelId: String): JellyfinChannelOwnership? = channelOwnership[channelId]

    private fun shouldRouteToDirectJellyfin(
        channelId: String,
        jellyfinConfig: JellyfinServerConfig,
    ): Boolean {
        if (!jellyfinConfig.isReady) return false
        val ownership = channelOwnership[channelId]
        if (ownership == JellyfinChannelOwnership.DIRECT_JELLYFIN) return true
        if (ownership == JellyfinChannelOwnership.HONOMITV_PROXY) return false
        return channelId.startsWith(JellyfinClientRepository.JELLYFIN_ID_PREFIX, ignoreCase = true)
    }

    // --- ルーティングロジック（インターフェースごとに特化） ---

    private suspend fun getLiveProvider(): LiveProvider {
        return when (settingsRepository.backendType.first()) {
            "MIRAKURUN_ONLY" -> mirakurunLiveRepository.get()
            "TIF" -> tifRepository.get()
            "EDCB" -> edcbLiveRepository.get()
            "EPGSTATION" -> epgStationRepository.get()
            else -> konomiRepository.get()
        }
    }

    private suspend fun getRecordProvider(): RecordProvider {
        return when (settingsRepository.backendType.first()) {
            "TIF" -> tifRepository.get()
            "EDCB" -> edcbRecordRepository.get()
            "EPGSTATION" -> epgStationRepository.get()
            else -> konomiRepository.get()
        }
    }

    private suspend fun getReserveProvider(): ReserveProvider {
        return when (settingsRepository.backendType.first()) {
            "TIF" -> tifRepository.get()
            "EDCB" -> edcbReserveRepository.get()
            "EPGSTATION" -> epgStationRepository.get()
            else -> konomiRepository.get()
        }
    }

    private suspend fun getEpgProvider(): EpgProvider {
        return getEpgProvider(settingsRepository.backendType.first())
    }

    internal fun getEpgProvider(backend: String): EpgProvider {
        return when (backend) {
            "MIRAKURUN_ONLY" -> mirakurunEpgRepository.get()
            "TIF" -> tifRepository.get()
            "EDCB" -> edcbEpgRepository.get()
            "EPGSTATION" -> epgStationRepository.get()
            else -> konomiRepository.get()
        }
    }

    private suspend fun getOnAirProvider(): OnAirProvider {
        return when (settingsRepository.backendType.first()) {
            "KONOMITV" -> konomiRepository.get()
            else -> throw OnAirUnsupportedException()
        }
    }

    // ========================================================================
    // LiveProvider (ライブ視聴関連)
    // ========================================================================

    private suspend fun fetchPrimaryChannels(): ChannelApiResponse {
        return try {
            getLiveProvider().getChannels()
        } catch (e: NotImplementedError) {
            Log.w("DtvProviderProxy", "getChannels is not implemented in active backend. Skipping.")
            ChannelApiResponse()
        }
    }

    override suspend fun getChannels(): ChannelApiResponse {
        val jellyfinConfig = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
        if (!jellyfinConfig.isReady) {
            val honomiResponse = fetchPrimaryChannels()
            val merged = JellyfinChannelMergePolicy.merge(honomiResponse, directJellyfinResult = null)
            channelOwnership.clear()
            channelOwnership.putAll(merged.ownershipByChannelId)
            return merged.response
        }

        val primaryConfigured = settingsRepository.isPrimaryBackendConfigured()
        val (honomiResponse, directResult) = coroutineScope {
            val primaryDeferred = async {
                if (primaryConfigured) fetchPrimaryChannels() else ChannelApiResponse()
            }
            val directDeferred = async {
                if (primaryConfigured) {
                    val timeoutMs = directJellyfinChannelsTimeoutMs
                    withTimeoutOrNull(timeoutMs) {
                        jellyfinClientRepository.get().getChannels(jellyfinConfig)
                    } ?: run {
                        Log.w(
                            "DtvProviderProxy",
                            "Direct Jellyfin getChannels timed out after ${timeoutMs}ms; keeping primary channels.",
                        )
                        Result.failure(
                            TimeoutException("Jellyfin チャンネル取得がタイムアウトしました (${timeoutMs}ms)"),
                        )
                    }
                } else {
                    jellyfinClientRepository.get().getChannels(jellyfinConfig)
                }
            }
            primaryDeferred.await() to directDeferred.await()
        }

        val merged = JellyfinChannelMergePolicy.merge(honomiResponse, directResult)
        channelOwnership.clear()
        channelOwnership.putAll(merged.ownershipByChannelId)
        return merged.response
    }

    override suspend fun getLiveStreamUrl(
        channelId: String,
        quality: String,
        streamNumber: Int
    ): String {
        // ★ 修正: 以前は全ての例外を空文字に握り潰していたため、EDCB側が組み立てた
        // 「EDCBの接続設定を確認してください」等の原因を特定できるメッセージが失われ、
        // 呼び出し元(LivePlayerViewModel)では常に汎用的な
        // 「HLSトランスコードの開始に失敗しました」としか表示されなかった。
        // 呼び出し元は既にこのメソッドの例外を受け止めて再生エラーとして表示する処理を
        // 持っているため、ここでは握り潰さずそのまま伝搬させる。
        return getLiveProvider().getLiveStreamUrl(channelId, quality, streamNumber)
    }

    // ネットテレビのセッションは Direct Jellyfin が優先、未該当は HonomiTV が所有する。
    override suspend fun createLiveStreamSession(channelId: String, config: BackendConfig): LiveStreamSessionLease {
        val jellyfinConfig = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
        if (shouldRouteToDirectJellyfin(channelId, jellyfinConfig)) {
            return jellyfinClientRepository.get().openLiveStream(jellyfinConfig, channelId)
        }
        return konomiRepository.get().createLiveStreamSession(channelId, config)
    }

    override suspend fun getChannelLogoUrl(channelId: String): String {
        return try {
            val jellyfinConfig = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
            if (shouldRouteToDirectJellyfin(channelId, jellyfinConfig)) {
                jellyfinClientRepository.get().getChannelLogoUrl(jellyfinConfig, channelId)
            } else {
                getLiveProvider().getChannelLogoUrl(channelId)
            }
        } catch (e: Exception) {
            Log.w("DtvProviderProxy", "getChannelLogoUrl failed or not implemented. Skipping.")
            ""
        }
    }

    // ========================================================================
    // RecordProvider (録画視聴関連)
    // ========================================================================

    override suspend fun getRecordedPrograms(
        page: Int,
        order: String,
        channelId: String?,
        genre: String?
    ) =
        getRecordProvider().getRecordedPrograms(page, order, channelId, genre)

    override suspend fun getRecordedProgram(videoId: Int) =
        getRecordProvider().getRecordedProgram(videoId)

    override suspend fun searchRecordedPrograms(keyword: String, page: Int, order: String) =
        getRecordProvider().searchRecordedPrograms(keyword, page, order)

    override suspend fun getRecordedProgramsBySeries(seriesId: Int, page: Int, order: String) =
        getRecordProvider().getRecordedProgramsBySeries(seriesId, page, order)

    override suspend fun getSeriesList(page: Int, order: String) =
        getRecordProvider().getSeriesList(page, order)

    override suspend fun getOnAirSeries() = getOnAirProvider().getOnAirSeries()

    override suspend fun getSeriesSummary(seriesId: Int) =
        getOnAirProvider().getSeriesSummary(seriesId)

    override suspend fun getRecordStreamUrl(
        videoId: Int,
        quality: String,
        sessionId: String,
        offsetSeconds: Double,
        isRecording: Boolean
    ) =
        getRecordProvider().getRecordStreamUrl(videoId, quality, sessionId, offsetSeconds, isRecording)

    override suspend fun getArchivedJikkyo(videoId: Int) =
        getRecordProvider().getArchivedJikkyo(videoId)

    override suspend fun getChaseJikkyoWatchSessionUrl(program: RecordedProgram) =
        getRecordProvider().getChaseJikkyoWatchSessionUrl(program)

    @UnstableApi
    override suspend fun keepAlive(videoId: Int, quality: String, sessionId: String) {
        getRecordProvider().keepAlive(videoId, quality, sessionId)
    }

    override suspend fun getTiledThumbnailUrl(videoId: Int): String? =
        getRecordProvider().getTiledThumbnailUrl(videoId)

    override suspend fun getStreamQualities(): List<StreamQuality> =
        getRecordProvider().getStreamQualities()

    // ========================================================================
    // ReserveProvider (録画予約関連)
    // ========================================================================

    override suspend fun getReserves() =
        getReserveProvider().getReserves()

    override suspend fun addReserve(request: ReserveRequest) =
        getReserveProvider().addReserve(request)

    override suspend fun updateReserve(reservationId: Int, request: ReserveRequest) =
        getReserveProvider().updateReserve(reservationId, request)

    override suspend fun deleteReservation(reservationId: Int) =
        getReserveProvider().deleteReservation(reservationId)

    override suspend fun getReservationConditions() =
        getReserveProvider().getReservationConditions()

    override suspend fun addReservationCondition(request: ReservationConditionAddRequest) =
        getReserveProvider().addReservationCondition(request)

    override suspend fun updateReservationCondition(
        conditionId: Int,
        request: ReservationConditionUpdateRequest
    ) =
        getReserveProvider().updateReservationCondition(conditionId, request)

    override suspend fun deleteReservationCondition(conditionId: Int) =
        getReserveProvider().deleteReservationCondition(conditionId)

    // ========================================================================
    // EpgProvider (番組表関連)
    // ========================================================================

    override suspend fun getEpgPrograms(
        startTime: String?,
        endTime: String?,
        channelType: String?
    ): List<EpgChannelWrapper> {
        val jellyfinConfig = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
        val includeDirectJellyfin = jellyfinConfig.isReady &&
            (channelType == null || channelType.equals(JellyfinClientRepository.CHANNEL_TYPE_IPTV, ignoreCase = true))
        if (!includeDirectJellyfin) {
            return getEpgProvider().getEpgPrograms(startTime, endTime, channelType)
        }

        val primaryConfigured = settingsRepository.isPrimaryBackendConfigured()
        val resolvedStartTime = startTime?.takeIf { it.isNotBlank() } ?: OffsetDateTime.now().toString()
        val (primaryWrappers, directResult) = coroutineScope {
            val primaryDeferred = async {
                if (primaryConfigured) getEpgProvider().getEpgPrograms(startTime, endTime, channelType)
                else emptyList()
            }
            val directDeferred = async {
                jellyfinClientRepository.get().getPrograms(
                    config = jellyfinConfig,
                    startTime = resolvedStartTime,
                    endTime = endTime,
                )
            }
            primaryDeferred.await() to directDeferred.await()
        }

        val directWrappers = if (directResult.isSuccess) {
            directResult.getOrThrow()
        } else {
            if (!primaryConfigured) {
                throw directResult.exceptionOrNull()!!
            }
            Log.w("DtvProviderProxy", "Direct Jellyfin EPG fetch failed; keeping primary EPG.", directResult.exceptionOrNull())
            return primaryWrappers
        }

        return mergeEpgPrograms(primaryWrappers, directWrappers)
    }

    internal fun mergeEpgPrograms(
        primaryWrappers: List<EpgChannelWrapper>,
        directWrappers: List<EpgChannelWrapper>,
    ): List<EpgChannelWrapper> {
        if (directWrappers.isEmpty()) return primaryWrappers
        val directById = directWrappers.associateBy { JellyfinChannelMergePolicy.normalizePrimaryKey(it.channel.id) }
        val consumedDirectKeys = mutableSetOf<String>()
        val merged = mutableListOf<EpgChannelWrapper>()

        for (primary in primaryWrappers) {
            val key = JellyfinChannelMergePolicy.normalizePrimaryKey(primary.channel.id)
            val direct = directById[key]
            if (direct != null && consumedDirectKeys.add(key)) {
                val enrichedChannel = direct.channel.copy(
                    name = direct.channel.name.ifBlank { primary.channel.name },
                    channel_number = direct.channel.channel_number.ifBlank { primary.channel.channel_number },
                )
                merged.add(direct.copy(channel = enrichedChannel))
            } else {
                merged.add(primary)
            }
        }

        for (direct in directWrappers) {
            val key = JellyfinChannelMergePolicy.normalizePrimaryKey(direct.channel.id)
            if (consumedDirectKeys.add(key)) {
                merged.add(direct)
            }
        }
        return merged
    }

    override suspend fun getPinnedEpgPrograms(pinnedChannelIds: String) =
        getEpgProvider().getPinnedEpgPrograms(pinnedChannelIds)

    companion object {
        internal const val DIRECT_JELLYFIN_CHANNELS_TIMEOUT_MS = 3_000L
    }
}
