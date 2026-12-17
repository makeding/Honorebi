package com.beeregg2001.komorebi.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinClientRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface JellyfinLibraryFilter {
    val id: String
    val label: String

    data object Resume : JellyfinLibraryFilter {
        override val id: String = FILTER_RESUME_ID
        override val label: String = "続きから"
    }

    data object All : JellyfinLibraryFilter {
        override val id: String = FILTER_ALL_ID
        override val label: String = "すべて"
    }

    data class View(
        override val id: String,
        override val label: String,
        val collectionType: String? = null,
    ) : JellyfinLibraryFilter

    companion object {
        const val FILTER_RESUME_ID = "__resume__"
        const val FILTER_ALL_ID = "__all__"
    }
}

enum class JellyfinVodSortBy(val label: String, val apiSortBy: String) {
    NAME("名前順", "SortName"),
    DATE_ADDED("追加日順", "DateCreated"),
    PREMIERE_DATE("公開日順", "PremiereDate"),
    RATING("評価順", "CommunityRating"),
}

enum class JellyfinVodSortOrder(val label: String, val apiSortOrder: String) {
    ASC("昇順", "Ascending"),
    DESC("降順", "Descending"),
}

enum class JellyfinLibraryBackAction {
    CLOSE_SORT_MENU,
    HIDE_SEARCH_BAR,
    CLEAR_SEARCH,
    EXIT_SERIES_DETAIL,
    CLOSE_LIBRARY,
}

internal fun resolveJellyfinLibraryBackAction(
    isSortMenuOpen: Boolean,
    isSearchBarVisible: Boolean,
    activeSearchQuery: String,
    hasSelectedSeries: Boolean,
): JellyfinLibraryBackAction = when {
    isSortMenuOpen -> JellyfinLibraryBackAction.CLOSE_SORT_MENU
    isSearchBarVisible -> JellyfinLibraryBackAction.HIDE_SEARCH_BAR
    activeSearchQuery.isNotBlank() -> JellyfinLibraryBackAction.CLEAR_SEARCH
    hasSelectedSeries -> JellyfinLibraryBackAction.EXIT_SERIES_DETAIL
    else -> JellyfinLibraryBackAction.CLOSE_LIBRARY
}

internal fun buildJellyfinLibraryFilters(views: List<JellyfinUserViewDto>): List<JellyfinLibraryFilter> {
    val vodViews = views.mapNotNull { dto ->
        val id = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val type = dto.collectionType?.lowercase()
        if (type == JellyfinCollectionType.LIVE_TV || !JellyfinCollectionType.isSupportedInPhase1(type)) {
            return@mapNotNull null
        }
        JellyfinLibraryFilter.View(
            id = id,
            label = dto.name?.takeIf { it.isNotBlank() } ?: "ライブラリ",
            collectionType = dto.collectionType,
        )
    }
    return listOf(JellyfinLibraryFilter.Resume, JellyfinLibraryFilter.All) + vodViews
}

internal fun itemTypesForFilter(filter: JellyfinLibraryFilter): List<String> = when (filter) {
    is JellyfinLibraryFilter.Resume -> listOf(
        JellyfinVodItem.TYPE_MOVIE,
        JellyfinVodItem.TYPE_EPISODE,
        JellyfinVodItem.TYPE_VIDEO,
    )
    is JellyfinLibraryFilter.All -> listOf(
        JellyfinVodItem.TYPE_MOVIE,
        JellyfinVodItem.TYPE_SERIES,
        JellyfinVodItem.TYPE_VIDEO,
    )
    is JellyfinLibraryFilter.View -> when (filter.collectionType?.lowercase()) {
        JellyfinCollectionType.MOVIES -> listOf(JellyfinVodItem.TYPE_MOVIE)
        JellyfinCollectionType.TV_SHOWS -> listOf(JellyfinVodItem.TYPE_SERIES)
        JellyfinCollectionType.HOME_VIDEOS -> listOf(JellyfinVodItem.TYPE_VIDEO, JellyfinVodItem.TYPE_MOVIE)
        JellyfinCollectionType.MUSIC_VIDEOS -> listOf("MusicVideo", JellyfinVodItem.TYPE_VIDEO)
        else -> listOf(
            JellyfinVodItem.TYPE_MOVIE,
            JellyfinVodItem.TYPE_SERIES,
            JellyfinVodItem.TYPE_VIDEO,
        )
    }
}

