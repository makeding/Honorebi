package com.beeregg2001.komorebi.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import androidx.paging.map
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.common.UserFacingFailure
import com.beeregg2001.komorebi.common.userFacingFailure
import com.beeregg2001.komorebi.data.local.dao.RecordedProgramDao
import com.beeregg2001.komorebi.data.mapper.KonomiDataMapper
import com.beeregg2001.komorebi.data.mapper.RecordDataMapper
import com.beeregg2001.komorebi.data.model.CaptureItem
import com.beeregg2001.komorebi.data.model.CaptureProgramAlbumItem
import com.beeregg2001.komorebi.data.model.CaptureProgramItem
import com.beeregg2001.komorebi.data.model.CaptureTagItem
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.MylistEntry
import com.beeregg2001.komorebi.data.model.NHKExclusionState
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.paging.RecordedProgramPagingSource
import com.beeregg2001.komorebi.data.repository.AppContentStore
import com.beeregg2001.komorebi.data.repository.KonomiRepository
import com.beeregg2001.komorebi.data.repository.LiveProvider
import com.beeregg2001.komorebi.data.repository.NHKExclusionRepository
import com.beeregg2001.komorebi.data.repository.RecordProvider
import com.beeregg2001.komorebi.data.repository.ReserveProvider
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import com.beeregg2001.komorebi.data.sync.RecordSyncEngine
import com.beeregg2001.komorebi.data.sync.SyncProgress
import com.beeregg2001.komorebi.data.watchnext.WatchProgressPolicy
import com.beeregg2001.komorebi.data.model.RecordCategory
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import retrofit2.HttpException
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

private const val TAG = "Komorebi_RecordVM"
private const val PREF_NAME = "search_history_pref"
private const val KEY_HISTORY = "history_list"
private const val SERIES_VISIBILITY_PAGE_LIMIT = 8

// ★ 追加: 録画リスト用のソート列挙型
enum class RecordSortType { DATE, TITLE, DURATION }
enum class RecordSortOrder { ASC, DESC }

private data class FilterState(
    val category: RecordCategory,
    val channelId: String?,
    val genre: String?,
    val day: String?,
    val query: String,
    val sortType: RecordSortType,  // ★ 追加
    val sortOrder: RecordSortOrder // ★ 追加
)

data class SeriesInfo(
    val seriesId: Int? = null,
    val displayTitle: String,
    val searchKeyword: String,
    val programCount: Int,
    val representativeVideoId: Int,
    val description: String = "",
    val thumbnailVideoIds: List<Int> = emptyList(),
    val isEpisodic: Boolean = false,
    val directThumbnailUrl: String? = null,
    val apiThumbnailUrl: String? = null,
    val channelIds: List<String> = emptyList(),
    val hasVisibleOnlyMetadata: Boolean = false,
)

data class ExpandedSeriesState(
    val seriesId: Int? = null,
    val isLoading: Boolean = false,
    val programs: List<RecordedProgram> = emptyList(),
    val errorMessage: String? = null,
)

sealed interface ProgramOpenLookup {
    data class Found(val program: RecordedProgram) : ProgramOpenLookup
    data object Excluded : ProgramOpenLookup
    data object NotFound : ProgramOpenLookup
    data class Failure(val failure: UserFacingFailure) : ProgramOpenLookup
}

private val PROGRAM_OPEN_RETRY_DELAYS_MS = listOf(300L, 700L)
private const val PROGRAM_OPEN_ATTEMPT_TIMEOUT_MS = 5_000L

