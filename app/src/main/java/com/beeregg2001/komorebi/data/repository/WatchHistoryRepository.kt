package com.beeregg2001.komorebi.data.repository

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.beeregg2001.komorebi.data.api.KonomiApi
import com.beeregg2001.komorebi.data.api.HistorySyncBackendTarget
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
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
        private const val SYNC_PREF_NAME = "watch_history_sync_prefs"
        private const val KEY_PENDING_DELETES = "pending_deletes_json"
        private const val KEY_PENDING_CLEAR_AT = "pending_clear_at_json"
    }

    private val syncPrefs by lazy { context.getSharedPreferences(SYNC_PREF_NAME, Context.MODE_PRIVATE) }
    private val syncLock = Any()
    private val pendingDeleteMapType = object : TypeToken<MutableMap<String, MutableMap<Int, Long>>>() {}.type
    private val pendingClearMapType = object : TypeToken<MutableMap<String, Long>>() {}.type

    private val saveExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled exception in watch history saveScope", throwable)
    }
    private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + saveExceptionHandler)
    private val pendingSaveJobs = ConcurrentHashMap<Int, Job>()
    private val pendingLiveSaveJobs = ConcurrentHashMap<String, Job>()

    private fun target(session: HonomiSession) =
        HistorySyncBackendTarget(session.origin, "Bearer ${session.token}")

    @RequiresApi(Build.VERSION_CODES.O)
    fun getWatchHistoryFlow(): Flow<List<KonomiHistoryProgram>> {
        return watchHistoryDao.getAllHistory().map { entities ->
            entities.map { KonomiDataMapper.toUiModel(it) }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    suspend fun refreshHistoryFromApi() {
        val session = sessionStore.current() ?: return
        val owner = sessionIdentity(session)
        try {
            if (!flushPendingDeletes(session, owner)) return
            val response = apiService.getSyncedWatchHistory(target(session))
            if (sessionStore.isCurrent(session)) {
                applyRemoteHistory(response.items, owner, isAuthoritativeSnapshot = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    suspend fun saveWatchHistory(program: RecordedProgram, positionSeconds: Double, durationSeconds: Double? = null) {
        saveWatchHistory(program, positionSeconds, durationSeconds, sessionStore.current())
    }

    private suspend fun saveWatchHistory(
        program: RecordedProgram,
        positionSeconds: Double,
        durationSeconds: Double?,
        session: HonomiSession?,
    ) {
        // 1. ローカルDBに保存
        val entity = KonomiDataMapper.toEntity(program, positionSeconds)
        watchHistoryDao.insertOrUpdate(entity)

        if (session != null && sessionStore.isCurrent(session)) {
            val owner = sessionIdentity(session)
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
                if (sessionStore.isCurrent(session)) applyRemoteHistory(response.items, owner)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    suspend fun syncWithServer() {
        val session = sessionStore.current() ?: return
        val owner = sessionIdentity(session)
        val previousOwner = sessionStore.historyOwner()
        if (previousOwner != null && !sessionStore.isHistoryOwner(session)) {
            val remoteItems = apiService.getSyncedWatchHistory(target(session)).items
            if (!sessionStore.isCurrent(session)) return
            watchHistoryDao.clearAll()
            applyRemoteHistory(remoteItems, owner, isAuthoritativeSnapshot = true)
            sessionStore.markHistoryOwner(session)
            return
        }
        flushPendingDeletes(session, owner)
        val localItems = watchHistoryDao.getAllHistoryOnce().map {
            WatchedHistoryItem(
                videoId = it.id,
                playbackPosition = it.playbackPosition,
                createdAt = it.watchedAt / 1000.0,
                updatedAt = it.watchedAt / 1000.0,
            )
        }
        val merged = apiService.updateSyncedWatchHistory(WatchedHistoryPayload(localItems), target(session))
        if (!sessionStore.isCurrent(session)) return
        applyRemoteHistory(merged.items, owner)
        sessionStore.markHistoryOwner(session)
    }

    private suspend fun applyRemoteHistory(
        items: List<WatchedHistoryItem>,
        owner: String? = null,
        isAuthoritativeSnapshot: Boolean = false,
    ) {
        if (isAuthoritativeSnapshot) {
            val remoteIds = items.map { it.videoId }.toSet()
            watchHistoryDao.getAllHistoryOnce().forEach { local ->
                if (local.id !in remoteIds && !pendingSaveJobs.containsKey(local.id)) {
                    watchHistoryDao.deleteById(local.id)
                }
            }
        }
        items.forEach { remote ->
            val watchedAt = (remote.updatedAt * 1000).toLong()
            if (owner != null && isSuppressedByPendingDelete(owner, remote.videoId, watchedAt)) {
                return@forEach
            }
            val local = watchHistoryDao.getById(remote.videoId)
            if (local != null && watchedAt > local.watchedAt) {
                watchHistoryDao.insertOrUpdate(
                    local.copy(playbackPosition = remote.playbackPosition, watchedAt = watchedAt)
                )
            } else if (local == null) {
                konomiRepository.getRecordedProgram(remote.videoId).getOrNull()?.let { program ->
                    watchHistoryDao.insertOrUpdate(
                        KonomiDataMapper.toEntity(program, remote.playbackPosition).copy(watchedAt = watchedAt)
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
        val session = sessionStore.current()
        var previousJob: Job? = null
        val job = saveScope.launch(start = CoroutineStart.LAZY) {
            previousJob?.cancelAndJoin()
            saveWatchHistory(program, positionSeconds, durationSeconds, session)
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
        return { progress -> enqueueLiveWatchHistorySave(session, progress) }
    }

    private fun enqueueLiveWatchHistorySave(session: HonomiSession, progress: LiveHistoryPlaybackProgress) {
        val key = "${session.origin}|${session.userId}|${progress.channel_id}"
        var previousJob: Job? = null
        val job = saveScope.launch(start = CoroutineStart.LAZY) {
            previousJob?.cancelAndJoin()
            if (!sessionStore.isCurrent(session)) return@launch
            try {
                val response = apiService.updateSyncedWatchHistory(
                    WatchedHistoryPayload(items = emptyList(), live_playback_progress = progress),
                    target(session),
                )
                if (sessionStore.isCurrent(session)) applyRemoteHistory(response.items, sessionIdentity(session))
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
    fun getLocalWatchHistory(): Flow<List<WatchHistoryEntity>> = watchHistoryDao.getAllHistory()

    suspend fun getHistoryEntityById(id: Int): WatchHistoryEntity? {
        return watchHistoryDao.getById(id)
    }

    /**
     * アプリ内で最後に視聴したチャンネル（放送局）のリストをローカルDBから取得します。
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun getLastChannels() = settingsRepository.backendType.flatMapLatest {
        lastChannelDao.getLastChannelsForBackend(it == "TIF")
    }

    /**
     * 複数の録画番組の視聴履歴をローカルDBから一括で取得します。
     * 同期時の差分チェックなどでパフォーマンスを向上させるために使用します。
     */
    suspend fun getHistoryEntitiesByIds(ids: List<Int>): List<WatchHistoryEntity> {
        return watchHistoryDao.getByIds(ids)
    }

    suspend fun saveToLocalHistory(entity: WatchHistoryEntity) {
        watchHistoryDao.insertOrUpdate(entity)
    }

    /**
     * サーバーから取得した最新の視聴履歴リストをローカルDBへ一括保存します。
     */
    suspend fun saveAllToLocalHistory(entities: List<WatchHistoryEntity>) {
        watchHistoryDao.insertOrUpdateAll(entities)
    }

    suspend fun deleteWatchHistory(programId: Int) {
        pendingSaveJobs.remove(programId)?.cancelAndJoin()
        val deletedAtMs = System.currentTimeMillis()
        watchHistoryDao.deleteById(programId)
        val session = sessionStore.current() ?: return
        val owner = sessionIdentity(session)
        markPendingDelete(owner, programId, deletedAtMs)
        try {
            val response = apiService.deleteSyncedWatchHistoryItem(programId, target(session))
            if (sessionStore.isCurrent(session)) {
                clearPendingDelete(owner, programId)
                applyRemoteHistory(response.items, owner, isAuthoritativeSnapshot = true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    fun isHonomiLoggedIn(): Boolean = sessionStore.current() != null

    // ★追加: 履歴の全削除 (localOnly vs local + cloud)
    suspend fun clearWatchHistory(includeCloud: Boolean = true): Result<Unit> {
        pendingSaveJobs.values.toList().forEach { it.cancel() }
        pendingSaveJobs.clear()
        val clearedAtMs = System.currentTimeMillis()
        watchHistoryDao.clearAll()
        if (!includeCloud) {
            return Result.success(Unit)
        }
        val session = sessionStore.current() ?: return Result.success(Unit)
        val owner = sessionIdentity(session)
        markPendingClear(owner, clearedAtMs)
        return try {
            apiService.clearSyncedWatchHistory(target(session))
            if (sessionStore.isCurrent(session)) {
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

    private suspend fun flushPendingDeletes(session: HonomiSession, owner: String): Boolean {
        val pendingClearAt = getPendingClearAt(owner)
        if (pendingClearAt != null) {
            try {
                apiService.clearSyncedWatchHistory(target(session))
                if (!sessionStore.isCurrent(session)) return false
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
            if (!sessionStore.isCurrent(session)) return false
            if (pendingSaveJobs.containsKey(videoId)) {
                clearPendingDelete(owner, videoId)
                continue
            }
            try {
                apiService.deleteSyncedWatchHistoryItem(videoId, target(session))
                if (sessionStore.isCurrent(session)) {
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
