package com.beeregg2001.komorebi.data.repository

import android.content.Context
import androidx.annotation.Keep
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.KonomiProgram
import com.beeregg2001.komorebi.data.model.RecordedChannel
import com.beeregg2001.komorebi.ui.video.smb.SmbItem
import com.beeregg2001.komorebi.ui.video.smb.SmbThumbnailCapturer
import com.beeregg2001.komorebi.ui.video.smb.SmbTitleFormatter
import com.beeregg2001.komorebi.ui.video.smb.SmbTitleMode
import com.beeregg2001.komorebi.util.SharedGson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Keep
data class SmbWatchHistoryItem(
    val path: String,
    val name: String,
    val sizeBytes: Long = 0L,
    val lastModifiedMs: Long = 0L,
    val playbackPositionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val watchedAtMs: Long = System.currentTimeMillis(),
    val thumbnailPath: String? = null,
)

@Singleton
class SmbWatchHistoryStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        private const val PREF_NAME = "smb_watch_history_prefs"
        const val DEFAULT_PROFILE_ID = AppDatabase.DEFAULT_PROFILE_ID
        private const val KEY_ITEMS = "items_json"
        private const val KEY_NO_HISTORY_FOLDERS = "no_history_folders"
        private const val MAX_ITEMS = 50
        private const val MIN_SAVE_POSITION_MS = 5_000L
        private const val END_COMPLETION_MARGIN_MS = 15_000L

        fun normalizeFolderPath(path: String): String {
            val trimmed = path.trim()
            return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        }

        private fun keyItems(profileId: String): String = "${KEY_ITEMS}_$profileId"
        private fun keyNoHistoryFolders(profileId: String): String = "${KEY_NO_HISTORY_FOLDERS}_$profileId"
    }

    private val prefs by lazy { context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE) }
    private val listType = object : TypeToken<List<SmbWatchHistoryItem>>() {}.type
    private val lock = Any()
    private var activeProfileId: String = DEFAULT_PROFILE_ID

    private val _historyFlow = MutableStateFlow<List<SmbWatchHistoryItem>>(emptyList())
    val historyFlow: StateFlow<List<SmbWatchHistoryItem>> = _historyFlow.asStateFlow()

    private val _noHistoryFoldersFlow = MutableStateFlow<Set<String>>(emptySet())
    val noHistoryFoldersFlow: StateFlow<Set<String>> = _noHistoryFoldersFlow.asStateFlow()

    init {
        synchronized(lock) {
            migrateLegacyPrefsLocked()
            _historyFlow.value = loadLocked(activeProfileId)
            _noHistoryFoldersFlow.value = loadNoHistoryFoldersLocked(activeProfileId)
        }
    }

    fun switchProfile(profileId: String) {
        val target = profileId.ifBlank { DEFAULT_PROFILE_ID }
        synchronized(lock) {
            if (activeProfileId == target) return
            activeProfileId = target
            _historyFlow.value = loadLocked(target)
            _noHistoryFoldersFlow.value = loadNoHistoryFoldersLocked(target)
        }
    }

    fun clearProfileData(profileId: String) {
        val target = profileId.ifBlank { DEFAULT_PROFILE_ID }
        synchronized(lock) {
            val items = if (target == activeProfileId) _historyFlow.value else loadLocked(target)
            items.forEach { item ->
                if (!isThumbnailReferencedElsewhereLocked(target, item)) {
                    deleteThumbnailFiles(item)
                }
            }
            prefs.edit()
                .remove(keyItems(target))
                .remove(keyNoHistoryFolders(target))
                .apply()
            if (target == activeProfileId) {
                _historyFlow.value = emptyList()
                _noHistoryFoldersFlow.value = emptySet()
            }
        }
    }

    fun isHistoryDisabledForPath(path: String): Boolean {
        val prefixes = _noHistoryFoldersFlow.value
        if (prefixes.isEmpty()) return false
        val normalized = normalizeFolderPath(path)
        return prefixes.any { prefix ->
            path.startsWith(prefix) || normalized.startsWith(prefix)
        }
    }

    fun isDirectNoHistoryFolder(folderPath: String): Boolean {
        val normalized = normalizeFolderPath(folderPath)
        return normalized in _noHistoryFoldersFlow.value
    }

    fun toggleNoHistoryFolder(folderPath: String): Boolean {
        val normalized = normalizeFolderPath(folderPath)
        synchronized(lock) {
            val current = _noHistoryFoldersFlow.value.toMutableSet()
            val enabled = if (normalized in current) {
                current.remove(normalized)
                false
            } else {
                current.add(normalized)
                true
            }
            persistNoHistoryFoldersLocked(activeProfileId, current)
            if (enabled) {
                purgePrefixLocked(activeProfileId, normalized)
            }
            return enabled
        }
    }

    fun saveProgress(
        item: SmbItem,
        positionMs: Long,
        durationMs: Long,
        thumbnailPath: String? = null,
    ) {
        if (positionMs < MIN_SAVE_POSITION_MS && thumbnailPath == null) return
        val normalizedPosSec = if (durationMs > 0L && positionMs >= durationMs - END_COMPLETION_MARGIN_MS) {
            0.0
        } else {
            (positionMs.coerceAtLeast(0L)) / 1000.0
        }
        val durationSec = (durationMs.coerceAtLeast(0L)) / 1000.0
        val now = System.currentTimeMillis()
        synchronized(lock) {
            if (isHistoryDisabledForPath(item.path)) return
            val current = _historyFlow.value.toMutableList()
            val existing = current.firstOrNull { it.path == item.path }
            current.removeAll { it.path == item.path }
            val resolvedThumb = thumbnailPath
                ?: existing?.thumbnailPath?.takeIf { File(it).exists() }
                ?: item.thumbnailUrl
            current.add(
                0,
                SmbWatchHistoryItem(
                    path = item.path,
                    name = item.name,
                    sizeBytes = item.size,
                    lastModifiedMs = item.lastModified,
                    playbackPositionSec = if (positionMs >= MIN_SAVE_POSITION_MS) normalizedPosSec else (existing?.playbackPositionSec ?: 0.0),
                    durationSec = if (durationSec > 0.0) durationSec else (existing?.durationSec ?: 0.0),
                    watchedAtMs = now,
                    thumbnailPath = resolvedThumb,
                ),
            )
            val trimmed = current.take(MAX_ITEMS)
            persistLocked(activeProfileId, trimmed)
        }
    }

    fun updateThumbnail(path: String, thumbnailPath: String) {
        synchronized(lock) {
            if (isHistoryDisabledForPath(path)) return
            val current = _historyFlow.value
            val idx = current.indexOfFirst { it.path == path }
            if (idx < 0) return
            val updated = current.toMutableList()
            updated[idx] = updated[idx].copy(thumbnailPath = thumbnailPath)
            persistLocked(activeProfileId, updated)
        }
    }

    fun removeByPath(path: String) {
        synchronized(lock) {
            val current = _historyFlow.value
            val removed = current.filter { it.path == path }
            if (removed.isEmpty()) return
            removed.forEach { item ->
                if (!isThumbnailReferencedElsewhereLocked(activeProfileId, item)) {
                    deleteThumbnailFiles(item)
                }
            }
            persistLocked(activeProfileId, current.filterNot { it.path == path })
        }
    }

    fun clearAll() {
        synchronized(lock) {
            val current = _historyFlow.value
            current.forEach { item ->
                if (!isThumbnailReferencedElsewhereLocked(activeProfileId, item)) {
                    deleteThumbnailFiles(item)
                }
            }
            if (current.isNotEmpty()) {
                persistLocked(activeProfileId, emptyList())
            }
        }
    }

    fun resumePositionMs(path: String): Long {
        val item = _historyFlow.value.firstOrNull { it.path == path } ?: return 0L
        return (item.playbackPositionSec * 1000.0).toLong().coerceAtLeast(0L)
    }

    fun toHistoryPrograms(
        items: List<SmbWatchHistoryItem>,
        titleMode: SmbTitleMode = SmbTitleMode.FRIENDLY,
    ): List<KonomiHistoryProgram> {
        return items.map { item ->
            val endMs = item.watchedAtMs
            val durationMs = (item.durationSec * 1000.0).toLong().coerceAtLeast(0L)
            val startMs = (endMs - durationMs).coerceAtLeast(0L)
            val validThumb = item.thumbnailPath?.takeIf { File(it).exists() }
            KonomiHistoryProgram(
                program = KonomiProgram(
                    id = "smb:${item.path}",
                    title = SmbTitleFormatter.formatTitle(item.name, titleMode, item.path),
                    description = "SMB ファイル",
                    detail = null,
                    start_time = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(startMs)),
                    end_time = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(endMs)),
                    channel_id = "smb",
                ),
                playback_position = item.playbackPositionSec,
                last_watched_at = DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(item.watchedAtMs)),
                channel = RecordedChannel(
                    id = "smb",
                    displayChannelId = "smb",
                    type = "SMB",
                    name = "SMB",
                    channelNumber = "",
                ),
                smbPath = item.path,
                smbThumbnailPath = validThumb,
                smbSizeBytes = item.sizeBytes,
                smbLastModifiedMs = item.lastModifiedMs,
            )
        }
    }

    private fun migrateLegacyPrefsLocked() {
        val hasLegacyItems = prefs.contains(KEY_ITEMS)
        val hasLegacyFolders = prefs.contains(KEY_NO_HISTORY_FOLDERS)
        if (!hasLegacyItems && !hasLegacyFolders) return

        val editor = prefs.edit()
        if (hasLegacyItems) {
            val defaultItemsKey = keyItems(DEFAULT_PROFILE_ID)
            if (!prefs.contains(defaultItemsKey)) {
                prefs.getString(KEY_ITEMS, null)?.let { editor.putString(defaultItemsKey, it) }
            }
            editor.remove(KEY_ITEMS)
        }
        if (hasLegacyFolders) {
            val defaultFoldersKey = keyNoHistoryFolders(DEFAULT_PROFILE_ID)
            if (!prefs.contains(defaultFoldersKey)) {
                prefs.getStringSet(KEY_NO_HISTORY_FOLDERS, null)?.let {
                    editor.putStringSet(defaultFoldersKey, it.toSet())
                }
            }
            editor.remove(KEY_NO_HISTORY_FOLDERS)
        }
        editor.apply()
    }

    private fun loadLocked(profileId: String): List<SmbWatchHistoryItem> {
        val raw = prefs.getString(keyItems(profileId), null) ?: return emptyList()
        return runCatching {
            SharedGson.instance.fromJson<List<SmbWatchHistoryItem>>(raw, listType)
        }.getOrNull()?.sortedByDescending { it.watchedAtMs }.orEmpty()
    }

    private fun persistLocked(profileId: String, items: List<SmbWatchHistoryItem>) {
        if (profileId == activeProfileId) {
            _historyFlow.value = items
        }
        prefs.edit().putString(keyItems(profileId), SharedGson.instance.toJson(items)).apply()
    }

    private fun loadNoHistoryFoldersLocked(profileId: String): Set<String> {
        return prefs.getStringSet(keyNoHistoryFolders(profileId), emptySet())
            .orEmpty()
            .map { normalizeFolderPath(it) }
            .toSet()
    }

    private fun persistNoHistoryFoldersLocked(profileId: String, folders: Set<String>) {
        val immutable = folders.toSet()
        if (profileId == activeProfileId) {
            _noHistoryFoldersFlow.value = immutable
        }
        prefs.edit().putStringSet(keyNoHistoryFolders(profileId), immutable).apply()
    }

    private fun purgePrefixLocked(profileId: String, normalizedPrefix: String) {
        val current = if (profileId == activeProfileId) _historyFlow.value else loadLocked(profileId)
        val toRemove = current.filter { it.path.startsWith(normalizedPrefix) }
        if (toRemove.isEmpty()) return
        toRemove.forEach { item ->
            if (!isThumbnailReferencedElsewhereLocked(profileId, item)) {
                deleteThumbnailFiles(item)
            }
        }
        persistLocked(profileId, current.filterNot { it.path.startsWith(normalizedPrefix) })
    }

    private fun isThumbnailReferencedElsewhereLocked(
        excludedProfileId: String,
        item: SmbWatchHistoryItem,
    ): Boolean {
        val excludedKey = keyItems(excludedProfileId)
        val prefix = "${KEY_ITEMS}_"
        for ((key, value) in prefs.all) {
            if (!key.startsWith(prefix) || key == excludedKey) continue
            val raw = value as? String ?: continue
            val others = runCatching {
                SharedGson.instance.fromJson<List<SmbWatchHistoryItem>>(raw, listType)
            }.getOrNull().orEmpty()
            if (others.any { other ->
                    other.path == item.path ||
                        (item.thumbnailPath != null && other.thumbnailPath == item.thumbnailPath)
                }
            ) {
                return true
            }
        }
        return false
    }

    private fun deleteThumbnailFiles(item: SmbWatchHistoryItem) {
        item.thumbnailPath?.let { path ->
            runCatching { File(path).takeIf { it.exists() }?.delete() }
        }
        runCatching {
            val cacheFile = SmbThumbnailCapturer.cacheFileFor(context, item.path)
            if (cacheFile.exists()) cacheFile.delete()
        }
    }
}