internal suspend fun resolveProgramOpenLookup(
    videoId: Int,
    isExclusionLoaded: () -> Boolean,
    isExcluded: (RecordedProgram) -> Boolean,
    load: suspend (Int) -> Result<RecordedProgram>,
    retryDelaysMs: List<Long> = PROGRAM_OPEN_RETRY_DELAYS_MS,
    attemptTimeoutMs: Long = PROGRAM_OPEN_ATTEMPT_TIMEOUT_MS,
    sleep: suspend (Long) -> Unit = { delay(it) },
): ProgramOpenLookup {
    if (!isExclusionLoaded()) {
        return ProgramOpenLookup.Failure(
            UserFacingFailure("除外設定の読み込みが完了していません。", "EXCLUSION_NOT_LOADED"),
        )
    }
    var lastError: Throwable? = null
    val totalAttempts = retryDelaysMs.size + 1
    for (attempt in 0 until totalAttempts) {
        val result = try {
            withTimeout(attemptTimeoutMs) { load(videoId) }
        } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
            Result.failure(error)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Result.failure(error)
        }

        if (result.isSuccess) {
            val program = result.getOrThrow()
            return if (isExcluded(program)) {
                ProgramOpenLookup.Excluded
            } else {
                ProgramOpenLookup.Found(program)
            }
        }

        val error = result.exceptionOrNull()
        if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) {
            throw error
        }
        lastError = error
        val httpCode = generateSequence(error) { it.cause }
            .take(8)
            .filterIsInstance<HttpException>()
            .firstOrNull()
            ?.code()
        if (httpCode == 404) {
            return ProgramOpenLookup.NotFound
        }
        if (httpCode == 401 || httpCode == 403) {
            Log.w(TAG, "Program open lookup rejected for videoId=$videoId (HTTP $httpCode)", error)
            return ProgramOpenLookup.Failure(userFacingFailure(error, "RECORDING_LOOKUP_FAILED"))
        }

        Log.w(
            TAG,
            "Program open lookup attempt ${attempt + 1}/$totalAttempts failed for videoId=$videoId",
            error,
        )
        if (attempt < retryDelaysMs.size) {
            sleep(retryDelaysMs[attempt])
        }
    }
    return ProgramOpenLookup.Failure(userFacingFailure(lastError, "RECORDING_LOOKUP_FAILED"))
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class RecordViewModel @Inject constructor(
    private val liveProvider: LiveProvider,
    private val recordProvider: RecordProvider,
    private val reserveProvider: ReserveProvider,
    private val historyRepository: WatchHistoryRepository,
    private val settingsRepository: SettingsRepository,
    private val syncEngine: RecordSyncEngine,
    private val programDao: RecordedProgramDao,
    private val appContentStore: AppContentStore,
    private val nhkExclusionRepository: NHKExclusionRepository,
    private val smbWatchHistoryStore: com.beeregg2001.komorebi.data.repository.SmbWatchHistoryStore,
    private val konomiRepository: KonomiRepository,
    @ApplicationContext private val context: Context
) : ViewModel() {

    val syncProgress: StateFlow<SyncProgress> = syncEngine.syncProgress

    private val _selectedCategory = MutableStateFlow(RecordCategory.ALL)
    val selectedCategory: StateFlow<RecordCategory> = _selectedCategory.asStateFlow()

    private val _selectedGenre = MutableStateFlow<String?>(null)
    val selectedGenre: StateFlow<String?> = _selectedGenre.asStateFlow()

    private val _selectedChannelId = MutableStateFlow<String?>(null)
    val selectedChannelId: StateFlow<String?> = _selectedChannelId.asStateFlow()

    private val _selectedDay = MutableStateFlow<String?>(null)
    val selectedDay: StateFlow<String?> = _selectedDay.asStateFlow()

    // ★ 追加: ソート状態の管理
    private val sortPreferences = context.getSharedPreferences("record_sort", Context.MODE_PRIVATE)
    private val _sortType = MutableStateFlow(RecordSortType.entries.firstOrNull { it.name == sortPreferences.getString("type", null) } ?: RecordSortType.DATE)
    val sortType: StateFlow<RecordSortType> = _sortType.asStateFlow()

    private val _sortOrder = MutableStateFlow(RecordSortOrder.entries.firstOrNull { it.name == sortPreferences.getString("order", null) } ?: RecordSortOrder.DESC)
    val sortOrder: StateFlow<RecordSortOrder> = _sortOrder.asStateFlow()

    private val _activeSearchQuery = MutableStateFlow("")
    val activeSearchQuery: StateFlow<String> = _activeSearchQuery.asStateFlow()

    private val _activeSeriesTitle = MutableStateFlow<String?>(null)
    val activeSeriesTitle: StateFlow<String?> = _activeSeriesTitle.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _categoryBeforeSearch = MutableStateFlow<RecordCategory?>(null)
    val categoryBeforeSearch: StateFlow<RecordCategory?> = _categoryBeforeSearch.asStateFlow()

    private val _selectedSeriesGenre = MutableStateFlow<String?>(null)
    val selectedSeriesGenre: StateFlow<String?> = _selectedSeriesGenre.asStateFlow()

    // ★ マイリスト状態
    val mylistEntries: StateFlow<List<MylistEntry>> = konomiRepository.mylistEntries
    private val _mylistPrograms = MutableStateFlow<List<RecordedProgram>>(emptyList())
    val mylistPrograms: StateFlow<List<RecordedProgram>> = _mylistPrograms.asStateFlow()
    private val _isMylistLoading = MutableStateFlow(false)
    val isMylistLoading: StateFlow<Boolean> = _isMylistLoading.asStateFlow()
    private val _mylistError = MutableStateFlow<UserFacingFailure?>(null)
    val mylistError: StateFlow<UserFacingFailure?> = _mylistError.asStateFlow()

    // ★ キャプチャ状態
    private val _captures = MutableStateFlow<List<CaptureItem>>(emptyList())
    val captures: StateFlow<List<CaptureItem>> = _captures.asStateFlow()
    private val _capturePrograms = MutableStateFlow<Map<Int, CaptureProgramItem>>(emptyMap())
    val capturePrograms: StateFlow<Map<Int, CaptureProgramItem>> = _capturePrograms.asStateFlow()
    private val _captureAlbums = MutableStateFlow<List<CaptureProgramAlbumItem>>(emptyList())
    val captureAlbums: StateFlow<List<CaptureProgramAlbumItem>> = _captureAlbums.asStateFlow()
    private val _captureTags = MutableStateFlow<List<CaptureTagItem>>(emptyList())
    val captureTags: StateFlow<List<CaptureTagItem>> = _captureTags.asStateFlow()
    private val _selectedCaptureProgramId = MutableStateFlow<Int?>(null)
    val selectedCaptureProgramId: StateFlow<Int?> = _selectedCaptureProgramId.asStateFlow()
    private val _captureFavoriteOnly = MutableStateFlow(false)
    val captureFavoriteOnly: StateFlow<Boolean> = _captureFavoriteOnly.asStateFlow()
    private val _selectedCaptureTagId = MutableStateFlow<Int?>(null)
    val selectedCaptureTagId: StateFlow<Int?> = _selectedCaptureTagId.asStateFlow()
    private val _captureSearchQuery = MutableStateFlow("")
    val captureSearchQuery: StateFlow<String> = _captureSearchQuery.asStateFlow()
    private val _capturesNextCursor = MutableStateFlow<String?>(null)
    val capturesNextCursor: StateFlow<String?> = _capturesNextCursor.asStateFlow()
    private val _isLoadingMoreCaptures = MutableStateFlow(false)
    val isLoadingMoreCaptures: StateFlow<Boolean> = _isLoadingMoreCaptures.asStateFlow()
    private val _isCapturesLoading = MutableStateFlow(false)
    val isCapturesLoading: StateFlow<Boolean> = _isCapturesLoading.asStateFlow()
    private val _capturesError = MutableStateFlow<UserFacingFailure?>(null)
    val capturesError: StateFlow<UserFacingFailure?> = _capturesError.asStateFlow()

    private val _manualListViewOverride = MutableStateFlow<Boolean?>(null)

    val isListView: StateFlow<Boolean> = combine(
        settingsRepository.defaultRecordListView,
        _manualListViewOverride
    ) { defaultType, manualOverride ->
        manualOverride ?: (defaultType == "LIST")
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    private val _isRecordingLoading = MutableStateFlow(false)
    val isRecordingLoading: StateFlow<Boolean> = _isRecordingLoading.asStateFlow()

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()

    private val _isSeriesLoading = MutableStateFlow(false)
    val isSeriesLoading: StateFlow<Boolean> = _isSeriesLoading.asStateFlow()

    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val _availableGenres = MutableStateFlow<List<String>>(emptyList())
    val availableGenres: StateFlow<List<String>> = _availableGenres.asStateFlow()

    private val _seriesError = MutableStateFlow<String?>(null)
    val seriesError: StateFlow<String?> = _seriesError.asStateFlow()

    fun retrySeries() = loadOnlineFilterIndexes(forceReload = true)

    private val _groupedSeries = MutableStateFlow<Map<String, List<SeriesInfo>>>(emptyMap())
    val groupedSeries: StateFlow<Map<String, List<SeriesInfo>>> = _groupedSeries.asStateFlow()

    private val _expandedSeries = MutableStateFlow(ExpandedSeriesState())
    val expandedSeries: StateFlow<ExpandedSeriesState> = _expandedSeries.asStateFlow()

    private val _groupedChannels =
        MutableStateFlow<Map<String, List<Pair<String, String>>>>(emptyMap())
    val groupedChannels: StateFlow<Map<String, List<Pair<String, String>>>> =
        _groupedChannels.asStateFlow()

    private var currentSearchQuery: String = ""
    private var streamMaintenanceJob: Job? = null
    private var onlineChannelIndexJob: Job? = null
    private var onlineFilterIndexJob: Job? = null
    private var expandedSeriesJob: Job? = null
    private val expandedSeriesGeneration = AtomicLong(0L)
    private var channelIndexRequested = false
    private var filterIndexesRequested = false
    private var rawGroupedChannels: Map<String, List<Pair<String, String>>> = emptyMap()
    private var rawGroupedSeries: Map<String, List<SeriesInfo>> = emptyMap()
    private var rawOnlineSeries: List<com.beeregg2001.komorebi.data.model.SeriesProgram> = emptyList()

    private val _programDetail = MutableStateFlow<RecordedProgram?>(null)
    val programDetail: StateFlow<RecordedProgram?> = _programDetail.asStateFlow()

    private val detailRequestCoordinator = ProgramDetailRequestCoordinator(
        scope = viewModelScope,
        load = recordProvider::getRecordedProgram,
        onRequestAccepted = { _programDetail.value = null },
        onSuccess = { program ->
            _programDetail.value = program.takeUnless(nhkExclusionRepository::isExcluded)
        },
        onFailure = { error -> Log.e(TAG, "Failed to fetch program detail", error) },
    )

    fun clearSyncError() {
        syncEngine.clearError()
    }

    fun fetchProgramDetail(videoId: Int) {
        if (!nhkExclusionRepository.state.value.isLoaded) {
            clearProgramDetail()
            return
        }
        detailRequestCoordinator.request(videoId)
    }

    fun clearProgramDetail() {
        detailRequestCoordinator.cancel { _programDetail.value = null }
    }

    /** リモート操作やディープリンクで指定された録画番組を、除外判定込みで解決する。 */
    suspend fun lookupProgramForOpen(videoId: Int): ProgramOpenLookup = withContext(Dispatchers.IO) {
        resolveProgramOpenLookup(
            videoId = videoId,
            isExclusionLoaded = { nhkExclusionRepository.state.value.isLoaded },
            isExcluded = nhkExclusionRepository::isExcluded,
            load = recordProvider::getRecordedProgram,
        )
    }

    /** ローカル視聴履歴と再生時間から、ディープリンク時の再開位置（秒）を解決する。 */
    suspend fun resumePositionSeconds(program: RecordedProgram): Double = withContext(Dispatchers.IO) {
        WatchProgressPolicy.resumePositionSeconds(
            historyRepository.getHistoryEntityById(program.id)?.playbackPosition,
            WatchProgressPolicy.effectiveDurationSeconds(program),
        )
    }

    val recentRecordings: StateFlow<List<RecordedProgram>> = combine(
        appContentStore.recentRecordings,
        nhkExclusionRepository.state,
    ) { recordings, exclusion ->
        if (!exclusion.isLoaded) emptyList() else recordings.filterNot(nhkExclusionRepository::isExcluded)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val localRecordedCount: StateFlow<Int> = combine(programDao.getTotalCountFlow(), settingsRepository.recordCacheEligible) { count, eligible ->
        if (eligible) count else 0
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    /** Safe, user-facing reason for the last recent-recordings failure. */
    val recordingError: StateFlow<String?> = appContentStore.recordingError
    /** Whether the Video tab's first-page recording data is still resolving. */
    val isRecentRecordingsLoading: StateFlow<Boolean> = appContentStore.isRecordingsLoading

    init {
        loadSearchHistory()
        viewModelScope.launch {
            nhkExclusionRepository.state.collect { exclusion ->
                detailRequestCoordinator.cancel {
                    _programDetail.value = _programDetail.value?.takeUnless(nhkExclusionRepository::isExcluded)
                }
                collapseSeries()
                onlineChannelIndexJob?.cancel()
                onlineFilterIndexJob?.cancel()
                onlineChannelIndexJob = null
                onlineFilterIndexJob = null
                publishVisibleChannels()
                publishVisibleSeries()
                if (exclusion.isLoaded) {
                    if (channelIndexRequested) ensureOnlineChannels(forceReload = true)
                    if (filterIndexesRequested) loadOnlineFilterIndexes(forceReload = true)
                }
            }
        }
    }

    fun handleBackNavigation(onExit: () -> Unit) {
        when {
            _activeSearchQuery.value.isNotEmpty() -> clearSearch()
            _selectedCategory.value != RecordCategory.ALL -> updateCategory(RecordCategory.ALL)
            else -> onExit()
        }
    }

    val recoveryVersion = appContentStore.recoveryVersion

    fun refreshIndexesAfterRecovery() {
        if (channelIndexRequested) {
            onlineChannelIndexJob?.cancel()
            onlineChannelIndexJob = null
            ensureOnlineChannels(forceReload = true)
        }
        if (filterIndexesRequested) {
            onlineFilterIndexJob?.cancel()
            onlineFilterIndexJob = null
            loadOnlineFilterIndexes(forceReload = true)
        }
    }

    fun triggerSmartSync() {
        Log.i(TAG, "Local recorded-program sync is disabled; online paging is used instead.")
        ensureOnlineChannels()
    }

    private val pagingFilterState = combine(
        combine(
            _selectedCategory,
            _selectedChannelId,
            _selectedGenre,
            _selectedDay,
            _activeSearchQuery
        ) { c, ch, g, d, q ->
            FilterState(c, ch, g, d, q, RecordSortType.DATE, RecordSortOrder.DESC) // 仮の初期値
        },
        _sortType,
        _sortOrder
    ) { partialState, type, order ->
        partialState.copy(sortType = type, sortOrder = order)
    }

    val pagedRecordings: Flow<PagingData<RecordedProgram>> = combine(
        pagingFilterState,
        nhkExclusionRepository.state,
        settingsRepository.backendType,
        settingsRepository.recordCacheEligible,
    ) { state, exclusion, backend, eligible -> Triple(state, exclusion, backend to eligible) }.flatMapLatest { (state, exclusion, backendState) ->
        flow {
            val (backend, eligible) = backendState
            if (!exclusion.isLoaded || backend == "TIF" || !eligible) {
                emit(PagingData.empty())
                return@flow
            }
            val isDesc = state.sortOrder == RecordSortOrder.DESC
            val order = if (isDesc) "desc" else "asc"
            val pagingConfig = PagingConfig(
                pageSize = 30,
                prefetchDistance = 10,
                initialLoadSize = 20,
                enablePlaceholders = true
            )

            val selectedSeriesId = state.query.takeIf { it.startsWith("series:") }
                ?.removePrefix("series:")
                ?.toIntOrNull()
            val onlineQuery = if (selectedSeriesId == null) state.query else ""
            val onlineChannelId =
                state.channelId.takeIf { state.category == RecordCategory.CHANNEL && !it.isNullOrBlank() }
            val onlineGenre =
                state.genre.takeIf { state.category == RecordCategory.GENRE && !it.isNullOrBlank() }
            val useOnlinePaging = state.category == RecordCategory.ALL ||
                    selectedSeriesId != null ||
                    onlineQuery.isNotBlank() ||
                    onlineChannelId != null ||
                    onlineGenre != null

            val pagerFlow = if (useOnlinePaging) {
                Pager(config = pagingConfig) {
                    RecordedProgramPagingSource(
                        recordProvider = recordProvider,
                        query = onlineQuery,
                        order = order,
                        channelId = onlineChannelId,
                        genre = onlineGenre,
                        seriesId = selectedSeriesId,
                        isProgramExcluded = nhkExclusionRepository::isExcluded,
                    )
                }.flow
            } else {
                Pager(config = pagingConfig) {
                    when {
                        state.category == RecordCategory.CHANNEL && !state.channelId.isNullOrEmpty() -> programDao.getPagingSourceByChannel(
                            state.channelId
                        )

                        state.category == RecordCategory.GENRE && !state.genre.isNullOrEmpty() -> programDao.getPagingSourceByGenre(
                            state.genre
                        )

                        state.category == RecordCategory.TIME && !state.day.isNullOrEmpty() -> {
                        val dayOfWeekStr = when (state.day.replace("曜日", "")) {
                            "日" -> "0"; "月" -> "1"; "火" -> "2"; "水" -> "3"
                            "木" -> "4"; "金" -> "5"; "土" -> "6"; else -> "0"
                        }
                        programDao.getPagingSourceByDayOfWeek(dayOfWeekStr)
                        }

                        state.category == RecordCategory.UNWATCHED -> {
                            when (state.sortType) {
                                RecordSortType.DATE -> if (isDesc) programDao.getUnwatched_DateDesc() else programDao.getUnwatched_DateAsc()
                                RecordSortType.TITLE -> if (isDesc) programDao.getUnwatched_TitleDesc() else programDao.getUnwatched_TitleAsc()
                                RecordSortType.DURATION -> if (isDesc) programDao.getUnwatched_DurationDesc() else programDao.getUnwatched_DurationAsc()
                            }
                        }

                        else -> {
                            when (state.sortType) {
                                RecordSortType.DATE -> if (isDesc) programDao.getAll_DateDesc() else programDao.getAll_DateAsc()
                                RecordSortType.TITLE -> if (isDesc) programDao.getAll_TitleDesc() else programDao.getAll_TitleAsc()
                                RecordSortType.DURATION -> if (isDesc) programDao.getAll_DurationDesc() else programDao.getAll_DurationAsc()
                            }
                        }
                    }
                }.flow.map { pagingData ->
                    pagingData.map { entity -> RecordDataMapper.toDomainModel(entity) }
                        .filter { !nhkExclusionRepository.isExcluded(it) }
                }
            }

            emitAll(pagerFlow)
        }
    }.cachedIn(viewModelScope)

    // ★ 追加: メニューから指定されたソート条件を適用する
    fun setSort(type: RecordSortType, order: RecordSortOrder) {
        _sortType.value = type
        _sortOrder.value = order
        sortPreferences.edit().putString("type", type.name).putString("order", order.name).apply()
    }

    fun updateListView(isList: Boolean) {
        _manualListViewOverride.value = isList
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateSeriesGenre(genre: String?) {
        collapseSeries()
        _selectedSeriesGenre.value = genre
    }

    fun toggleSeries(seriesId: Int) {
        if (!nhkExclusionRepository.state.value.isLoaded) return
        if (_expandedSeries.value.seriesId == seriesId) {
            collapseSeries()
            return
        }

        expandedSeriesJob?.cancel()
        val requestGeneration = expandedSeriesGeneration.incrementAndGet()
        _expandedSeries.value = ExpandedSeriesState(seriesId = seriesId, isLoading = true)
        expandedSeriesJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val rawPrograms = mutableListOf<RecordedProgram>()
                var page = 1
                var total = Int.MAX_VALUE
                while (rawPrograms.size < total) {
                    val response = recordProvider.getRecordedProgramsBySeries(seriesId, page, "asc")
                    total = response.total
                    if (response.recordedPrograms.isEmpty()) break
                    rawPrograms += response.recordedPrograms
                    page++
                }
                val filtered = rawPrograms.filterNot(nhkExclusionRepository::isExcluded)
                withContext(Dispatchers.Main.immediate) {
                    if (expandedSeriesGeneration.get() == requestGeneration) {
                        _expandedSeries.value = ExpandedSeriesState(
                            seriesId = seriesId,
                            programs = filtered,
                        )
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Failed to load expanded series", e)
                withContext(Dispatchers.Main.immediate) {
                    if (expandedSeriesGeneration.get() == requestGeneration) {
                        _expandedSeries.value = ExpandedSeriesState(
                            seriesId = seriesId,
                            errorMessage = "シリーズの録画番組を取得できませんでした",
                        )
                    }
                }
            }
        }
    }

    fun collapseSeries() {
        expandedSeriesGeneration.incrementAndGet()
        expandedSeriesJob?.cancel()
        expandedSeriesJob = null
        _expandedSeries.value = ExpandedSeriesState()
    }

    fun updateCategory(category: RecordCategory) {
        _activeSeriesTitle.value = null
        if (_selectedCategory.value == category) return
        collapseSeries()
        when (category) {
            RecordCategory.CHANNEL -> ensureOnlineChannels()
            RecordCategory.GENRE, RecordCategory.SERIES -> loadOnlineFilterIndexes()
            RecordCategory.MYLIST -> loadMylistPrograms()
            RecordCategory.CAPTURES -> {
                loadCaptures(_selectedCaptureProgramId.value)
                loadCaptureAlbums()
                loadCaptureTags()
            }
            else -> Unit
        }
        _selectedCategory.value = category
        _selectedGenre.value = null
        _selectedChannelId.value = null
        _selectedDay.value = null
    }

    fun updateGenre(genre: String?) {
        _selectedGenre.value = genre
        _selectedCategory.value = RecordCategory.GENRE
    }

    fun updateDay(day: String?) {
        _selectedDay.value = day
        _selectedCategory.value = RecordCategory.TIME
    }

    fun updateChannel(channelId: String?) {
        _activeSeriesTitle.value = null
        _activeSearchQuery.value = ""
        _searchQuery.value = ""
        _selectedChannelId.value = channelId
        _selectedCategory.value = RecordCategory.CHANNEL
        _selectedGenre.value = null
        _selectedDay.value = null
        currentSearchQuery = ""
    }

    fun searchRecordings(query: String) {
        _activeSeriesTitle.value = null
        if (_activeSearchQuery.value.isEmpty() && query.isNotEmpty()) {
            _categoryBeforeSearch.value = _selectedCategory.value
        }
        _activeSearchQuery.value = query
        _searchQuery.value = if (query.startsWith("series:")) "" else query
        currentSearchQuery = query
        if (query.isNotBlank() && !query.startsWith("series:")) addSearchHistory(query)
        _selectedCategory.value = RecordCategory.ALL
        _selectedGenre.value = null
        _selectedChannelId.value = null
        _selectedDay.value = null
    }

    fun openSeriesRecordings(seriesId: Int, seriesTitle: String? = null) {
        searchRecordings("series:$seriesId")
        _activeSeriesTitle.value = seriesTitle?.takeIf { it.isNotBlank() }
    }

    fun clearSearch() {
        _activeSeriesTitle.value = null
        _activeSearchQuery.value = ""
        _searchQuery.value = ""
        currentSearchQuery = ""
        _categoryBeforeSearch.value?.let {
            _selectedCategory.value = it
            _categoryBeforeSearch.value = null
        } ?: run { _selectedCategory.value = RecordCategory.ALL }
    }

    fun fetchRecentRecordings(forceRefresh: Boolean = false) {
        appContentStore.refreshRecentRecordings()
    }

    fun findCurrentRecordingForChannel(
        channel: Channel,
        recordings: List<RecordedProgram> = recentRecordings.value
    ): RecordedProgram? {
        if (channel.id.startsWith("tif:") || !nhkExclusionRepository.state.value.isLoaded || nhkExclusionRepository.isExcluded(channel)) return null
        val present = channel.programPresent
        val recordingCandidates = recordings.filter {
            !nhkExclusionRepository.isExcluded(it) &&
                    (it.isRecording || it.recordedVideo.status.equals("Recording", ignoreCase = true))
        }

        return recordingCandidates.firstOrNull { program ->
            val recordedChannel = program.channel
            val sameChannel = when {
                recordedChannel == null -> false
                recordedChannel.id == channel.id -> true
                recordedChannel.displayChannelId == channel.displayChannelId -> true
                recordedChannel.networkId?.toLong() == channel.networkId &&
                        recordedChannel.serviceId?.toLong() == channel.serviceId -> true
                else -> false
            }
            if (!sameChannel) return@firstOrNull false

            present == null ||
                    program.title == present.title ||
                    program.startTime == present.startTime ||
                    program.endTime == present.endTime
        }
    }

    suspend fun fetchCurrentRecordingForChannel(channel: Channel): ChaseRecordingLookupResult =
        withContext(Dispatchers.IO) {
            if (channel.id.startsWith("tif:")) return@withContext ChaseRecordingLookupResult.Unavailable
            if (!nhkExclusionRepository.state.value.isLoaded || nhkExclusionRepository.isExcluded(channel)) {
                return@withContext ChaseRecordingLookupResult.Unavailable
            }
            findCurrentRecordingForChannel(channel)?.let {
                return@withContext ChaseRecordingLookupResult.Found(it)
            }

            resolveChaseRecordingLookup {
                val latest = recordProvider.getRecordedPrograms(page = 1, order = "desc").recordedPrograms
                if (latest.isNotEmpty()) {
                    withContext(Dispatchers.Main.immediate) {
                        appContentStore.refreshRecentRecordings()
                    }
                }
                findCurrentRecordingForChannel(channel, latest.filterNot(nhkExclusionRepository::isExcluded))
            }
        }

    private fun loadSearchHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                val jsonString = prefs.getString(KEY_HISTORY, "[]")
                val jsonArray = JSONArray(jsonString)
                val list = ArrayList<String>()
                for (i in 0 until jsonArray.length()) list.add(jsonArray.getString(i))
                _searchHistory.value = list
            } catch (e: Exception) {
                _searchHistory.value = emptyList()
            }
        }
    }

    private fun addSearchHistory(query: String) {
        val currentList = _searchHistory.value.toMutableList()
        currentList.remove(query); currentList.add(0, query)
        if (currentList.size > 5) currentList.removeAt(currentList.lastIndex)
        _searchHistory.value = currentList
        saveSearchHistory(currentList)
    }

    fun removeSearchHistory(query: String) {
        val currentList = _searchHistory.value.toMutableList()
        if (currentList.remove(query)) {
            _searchHistory.value = currentList
            saveSearchHistory(currentList)
        }
    }

    private fun saveSearchHistory(list: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                val jsonArray = JSONArray(list)
                prefs.edit().putString(KEY_HISTORY, jsonArray.toString()).apply()
            } catch (e: Exception) {
            }
        }
    }

    fun updateWatchHistory(program: RecordedProgram, positionSeconds: Double) {
        viewModelScope.launch { historyRepository.saveWatchHistory(program, positionSeconds) }
    }

    fun isHonomiLoggedIn(): Boolean = historyRepository.isHonomiLoggedIn()

    fun clearWatchHistory(
        includeCloud: Boolean = false,
        onComplete: (Result<Unit>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = try {
                val repoResult = historyRepository.clearWatchHistory(includeCloud = includeCloud)
                smbWatchHistoryStore.clearAll()
                repoResult
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Result.failure(e)
            }
            onComplete(result)
        }
    }

    @UnstableApi
    fun startStreamMaintenance(
        program: RecordedProgram,
        quality: String,
        sessionId: String,
        currentPositionProvider: () -> Double
    ) {
        streamMaintenanceJob?.cancel()

        streamMaintenanceJob = viewModelScope.launch {
            while (isActive) {
                try {
                    val position = currentPositionProvider()
                    recordProvider.keepAlive(
                        videoId = program.recordedVideo.id,
                        sessionId = sessionId,
                        quality = quality
                    )

                    Log.d("StreamMaintenance", "Keep-Alive sent. Session: $sessionId")
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e("StreamMaintenance", "Failed to send Keep-Alive", e)
                }
                delay(4000L)
            }
        }
    }

    fun stopStreamMaintenance() {
        streamMaintenanceJob?.cancel()
        streamMaintenanceJob = null
    }

    override fun onCleared() {
        super.onCleared()
        stopStreamMaintenance()
    }

    private fun ensureOnlineChannels(forceReload: Boolean = false) {
        channelIndexRequested = true
        if (!nhkExclusionRepository.state.value.isLoaded) return
        if (!forceReload && _groupedChannels.value.isNotEmpty() || onlineChannelIndexJob?.isActive == true) return
        val exclusion = nhkExclusionRepository.state.value
        onlineChannelIndexJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val channelsResponse = liveProvider.getChannels()
                val groupedChannels = buildOnlineChannelMap(channelsResponse)
                withContext(Dispatchers.Main.immediate) {
                    if (!isActive || exclusion != nhkExclusionRepository.state.value) return@withContext
                    rawGroupedChannels = groupedChannels
                    publishVisibleChannels()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.e(TAG, "Failed to load online channel index", e)
            }
        }
    }

    private fun loadOnlineFilterIndexes(forceReload: Boolean = false) {
        filterIndexesRequested = true
        if (!nhkExclusionRepository.state.value.isLoaded) return
        if (
            (!forceReload && _availableGenres.value.isNotEmpty() && _groupedSeries.value.isNotEmpty()) ||
            onlineFilterIndexJob?.isActive == true
        ) {
            return
        }

        val exclusion = nhkExclusionRepository.state.value
        _isSeriesLoading.value = true
        _seriesError.value = null
        onlineFilterIndexJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val channelsDeferred = async {
                    try {
                        liveProvider.getChannels()?.let { buildOnlineChannelMap(it) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }

                val grouped = mutableMapOf<String, MutableList<SeriesInfo>>()
                val rawSeries = mutableListOf<com.beeregg2001.komorebi.data.model.SeriesProgram>()
                suspend fun appendSeries(seriesList: List<com.beeregg2001.komorebi.data.model.SeriesProgram>) {
                    rawSeries += seriesList
                    seriesList.forEach { series ->
                        val visibleSeries = buildVisibleSeriesInfo(series) ?: return@forEach
                        val majorGenre = series.genres?.firstOrNull()?.major
                            ?: "その他"
                        grouped.getOrPut(majorGenre) { mutableListOf() }.add(visibleSeries)
                    }
                }
                fun snapshotGrouped(): Map<String, List<SeriesInfo>> =
                    grouped.mapValues { (_, list) ->
                        list.distinctBy { it.seriesId ?: it.displayTitle }.sortedBy { it.displayTitle }
                    }.filterValues { it.isNotEmpty() }

                val firstResponse = recordProvider.getSeriesList(page = 1, order = "desc")
                val firstPageList = firstResponse.seriesList
                appendSeries(firstPageList)
                val pageSize = firstPageList.size.coerceAtLeast(1)
                val totalPages = if (firstPageList.isEmpty() || firstPageList.size >= firstResponse.total) {
                    1
                } else {
                    (firstResponse.total + pageSize - 1) / pageSize
                }

                if (totalPages > 1 && firstPageList.isNotEmpty()) {
                    val partialGrouped = snapshotGrouped()
                    val partialRaw = rawSeries.toList()
                    withContext(Dispatchers.Main.immediate) {
                        if (isActive && exclusion == nhkExclusionRepository.state.value) {
                            rawOnlineSeries = partialRaw
                            rawGroupedSeries = partialGrouped
                            publishVisibleSeries()
                        }
                    }
                    // Fetch remaining pages in bounded parallel batches instead of serial round-trips.
                    (2..totalPages).toList().chunked(3).forEach { batch ->
                        val responses = coroutineScope {
                            batch.map { pageNum ->
                                async {
                                    recordProvider.getSeriesList(page = pageNum, order = "desc")
                                }
                            }.map { it.await() }
                        }
                        var addedAny = false
                        responses.forEach { resp ->
                            if (resp.seriesList.isNotEmpty()) {
                                appendSeries(resp.seriesList)
                                addedAny = true
                            }
                        }
                        if (addedAny) {
                            val progressGrouped = snapshotGrouped()
                            val progressRaw = rawSeries.toList()
                            withContext(Dispatchers.Main.immediate) {
                                if (isActive && exclusion == nhkExclusionRepository.state.value) {
                                    rawOnlineSeries = progressRaw
                                    rawGroupedSeries = progressGrouped
                                    publishVisibleSeries()
                                }
                            }
                        }
                    }
                }

                val newGroupedChannels = channelsDeferred.await()
                val newRawGroupedSeries = snapshotGrouped()

                withContext(Dispatchers.Main.immediate) {
                    if (!isActive || exclusion != nhkExclusionRepository.state.value) return@withContext
                    newGroupedChannels?.let {
                        rawGroupedChannels = it
                        publishVisibleChannels()
                    }
                    rawOnlineSeries = rawSeries
                    rawGroupedSeries = newRawGroupedSeries
                    publishVisibleSeries()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                withContext(Dispatchers.Main.immediate) {
                    if (isActive && exclusion == nhkExclusionRepository.state.value) {
                        _seriesError.value = com.beeregg2001.komorebi.common.libraryFailureMessage(context, e)
                    }
                }
                Log.e(TAG, "Failed to load online filter indexes", e)
            } finally {
                withContext(Dispatchers.Main.immediate) {
                    if (isActive && exclusion == nhkExclusionRepository.state.value) {
                        _isSeriesLoading.value = false
                    }
                }
            }
        }
    }

    private fun buildOnlineChannelMap(
        response: com.beeregg2001.komorebi.data.model.ChannelApiResponse,
    ): Map<String, List<Pair<String, String>>> {
        val grouped = linkedMapOf(
            "地デジ" to response.terrestrial.orEmpty(),
            "BS" to response.bs.orEmpty(),
            "BS4K" to response.bs4k.orEmpty(),
            "CS" to response.cs.orEmpty(),
            "SKY" to response.sky.orEmpty()
        )
        return grouped
            .filterValues { it.isNotEmpty() }
            .mapValues { (_, channels) ->
                channels.sortedWith(compareBy({ it.channelNumber }, { it.displayChannelId }))
                    .map { it.name to it.id }
            }
    }

    private fun publishVisibleChannels() {
        _groupedChannels.value = rawGroupedChannels.mapValues { (_, channels) ->
            channels.filterNot { (_, id) -> nhkExclusionRepository.isExcludedChannelId(id) }
        }.filterValues { it.isNotEmpty() }
    }

    private fun publishVisibleSeries() {
        val active = nhkExclusionRepository.state.value.isActive
        if (!active && rawOnlineSeries.isNotEmpty()) {
            rawGroupedSeries = rawOnlineSeries.groupBy { it.genres?.firstOrNull()?.major ?: "その他" }
                .mapValues { (_, series) ->
                    series.map(::unfilteredSeriesInfo).distinctBy { it.seriesId }.sortedBy { it.displayTitle }
                }
        }
        val visible = rawGroupedSeries.mapValues { (_, series) -> series.filter { item ->
            !active || if (item.channelIds.isEmpty()) {
                item.hasVisibleOnlyMetadata
            } else {
                !item.channelIds.all(nhkExclusionRepository::isExcludedChannelId) &&
                    (!item.channelIds.any(nhkExclusionRepository::isExcludedChannelId) || item.hasVisibleOnlyMetadata)
            }
        } }.filterValues { it.isNotEmpty() }
        _groupedSeries.value = visible
        _availableGenres.value = visible.keys.sorted()
    }

    /** Derives mixed-series thumbnails and counts from the visible recordings only. */
    private suspend fun buildVisibleSeriesInfo(
        series: com.beeregg2001.komorebi.data.model.SeriesProgram,
    ): SeriesInfo? {
        val channelIds = series.channelIds
        if (!nhkExclusionRepository.state.value.isActive) {
            return unfilteredSeriesInfo(series)
        }
        if (channelIds.isNotEmpty() && channelIds.all(nhkExclusionRepository::isExcludedChannelId)) return null
        val needsVisibleScan = channelIds.isEmpty() || channelIds.any(nhkExclusionRepository::isExcludedChannelId)
        if (!needsVisibleScan) {
            return SeriesInfo(
                seriesId = series.id,
                displayTitle = series.title,
                searchKeyword = "series:${series.id}",
                programCount = series.recordedProgramsCount,
                representativeVideoId = series.thumbnailRecordedProgramIds.firstOrNull() ?: series.id,
                description = series.description,
                thumbnailVideoIds = series.thumbnailRecordedProgramIds,
                isEpisodic = true,
                channelIds = channelIds,
                hasVisibleOnlyMetadata = true,
            )
        }

        val rawPrograms = mutableListOf<RecordedProgram>()
        var page = 1
        var total = Int.MAX_VALUE
        while (page <= SERIES_VISIBILITY_PAGE_LIMIT && rawPrograms.size < total) {
            val response = recordProvider.getRecordedProgramsBySeries(series.id, page, "desc")
            total = response.total
            if (response.recordedPrograms.isEmpty()) break
            rawPrograms += response.recordedPrograms
            page++
        }
        val visiblePrograms = rawPrograms.filterNot(nhkExclusionRepository::isExcluded)
        if (visiblePrograms.isEmpty()) return null
        return SeriesInfo(
            seriesId = series.id,
            displayTitle = series.title,
            searchKeyword = "series:${series.id}",
            programCount = visiblePrograms.size,
            representativeVideoId = visiblePrograms.first().id,
            description = series.description,
            thumbnailVideoIds = visiblePrograms.take(3).map { it.id },
            isEpisodic = true,
            channelIds = channelIds,
            hasVisibleOnlyMetadata = true,
        )
    }

    private fun unfilteredSeriesInfo(series: com.beeregg2001.komorebi.data.model.SeriesProgram): SeriesInfo = SeriesInfo(
        seriesId = series.id,
        displayTitle = series.title,
        searchKeyword = "series:${series.id}",
        programCount = series.recordedProgramsCount,
        representativeVideoId = series.thumbnailRecordedProgramIds.firstOrNull() ?: series.id,
        description = series.description,
        thumbnailVideoIds = series.thumbnailRecordedProgramIds,
        isEpisodic = true,
        channelIds = series.channelIds,
    )

    // ==========================================
    // マイリスト (稍后再看/收藏)
    // ==========================================

    fun loadMylistPrograms() {
        viewModelScope.launch {
            _isMylistLoading.value = true
            _mylistError.value = null
            try {
                konomiRepository.refreshMylist()
                val ids = konomiRepository.mylistEntries.value
                    .filter { it.type == "RecordedProgram" }
                    .sortedByDescending { it.createdAt }
                    .map { it.id }
                    .distinct()
                if (ids.isEmpty()) {
                    _mylistPrograms.value = emptyList()
                    return@launch
                }
                val remote = konomiRepository.getMylistRecordedPrograms(ids)
                if (remote.isSuccess) {
                    _mylistPrograms.value = remote.getOrDefault(emptyList())
                } else {
                    val localList = ids.mapNotNull { id ->
                        programDao.getById(id)?.let { entity ->
                            RecordDataMapper.toDomainModel(entity)
                        }
                    }
                    if (localList.isNotEmpty()) {
                        _mylistPrograms.value = localList
                    } else {
                        _mylistError.value = com.beeregg2001.komorebi.common.userFacingFailure(
                            remote.exceptionOrNull(),
                            "MYLIST_LOAD",
                        )
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                _mylistError.value = com.beeregg2001.komorebi.common.userFacingFailure(e, "MYLIST_LOAD")
            } finally {
                _isMylistLoading.value = false
            }
        }
    }

    fun isInMylist(programId: Int): Boolean =
        konomiRepository.mylistEntries.value.any { it.id == programId && it.type == "RecordedProgram" }

    fun toggleMylist(program: RecordedProgram, onResult: (Result<Boolean>) -> Unit = {}) {
        viewModelScope.launch {
            val result = konomiRepository.toggleMylist(program.id, "RecordedProgram")
            if (_selectedCategory.value == RecordCategory.MYLIST) {
                loadMylistPrograms()
            }
            onResult(result)
        }
    }

    // ==========================================
    // キャプチャ (HonomiTV CapturesRouter)
    // ==========================================

    fun selectCaptureProgram(captureProgramId: Int?) {
        _selectedCaptureProgramId.value = captureProgramId
        loadCaptures(captureProgramId)
    }

    fun toggleCaptureFavoriteFilter() {
        _captureFavoriteOnly.value = !_captureFavoriteOnly.value
        loadCaptures()
    }

    fun selectCaptureTag(tagId: Int?) {
        _selectedCaptureTagId.value = if (_selectedCaptureTagId.value == tagId) null else tagId
        loadCaptures()
    }

    fun setCaptureSearchQuery(query: String) {
        val trimmed = query.trim()
        if (_captureSearchQuery.value == trimmed) return
        _captureSearchQuery.value = trimmed
        loadCaptures()
    }

    fun resetCaptureFilters() {
        _selectedCaptureProgramId.value = null
        _captureFavoriteOnly.value = false
        _selectedCaptureTagId.value = null
        _captureSearchQuery.value = ""
        loadCaptures(null)
    }

    fun loadCaptures(captureProgramId: Int? = _selectedCaptureProgramId.value) {
        val favoriteOnly = _captureFavoriteOnly.value
        val tagId = _selectedCaptureTagId.value
        val query = _captureSearchQuery.value.takeIf { it.isNotBlank() }
        viewModelScope.launch {
            _isCapturesLoading.value = true
            _capturesError.value = null
            val result = konomiRepository.getCaptures(
                order = "CapturedAtDesc",
                limit = 80,
                captureProgramId = captureProgramId,
                isFavorite = if (favoriteOnly) true else null,
                tagIds = tagId?.let { listOf(it) },
                query = query,
            )
            result.onSuccess { resp ->
                _captures.value = resp.captures
                _capturePrograms.value = resp.programs.associateBy { it.id }
                _capturesNextCursor.value = resp.nextCursor
            }.onFailure { err ->
                _capturesError.value = com.beeregg2001.komorebi.common.userFacingFailure(err, "CAPTURE_LOAD")
            }
            _isCapturesLoading.value = false
        }
    }

    fun loadMoreCaptures() {
        val cursor = _capturesNextCursor.value ?: return
        if (_isLoadingMoreCaptures.value || _isCapturesLoading.value) return
        val captureProgramId = _selectedCaptureProgramId.value
        val favoriteOnly = _captureFavoriteOnly.value
        val tagId = _selectedCaptureTagId.value
        val query = _captureSearchQuery.value.takeIf { it.isNotBlank() }
        viewModelScope.launch {
            _isLoadingMoreCaptures.value = true
            val result = konomiRepository.getCaptures(
                order = "CapturedAtDesc",
                limit = 80,
                cursor = cursor,
                captureProgramId = captureProgramId,
                isFavorite = if (favoriteOnly) true else null,
                tagIds = tagId?.let { listOf(it) },
                query = query,
            )
            result.onSuccess { resp ->
                val existingIds = _captures.value.mapTo(HashSet()) { it.id }
                _captures.value = _captures.value + resp.captures.filter { it.id !in existingIds }
                _capturePrograms.value = _capturePrograms.value + resp.programs.associateBy { it.id }
                _capturesNextCursor.value = resp.nextCursor
            }
            _isLoadingMoreCaptures.value = false
        }
    }

    fun loadCaptureAlbums() {
        viewModelScope.launch {
            konomiRepository.getCapturePrograms(order = "BroadcastAtDesc", limit = 40)
                .onSuccess { resp -> _captureAlbums.value = resp.programs }
        }
    }

    fun loadCaptureTags() {
        viewModelScope.launch {
            konomiRepository.getCaptureTags()
                .onSuccess { tags -> _captureTags.value = tags }
                .onFailure { _captureTags.value = emptyList() }
        }
    }

    fun toggleCaptureFavorite(capture: CaptureItem, onResult: (Result<Boolean>) -> Unit = {}) {
        val nextFavorite = capture.isFavorite != true
        viewModelScope.launch {
            val result = konomiRepository.setCaptureFavorite(capture.id, nextFavorite)
            result.onSuccess {
                _captures.value = if (_captureFavoriteOnly.value && !nextFavorite) {
                    _captures.value.filterNot { it.id == capture.id }
                } else {
                    _captures.value.map { item ->
                        if (item.id == capture.id) item.copy(isFavorite = nextFavorite) else item
                    }
                }
                onResult(Result.success(nextFavorite))
            }.onFailure { err ->
                onResult(Result.failure(err))
            }
        }
    }

    fun toggleCaptureTag(capture: CaptureItem, tagId: Int, onResult: (Result<Boolean>) -> Unit = {}) {
        val currentlyAssigned = capture.tagIds?.contains(tagId) == true
        val nextAssigned = !currentlyAssigned
        viewModelScope.launch {
            val result = konomiRepository.setCaptureTagAssigned(capture.id, tagId, nextAssigned)
            result.onSuccess {
                _captures.value = if (_selectedCaptureTagId.value == tagId && !nextAssigned) {
                    _captures.value.filterNot { it.id == capture.id }
                } else {
                    _captures.value.map { item ->
                        if (item.id != capture.id) item
                        else {
                            val currentTags = item.tagIds.orEmpty().toMutableList()
                            if (nextAssigned) {
                                if (tagId !in currentTags) currentTags.add(tagId)
                            } else {
                                currentTags.remove(tagId)
                            }
                            item.copy(tagIds = currentTags)
                        }
                    }
                }
                loadCaptureTags()
                onResult(Result.success(nextAssigned))
            }.onFailure { err ->
                onResult(Result.failure(err))
            }
        }
    }

    fun createCaptureTag(
        name: String,
        attachToCaptureId: Int? = null,
        onResult: (Result<CaptureTagItem>) -> Unit = {},
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val createResult = konomiRepository.createCaptureTag(trimmed)
            createResult.onSuccess { created ->
                if (attachToCaptureId != null) {
                    val attachResult = konomiRepository.setCaptureTagAssigned(attachToCaptureId, created.id, true)
                    if (attachResult.isSuccess) {
                        _captures.value = _captures.value.map { item ->
                            if (item.id != attachToCaptureId) item
                            else {
                                val nextTags = (item.tagIds.orEmpty() + created.id).distinct()
                                item.copy(tagIds = nextTags)
                            }
                        }
                    }
                }
                loadCaptureTags()
                onResult(Result.success(created))
            }.onFailure { err ->
                onResult(Result.failure(err))
            }
        }
    }

    fun deleteCapture(captureId: Int, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            val result = konomiRepository.deleteCaptures(listOf(captureId))
            result.onSuccess { deleteRes ->
                if (captureId in deleteRes.deletedCaptureIds) {
                    _captures.value = _captures.value.filterNot { it.id == captureId }
                    loadCaptureAlbums()
                    loadCaptureTags()
                    onResult(Result.success(Unit))
                } else {
                    onResult(Result.failure(IllegalStateException("Capture could not be deleted")))
                }
            }.onFailure { err ->
                onResult(Result.failure(err))
            }
        }
    }

    suspend fun getCaptureImageUrl(captureId: Int, fileHash: String): String =
        konomiRepository.getCaptureImageUrl(captureId, fileHash)

    fun uploadCaptureFrame(jpegBytes: ByteArray, onResult: (Result<CaptureItem>) -> Unit) {
        viewModelScope.launch {
            val result = konomiRepository.uploadCapture(jpegBytes)
            if (result.isSuccess && _selectedCategory.value == RecordCategory.CAPTURES) {
                loadCaptures(_selectedCaptureProgramId.value)
            }
            onResult(result)
        }
    }

    fun fetchVideoAvailableChannels(
        videoId: Int,
        onResult: (Result<List<com.beeregg2001.komorebi.data.model.VideoAvailableChannel>>) -> Unit,
    ) {
        viewModelScope.launch {
            val result = runCatching { konomiRepository.getVideoAvailableChannels(videoId) }
            onResult(result)
        }
    }

    fun reanalyzeVideo(
        videoId: Int,
        selectedServiceId: Int? = null,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch {
            val result = konomiRepository.reanalyzeVideo(
                videoId = videoId,
                selectedServiceId = selectedServiceId,
            )
            if (result.isSuccess) {
                fetchRecentRecordings(forceRefresh = true)
            }
            onResult(result)
        }
    }

}
