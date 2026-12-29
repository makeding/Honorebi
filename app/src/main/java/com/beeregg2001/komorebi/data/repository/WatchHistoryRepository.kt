package com.beeregg2001.komorebi.data.repository

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.beeregg2001.komorebi.data.api.KonomiApi
import com.beeregg2001.komorebi.data.api.HistorySyncBackendTarget
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.local.dao.LastChannelDao
import com.beeregg2001.komorebi.data.local.dao.WatchHistoryDao
import com.beeregg2001.komorebi.data.local.entity.WatchHistoryEntity
import com.beeregg2001.komorebi.data.mapper.KonomiDataMapper
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.WatchedHistoryItem
import com.beeregg2001.komorebi.data.model.WatchedHistoryPayload
import com.beeregg2001.komorebi.data.model.HistoryPlaybackProgress
import com.beeregg2001.komorebi.data.model.LiveHistoryPlaybackProgress
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.util.SharedGson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WatchHistoryRepository @Inject constructor(
    private val apiService: KonomiApi,
    private val watchHistoryDao: WatchHistoryDao,
    private val lastChannelDao: LastChannelDao,
    private val konomiRepository: KonomiRepository,
    private val sessionStore: HonomiSessionStore,
    private val settingsRepository: SettingsRepository,
    @ApplicationContext private val context: Context,
) {
    companion object {
        private const val TAG = "WatchHistoryRepository"
        const val DEFAULT_PROFILE_ID = AppDatabase.DEFAULT_PROFILE_ID
        private const val SYNC_PREF_NAME = "watch_history_sync_prefs"
        private const val KEY_PENDING_DELETES = "pending_deletes_json"
        private const val KEY_PENDING_CLEAR_AT = "pending_clear_at_json"
        private const val KEY_HISTORY_OWNER_PREFIX = "history_owner_"
    }

    private val syncPrefs by lazy { context.getSharedPreferences(SYNC_PREF_NAME, Context.MODE_PRIVATE) }
    private val syncLock = Any()
    private val pendingDeleteMapType = object : TypeToken<MutableMap<String, MutableMap<Int, Long>>>() {}.type
    private val pendingClearMapType = object : TypeToken<MutableMap<String, Long>>() {}.type

    private val _activeProfileId = MutableStateFlow(DEFAULT_PROFILE_ID)
    val activeProfileId: StateFlow<String> = _activeProfileId.asStateFlow()

    private val saveExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled exception in watch history saveScope", throwable)
    }
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + saveExceptionHandler)
    private val pendingSaveJobs = ConcurrentHashMap<Int, Job>()
    private val pendingLiveSaveJobs = ConcurrentHashMap<String, Job>()

    private fun target(session: HonomiSession) =
        HistorySyncBackendTarget(session.origin, "Bearer ${session.token}")

    fun switchProfile(profileId: String) {
        val nextId = profileId.ifBlank { DEFAULT_PROFILE_ID }
        if (_activeProfileId.value == nextId) return
        cancelPendingJobs()
        _activeProfileId.value = nextId
    }

    suspend fun clearProfileData(profileId: String) {
        val targetId = profileId.ifBlank { DEFAULT_PROFILE_ID }
        if (_activeProfileId.value == targetId) {
            cancelPendingJobs()
        }
        watchHistoryDao.clearForProfile(targetId)
        lastChannelDao.clearForProfile(targetId)
        clearSyncMetadataForProfile(targetId)
    }

    suspend fun clearLocalHistoryForProfile(profileId: String) {
        val targetId = profileId.ifBlank { DEFAULT_PROFILE_ID }
        if (_activeProfileId.value == targetId) {
            pendingSaveJobs.values.toList().forEach { it.cancel() }
            pendingSaveJobs.clear()
        }
        watchHistoryDao.clearForProfile(targetId)
        clearSyncMetadataForProfile(targetId)
    }

    private fun cancelPendingJobs() {
        pendingSaveJobs.values.toList().forEach { it.cancel() }
        pendingSaveJobs.clear()
        pendingLiveSaveJobs.values.toList().forEach { it.cancel() }
        pendingLiveSaveJobs.clear()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @RequiresApi(Build.VERSION_CODES.O)
    fun getWatchHistoryFlow(): Flow<List<KonomiHistoryProgram>> {
        return _activeProfileId.flatMapLatest { pid ->
            watchHistoryDao.getAllHistory(pid).map { entities ->
                entities.map { KonomiDataMapper.toUiModel(it) }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun refreshHistoryFromApi() {
        val profileId = _activeProfileId.value
        val session = sessionStore.current() ?: return
        val owner = syncOwnerKey(profileId, session)
        try {
            if (!flushPendingDeletes(session, owner, profileId)) return
            val response = apiService.getSyncedWatchHistory(target(session))
            if (_activeProfileId.value == profileId && sessionStore.isCurrent(session)) {
                applyRemoteHistory(response.items, owner, isAuthoritativeSnapshot = true, profileId = profileId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    suspend fun saveWatchHistory(program: RecordedProgram, positionSeconds: Double, durationSeconds: Double? = null) {
        saveWatchHistory(program, positionSeconds, durationSeconds, sessionStore.current(), _activeProfileId.value)
    }

    private suspend fun saveWatchHistory(
        program: RecordedProgram,
        positionSeconds: Double,
        durationSeconds: Double?,
        session: HonomiSession?,
        profileId: String,
    ) {
        // 1. ローカルDBに保存（呼び出し時点のprofileIdを固定して別プロフィールへの混入を防ぐ）
        val entity = KonomiDataMapper.toEntity(program, positionSeconds).copy(profileId = profileId)
        watchHistoryDao.insertOrUpdate(entity)

        if (session != null && _activeProfileId.value == profileId && sessionStore.isCurrent(session)) {
            val owner = syncOwnerKey(profileId, session)
            clearPendingDelete(owner, program.id)
            val now = entity.watchedAt / 1000.0
            val duration = durationSeconds ?: program.recordedVideo.duration.takeUnless { program.requiresRawMmtsPlayback }
            val progress = duration?.takeIf { it.isFinite() && it > 0.0 && !program.isRecording && program.recordedVideo.status == "Recorded" }
                ?.let { HistoryPlaybackProgress(program.id, positionSeconds, it) }
            try {
                val response = apiService.updateSyncedWatchHistory(
                    WatchedHistoryPayload(listOf(WatchedHistoryItem(program.id, positionSeconds, now, now)), progress),
                    target(session),
                )
                if (_activeProfileId.value == profileId && sessionStore.isCurrent(session)) {
                    applyRemoteHistory(response.items, owner, profileId = profileId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    suspend fun syncWithServer() {
        val profileId = _activeProfileId.value
        val session = sessionStore.current() ?: return
        val owner = syncOwnerKey(profileId, session)
        val previousOwner = getHistoryOwner(profileId)
        val currentIdentity = sessionIdentity(session)
        if (previousOwner != null && previousOwner != currentIdentity) {
            val remoteItems = apiService.getSyncedWatchHistory(target(session)).items
            if (_activeProfileId.value != profileId || !sessionStore.isCurrent(session)) return
            watchHistoryDao.clearForProfile(profileId)
            applyRemoteHistory(remoteItems, owner, isAuthoritativeSnapshot = true, profileId = profileId)
            markHistoryOwner(profileId, session)
            return
        }
        flushPendingDeletes(session, owner, profileId)
        val localItems = watchHistoryDao.getAllHistoryOnce(profileId).map {
            WatchedHistoryItem(
                videoId = it.id,
                playbackPosition = it.playbackPosition,
                createdAt = it.watchedAt / 1000.0,
                updatedAt = it.watchedAt / 1000.0,
            )
        }
        val merged = apiService.updateSyncedWatchHistory(WatchedHistoryPayload(localItems), target(session))
        if (_activeProfileId.value != profileId || !sessionStore.isCurrent(session)) return
        applyRemoteHistory(merged.items, owner, profileId = profileId)
        markHistoryOwner(profileId, session)
    }

    private suspend fun applyRemoteHistory(
        items: List<WatchedHistoryItem>,
        owner: String? = null,
        isAuthoritativeSnapshot: Boolean = false,
        profileId: String = _activeProfileId.value,
    ) {
        if (isAuthoritativeSnapshot) {
            val remoteIds = items.map { it.videoId }.toSet()
            watchHistoryDao.getAllHistoryOnce(profileId).forEach { local ->
                if (local.id !in remoteIds &&
                    !(_activeProfileId.value == profileId && pendingSaveJobs.containsKey(local.id))
                ) {
                    watchHistoryDao.deleteById(local.id, profileId)
                }
            }
        }
        items.forEach { remote ->
            val watchedAt = (remote.updatedAt * 1000).toLong()
            if (owner != null && isSuppressedByPendingDelete(owner, remote.videoId, watchedAt)) {
                return@forEach
            }
            val local = watchHistoryDao.getById(remote.videoId, profileId)
            if (local != null && watchedAt > local.watchedAt) {
                watchHistoryDao.insertOrUpdate(
                    local.copy(playbackPosition = remote.playbackPosition, watchedAt = watchedAt)
                )
            } else if (local == null) {
                konomiRepository.getRecordedProgram(remote.videoId).getOrNull()?.let { program ->
                    watchHistoryDao.insertOrUpdate(
                        KonomiDataMapper.toEntity(program, remote.playbackPosition)
                            .copy(watchedAt = watchedAt, profileId = profileId)
                    )
                }
            }
        }
    }

    /**
     * Persists the latest position independently from a player/ViewModel lifecycle.
     * Jobs are conflated per programme so switching programmes cannot cancel the
     * final checkpoint of the programme being left.
     */
    fun enqueueWatchHistorySave(program: RecordedProgram, positionSeconds: Double, durationSeconds: Double? = null) {
        val programId = program.id
        val profileId = _activeProfileId.value
        val session = sessionStore.current()
        var previousJob: Job? = null
        val job = saveScope.launch(start = CoroutineStart.LAZY) {
            previousJob?.cancelAndJoin()
            saveWatchHistory(program, positionSeconds, durationSeconds, session, profileId)
        }
        previousJob = pendingSaveJobs.put(programId, job)
        previousJob?.cancel()
        job.invokeOnCompletion { pendingSaveJobs.remove(programId, job) }
        job.start()
    }

    /**
     * Sends one observed live media wall-clock through the ordinary history endpoint.
     * The captured session also pins the request to its original backend, so a delayed
     * lifecycle save cannot be authenticated as a later account or sent to a new server.
     */
    fun createLiveWatchHistorySaver(): ((LiveHistoryPlaybackProgress) -> Unit)? {
        val session = sessionStore.current() ?: return null
        val profileId = _activeProfileId.value
        return { progress -> enqueueLiveWatchHistorySave(session, profileId, progress) }
    }

    private fun enqueueLiveWatchHistorySave(
        session: HonomiSession,
        profileId: String,
        progress: LiveHistoryPlaybackProgress,
    ) {
        val key = "$profileId|${session.origin}|${session.userId}|${progress.channel_id}"
        var previousJob: Job? = null
        val job = saveScope.launch(start = CoroutineStart.LAZY) {
            previousJob?.cancelAndJoin()
            if (_activeProfileId.value != profileId || !sessionStore.isCurrent(session)) return@launch
            try {
                val response = apiService.updateSyncedWatchHistory(
                    WatchedHistoryPayload(items = emptyList(), live_playback_progress = progress),
                    target(session),
                )
                if (_activeProfileId.value == profileId && sessionStore.isCurrent(session)) {
                    applyRemoteHistory(response.items, syncOwnerKey(profileId, session), profileId = profileId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        previousJob = pendingLiveSaveJobs.put(key, job)
        previousJob?.cancel()
        job.invokeOnCompletion { pendingLiveSaveJobs.remove(key, job) }
        job.start()
    }

    // ==========================================
    // ★ 追加: KonomiRepository から移行したローカルDB操作
    // ==========================================

    /**
     * ローカルDBにキャッシュされている視聴履歴（レジュームポイント）をFlowとして取得します。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun getLocalWatchHistory(): Flow<List<WatchHistoryEntity>> =
        _activeProfileId.flatMapLatest { pid ->
            watchHistoryDao.getAllHistory(pid)
        }

    suspend fun getHistoryEntityById(id: Int): WatchHistoryEntity? {
        return watchHistoryDao.getById(id, _activeProfileId.value)
    }

    /**
     * アプリ内で最後に視聴したチャンネル（放送局）のリストをローカルDBから取得します。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun getLastChannels() = combine(
        _activeProfileId,
        settingsRepository.backendType,
    ) { pid, backendType -> pid to (backendType == "TIF") }
        .flatMapLatest { (pid, isTif) ->
            lastChannelDao.getLastChannelsForBackend(tif = isTif, profileId = pid)
        }

    /**
     * 複数の録画番組の視聴履歴をローカルDBから一括で取得します。
     * 同期時の差分チェックなどでパフォーマンスを向上させるために使用します。
     */
    suspend fun getHistoryEntitiesByIds(ids: List<Int>, profileId: String): List<WatchHistoryEntity> {
        return watchHistoryDao.getByIds(ids, profileId)
    }

    suspend fun saveToLocalHistory(entity: WatchHistoryEntity) {
        val profileId = _activeProfileId.value
        watchHistoryDao.insertOrUpdate(entity.copy(profileId = profileId))
    }

    /**
     * サーバーから取得した最新の視聴履歴リストをローカルDBへ一括保存します。
     */
    suspend fun saveAllToLocalHistory(entities: List<WatchHistoryEntity>, profileId: String) {
        if (profileId != _activeProfileId.value) return
        watchHistoryDao.insertOrUpdateAll(entities.map { it.copy(profileId = profileId) })
    }

    suspend fun deleteWatchHistory(programId: Int) {
        val profileId = _activeProfileId.value
        pendingSaveJobs.remove(programId)?.cancelAndJoin()
        val deletedAtMs = System.currentTimeMillis()
        watchHistoryDao.deleteById(programId, profileId)
        val session = sessionStore.current() ?: return
        val owner = syncOwnerKey(profileId, session)
        markPendingDelete(owner, programId, deletedAtMs)
        try {
            val response = apiService.deleteSyncedWatchHistoryItem(programId, target(session))
            if (_activeProfileId.value == profileId && sessionStore.isCurrent(session)) {
                clearPendingDelete(owner, programId)
                applyRemoteHistory(response.items, owner, isAuthoritativeSnapshot = true, profileId = profileId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    fun isHonomiLoggedIn(): Boolean = sessionStore.current() != null

    // ★追加: 履歴の全削除 (localOnly vs local + cloud)
    suspend fun clearWatchHistory(includeCloud: Boolean = true): Result<Unit> {
        val profileId = _activeProfileId.value
        pendingSaveJobs.values.toList().forEach { it.cancel() }
        pendingSaveJobs.clear()
        val clearedAtMs = System.currentTimeMillis()
        watchHistoryDao.clearForProfile(profileId)
        if (!includeCloud) {
            return Result.success(Unit)
        }
        val session = sessionStore.current() ?: return Result.success(Unit)
        val owner = syncOwnerKey(profileId, session)
        markPendingClear(owner, clearedAtMs)
        return try {
            apiService.clearSyncedWatchHistory(target(session))
            if (_activeProfileId.value == profileId && sessionStore.isCurrent(session)) {
                clearPendingClear(owner)
                clearAllPendingDeletes(owner)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun sessionIdentity(session: HonomiSession): String = "${session.origin}|${session.userId}"

    private fun syncOwnerKey(profileId: String, session: HonomiSession): String =
        "$profileId|${session.origin}|${session.userId}"

    private fun getHistoryOwner(profileId: String): String? {
        synchronized(syncLock) {
            val key = "$KEY_HISTORY_OWNER_PREFIX$profileId"
            syncPrefs.getString(key, null)?.let { return it }
            if (profileId == DEFAULT_PROFILE_ID) {
                val legacy = sessionStore.historyOwner()
                if (legacy != null) {
                    syncPrefs.edit().putString(key, legacy).apply()
                    return legacy
                }
            }
            return null
        }
    }

    private fun markHistoryOwner(profileId: String, session: HonomiSession) {
        synchronized(syncLock) {
            syncPrefs.edit()
                .putString("$KEY_HISTORY_OWNER_PREFIX$profileId", sessionIdentity(session))
                .apply()
        }
        if (profileId == DEFAULT_PROFILE_ID) {
            sessionStore.markHistoryOwner(session)
        }
    }

    private fun clearSyncMetadataForProfile(profileId: String) {
        val prefix = "$profileId|"
        synchronized(syncLock) {
            val deletes = loadPendingDeletesLocked()
            val deletesChanged = deletes.keys.removeAll { it.startsWith(prefix) }
            if (deletesChanged) {
                savePendingDeletesLocked(deletes)
            }
            val clears = loadPendingClearsLocked()
            val clearsChanged = clears.keys.removeAll { it.startsWith(prefix) }
            if (clearsChanged) {
                savePendingClearsLocked(clears)
            }
            syncPrefs.edit().remove("$KEY_HISTORY_OWNER_PREFIX$profileId").apply()
        }
    }

    private suspend fun flushPendingDeletes(
        session: HonomiSession,
        owner: String,
        profileId: String,
    ): Boolean {
        val pendingClearAt = getPendingClearAt(owner)
        if (pendingClearAt != null) {
            try {
                apiService.clearSyncedWatchHistory(target(session))
                if (_activeProfileId.value != profileId || !sessionStore.isCurrent(session)) return false
                clearPendingClear(owner)
                clearAllPendingDeletes(owner)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return false
            }
        }
        val pendingDeletes = getPendingDeletes(owner)
        for ((videoId, _) in pendingDeletes) {
            if (_activeProfileId.value != profileId || !sessionStore.isCurrent(session)) return false
            if (pendingSaveJobs.containsKey(videoId)) {
                clearPendingDelete(owner, videoId)
                continue
            }
            try {
                apiService.deleteSyncedWatchHistoryItem(videoId, target(session))
                if (_activeProfileId.value == profileId && sessionStore.isCurrent(session)) {
                    clearPendingDelete(owner, videoId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return false
            }
        }
        return true
    }

    private fun loadPendingDeletesLocked(): MutableMap<String, MutableMap<Int, Long>> {
        val raw = syncPrefs.getString(KEY_PENDING_DELETES, null) ?: return mutableMapOf()
        return runCatching {
            SharedGson.instance.fromJson<MutableMap<String, MutableMap<Int, Long>>>(raw, pendingDeleteMapType)
        }.getOrNull() ?: mutableMapOf()
    }

    private fun savePendingDeletesLocked(map: MutableMap<String, MutableMap<Int, Long>>) {
        syncPrefs.edit().putString(KEY_PENDING_DELETES, SharedGson.instance.toJson(map)).apply()
    }

    private fun loadPendingClearsLocked(): MutableMap<String, Long> {
        val raw = syncPrefs.getString(KEY_PENDING_CLEAR_AT, null) ?: return mutableMapOf()
        return runCatching {
            SharedGson.instance.fromJson<MutableMap<String, Long>>(raw, pendingClearMapType)
        }.getOrNull() ?: mutableMapOf()
    }

    private fun savePendingClearsLocked(map: MutableMap<String, Long>) {
        syncPrefs.edit().putString(KEY_PENDING_CLEAR_AT, SharedGson.instance.toJson(map)).apply()
    }

    private fun markPendingDelete(owner: String, videoId: Int, deletedAtMs: Long) {
        synchronized(syncLock) {
            val all = loadPendingDeletesLocked()
            val perOwner = all.getOrPut(owner) { mutableMapOf() }
            perOwner[videoId] = deletedAtMs
            savePendingDeletesLocked(all)
        }
    }

    private fun clearPendingDelete(owner: String, videoId: Int) {
        synchronized(syncLock) {
            val all = loadPendingDeletesLocked()
            val perOwner = all[owner] ?: return
            if (perOwner.remove(videoId) != null) {
                if (perOwner.isEmpty()) all.remove(owner)
                savePendingDeletesLocked(all)
            }
        }
    }

    private fun clearAllPendingDeletes(owner: String) {
        synchronized(syncLock) {
            val all = loadPendingDeletesLocked()
            if (all.remove(owner) != null) {
                savePendingDeletesLocked(all)
            }
        }
    }

    private fun getPendingDeletes(owner: String): Map<Int, Long> {
        synchronized(syncLock) {
            return loadPendingDeletesLocked()[owner]?.toMap().orEmpty()
        }
    }

    private fun markPendingClear(owner: String, clearedAtMs: Long) {
        synchronized(syncLock) {
            val all = loadPendingClearsLocked()
            all[owner] = clearedAtMs
            savePendingClearsLocked(all)
        }
    }

    private fun clearPendingClear(owner: String) {
        synchronized(syncLock) {
            val all = loadPendingClearsLocked()
            if (all.remove(owner) != null) {
                savePendingClearsLocked(all)
            }
        }
    }

    private fun getPendingClearAt(owner: String): Long? {
        synchronized(syncLock) {
            return loadPendingClearsLocked()[owner]
        }
    }

    private fun isSuppressedByPendingDelete(owner: String, videoId: Int, remoteUpdatedAtMs: Long): Boolean {
        synchronized(syncLock) {
            val clearAt = loadPendingClearsLocked()[owner]
            if (clearAt != null && remoteUpdatedAtMs <= clearAt) return true
            val deletedAt = loadPendingDeletesLocked()[owner]?.get(videoId) ?: return false
            return remoteUpdatedAtMs <= deletedAt
        }
    }
}
