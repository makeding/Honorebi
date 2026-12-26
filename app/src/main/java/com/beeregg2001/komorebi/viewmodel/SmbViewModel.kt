package com.beeregg2001.komorebi.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.profile.DEFAULT_OWNER_PROFILE_ID
import com.beeregg2001.komorebi.data.profile.ProfileRepository
import com.beeregg2001.komorebi.data.profile.ProfileSessionCoordinator
import com.beeregg2001.komorebi.data.profile.ProfileSwitchEvent
import com.beeregg2001.komorebi.data.repository.SmbWatchHistoryItem
import com.beeregg2001.komorebi.data.repository.SmbWatchHistoryStore
import com.beeregg2001.komorebi.ui.video.player.ChapterInfo
import com.beeregg2001.komorebi.ui.video.smb.player.SmbContextBuilder
import com.beeregg2001.komorebi.ui.video.smb.SmbItem
import com.beeregg2001.komorebi.ui.video.smb.SmbDirectoryReader
import com.beeregg2001.komorebi.ui.video.libraryFailureMessage
import com.beeregg2001.komorebi.util.ChapterParser
import com.beeregg2001.komorebi.util.SharedGson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import jcifs.smb.SmbFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import javax.inject.Inject

enum class SmbSortType { NAME, DATE, SIZE }
enum class SmbSortOrder { ASC, DESC }