@HiltViewModel
class JellyfinLibraryViewModel @Inject constructor(
    private val jellyfinRepository: JellyfinClientRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _filters = MutableStateFlow<List<JellyfinLibraryFilter>>(
        listOf(JellyfinLibraryFilter.Resume, JellyfinLibraryFilter.All),
    )
    val filters: StateFlow<List<JellyfinLibraryFilter>> = _filters.asStateFlow()

    private val _selectedFilterId = MutableStateFlow(JellyfinLibraryFilter.FILTER_ALL_ID)
    val selectedFilterId: StateFlow<String> = _selectedFilterId.asStateFlow()

    private val _items = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val items: StateFlow<List<JellyfinVodItem>> = _items.asStateFlow()

    private val _totalCount = MutableStateFlow(0)
    val totalCount: StateFlow<Int> = _totalCount.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _activeSearchQuery = MutableStateFlow("")
    val activeSearchQuery: StateFlow<String> = _activeSearchQuery.asStateFlow()

    private val _sortBy = MutableStateFlow(JellyfinVodSortBy.NAME)
    val sortBy: StateFlow<JellyfinVodSortBy> = _sortBy.asStateFlow()

    private val _sortOrder = MutableStateFlow(JellyfinVodSortOrder.ASC)
    val sortOrder: StateFlow<JellyfinVodSortOrder> = _sortOrder.asStateFlow()

    // Series / Season / Episode drill-down state
    private val _selectedSeries = MutableStateFlow<JellyfinVodItem?>(null)
    val selectedSeries: StateFlow<JellyfinVodItem?> = _selectedSeries.asStateFlow()

    private val _seasons = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val seasons: StateFlow<List<JellyfinVodItem>> = _seasons.asStateFlow()

    private val _selectedSeasonId = MutableStateFlow<String?>(null)
    val selectedSeasonId: StateFlow<String?> = _selectedSeasonId.asStateFlow()

    private val _episodes = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val episodes: StateFlow<List<JellyfinVodItem>> = _episodes.asStateFlow()

    private val _isSeriesLoading = MutableStateFlow(false)
    val isSeriesLoading: StateFlow<Boolean> = _isSeriesLoading.asStateFlow()

    private val _seriesErrorMessage = MutableStateFlow<String?>(null)
    val seriesErrorMessage: StateFlow<String?> = _seriesErrorMessage.asStateFlow()

    private val _serverConfig = MutableStateFlow(JellyfinServerConfig())
    val serverConfig: StateFlow<JellyfinServerConfig> = _serverConfig.asStateFlow()

    private var loadJob: Job? = null
    private var seriesJob: Job? = null

    fun initLibrary() {
        viewModelScope.launch {
            val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
            _serverConfig.value = config
            if (!config.isReady) {
                _errorMessage.value = "Jellyfin の接続設定が完了していません。"
                return@launch
            }
            jellyfinRepository.getUserViews(config)
                .onSuccess { views ->
                    val built = buildJellyfinLibraryFilters(views)
                    _filters.value = built
                    if (built.none { it.id == _selectedFilterId.value }) {
                        _selectedFilterId.value = JellyfinLibraryFilter.FILTER_ALL_ID
                    }
                }
            loadItems(reset = true)
        }
    }

    fun selectFilter(filterId: String) {
        if (_selectedFilterId.value == filterId && _items.value.isNotEmpty()) return
        _selectedFilterId.value = filterId
        loadItems(reset = true)
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun executeSearch(query: String) {
        val trimmed = query.trim()
        _searchQuery.value = trimmed
        _activeSearchQuery.value = trimmed
        loadItems(reset = true)
    }

    fun clearSearch() {
        _searchQuery.value = ""
        if (_activeSearchQuery.value.isNotEmpty()) {
            _activeSearchQuery.value = ""
            loadItems(reset = true)
        }
    }

    fun setSort(sortBy: JellyfinVodSortBy, sortOrder: JellyfinVodSortOrder) {
        if (_sortBy.value == sortBy && _sortOrder.value == sortOrder) return
        _sortBy.value = sortBy
        _sortOrder.value = sortOrder
        loadItems(reset = true)
    }

    fun refresh() {
        if (_selectedSeries.value != null) {
            val series = _selectedSeries.value ?: return
            openSeries(series)
        } else {
            loadItems(reset = true)
        }
    }

    fun loadMore() {
        if (_isLoading.value || _isLoadingMore.value) return
        val currentFilter = currentFilter()
        if (currentFilter is JellyfinLibraryFilter.Resume) return
        val currentItems = _items.value
        if (currentItems.size >= _totalCount.value) return

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _isLoadingMore.value = true
            val config = ensureConfig()
            if (!config.isReady) {
                _isLoadingMore.value = false
                return@launch
            }
            val parentId = (currentFilter as? JellyfinLibraryFilter.View)?.id
            jellyfinRepository.getVodItems(
                config = config,
                parentId = parentId,
                itemTypes = itemTypesForFilter(currentFilter),
                searchTerm = _activeSearchQuery.value.takeIf { it.isNotBlank() },
                sortBy = _sortBy.value.apiSortBy,
                sortOrder = _sortOrder.value.apiSortOrder,
                startIndex = currentItems.size,
                limit = PAGE_SIZE,
            ).onSuccess { page ->
                val existingIds = currentItems.mapTo(HashSet()) { it.id }
                _items.value = currentItems + page.items.filter { it.id !in existingIds }
                _totalCount.value = page.totalRecordCount
            }
            _isLoadingMore.value = false
        }
    }

    fun openSeries(series: JellyfinVodItem) {
        _selectedSeries.value = series
        _seasons.value = emptyList()
        _selectedSeasonId.value = null
        _episodes.value = emptyList()
        _seriesErrorMessage.value = null

        seriesJob?.cancel()
        seriesJob = viewModelScope.launch {
            _isSeriesLoading.value = true
            val config = ensureConfig()
            if (!config.isReady) {
                _seriesErrorMessage.value = "Jellyfin の接続設定が完了していません。"
                _isSeriesLoading.value = false
                return@launch
            }
            val seasonsResult = jellyfinRepository.getSeasons(config, series.id)
            val seasonsList = seasonsResult.getOrElse { emptyList() }
            _seasons.value = seasonsList
            val initialSeasonId = seasonsList.firstOrNull()?.id
            _selectedSeasonId.value = initialSeasonId

            jellyfinRepository.getEpisodes(config, series.id, initialSeasonId)
                .onSuccess { eps ->
                    _episodes.value = eps
                    _seriesErrorMessage.value = null
                }
                .onFailure { err ->
                    _seriesErrorMessage.value = err.message ?: "エピソードの取得に失敗しました。"
                }
            _isSeriesLoading.value = false
        }
    }

    fun selectSeason(seasonId: String?) {
        val series = _selectedSeries.value ?: return
        if (_selectedSeasonId.value == seasonId && _episodes.value.isNotEmpty()) return
        _selectedSeasonId.value = seasonId
        _seriesErrorMessage.value = null

        seriesJob?.cancel()
        seriesJob = viewModelScope.launch {
            _isSeriesLoading.value = true
            val config = ensureConfig()
            jellyfinRepository.getEpisodes(config, series.id, seasonId)
                .onSuccess { eps ->
                    _episodes.value = eps
                    _seriesErrorMessage.value = null
                }
                .onFailure { err ->
                    _seriesErrorMessage.value = err.message ?: "エピソードの取得に失敗しました。"
                }
            _isSeriesLoading.value = false
        }
    }

    fun exitSeriesDetail() {
        seriesJob?.cancel()
        _selectedSeries.value = null
        _seasons.value = emptyList()
        _selectedSeasonId.value = null
        _episodes.value = emptyList()
        _isSeriesLoading.value = false
        _seriesErrorMessage.value = null
    }

    fun getImageUrl(
        itemId: String,
        imageType: String = "Primary",
        maxWidth: Int = 480,
        maxHeight: Int = 720,
    ): String = jellyfinRepository.getItemImageUrl(
        config = _serverConfig.value,
        itemId = itemId,
        imageType = imageType,
        maxWidth = maxWidth,
        maxHeight = maxHeight,
    )

    private fun currentFilter(): JellyfinLibraryFilter =
        _filters.value.firstOrNull { it.id == _selectedFilterId.value }
            ?: JellyfinLibraryFilter.All

    private suspend fun ensureConfig(): JellyfinServerConfig {
        val current = _serverConfig.value
        if (current.isReady) return current
        return settingsRepository.jellyfinSettingsSnapshot().toServerConfig().also {
            _serverConfig.value = it
        }
    }

    private fun loadItems(reset: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (reset) {
                _isLoading.value = true
                _errorMessage.value = null
            }
            val config = ensureConfig()
            if (!config.isReady) {
                _errorMessage.value = "Jellyfin の接続設定が完了していません。"
                _isLoading.value = false
                return@launch
            }
            val filter = currentFilter()
            val search = _activeSearchQuery.value.takeIf { it.isNotBlank() }

            if (filter is JellyfinLibraryFilter.Resume && search == null) {
                jellyfinRepository.getResumeItems(config, limit = PAGE_SIZE)
                    .onSuccess { list ->
                        _items.value = list
                        _totalCount.value = list.size
                        _errorMessage.value = null
                    }
                    .onFailure { err ->
                        _errorMessage.value = err.message ?: "再生中のアイテムを取得できませんでした。"
                    }
            } else {
                val parentId = (filter as? JellyfinLibraryFilter.View)?.id
                jellyfinRepository.getVodItems(
                    config = config,
                    parentId = parentId,
                    itemTypes = itemTypesForFilter(filter),
                    searchTerm = search,
                    sortBy = _sortBy.value.apiSortBy,
                    sortOrder = _sortOrder.value.apiSortOrder,
                    startIndex = 0,
                    limit = PAGE_SIZE,
                ).onSuccess { page ->
                    _items.value = page.items
                    _totalCount.value = page.totalRecordCount
                    _errorMessage.value = null
                }.onFailure { err ->
                    _errorMessage.value = err.message ?: "ライブラリの取得に失敗しました。"
                }
            }
            _isLoading.value = false
        }
    }

    companion object {
        private const val PAGE_SIZE = 60
    }
}
