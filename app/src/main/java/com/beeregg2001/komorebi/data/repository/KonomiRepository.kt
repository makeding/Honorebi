package com.beeregg2001.komorebi.data.repository

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.HistorySyncBackendTarget
import com.beeregg2001.komorebi.data.api.KonomiApi
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.jikkyo.isKouhakuSimulcast
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.model.*
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "Komorebi_Repo"

/**
 * KonomiTVバックエンド（API）との通信を抽象化するリポジトリ。
 * ローカルDBに関する処理はそれぞれ WatchHistoryRepository, LastChannelRepository に分離しました。
 */
@Singleton
class KonomiRepository @Inject constructor(
    private val apiService: KonomiApi,
    // ★ 追加: URL生成のためにIP/Portを取得する SettingsRepository を Inject
    private val settingsRepository: SettingsRepository,
    private val sessionStore: HonomiSessionStore,
    @param:ApplicationContext private val context: Context
) : LiveProvider, RecordProvider, ReserveProvider, EpgProvider, OnAirProvider { // ★ インターフェースを実装

    // ==========================================
    // ユーザー設定・セッション管理
    // ==========================================
    private val _currentUser = MutableStateFlow<KonomiUser?>(null)
    val currentUser: StateFlow<KonomiUser?> = _currentUser.asStateFlow()
    private var jikkyoChannelsCache: JSONArray? = null

    private val mylistPrefs = context.getSharedPreferences("komorebi_mylist", Context.MODE_PRIVATE)
    private val mylistLock = Any()
    private var activeProfileId: String = DEFAULT_PROFILE_ID
    private val _mylistEntries = MutableStateFlow<List<MylistEntry>>(emptyList())
    val mylistEntries: StateFlow<List<MylistEntry>> = _mylistEntries.asStateFlow()
    private val _pinnedChannelIds = MutableStateFlow<List<String>>(emptyList())
    val pinnedChannelIds: StateFlow<List<String>> = _pinnedChannelIds.asStateFlow()

    init {
        synchronized(mylistLock) {
            migrateLegacyMylistLocked()
            _mylistEntries.value = loadLocalMylistLocked(activeProfileId)
            _pinnedChannelIds.value = loadLocalPinnedChannelsLocked(activeProfileId)
        }
    }

    fun switchProfile(profileId: String) {
        val target = profileId.ifBlank { DEFAULT_PROFILE_ID }
        synchronized(mylistLock) {
            if (activeProfileId == target) return
            activeProfileId = target
            _mylistEntries.value = loadLocalMylistLocked(target)
            _pinnedChannelIds.value = loadLocalPinnedChannelsLocked(target)
        }
        _currentUser.value = null
    }

    fun clearProfileMylist(profileId: String) {
        val target = profileId.ifBlank { DEFAULT_PROFILE_ID }
        synchronized(mylistLock) {
            mylistPrefs.edit()
                .remove(mylistKey(target))
                .remove(pinnedChannelsKey(target))
                .apply()
            if (activeProfileId == target) {
                _mylistEntries.value = emptyList()
                _pinnedChannelIds.value = emptyList()
            }
        }
    }

    private fun mylistKey(profileId: String): String = "$KEY_MYLIST_PREFIX$profileId"
    private fun pinnedChannelsKey(profileId: String): String = "pinned_channel_ids_$profileId"

    private fun loadLocalPinnedChannelsLocked(profileId: String): List<String> {
        val raw = mylistPrefs.getString(pinnedChannelsKey(profileId), null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveLocalPinnedChannelsLocked(ids: List<String>, profileId: String) {
        val arr = JSONArray()
        ids.forEach { arr.put(it) }
        mylistPrefs.edit().putString(pinnedChannelsKey(profileId), arr.toString()).apply()
    }

    private fun target(session: HonomiSession): HistorySyncBackendTarget =
        HistorySyncBackendTarget(
            baseUrl = if (session.origin.endsWith("/")) session.origin else "${session.origin}/",
            authorization = "Bearer ${session.token}",
        )

    private fun migrateLegacyMylistLocked() {
        if (!mylistPrefs.contains(KEY_LEGACY_MYLIST)) return
        val defaultKey = mylistKey(DEFAULT_PROFILE_ID)
        val editor = mylistPrefs.edit().remove(KEY_LEGACY_MYLIST)
        if (!mylistPrefs.contains(defaultKey)) {
            mylistPrefs.getString(KEY_LEGACY_MYLIST, null)?.let { editor.putString(defaultKey, it) }
        }
        editor.apply()
    }

    private fun loadLocalMylistLocked(profileId: String): List<MylistEntry> = runCatching {
        val raw = mylistPrefs.getString(mylistKey(profileId), null) ?: return emptyList()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val type = obj.optString("type", "RecordedProgram")
                val id = obj.optInt("id", -1)
                val createdAt = obj.optDouble("created_at", 0.0)
                if (id > 0) add(MylistEntry(type = type, id = id, createdAt = createdAt))
            }
        }
    }.getOrDefault(emptyList())

    private fun saveLocalMylistLocked(entries: List<MylistEntry>, profileId: String) {
        val arr = JSONArray()
        entries.forEach { entry ->
            arr.put(JSONObject().apply {
                put("type", entry.type)
                put("id", entry.id)
                put("created_at", entry.createdAt)
            })
        }
        mylistPrefs.edit().putString(mylistKey(profileId), arr.toString()).apply()
    }

    companion object {
        const val DEFAULT_PROFILE_ID = AppDatabase.DEFAULT_PROFILE_ID
        private const val KEY_LEGACY_MYLIST = "entries"
        private const val KEY_MYLIST_PREFIX = "entries_"
    }

    /**
     * 現在ログインしているKonomiTVユーザーの情報を取得・更新します。
     * バックエンドのセッション維持（セッション切れ防止）の役割も兼ねています。
     */
    suspend fun refreshUser() {
        runCatching { apiService.getCurrentUser() }
            .onSuccess { _currentUser.value = it }
            .onFailure { if (it is CancellationException) throw it }
    }

    // ==========================================
    // チャンネル・録画リスト取得
    // ==========================================

    override suspend fun getChannels(): ChannelApiResponse {
        try {
            val response = apiService.getChannels()
            if (!response.isSuccessful) {
                throw java.io.IOException("HTTP ${response.code()}")
            }
            val channels = requireNotNull(response.body()) { "チャンネル一覧の応答本文がありません" }
            val sourceErrors = response.headers()["X-Channel-Source-Errors"]
                ?.let(::parseChannelSourceErrors)
                .orEmpty()
            return channels.copy(sourceErrors = sourceErrors)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to fetch KonomiTV channels", e)
            // ★ 修正: エラーを握りつぶして空リストを返さず、例外をスローして知らせる
            throw Exception("KonomiTVからのチャンネル一覧取得に失敗しました。\nサーバーが稼働しているか確認してください。\n[詳細]: ${e.message}", e)
        }
    }

    private fun parseChannelSourceErrors(header: String): Map<String, String?> = runCatching {
        val objectValue = JSONObject(header)
        buildMap {
            val keys = objectValue.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                put(key, if (objectValue.isNull(key)) null else objectValue.optString(key))
            }
        }
    }.getOrElse { error ->
        Log.w(TAG, "Ignoring malformed X-Channel-Source-Errors header", error)
        emptyMap()
    }

    override suspend fun getRecordedPrograms(
        page: Int,
        order: String,
        channelId: String?,
        genre: String?
    ): RecordedApiResponse {
        return try {
            val response = apiService.getRecordedPrograms(
                page = page,
                order = order,
                channelId = channelId,
                genre = genre
            )

            response.withThumbnailUrls()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to get recorded programs", e)
            // ★ 修正: 例外をスロー
            throw Exception("録画番組の取得に失敗しました。\nKonomiTVサーバーの状態を確認してください。\n[詳細]: ${e.message}", e)
        }
    }

    override suspend fun getRecordedProgram(videoId: Int): Result<RecordedProgram> {
        return try {
            val program = apiService.getRecordedProgram(videoId)
            val ip = settingsRepository.konomiIp.first()
            val port = settingsRepository.konomiPort.first()
            val fallbackUrl =
                UrlBuilder.getThumbnailUrl("KONOMITV", ip, port, program.id.toString())
            Result.success(program.copy(apiThumbnailUrl = fallbackUrl))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to fetch recorded program $videoId", e)
            // ★ 修正
            Result.failure(Exception("録画番組詳細の取得に失敗しました。\n[詳細]: ${e.message}", e))
        }
    }

    override suspend fun searchRecordedPrograms(
        keyword: String,
        page: Int,
        order: String
    ): RecordedApiResponse {
        return try {
            Log.d(TAG, "Calling API searchVideos. Keyword: $keyword, Page: $page")
            apiService.searchVideos(keyword = keyword, page = page, order = order)
                .withThumbnailUrls()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to search recorded programs", e)
            // ★ 修正: 例外をスロー
            throw Exception("録画番組の検索に失敗しました。\n[詳細]: ${e.message}", e)
        }
    }

    override suspend fun getRecordedProgramsBySeries(
        seriesId: Int,
        page: Int,
        order: String
    ): RecordedApiResponse {
        return apiService.getRecordedProgramsBySeries(seriesId = seriesId, page = page, order = order)
            .withThumbnailUrls()
    }

    override suspend fun getSeriesList(page: Int, order: String): SeriesApiResponse {
        return apiService.getSeriesList(page = page, order = order)
    }

    override suspend fun getOnAirSeries(): OnAirSeriesApiResponse =
        apiService.getOnAirSeries()

    override suspend fun getSeriesSummary(seriesId: Int): SeriesProgram =
        apiService.getSeriesSummary(seriesId)

    @OptIn(UnstableApi::class)
    override suspend fun keepAlive(videoId: Int, quality: String, sessionId: String) {
        try {
            val response = apiService.keepAlive(videoId, quality, sessionId)
            if (!response.isSuccessful) {
                Log.w(TAG, "KeepAlive Failed: ${response.code()}")
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to keep alive", e)
        }
    }

    // ★ 追加: KonomiTV仕様のタイル画像URLを生成
    override suspend fun getTiledThumbnailUrl(videoId: Int): String? {
        val ip = settingsRepository.konomiIp.first()
        val port = settingsRepository.konomiPort.first()
        // 既存の UrlBuilder.getTiledThumbnailUrl をそのまま利用します
        return UrlBuilder.getTiledThumbnailUrl(ip, port, videoId)
    }

    // ==========================================
    // マイリスト・視聴履歴の管理 (API通信のみ)
    // ==========================================

    suspend fun getBookmarks(): Result<List<KonomiProgram>> =
        runCatching { apiService.getBookmarks() }
            .onFailure { if (it is CancellationException) throw it }

    suspend fun refreshMylist(): Result<List<MylistEntry>> {
        val profileId = synchronized(mylistLock) { activeProfileId }
        val session = sessionStore.current() ?: return Result.success(_mylistEntries.value)
        return try {
            val clientSettings = apiService.getClientSettings(target(session))
            val parsed = parseMylistFromClientSettings(clientSettings)
            val parsedPins = parsePinnedChannelsFromClientSettings(clientSettings)
            synchronized(mylistLock) {
                if (activeProfileId == profileId && sessionStore.isCurrent(session)) {
                    saveLocalMylistLocked(parsed, profileId)
                    _mylistEntries.value = parsed
                    saveLocalPinnedChannelsLocked(parsedPins, profileId)
                    _pinnedChannelIds.value = parsedPins
                }
            }
            Result.success(parsed)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun refreshPinnedChannels(): Result<List<String>> {
        val profileId = synchronized(mylistLock) { activeProfileId }
        val session = sessionStore.current() ?: return Result.success(_pinnedChannelIds.value)
        return try {
            val clientSettings = apiService.getClientSettings(target(session))
            val parsed = parsePinnedChannelsFromClientSettings(clientSettings)
            synchronized(mylistLock) {
                if (activeProfileId == profileId && sessionStore.isCurrent(session)) {
                    saveLocalPinnedChannelsLocked(parsed, profileId)
                    _pinnedChannelIds.value = parsed
                }
            }
            Result.success(parsed)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    suspend fun togglePinnedChannel(channelId: String): Result<Boolean> {
        val currentlyPinned = channelId in _pinnedChannelIds.value
        val profileId = synchronized(mylistLock) {
            val current = _pinnedChannelIds.value
            val updatedLocal = if (currentlyPinned) current.filterNot { it == channelId } else current + channelId
            _pinnedChannelIds.value = updatedLocal
            saveLocalPinnedChannelsLocked(updatedLocal, activeProfileId)
            activeProfileId
        }
        val session = sessionStore.current() ?: return Result.success(!currentlyPinned)
        return try {
            val t = target(session)
            val clientSettings = apiService.getClientSettings(t)
            val currentServer = parsePinnedChannelsFromClientSettings(clientSettings)
            val nextList = if (currentlyPinned) currentServer.filterNot { it == channelId }
            else currentServer.filterNot { it == channelId } + channelId
            val jsonArray = JsonArray()
            nextList.forEach { jsonArray.add(it) }
            val serverSyncedAt = clientSettings.get("last_synced_at")?.asDouble ?: 0.0
            val nextSyncedAt = maxOf(serverSyncedAt + 1.0, System.currentTimeMillis() / 1000.0)
            clientSettings.add("pinned_channel_ids", jsonArray)
            clientSettings.addProperty("last_synced_at", nextSyncedAt)
            val response = apiService.updateClientSettings(clientSettings, t)
            if (!response.isSuccessful) {
                throw java.io.IOException("HTTP ${response.code()}")
            }
            synchronized(mylistLock) {
                if (activeProfileId == profileId && sessionStore.isCurrent(session)) {
                    saveLocalPinnedChannelsLocked(nextList, profileId)
                    _pinnedChannelIds.value = nextList
                }
            }
            Result.success(!currentlyPinned)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    private fun parsePinnedChannelsFromClientSettings(obj: JsonObject): List<String> {
        val arr = obj.getAsJsonArray("pinned_channel_ids") ?: return emptyList()
        return buildList {
            for (elem in arr) {
                if (elem.isJsonPrimitive) {
                    elem.asString.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }
    }

    suspend fun toggleMylist(id: Int, type: String = "RecordedProgram"): Result<Boolean> {
        val currentlyIn = _mylistEntries.value.any { it.id == id && it.type == type }
        return if (currentlyIn) {
            removeFromMylist(id, type).map { false }
        } else {
            addToMylist(id, type).map { true }
        }
    }

    suspend fun addToMylist(id: Int, type: String = "RecordedProgram"): Result<Unit> {
        val nowSec = System.currentTimeMillis() / 1000.0
        val profileId = synchronized(mylistLock) {
            val current = _mylistEntries.value
            val updatedLocal = current.filterNot { it.id == id && it.type == type } +
                MylistEntry(type = type, id = id, createdAt = nowSec)
            _mylistEntries.value = updatedLocal
            saveLocalMylistLocked(updatedLocal, activeProfileId)
            activeProfileId
        }

        val session = sessionStore.current() ?: return Result.success(Unit)
        return syncMylistToServer(session, profileId) { list ->
            list.filterNot { it.id == id && it.type == type } +
                MylistEntry(type = type, id = id, createdAt = nowSec)
        }
    }

    suspend fun removeFromMylist(id: Int, type: String = "RecordedProgram"): Result<Unit> {
        val profileId = synchronized(mylistLock) {
            val updatedLocal = _mylistEntries.value.filterNot { it.id == id && it.type == type }
            _mylistEntries.value = updatedLocal
            saveLocalMylistLocked(updatedLocal, activeProfileId)
            activeProfileId
        }

        val session = sessionStore.current() ?: return Result.success(Unit)
        return syncMylistToServer(session, profileId) { list ->
            list.filterNot { it.id == id && it.type == type }
        }
    }

    private suspend fun syncMylistToServer(
        session: HonomiSession,
        profileId: String,
        transform: (List<MylistEntry>) -> List<MylistEntry>,
    ): Result<Unit> {
        return try {
            val t = target(session)
            val clientSettings = apiService.getClientSettings(t)
            val currentList = parseMylistFromClientSettings(clientSettings)
            val nextList = transform(currentList)
            val jsonArray = JsonArray()
            nextList.forEach { entry ->
                jsonArray.add(JsonObject().apply {
                    addProperty("type", entry.type)
                    addProperty("id", entry.id)
                    addProperty("created_at", entry.createdAt)
                })
            }
            val serverSyncedAt = clientSettings.get("last_synced_at")?.asDouble ?: 0.0
            val nextSyncedAt = maxOf(serverSyncedAt + 1.0, System.currentTimeMillis() / 1000.0)
            clientSettings.add("mylist", jsonArray)
            clientSettings.addProperty("last_synced_at", nextSyncedAt)
            val response = apiService.updateClientSettings(clientSettings, t)
            if (!response.isSuccessful) {
                throw java.io.IOException("HTTP ${response.code()}")
            }
            synchronized(mylistLock) {
                if (activeProfileId == profileId && sessionStore.isCurrent(session)) {
                    saveLocalMylistLocked(nextList, profileId)
                    _mylistEntries.value = nextList
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    private fun parseMylistFromClientSettings(obj: JsonObject): List<MylistEntry> {
        val arr = obj.getAsJsonArray("mylist") ?: return emptyList()
        return buildList {
            for (elem in arr) {
                val item = elem.asJsonObject
                val type = item.get("type")?.asString ?: "RecordedProgram"
                val id = item.get("id")?.asInt ?: continue
                val createdAt = item.get("created_at")?.asDouble ?: 0.0
                add(MylistEntry(type = type, id = id, createdAt = createdAt))
            }
        }
    }

    suspend fun getMylistRecordedPrograms(ids: List<Int>): Result<List<RecordedProgram>> {
        if (ids.isEmpty()) return Result.success(emptyList())
        return try {
            val response = apiService.getRecordedProgramsByIds(
                order = "ids",
                page = 1,
                ids = ids,
            ).withThumbnailUrls()
            Result.success(response.recordedPrograms)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Result.failure(e)
        }
    }

    // ==========================================
    // キャプチャ (HonomiTV CapturesRouter)
    // ==========================================

    suspend fun getCaptures(
        order: String = "CapturedAtDesc",
        limit: Int = 60,
        cursor: String? = null,
        captureProgramId: Int? = null,
        recordedProgramId: Int? = null,
        isFavorite: Boolean? = null,
        tagIds: List<Int>? = null,
        query: String? = null,
    ): Result<CapturesResponse> = try {
        Result.success(
            apiService.getCaptures(
                order = order,
                limit = limit,
                cursor = cursor,
                captureProgramId = captureProgramId,
                recordedProgramId = recordedProgramId,
                isFavorite = isFavorite,
                tagIds = tagIds?.takeIf { it.isNotEmpty() },
                query = query?.takeIf { it.isNotBlank() },
            )
        )
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    suspend fun getCapturePrograms(
        order: String = "BroadcastAtDesc",
        limit: Int = 40,
        cursor: String? = null,
    ): Result<CaptureProgramsResponse> = try {
        Result.success(apiService.getCapturePrograms(order = order, limit = limit, cursor = cursor))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    suspend fun getCaptureTags(): Result<List<CaptureTagItem>> = try {
        Result.success(apiService.getCaptureTags())
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    suspend fun createCaptureTag(name: String): Result<CaptureTagItem> = try {
        Result.success(apiService.createCaptureTag(CaptureTagRequest(name.trim())))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    suspend fun deleteCaptureTag(tagId: Int): Result<Unit> = try {
        val resp = apiService.deleteCaptureTag(tagId)
        if (resp.isSuccessful) Result.success(Unit)
        else Result.failure(retrofit2.HttpException(resp))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    suspend fun setCaptureFavorite(captureId: Int, favorite: Boolean): Result<Unit> = try {
        val req = CaptureIDsRequest(listOf(captureId))
        val resp = if (favorite) apiService.addCaptureFavorites(req) else apiService.removeCaptureFavorites(req)
        if (resp.isSuccessful) Result.success(Unit)
        else Result.failure(retrofit2.HttpException(resp))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    suspend fun setCaptureTagAssigned(captureId: Int, tagId: Int, assigned: Boolean): Result<Unit> = try {
        val req = CaptureIDsRequest(listOf(captureId))
        val resp = if (assigned) apiService.addCaptureTagItems(tagId, req) else apiService.removeCaptureTagItems(tagId, req)
        if (resp.isSuccessful) Result.success(Unit)
        else Result.failure(retrofit2.HttpException(resp))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    suspend fun deleteCaptures(captureIds: List<Int>): Result<CaptureDeleteResult> = try {
        Result.success(apiService.deleteCaptures(CaptureIDsRequest(captureIds)))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    suspend fun uploadCapture(
        imageBytes: ByteArray,
        fileName: String = "capture_${System.currentTimeMillis()}.jpg",
        mimeType: String = "image/jpeg",
        fileModifiedAtMs: Long = System.currentTimeMillis(),
    ): Result<CaptureItem> = try {
        val imageBody = imageBytes.toRequestBody(mimeType.toMediaType())
        val part = MultipartBody.Part.createFormData("image", fileName, imageBody)
        val modifiedAtBody = fileModifiedAtMs.toString().toRequestBody("text/plain".toMediaType())
        Result.success(apiService.uploadCapture(part, modifiedAtBody))
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    suspend fun getCaptureImageUrl(captureId: Int, fileHash: String): String {
        val sessionOrigin = sessionStore.current()?.origin?.trimEnd('/')
        val base = if (!sessionOrigin.isNullOrBlank()) {
            sessionOrigin
        } else {
            val ip = settingsRepository.konomiIp.first()
            val port = settingsRepository.konomiPort.first()
            UrlBuilder.formatBaseUrl(ip, port, "https").trimEnd('/')
        }
        return "$base/api/captures/$captureId/image?hash=$fileHash"
    }

    suspend fun getWatchHistory(): Result<List<KonomiHistoryProgram>> =
        runCatching { apiService.getWatchHistory() }
            .onFailure { if (it is CancellationException) throw it }

    // ==========================================
    // ニコニコ実況 (コメント) 関連
    // ==========================================

    suspend fun getJikkyoInfo(channelId: String) = runCatching {
        apiService.getJikkyoInfo(channelId)
    }.onFailure { if (it is CancellationException) throw it }

    suspend fun syncPlaybackPosition(programId: String, position: Double) {
        runCatching { apiService.updateWatchHistory(HistoryUpdateRequest(programId, position)) }
            .onFailure { if (it is CancellationException) throw it }
    }

    /** HonomiTV ローカル拡張: 録画ファイル内の指定時刻直前のキーフレーム位置を解決する */
    suspend fun getSeekPosition(videoId: Int, timeSeconds: Double): SeekPositionResponse =
        apiService.getSeekPosition(videoId, timeSeconds)

    override suspend fun getArchivedJikkyo(videoId: Int): Result<List<ArchivedComment>> {
        return try {
            val response = apiService.getArchivedJikkyo(videoId)
            if (response.is_success) Result.success(response.comments)
            else Result.failure(java.io.IOException(response.detail ?: "実況コメントを取得できませんでした。"))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to fetch archived jikkyo", e)
            // ★ 修正
            Result.failure(Exception("過去ログ実況の取得に失敗しました。\n[詳細]: ${e.message}", e))
        }
    }

    override suspend fun getChaseJikkyoWatchSessionUrl(program: RecordedProgram): String? {
        val channel = program.channel ?: return null
        val jikkyoId = if (isKouhakuSimulcast(channel.networkId, channel.serviceId, program.title)) {
            1
        } else {
            getJikkyoId(channel.networkId, channel.serviceId) ?: return null
        }
        return "wss://nx-jikkyo.tsukumijima.net/api/v1/channels/jk$jikkyoId/ws/watch"
    }

    // ==========================================
    // 録画予約（EDCB連携）の管理
    // ==========================================

    override suspend fun getReserves(): Result<List<ReserveItem>> {
        return try {
            Result.success(apiService.getReserves().reservations.map { item ->
                item.copy(gguideImageUrl = item.gguideImage?.id?.let { getGGuideImageUrl(it) })
            })
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to fetch reserves", e)
            // ★ 修正
            Result.failure(Exception("予約一覧の取得に失敗しました。\nKonomiTVサーバーの状態を確認してください。\n[詳細]: ${e.message}", e))
        }
    }

    override suspend fun addReserve(request: ReserveRequest): Result<Unit> {
        return try {
            val response = apiService.addReserve(request)
            if (!response.isSuccessful) {
                val errorBody = response.errorBody()?.string()
                throw Exception("Reservation failed: ${response.code()} $errorBody")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to add reserve", e)
            // ★ 修正
            Result.failure(Exception("予約の追加に失敗しました。\n[詳細]: ${e.message}", e))
        }
    }

    override suspend fun updateReserve(reservationId: Int, request: ReserveRequest): Result<Unit> {
        return try {
            val response = apiService.updateReserve(reservationId, request)
            if (!response.isSuccessful) {
                val errorBody = response.errorBody()?.string()
                throw Exception("Update reservation failed: ${response.code()} $errorBody")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to update reserve", e)
            // ★ 修正
            Result.failure(Exception("予約の更新に失敗しました。\n[詳細]: ${e.message}", e))
        }
    }

    override suspend fun deleteReservation(reservationId: Int): Result<Unit> {
        return try {
            val response = apiService.deleteReservation(reservationId)
            if (!response.isSuccessful) {
                if (response.code() == 404) {
                    Log.w(TAG, "Reservation $reservationId not found (already deleted?)")
                    return Result.success(Unit)
                }
                throw Exception(
                    "Delete reservation failed: ${response.code()} ${
                        response.errorBody()?.string()
                    }"
                )
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to delete reservation", e)
            // ★ 修正
            Result.failure(Exception("予約の削除に失敗しました。\n[詳細]: ${e.message}", e))
        }
    }

    override suspend fun getReservationConditions(): Result<List<ReservationCondition>> {
        return try {
            val response = apiService.getReservationConditions()
            Result.success(response.reservationConditions)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to fetch reservation conditions", e)
            // ★ 修正
            Result.failure(Exception("自動録画ルールの取得に失敗しました。\n[詳細]: ${e.message}", e))
        }
    }

    override suspend fun addReservationCondition(request: ReservationConditionAddRequest): Result<Unit> {
        return try {
            val response = apiService.addReservationCondition(request)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                throw Exception("Failed to add condition: ${response.code()}")
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to add reservation condition", e)
            // ★ 修正
            Result.failure(Exception("自動録画ルールの追加に失敗しました。\n[詳細]: ${e.message}", e))
        }
    }

    override suspend fun updateReservationCondition(
        conditionId: Int,
        request: ReservationConditionUpdateRequest
    ): Result<ReservationCondition> {
        return try {
            val condition = apiService.updateReservationCondition(conditionId, request)
            Result.success(condition)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to update reservation condition", e)
            // ★ 修正
            Result.failure(Exception("自動録画ルールの更新に失敗しました。\n[詳細]: ${e.message}", e))
        }
    }

    override suspend fun deleteReservationCondition(conditionId: Int): Result<Unit> {
        return try {
            val response = apiService.deleteReservationCondition(conditionId)
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                throw Exception("Failed to delete condition: ${response.code()}")
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to delete reservation condition", e)
            // ★ 修正
            Result.failure(Exception("自動録画ルールの削除に失敗しました。\n[詳細]: ${e.message}", e))
        }
    }

    // ==========================================
    // ★ 追加: UrlBuilderへの依存をリポジトリ内に隠蔽
    // ==========================================

    override suspend fun getLiveStreamUrl(
        channelId: String,
        quality: String,
        streamNumber: Int
    ): String {
        val ip = settingsRepository.konomiIp.first()
        val port = settingsRepository.konomiPort.first()
        return UrlBuilder.getKonomiTvLiveStreamUrl(ip, port, channelId, quality)
    }

    override suspend fun createLiveStreamSession(channelId: String, config: BackendConfig): LiveStreamSessionLease {
        val target = com.beeregg2001.komorebi.data.api.LiveSessionBackendTarget(
            UrlBuilder.formatBaseUrl(config.ip, config.port, "https")
        )
        val response = apiService.createLiveStreamSession(LiveStreamSessionRequest(channelId), target)
        return LiveStreamSessionLease(response) { id ->
            val result = apiService.closeLiveStreamSession(id, target)
            if (!result.isSuccessful && result.code() != 404) {
                throw java.io.IOException("LIVE_SESSION_RELEASE_HTTP_${result.code()}")
            }
        }
    }

    override suspend fun getChannelLogoUrl(channelId: String): String {
        val backend = settingsRepository.backendType.first()

        return if (backend == "MIRAKURUN_ONLY") {
            val ip = settingsRepository.mirakurunIp.first()
            val port = settingsRepository.mirakurunPort.first()

            // "mirakurun_32736_1024" のようなIDからネットワークIDとサービスIDを抽出
            val parts = channelId.split("_")
            val nid = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            val sid = parts.getOrNull(2)?.toLongOrNull() ?: 0L

            UrlBuilder.getMirakurunLogoUrl(ip, port, nid, sid)
        } else {
            val ip = settingsRepository.konomiIp.first()
            val port = settingsRepository.konomiPort.first()
            UrlBuilder.getKonomiTvLogoUrl(ip, port, channelId)
        }
    }

    override suspend fun getRecordStreamUrl(
        videoId: Int,
        quality: String,
        sessionId: String,
        offsetSeconds: Double,
        isRecording: Boolean
    ): String {
        val ip = settingsRepository.konomiIp.first()
        val port = settingsRepository.konomiPort.first()
        return UrlBuilder.getVideoPlaylistUrl(ip, port, videoId, sessionId, quality, isRecording)
    }

    // ==========================================
    // ★ 追加: EpgProvider の実装
    suspend fun getGGuide(): GGuideCollection = apiService.getGGuide()

    suspend fun getToruCounts(): Map<String, ToruCount> = runCatching {
        apiService.getToruCounts()
    }.getOrElse { error ->
        if (error is CancellationException) throw error
        Log.w(TAG, "Failed to fetch toru counts", error)
        emptyMap()
    }

    suspend fun getToruRanking(
        channelType: String? = null,
        genre: String? = null,
        page: Int = 1,
    ): ToruRankingResponse = apiService.getToruRanking(
        channelType = channelType,
        genre = genre,
        page = page,
    )

    suspend fun getVideoAvailableChannels(videoId: Int): List<VideoAvailableChannel> =
        apiService.getVideoAvailableChannels(videoId)

    suspend fun reanalyzeVideo(
        videoId: Int,
        selectedServiceId: Int? = null,
        filesOnly: Boolean = false,
    ): Result<Unit> = runCatching {
        val response = apiService.reanalyzeVideo(
            videoId = videoId,
            selectedServiceId = selectedServiceId,
            filesOnly = filesOnly,
        )
        if (!response.isSuccessful) {
            throw java.io.IOException("HTTP ${response.code()}")
        }
    }

    suspend fun getGGuideImageUrl(assetId: String): String {
        val ip = settingsRepository.konomiIp.first()
        val port = settingsRepository.konomiPort.first()
        return "${UrlBuilder.formatBaseUrl(ip, port, "https")}/api/programs/gguide/images/$assetId"
    }

    // ※ 以前 EpgRepository 内にあった KonomiTvApiService の通信処理をここに移動
    // ==========================================
    override suspend fun getEpgPrograms(
        startTime: String?,
        endTime: String?,
        channelType: String?
    ): List<EpgChannelWrapper> {
        return try {
            apiService.getEpgPrograms(startTime, endTime, channelType).channels.withGGuideImageUrls()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e(TAG, "Failed to fetch EPG from KonomiTV", e)
            // ★ 修正: 例外をスロー
            throw Exception("KonomiTVからの番組表データ取得に失敗しました。\n[詳細]: ${e.message}", e)
        }
    }

    override suspend fun getPinnedEpgPrograms(pinnedChannelIds: String): List<EpgChannelWrapper> {
        return apiService.getEpgPrograms(pinnedChannelIds = pinnedChannelIds).channels.withGGuideImageUrls()
    }

    private suspend fun List<EpgChannelWrapper>.withGGuideImageUrls(): List<EpgChannelWrapper> {
        val base = UrlBuilder.formatBaseUrl(settingsRepository.konomiIp.first(), settingsRepository.konomiPort.first(), "https")
        return map { channel -> channel.copy(programs = channel.programs.map { program ->
            program.copy(gguideImageUrl = program.gguide_image_id?.let { "$base/api/programs/gguide/images/$it" })
        }) }
    }

    private suspend fun RecordedApiResponse.withThumbnailUrls(): RecordedApiResponse {
        val ip = settingsRepository.konomiIp.first()
        val port = settingsRepository.konomiPort.first()
        val updatedPrograms = recordedPrograms.map { program ->
            if (!program.apiThumbnailUrl.isNullOrBlank()) {
                program
            } else {
                val fallbackUrl =
                    UrlBuilder.getThumbnailUrl("KONOMITV", ip, port, program.id.toString())
                program.copy(apiThumbnailUrl = fallbackUrl)
            }
        }
        return copy(recordedPrograms = updatedPrograms)
    }

    private fun getJikkyoChannels(): JSONArray {
        jikkyoChannelsCache?.let { return it }
        val array = runCatching {
            val jsonString = context.assets.open("jikkyo_channels.json").bufferedReader().use { it.readText() }
            JSONArray(jsonString)
        }.getOrElse {
            Log.e(TAG, "Failed to load jikkyo_channels.json", it)
            JSONArray()
        }
        jikkyoChannelsCache = array
        return array
    }

    private fun getJikkyoId(networkId: Int?, serviceId: Int?): Int? {
        if (networkId == null || serviceId == null) return null
        val channels = getJikkyoChannels()

        for (i in 0 until channels.length()) {
            val channel = channels.optJSONObject(i) ?: continue
            val mappedNetworkId = channel.optInt("network_id", -1)
            val mappedServiceIdRaw = channel.opt("service_id")?.toString() ?: "-1"
            val mappedServiceId = if (mappedServiceIdRaw.startsWith("0x", ignoreCase = true)) {
                mappedServiceIdRaw.substring(2).toIntOrNull(16) ?: -1
            } else {
                mappedServiceIdRaw.toIntOrNull() ?: -1
            }

            val matched = if (networkId == mappedNetworkId && serviceId == mappedServiceId) {
                true
            } else {
                networkId in 0x7880..0x7FEF &&
                    mappedNetworkId == 15 &&
                    (serviceId == mappedServiceId ||
                        serviceId - 1 == mappedServiceId ||
                        serviceId - 2 == mappedServiceId)
            }

            if (matched) {
                return channel.optInt("jikkyo_id", -1).takeIf { it > 0 }
            }
        }

        return null
    }

}