@HiltViewModel
class SmbViewModel internal constructor(
    private val settingsRepository: SettingsRepository,
    private val context: Context,
    private val directoryReader: SmbDirectoryReader,
    private val smbWatchHistoryStore: SmbWatchHistoryStore = SmbWatchHistoryStore(context),
    private val activeProfileIdProvider: () -> String = { DEFAULT_OWNER_PROFILE_ID },
    private val profileSwitchEvents: Flow<ProfileSwitchEvent> = emptyFlow(),
) : ViewModel() {

    @Inject
    constructor(
        settingsRepository: SettingsRepository,
        @ApplicationContext context: Context,
        directoryReader: SmbDirectoryReader,
        smbWatchHistoryStore: SmbWatchHistoryStore,
        profileRepository: ProfileRepository,
        profileSessionCoordinator: ProfileSessionCoordinator,
    ) : this(
        settingsRepository = settingsRepository,
        context = context,
        directoryReader = directoryReader,
        smbWatchHistoryStore = smbWatchHistoryStore,
        activeProfileIdProvider = { profileRepository.activeProfileId.value },
        profileSwitchEvents = profileSessionCoordinator.profileSwitchEvents,
    )

    private val _currentPath = MutableStateFlow("")
    val currentPath: StateFlow<String> = _currentPath

    private val _rawFileList = MutableStateFlow<List<SmbItem>>(emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _activeSearchQuery = MutableStateFlow("")
    val activeSearchQuery: StateFlow<String> = _activeSearchQuery

    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory

    // ★ 修正: ソート状態をUI側から監視・設定できるように公開
    private val sortPreferences = context.getSharedPreferences("smb_sort", Context.MODE_PRIVATE)
    private val _sortType = MutableStateFlow(SmbSortType.entries.firstOrNull { it.name == sortPreferences.getString("type", null) } ?: SmbSortType.NAME)
    val sortType: StateFlow<SmbSortType> = _sortType

    private val _sortOrder = MutableStateFlow(SmbSortOrder.entries.firstOrNull { it.name == sortPreferences.getString("order", null) } ?: SmbSortOrder.ASC)
    val sortOrder: StateFlow<SmbSortOrder> = _sortOrder

    private val VLC_VIDEO_EXTENSIONS = setOf(
        "3g2", "3gp", "3gp2", "3gpp", "amv", "asf", "avi", "divx", "drc", "dv",
        "f4v", "flv", "gvi", "gxf", "ismv", "iso", "m1v", "m2v", "m2t", "m2ts",
        "m4v", "mkv", "mov", "mp2", "mp2v", "mp4", "mp4v", "mpe", "mpeg", "mpeg1",
        "mpeg2", "mpeg4", "mpg", "mpv2", "mts", "mtv", "mxf", "mxg", "nsv", "nuv",
        "ogg", "ogm", "ogv", "ogx", "ps", "rec", "rm", "rmvb", "rpl", "thp", "tod",
        "ts", "tts", "txd", "vob", "vro", "webm", "wm", "wmv", "wtv", "xesc"
    )

    val fileList: StateFlow<List<SmbItem>> = combine(
        _rawFileList, _activeSearchQuery, _sortType, _sortOrder
    ) { rawList, activeQuery, sortType, sortOrder ->
        rawList.filter { item ->
            // 横断的検索時は rawList にすでに絞り込まれた結果が入るが、念のためここでも安全機構としてフィルタ
            if (activeQuery.isNotBlank() && !item.name.contains(activeQuery, ignoreCase = true)) {
                return@filter false
            }
            if (!item.isDirectory) {
                val ext = item.name.substringAfterLast('.', "").lowercase()
                if (ext !in VLC_VIDEO_EXTENSIONS) {
                    return@filter false
                }
            }
            true
        }.sortedWith { a, b ->
            if (a.isDirectory && !b.isDirectory) return@sortedWith -1
            if (!a.isDirectory && b.isDirectory) return@sortedWith 1

            val result = when (sortType) {
                SmbSortType.NAME -> a.name.compareTo(b.name, ignoreCase = true)
                SmbSortType.DATE -> a.lastModified.compareTo(b.lastModified)
                SmbSortType.SIZE -> a.size.compareTo(b.size)
            }
            if (sortOrder == SmbSortOrder.ASC) result else -result
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage

    private var rootPath = ""
    private var cachedServers: List<SmbServer> = emptyList()
    private val lastFocusedPathByDir = mutableMapOf<String, String>()
    private var lastVisitedDirectory: String? = null

    fun recordFocusedPath(directoryPath: String, itemPath: String) {
        if (directoryPath.isNotBlank() && itemPath.isNotBlank()) {
            lastFocusedPathByDir[directoryPath] = itemPath
        }
    }

    fun focusedPathForDirectory(directoryPath: String): String? =
        lastFocusedPathByDir[directoryPath]

    fun lastDirectory(): String? = lastVisitedDirectory

    private val _drives = MutableStateFlow<List<SmbItem>>(emptyList())
    val drives: StateFlow<List<SmbItem>> = _drives

    private val _pinnedFolders = MutableStateFlow<List<SmbItem>>(emptyList())
    val pinnedFolders: StateFlow<List<SmbItem>> = _pinnedFolders

    val noHistoryFolders: StateFlow<Set<String>> = smbWatchHistoryStore.noHistoryFoldersFlow
    val smbHistoryByPath: StateFlow<Map<String, SmbWatchHistoryItem>> = smbWatchHistoryStore.historyFlow
        .map { items -> items.associateBy { it.path } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val prefs = context.getSharedPreferences(SMB_PREF_NAME, Context.MODE_PRIVATE)
    private var currentProfileId: String = activeProfileIdProvider().ifBlank { DEFAULT_OWNER_PROFILE_ID }

    // ★ 追加: 検索用のJob（キャンセルできるように保持）
    private var initJob: Job? = null
    private var searchJob: Job? = null
    private var directoryJob: Job? = null
    private var requestGeneration = 0L
    private var publishedRequest: Pair<String, String>? = null

    init {
        migrateLegacySmbPrefs()
        loadPinnedFolders(currentProfileId)
        loadSearchHistory(currentProfileId)
        viewModelScope.launch {
            profileSwitchEvents.collect { event ->
                onProfileSwitched(event.toProfileId)
            }
        }
    }

    private fun onProfileSwitched(profileId: String) {
        val nextId = profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }
        currentProfileId = nextId
        requestGeneration += 1
        initJob?.cancel()
        directoryJob?.cancel()
        searchJob?.cancel()
        cachedServers = emptyList()
        rootPath = ""
        publishedRequest = null
        _isLoading.value = false
        _errorMessage.value = null
        _drives.value = emptyList()
        _rawFileList.value = emptyList()
        _currentPath.value = ""
        _searchQuery.value = ""
        _activeSearchQuery.value = ""
        lastVisitedDirectory = null
        lastFocusedPathByDir.clear()
        loadPinnedFolders(nextId)
        loadSearchHistory(nextId)
    }

    private fun migrateLegacySmbPrefs() {
        if (prefs.contains(SMB_KEY_PINNED_LEGACY)) {
            val defaultKey = pinnedKey(DEFAULT_OWNER_PROFILE_ID)
            val editor = prefs.edit().remove(SMB_KEY_PINNED_LEGACY)
            if (!prefs.contains(defaultKey)) {
                prefs.getStringSet(SMB_KEY_PINNED_LEGACY, null)?.let {
                    editor.putStringSet(defaultKey, it.toSet())
                }
            }
            editor.apply()
        }
        val historyPrefs = context.getSharedPreferences(SMB_HISTORY_PREF, Context.MODE_PRIVATE)
        if (historyPrefs.contains(SMB_KEY_HISTORY_LEGACY)) {
            val defaultKey = searchHistoryKey(DEFAULT_OWNER_PROFILE_ID)
            val editor = historyPrefs.edit().remove(SMB_KEY_HISTORY_LEGACY)
            if (!historyPrefs.contains(defaultKey)) {
                historyPrefs.getString(SMB_KEY_HISTORY_LEGACY, null)?.let {
                    editor.putString(defaultKey, it)
                }
            }
            editor.apply()
        }
    }

    private fun loadPinnedFolders(profileId: String = currentProfileId) {
        val savedPaths = prefs.getStringSet(pinnedKey(profileId), emptySet()) ?: emptySet()
        val items = savedPaths.map { path ->
            val name = path.trimEnd('/').substringAfterLast('/')
            SmbItem(name = name, path = path, isDirectory = true, size = 0, lastModified = 0)
        }
        _pinnedFolders.value = items.sortedBy { it.name.lowercase() }
    }

    private fun loadSearchHistory(profileId: String = currentProfileId) {
        try {
            val historyPrefs = context.getSharedPreferences(SMB_HISTORY_PREF, Context.MODE_PRIVATE)
            val jsonString = historyPrefs.getString(searchHistoryKey(profileId), "[]")
            val jsonArray = JSONArray(jsonString)
            val list = ArrayList<String>()
            for (i in 0 until jsonArray.length()) list.add(jsonArray.getString(i))
            _searchHistory.value = list
        } catch (e: Exception) {
            _searchHistory.value = emptyList()
        }
    }

    private fun addSearchHistory(query: String) {
        val profileId = currentProfileId
        val currentList = _searchHistory.value.toMutableList()
        currentList.remove(query); currentList.add(0, query)
        if (currentList.size > 5) currentList.removeAt(currentList.lastIndex)
        _searchHistory.value = currentList
        viewModelScope.launch {
            try {
                val historyPrefs = context.getSharedPreferences(SMB_HISTORY_PREF, Context.MODE_PRIVATE)
                val jsonArray = JSONArray(currentList)
                historyPrefs.edit().putString(searchHistoryKey(profileId), jsonArray.toString()).apply()
            } catch (e: Exception) {
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    // ★ 修正: 検索時に配下のフォルダを横断的に検索するロジックを呼び出す
    fun searchFiles(query: String) {
        _activeSearchQuery.value = query
        _searchQuery.value = query
        if (query.isNotBlank()) {
            addSearchHistory(query)
            performRecursiveSearch(_currentPath.value, query)
        } else {
            // 検索が空になった場合は現在のディレクトリを再読み込み
            loadDirectory(_currentPath.value)
        }
    }

    fun clearSearch() {
        _activeSearchQuery.value = ""
        _searchQuery.value = ""
        loadDirectory(_currentPath.value)
    }

    // ★ 追加: メニューから指定されたソート条件を適用する
    fun setSort(type: SmbSortType, order: SmbSortOrder) {
        _sortType.value = type
        _sortOrder.value = order
        sortPreferences.edit().putString("type", type.name).putString("order", order.name).apply()
    }

    fun initSmb(resumePath: String? = null) {
        if (_isLoading.value) return
        initJob?.cancel()
        requestGeneration += 1
        val generation = requestGeneration
        _isLoading.value = true
        _errorMessage.value = null
        initJob = viewModelScope.launch {
            val json = try {
                settingsRepository.smbServerList.first()
            } catch (e: CancellationException) {
                if (generation == requestGeneration) _isLoading.value = false
                throw e
            } catch (e: Exception) {
                if (generation == requestGeneration && isActive) {
                    _errorMessage.value = libraryFailureMessage(context, e)
                    _isLoading.value = false
                }
                return@launch
            }
            if (generation != requestGeneration || !isActive) return@launch

            val type = object : TypeToken<List<SmbServer>>() {}.type
            val servers = try {
                SharedGson.instance.fromJson<List<SmbServer>>(json, type) ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }
            if (generation != requestGeneration || !isActive) return@launch
            cachedServers = servers

            if (cachedServers.isEmpty()) {
                _errorMessage.value =
                    "SMBサーバーが登録されていません。設定画面から追加してください。"
                _isLoading.value = false
                return@launch
            }

            val driveList = cachedServers.map { server ->
                val ip = server.ip.trim()
                val port = server.port.ifEmpty { "445" }
                val parts = ip.split("/", limit = 2)
                val host = parts[0]
                val share = if (parts.size > 1) "${parts[1].trimEnd('/')}/" else ""
                val url = "smb://$host:$port/$share"
                SmbItem(
                    name = server.name,
                    path = url,
                    isDirectory = true,
                    size = 0,
                    lastModified = 0
                )
            }

            _drives.value = driveList
            rootPath = driveList.first().path

            val targetPath = when {
                resumePath != null && resumePath.startsWith("smb://") -> {
                    val lastSlash = resumePath.trimEnd('/').lastIndexOf('/')
                    val parent = if (lastSlash > 6) resumePath.substring(0, lastSlash + 1) else rootPath
                    lastFocusedPathByDir[parent] = resumePath
                    parent
                }
                lastVisitedDirectory != null && driveList.any { lastVisitedDirectory!!.startsWith(it.path) } -> {
                    lastVisitedDirectory!!
                }
                else -> rootPath
            }

            loadDirectory(targetPath)
        }
    }

    fun retryCurrentRequest() {
        if (_isLoading.value) return
        when {
            cachedServers.isEmpty() || _currentPath.value.isBlank() -> initSmb()
            _activeSearchQuery.value.isNotBlank() -> performRecursiveSearch(_currentPath.value, _activeSearchQuery.value)
            else -> loadDirectory(_currentPath.value)
        }
    }

    private fun beginRequest(path: String, query: String): Long {
        requestGeneration += 1
        searchJob?.cancel()
        directoryJob?.cancel()
        _isLoading.value = true
        _errorMessage.value = null
        if (publishedRequest != (path to query)) _rawFileList.value = emptyList()
        _currentPath.value = path
        _searchQuery.value = query
        _activeSearchQuery.value = query
        return requestGeneration
    }

    fun loadDirectory(path: String) {
        lastVisitedDirectory = path
        val generation = beginRequest(path, "")
        directoryJob = viewModelScope.launch {

            try {
                val items = directoryReader.read(path, cachedServers)

                if (generation != requestGeneration || !isActive) return@launch
                _rawFileList.value = items
                publishedRequest = path to ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == requestGeneration && isActive) {
                    Log.e("SmbViewModel", "Failed to load SMB directory: $path", e)
                    _errorMessage.value = libraryFailureMessage(context, e)
                }
            } finally {
                if (generation == requestGeneration) _isLoading.value = false
            }
        }
    }

    // ==========================================
    // ★ 追加: SMB配下の横断的（再帰的）検索
    // ==========================================
    private fun performRecursiveSearch(basePath: String, query: String) {
        val generation = beginRequest(basePath, query)
        searchJob = viewModelScope.launch {
            val retainedItems = _rawFileList.value
            fun publish(items: List<SmbItem>) {
                if (generation == requestGeneration && isActive) {
                    _rawFileList.value = items
                    publishedRequest = basePath to query
                }
            }

            try {
                val foundItems = mutableListOf<SmbItem>()
                var lastUpdateTime = System.currentTimeMillis()
                var traversalFailure: Exception? = null

                // 再帰検索関数（深さ5まで制限して無限ループや遅延を防止）
                suspend fun traverse(path: String, depth: Int) {
                    ensureActive()
                    if (depth > 5) return
                    try {
                        val children = directoryReader.read(path, cachedServers)
                        for (child in children) {
                            ensureActive()
                            if (child.name.contains(query, ignoreCase = true)) {
                                foundItems.add(child)

                                // ★ リアルタイムプログレッシブ描画（0.5秒ごとにUIへ順次反映させる）
                                val now = System.currentTimeMillis()
                                if (now - lastUpdateTime > 500) {
                                    publish((retainedItems + foundItems).distinctBy { it.path })
                                    lastUpdateTime = now
                                }
                            }

                            // ディレクトリならさらに深堀り
                            if (child.isDirectory) traverse(child.path, depth + 1)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (depth == 0) throw e
                        traversalFailure = traversalFailure ?: e
                        Log.w("SmbViewModel", "Cannot access $path: ${e.message}")
                    }
                }

                traverse(basePath, 0)

                if (traversalFailure == null) publish(foundItems.distinctBy { it.path })
                else publish((retainedItems + foundItems).distinctBy { it.path })
                if (generation == requestGeneration) {
                    _errorMessage.value = traversalFailure?.let { libraryFailureMessage(context, it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == requestGeneration && isActive) {
                    Log.e("SmbViewModel", "Search error", e)
                    _errorMessage.value = libraryFailureMessage(context, e)
                }
            } finally {
                if (generation == requestGeneration) _isLoading.value = false
            }
        }
    }

    suspend fun loadChaptersForSmbItem(
        videoItem: SmbItem,
        server: SmbServer?,
        durationSec: Double
    ): List<ChapterInfo> {
        return withContext(Dispatchers.IO) {
            try {
                val user = server?.user ?: ""
                val pass = server?.password ?: ""
                val context = SmbContextBuilder.build(user, pass)
                try {
                    val basePath = videoItem.path
                    val nameWithoutExt = basePath.substringBeforeLast(".")
                    val candidates = listOf(
                        "$basePath.chapter",
                        "$nameWithoutExt.chapter",
                        "$basePath.chapter.txt",
                        "$nameWithoutExt.chapter.txt"
                    )

                    for (candidatePath in candidates) {
                        SmbFile(candidatePath, context).use { file ->
                            if (file.exists()) {
                                val text = ChapterParser.decode(file.inputStream.use { it.readBytes() })
                                return@withContext ChapterParser.parse(text, durationSec)
                            }
                        }
                    }

                    emptyList()
                } finally {
                    runCatching { context.close() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("SmbViewModel", "Failed to load chapters for SMB item", e)
                emptyList()
            }
        }
    }

    fun navigateUp(): Boolean {
        val current = _currentPath.value
        if (_drives.value.any { it.path == current } || current.count { it == '/' } <= 3) return false

        val parentPath = current.trimEnd('/').substringBeforeLast('/') + "/"
        loadDirectory(parentPath)
        return true
    }

    fun togglePin(item: SmbItem): Boolean {
        val currentList = _pinnedFolders.value.toMutableList()
        val existingItem = currentList.find { it.path == item.path }

        val isAdded = if (existingItem != null) {
            currentList.remove(existingItem)
            false
        } else {
            val itemToPin = if (item.isDirectory) item else item.copy(isDirectory = true)
            currentList.add(itemToPin)
            true
        }

        _pinnedFolders.value = currentList.sortedBy { it.name.lowercase() }
        prefs.edit().putStringSet(pinnedKey(currentProfileId), currentList.map { it.path }.toSet()).apply()
        return isAdded
    }

    fun isPinned(path: String): Boolean {
        return _pinnedFolders.value.any { it.path == path }
    }

    fun isHistoryDisabledForPath(path: String): Boolean {
        return smbWatchHistoryStore.isHistoryDisabledForPath(path)
    }

    fun isDirectNoHistoryFolder(path: String): Boolean {
        return smbWatchHistoryStore.isDirectNoHistoryFolder(path)
    }

    fun toggleNoHistoryFolder(item: SmbItem): Boolean {
        return smbWatchHistoryStore.toggleNoHistoryFolder(item.path)
    }

    fun resumePositionMs(path: String): Long {
        return smbWatchHistoryStore.resumePositionMs(path)
    }

    companion object {
        private const val SMB_PREF_NAME = "smb_prefs"
        private const val SMB_KEY_PINNED_LEGACY = "pinned_paths"
        private const val SMB_KEY_PINNED_PREFIX = "pinned_paths_"
        private const val SMB_HISTORY_PREF = "smb_search_history_pref"
        private const val SMB_KEY_HISTORY_LEGACY = "smb_history_list"
        private const val SMB_KEY_HISTORY_PREFIX = "smb_history_list_"

        private fun pinnedKey(profileId: String): String =
            "$SMB_KEY_PINNED_PREFIX${profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }}"

        private fun searchHistoryKey(profileId: String): String =
            "$SMB_KEY_HISTORY_PREFIX${profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }}"

        fun clearProfileSmbPrefs(context: Context, profileId: String) {
            val target = profileId.ifBlank { DEFAULT_OWNER_PROFILE_ID }
            context.getSharedPreferences(SMB_PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(pinnedKey(target))
                .apply()
            context.getSharedPreferences(SMB_HISTORY_PREF, Context.MODE_PRIVATE)
                .edit()
                .remove(searchHistoryKey(target))
                .apply()
        }
    }
}
