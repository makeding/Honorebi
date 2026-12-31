package com.beeregg2001.komorebi.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinCollectionType
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinUserViewDto
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.toServerConfig
import com.beeregg2001.komorebi.data.profile.ProfileSessionCoordinator
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinClientRepository
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinQueueResumeRepository
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinQueueResume
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface JellyfinLibraryFilter {
    val id: String

    data object Resume : JellyfinLibraryFilter {
        override val id: String = FILTER_RESUME_ID
    }

    data object All : JellyfinLibraryFilter {
        override val id: String = FILTER_ALL_ID
    }

    data object AllMusic : JellyfinLibraryFilter {
        override val id: String = FILTER_MUSIC_ALL_ID
    }

    data class View(
        override val id: String,
        val label: String,
        val collectionType: String? = null,
    ) : JellyfinLibraryFilter

    companion object {
        const val FILTER_RESUME_ID = "__resume__"
        const val FILTER_ALL_ID = "__all__"
        const val FILTER_MUSIC_ALL_ID = "__music_all__"
    }
}

enum class JellyfinVodSortBy(val label: Int, val apiSortBy: String) {
    NAME(com.beeregg2001.komorebi.R.string.jellyfin_sort_name, "SortName"),
    DATE_ADDED(com.beeregg2001.komorebi.R.string.jellyfin_sort_added, "DateCreated"),
    PREMIERE_DATE(com.beeregg2001.komorebi.R.string.jellyfin_sort_premiere, "PremiereDate"),
    RATING(com.beeregg2001.komorebi.R.string.jellyfin_sort_rating, "CommunityRating"),
    RANDOM(com.beeregg2001.komorebi.R.string.jellyfin_sort_random, "SortName"),
}

enum class JellyfinVodSortOrder(val label: Int, val apiSortOrder: String) {
    ASC(com.beeregg2001.komorebi.R.string.jellyfin_sort_ascending, "Ascending"),
    DESC(com.beeregg2001.komorebi.R.string.jellyfin_sort_descending, "Descending"),
}

enum class JellyfinMusicCategory(val label: Int) {
    ALBUMS(com.beeregg2001.komorebi.R.string.video_category_albums),
    ARTISTS(com.beeregg2001.komorebi.R.string.video_artist),
    PLAYLISTS(com.beeregg2001.komorebi.R.string.video_playlist),
    TRACKS(com.beeregg2001.komorebi.R.string.video_category_tracks),
    FAVORITES(com.beeregg2001.komorebi.R.string.video_category_favorites),
    FAVORITES_WITH_LYRICS(com.beeregg2001.komorebi.R.string.video_category_favorites_lyrics),
}

enum class JellyfinLibraryBackAction {
    CLOSE_SORT_MENU,
    HIDE_SEARCH_BAR,
    CLEAR_SEARCH,
    EXIT_ALBUM_DETAIL,
    EXIT_ARTIST_DETAIL,
    EXIT_PLAYLIST_DETAIL,
    EXIT_MUSIC_CATEGORY,
    EXIT_SERIES_DETAIL,
    EXIT_TO_LAUNCHER,
}

internal fun resolveJellyfinLibraryBackAction(
    isSortMenuOpen: Boolean,
    isSearchBarVisible: Boolean,
    activeSearchQuery: String,
    hasSelectedSeries: Boolean,
    hasSelectedAlbum: Boolean = false,
    hasSelectedArtist: Boolean = false,
    hasSelectedPlaylist: Boolean = false,
    hasActiveMusicCategory: Boolean = false,
): JellyfinLibraryBackAction = when {
    isSortMenuOpen -> JellyfinLibraryBackAction.CLOSE_SORT_MENU
    isSearchBarVisible -> JellyfinLibraryBackAction.HIDE_SEARCH_BAR
    activeSearchQuery.isNotBlank() -> JellyfinLibraryBackAction.CLEAR_SEARCH
    hasSelectedAlbum -> JellyfinLibraryBackAction.EXIT_ALBUM_DETAIL
    hasSelectedArtist -> JellyfinLibraryBackAction.EXIT_ARTIST_DETAIL
    hasSelectedPlaylist -> JellyfinLibraryBackAction.EXIT_PLAYLIST_DETAIL
    hasActiveMusicCategory -> JellyfinLibraryBackAction.EXIT_MUSIC_CATEGORY
    hasSelectedSeries -> JellyfinLibraryBackAction.EXIT_SERIES_DETAIL
    else -> JellyfinLibraryBackAction.EXIT_TO_LAUNCHER
}

internal fun JellyfinLibraryFilter.isMusicOrPlaylistsFilter(): Boolean =
    this is JellyfinLibraryFilter.AllMusic ||
        (this is JellyfinLibraryFilter.View && (
            collectionType.equals(JellyfinCollectionType.MUSIC, ignoreCase = true) ||
                collectionType.equals(JellyfinCollectionType.PLAYLISTS, ignoreCase = true) ||
                label.equals("Playlists", ignoreCase = true)
            ))

internal fun resolveMusicParentId(
    filter: JellyfinLibraryFilter,
    category: JellyfinMusicCategory?,
): String? = when (filter) {
    is JellyfinLibraryFilter.AllMusic,
    -> null
    is JellyfinLibraryFilter.View -> {
        val isPlaylistsView = filter.collectionType.equals(JellyfinCollectionType.PLAYLISTS, ignoreCase = true) ||
            filter.label.equals("Playlists", ignoreCase = true)
        val isMusicView = filter.collectionType.equals(JellyfinCollectionType.MUSIC, ignoreCase = true)
        when {
            isMusicView -> when (category) {
                JellyfinMusicCategory.PLAYLISTS -> null
                else -> filter.id
            }
            isPlaylistsView -> when (category) {
                JellyfinMusicCategory.PLAYLISTS -> filter.id
                else -> null
            }
            else -> filter.id
        }
    }
    else -> null
}

internal fun buildJellyfinLibraryFilters(views: List<JellyfinUserViewDto>, libraryLabel: String): List<JellyfinLibraryFilter> {
    val vodViews = views.mapNotNull { dto ->
        val id = dto.id?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val type = dto.collectionType?.lowercase()
        if (type == JellyfinCollectionType.LIVE_TV || !JellyfinCollectionType.isSupportedInPhase1(type)) {
            return@mapNotNull null
        }
        JellyfinLibraryFilter.View(
            id = id,
            label = dto.name?.takeIf { it.isNotBlank() } ?: libraryLabel,
            collectionType = dto.collectionType,
        )
    }
    val hasMusic = vodViews.any { it.isMusicOrPlaylistsFilter() }
    val musicSynthetics = if (hasMusic) {
        listOf(JellyfinLibraryFilter.AllMusic)
    } else {
        emptyList()
    }
    return listOf(JellyfinLibraryFilter.Resume, JellyfinLibraryFilter.All) + musicSynthetics + vodViews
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
    is JellyfinLibraryFilter.AllMusic -> listOf(JellyfinVodItem.TYPE_MUSIC_ALBUM)
    is JellyfinLibraryFilter.View -> when (filter.collectionType?.lowercase()) {
        JellyfinCollectionType.MOVIES -> listOf(JellyfinVodItem.TYPE_MOVIE)
        JellyfinCollectionType.TV_SHOWS -> listOf(JellyfinVodItem.TYPE_SERIES)
        JellyfinCollectionType.HOME_VIDEOS -> listOf(JellyfinVodItem.TYPE_VIDEO, JellyfinVodItem.TYPE_MOVIE)
        JellyfinCollectionType.MUSIC_VIDEOS -> listOf("MusicVideo", JellyfinVodItem.TYPE_VIDEO)
        JellyfinCollectionType.MUSIC -> listOf(JellyfinVodItem.TYPE_MUSIC_ALBUM)
        JellyfinCollectionType.PLAYLISTS -> listOf(JellyfinVodItem.TYPE_PLAYLIST)
        else -> listOf(
            JellyfinVodItem.TYPE_MOVIE,
            JellyfinVodItem.TYPE_SERIES,
            JellyfinVodItem.TYPE_VIDEO,
        )
    }
}

internal fun shouldDeferAlbumSelection(
    album: JellyfinVodItem,
    allowDirectSingleTrack: Boolean,
): Boolean = allowDirectSingleTrack && (album.childCount == null || album.childCount == 1)

internal fun shouldDirectPlayAlbumTracks(
    tracks: List<JellyfinVodItem>,
    allowDirectSingleTrack: Boolean,
): Boolean = allowDirectSingleTrack && tracks.size == 1

data class JellyfinDirectAlbumPlayback(
    val album: JellyfinVodItem,
    val tracks: List<JellyfinVodItem>,
)

@HiltViewModel
class JellyfinLibraryViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val jellyfinRepository: JellyfinClientRepository,
    private val settingsRepository: SettingsRepository,
    private val sortPreferences: JellyfinSortPreferences,
    private val queueResumeRepository: JellyfinQueueResumeRepository,
    private val profileSessionCoordinator: ProfileSessionCoordinator,
) : ViewModel() {

    suspend fun restoredAudioQueue(): Pair<JellyfinQueueResume, List<JellyfinVodItem>>? {
        val config = ensureConfig()
        val saved = queueResumeRepository.read(config) ?: return null
        val tracks = jellyfinRepository.getRemoteItems(config, saved.ids).getOrThrow()
        return saved to tracks
    }

    private val _filters = MutableStateFlow<List<JellyfinLibraryFilter>>(
        listOf(JellyfinLibraryFilter.Resume, JellyfinLibraryFilter.All),
    )
    val filters: StateFlow<List<JellyfinLibraryFilter>> = _filters.asStateFlow()

    private val _mode = MutableStateFlow(JellyfinLibraryMode.VIDEO)
    val mode: StateFlow<JellyfinLibraryMode> = _mode.asStateFlow()

    val availableModes: StateFlow<List<JellyfinLibraryMode>> = _filters
        .map(::availableModes)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOf(JellyfinLibraryMode.VIDEO))

    val modeFilters: StateFlow<List<JellyfinLibraryFilter>> = combine(_filters, _mode, ::filtersForMode)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            listOf(JellyfinLibraryFilter.Resume, JellyfinLibraryFilter.All),
        )

    private val lastFilterIdByMode = mutableMapOf<JellyfinLibraryMode, String>()

    private val _deepLinkEntry = MutableStateFlow<JellyfinLibraryEntry?>(null)
    val deepLinkEntry: StateFlow<JellyfinLibraryEntry?> = _deepLinkEntry.asStateFlow()

    private var pendingEntryFocus: Boolean = false
    private var resumeAutoFallback: Boolean = false
    private var viewsLoadedForConfig: JellyfinServerConfig? = null

    private val _selectedFilterId = MutableStateFlow(JellyfinLibraryFilter.FILTER_RESUME_ID)
    val selectedFilterId: StateFlow<String> = _selectedFilterId.asStateFlow()

    val isMusicViewSelected: StateFlow<Boolean> = combine(_filters, _selectedFilterId) { filters, id ->
        filters.firstOrNull { it.id == id }?.isMusicOrPlaylistsFilter() == true
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _activeMusicCategory = MutableStateFlow<JellyfinMusicCategory?>(null)
    val activeMusicCategory: StateFlow<JellyfinMusicCategory?> = _activeMusicCategory.asStateFlow()

    private val _hubRecentTracks = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val hubRecentTracks: StateFlow<List<JellyfinVodItem>> = _hubRecentTracks.asStateFlow()
    private val _hubResumeTrack = MutableStateFlow<JellyfinVodItem?>(null)
    val hubResumeTrack: StateFlow<JellyfinVodItem?> = _hubResumeTrack.asStateFlow()

    private val _hubAlbums = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val hubAlbums: StateFlow<List<JellyfinVodItem>> = _hubAlbums.asStateFlow()

    private val _hubPlaylists = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val hubPlaylists: StateFlow<List<JellyfinVodItem>> = _hubPlaylists.asStateFlow()

    private val _hubArtists = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val hubArtists: StateFlow<List<JellyfinVodItem>> = _hubArtists.asStateFlow()

    private val _hubAlbumsTotal = MutableStateFlow(0)
    val hubAlbumsTotal: StateFlow<Int> = _hubAlbumsTotal.asStateFlow()

    private val _hubArtistsTotal = MutableStateFlow(0)
    val hubArtistsTotal: StateFlow<Int> = _hubArtistsTotal.asStateFlow()

    private val _hubPlaylistsTotal = MutableStateFlow(0)
    val hubPlaylistsTotal: StateFlow<Int> = _hubPlaylistsTotal.asStateFlow()

    private val _hubTracksTotal = MutableStateFlow(0)
    val hubTracksTotal: StateFlow<Int> = _hubTracksTotal.asStateFlow()

    private val _items = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val items: StateFlow<List<JellyfinVodItem>> = _items.asStateFlow()

    private val _totalCount = MutableStateFlow(0)
    val totalCount: StateFlow<Int> = _totalCount.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage: SharedFlow<String> = _toastMessage.asSharedFlow()

    private val _directAlbumPlayback = MutableSharedFlow<JellyfinDirectAlbumPlayback>(extraBufferCapacity = 2)
    val directAlbumPlayback: SharedFlow<JellyfinDirectAlbumPlayback> = _directAlbumPlayback.asSharedFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _activeSearchQuery = MutableStateFlow("")
    val activeSearchQuery: StateFlow<String> = _activeSearchQuery.asStateFlow()

    private val _sortBy = MutableStateFlow(JellyfinVodSortBy.NAME)
    val sortBy: StateFlow<JellyfinVodSortBy> = _sortBy.asStateFlow()

    private val _sortOrder = MutableStateFlow(JellyfinVodSortOrder.ASC)
    val sortOrder: StateFlow<JellyfinVodSortOrder> = _sortOrder.asStateFlow()

    // Series / Season / Episode drill-down state
    private val seriesMemoryPrefs by lazy {
        context.getSharedPreferences("jellyfin_series_memory", Context.MODE_PRIVATE)
    }
    private val lastSelectedSeasonBySeries = mutableMapOf<String, String?>()
    private val lastFocusedEpisodeBySeriesSeason = mutableMapOf<Pair<String, String?>, String>()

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

    // Music Album / Artist / Playlist drill-down state
    private val _selectedAlbum = MutableStateFlow<JellyfinVodItem?>(null)
    val selectedAlbum: StateFlow<JellyfinVodItem?> = _selectedAlbum.asStateFlow()

    private val _albumTracks = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val albumTracks: StateFlow<List<JellyfinVodItem>> = _albumTracks.asStateFlow()

    private val _isAlbumLoading = MutableStateFlow(false)
    val isAlbumLoading: StateFlow<Boolean> = _isAlbumLoading.asStateFlow()

    private val _albumErrorMessage = MutableStateFlow<String?>(null)
    val albumErrorMessage: StateFlow<String?> = _albumErrorMessage.asStateFlow()

    private val _selectedArtist = MutableStateFlow<JellyfinVodItem?>(null)
    val selectedArtist: StateFlow<JellyfinVodItem?> = _selectedArtist.asStateFlow()

    private val _artistAlbums = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val artistAlbums: StateFlow<List<JellyfinVodItem>> = _artistAlbums.asStateFlow()

    private val _artistTracks = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val artistTracks: StateFlow<List<JellyfinVodItem>> = _artistTracks.asStateFlow()

    private val _isArtistLoading = MutableStateFlow(false)
    val isArtistLoading: StateFlow<Boolean> = _isArtistLoading.asStateFlow()

    private val _artistErrorMessage = MutableStateFlow<String?>(null)
    val artistErrorMessage: StateFlow<String?> = _artistErrorMessage.asStateFlow()

    private val _selectedPlaylist = MutableStateFlow<JellyfinVodItem?>(null)
    val selectedPlaylist: StateFlow<JellyfinVodItem?> = _selectedPlaylist.asStateFlow()

    private val _playlistTracks = MutableStateFlow<List<JellyfinVodItem>>(emptyList())
    val playlistTracks: StateFlow<List<JellyfinVodItem>> = _playlistTracks.asStateFlow()

    private val _isPlaylistLoading = MutableStateFlow(false)
    val isPlaylistLoading: StateFlow<Boolean> = _isPlaylistLoading.asStateFlow()

    private val _playlistErrorMessage = MutableStateFlow<String?>(null)
    val playlistErrorMessage: StateFlow<String?> = _playlistErrorMessage.asStateFlow()

    private val _serverConfig = MutableStateFlow(JellyfinServerConfig())
    val serverConfig: StateFlow<JellyfinServerConfig> = _serverConfig.asStateFlow()

    private var loadJob: Job? = null
    private var seriesJob: Job? = null
    private var albumJob: Job? = null
    private var artistJob: Job? = null
    private var playlistJob: Job? = null

    init {
        viewModelScope.launch {
            profileSessionCoordinator.profileSwitchEvents.collect {
                resetForProfileSwitch()
            }
        }
    }

    private suspend fun resetForProfileSwitch() {
        loadJob?.cancel()
        seriesJob?.cancel()
        albumJob?.cancel()
        artistJob?.cancel()
        playlistJob?.cancel()
        viewsLoadedForConfig = null
        lastFilterIdByMode.clear()
        pendingEntryFocus = false
        resumeAutoFallback = false
        _deepLinkEntry.value = null
        _filters.value = listOf(JellyfinLibraryFilter.Resume, JellyfinLibraryFilter.All)
        _mode.value = JellyfinLibraryMode.VIDEO
        _selectedFilterId.value = JellyfinLibraryFilter.FILTER_RESUME_ID
        _activeMusicCategory.value = null
        _searchQuery.value = ""
        _activeSearchQuery.value = ""
        _sortBy.value = JellyfinVodSortBy.NAME
        _sortOrder.value = JellyfinVodSortOrder.ASC
        _items.value = emptyList()
        _totalCount.value = 0
        _isLoading.value = false
        _isLoadingMore.value = false
        _errorMessage.value = null
        clearHubState()
        exitSeriesDetail()
        exitAlbumDetail()
        exitArtistDetail()
        exitPlaylistDetail()
        val nextConfig = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
        _serverConfig.value = nextConfig
        if (nextConfig.isReady) {
            ensureLibraryLoaded()
        }
    }

    fun clearDeepLinkEntry() {
        _deepLinkEntry.value = null
    }

    fun consumePendingEntryFocus(): Boolean {
        val pending = pendingEntryFocus
        pendingEntryFocus = false
        return pending
    }

    fun ensureLibraryLoaded() {
        if (_items.value.isEmpty() && !hasHubContent()) _isLoading.value = true
        viewModelScope.launch {
            val config = settingsRepository.jellyfinSettingsSnapshot().toServerConfig()
            _serverConfig.value = config
            if (!config.isReady) {
                _errorMessage.value = context.getString(com.beeregg2001.komorebi.R.string.jellyfin_connection_not_configured)
                _isLoading.value = false
                return@launch
            }
            if (viewsLoadedForConfig == config && (_items.value.isNotEmpty() || hasHubContent())) {
                return@launch
            }
            jellyfinRepository.getUserViews(config)
                .onSuccess { views ->
                    val built = buildJellyfinLibraryFilters(views, context.getString(com.beeregg2001.komorebi.R.string.jellyfin_library))
                    _filters.value = built
                    viewsLoadedForConfig = config
                    val modes = availableModes(built)
                    if (_mode.value !in modes) {
                        _mode.value = JellyfinLibraryMode.VIDEO
                    }
                    val currentMode = _mode.value
                    val remembered = lastFilterIdByMode[currentMode]
                    val resolvedId = resolveModeFilterId(built, currentMode, remembered)
                        ?: JellyfinLibraryFilter.FILTER_ALL_ID
                    _selectedFilterId.value = resolvedId
                    resumeAutoFallback = currentMode == JellyfinLibraryMode.VIDEO &&
                        remembered == null &&
                        resolvedId == JellyfinLibraryFilter.FILTER_RESUME_ID
                }
            loadItems(reset = true)
        }
    }

    fun setMode(newMode: JellyfinLibraryMode) {
        if (newMode == _mode.value) return
        if (newMode !in availableModes(_filters.value)) return
        lastFilterIdByMode[_mode.value] = _selectedFilterId.value
        clearDeepLinkEntry()
        exitSeriesDetail()
        exitAlbumDetail()
        exitArtistDetail()
        exitPlaylistDetail()
        _searchQuery.value = ""
        _activeSearchQuery.value = ""
        _activeMusicCategory.value = null
        _mode.value = newMode
        val remembered = lastFilterIdByMode[newMode]
        val nextFilterId = resolveModeFilterId(_filters.value, newMode, remembered)
            ?: JellyfinLibraryFilter.FILTER_ALL_ID
        resumeAutoFallback = newMode == JellyfinLibraryMode.VIDEO &&
            remembered == null &&
            nextFilterId == JellyfinLibraryFilter.FILTER_RESUME_ID
        applySelectedFilterInternal(nextFilterId)
    }

    fun openEntry(entry: JellyfinLibraryEntry) {
        var needsRootReload = false
        if (entry.mode != _mode.value) {
            val canSwitch = entry.mode in availableModes(_filters.value) || viewsLoadedForConfig == null
            if (canSwitch) {
                if (filtersForMode(_filters.value, _mode.value).any { it.id == _selectedFilterId.value }) {
                    lastFilterIdByMode[_mode.value] = _selectedFilterId.value
                }
                _mode.value = entry.mode
                _searchQuery.value = ""
                _activeSearchQuery.value = ""
                _activeMusicCategory.value = null
                val remembered = lastFilterIdByMode[entry.mode]
                val nextFilterId = resolveModeFilterId(_filters.value, entry.mode, remembered)
                if (nextFilterId != null) {
                    _selectedFilterId.value = nextFilterId
                    resumeAutoFallback = entry.mode == JellyfinLibraryMode.VIDEO &&
                        remembered == null &&
                        nextFilterId == JellyfinLibraryFilter.FILTER_RESUME_ID
                }
                _items.value = emptyList()
                _totalCount.value = 0
                clearHubState()
                needsRootReload = true
            }
        }
        when (entry) {
            is JellyfinLibraryEntry.Root -> {
                exitSeriesDetail()
                exitAlbumDetail()
                exitArtistDetail()
                exitPlaylistDetail()
            }
            is JellyfinLibraryEntry.Series -> {
                exitAlbumDetail()
                exitArtistDetail()
                exitPlaylistDetail()
                openSeries(entry.item)
            }
            is JellyfinLibraryEntry.Album -> {
                exitSeriesDetail()
                exitArtistDetail()
                exitPlaylistDetail()
                openAlbum(entry.item, allowDirectSingleTrack = false)
            }
            is JellyfinLibraryEntry.Artist -> {
                exitSeriesDetail()
                exitAlbumDetail()
                exitPlaylistDetail()
                openArtist(entry.item)
            }
            is JellyfinLibraryEntry.Playlist -> {
                exitSeriesDetail()
                exitAlbumDetail()
                exitArtistDetail()
                openPlaylist(entry.item)
            }
        }
        _deepLinkEntry.value = entry
        pendingEntryFocus = true
        if (viewsLoadedForConfig == null) {
            ensureLibraryLoaded()
        } else if (needsRootReload) {
            loadItems(reset = true)
        }
    }

    fun selectFilter(filterId: String) {
        if (modeFilters.value.none { it.id == filterId }) return
        val current = currentFilter()
        val alreadyPopulated = if (
            current.isMusicOrPlaylistsFilter() &&
            _activeMusicCategory.value == null &&
            _activeSearchQuery.value.isBlank()
        ) {
            hasHubContent()
        } else {
            _items.value.isNotEmpty()
        }
        lastFilterIdByMode[_mode.value] = filterId
        resumeAutoFallback = false
        clearDeepLinkEntry()
        if (_selectedFilterId.value == filterId && alreadyPopulated) return
        exitSeriesDetail()
        exitAlbumDetail()
        exitArtistDetail()
        exitPlaylistDetail()
        _activeMusicCategory.value = null
        applySelectedFilterInternal(filterId)
    }

    private fun applySelectedFilterInternal(filterId: String) {
        _selectedFilterId.value = filterId
        _items.value = emptyList()
        _totalCount.value = 0
        clearHubState()
        loadItems(reset = true)
    }

    fun openMusicCategory(category: JellyfinMusicCategory) {
        if (_activeMusicCategory.value == category && _items.value.isNotEmpty()) return
        exitAlbumDetail()
        exitArtistDetail()
        exitPlaylistDetail()
        _activeMusicCategory.value = category
        _items.value = emptyList()
        _totalCount.value = 0
        loadItems(reset = true)
    }

    fun exitMusicCategory() {
        if (_activeMusicCategory.value == null) return
        exitAlbumDetail()
        exitArtistDetail()
        exitPlaylistDetail()
        _activeMusicCategory.value = null
        _items.value = emptyList()
        _totalCount.value = 0
        if (!hasHubContent()) {
            loadItems(reset = true)
        }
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
        if (_sortBy.value == sortBy && _sortOrder.value == sortOrder && sortBy != JellyfinVodSortBy.RANDOM) return
        _sortBy.value = sortBy
        _sortOrder.value = sortOrder
        sortPreferences.write(_serverConfig.value, _mode.value, _selectedFilterId.value, _activeMusicCategory.value, sortBy, sortOrder)
        loadItems(reset = true)
    }

    fun refresh() {
        when {
            _selectedAlbum.value != null -> _selectedAlbum.value?.let { openAlbum(it, allowDirectSingleTrack = false) }
            _selectedArtist.value != null -> _selectedArtist.value?.let(::openArtist)
            _selectedPlaylist.value != null -> _selectedPlaylist.value?.let(::openPlaylist)
            _selectedSeries.value != null -> _selectedSeries.value?.let(::openSeries)
            else -> loadItems(reset = true)
        }
    }

    fun remainingDetailTracks(parent: JellyfinVodItem, loaded: Int): Flow<List<JellyfinVodItem>>? {
        if (loaded < 200) return null
        val config = _serverConfig.value
        return flow {
            var offset = loaded
            while (config == _serverConfig.value) {
                val page = when {
                    parent.isPlaylist -> jellyfinRepository.getPlaylistItems(config, parent.id, offset, 200).getOrThrow()
                    parent.isMusicAlbum -> jellyfinRepository.getMusicTracks(
                        config, albumId = parent.id, sortBy = "ParentIndexNumber,IndexNumber,SortName",
                        startIndex = offset, limit = 200,
                    ).getOrThrow().items
                    parent.isMusicArtist -> jellyfinRepository.getMusicTracks(
                        config, artistId = parent.id, startIndex = offset, limit = 200,
                    ).getOrThrow().items
                    else -> break
                }
                if (page.isEmpty() || config != _serverConfig.value) break
                emit(page.filter { it.isAudio })
                offset += page.size
                if (page.size < 200) break
            }
        }
    }

    /** Capture the tapped list before navigation changes its filters or sort order. */
    fun remainingMusicPages(): Flow<List<JellyfinVodItem>> {
        val config = _serverConfig.value
        val filter = currentFilter()
        val category = _activeMusicCategory.value ?: JellyfinMusicCategory.TRACKS
        val search = _activeSearchQuery.value.takeIf { it.isNotBlank() }
        val sort = _sortBy.value.apiSortBy
        val order = _sortOrder.value.apiSortOrder
        val loaded = _items.value.size
        val count = _totalCount.value
        return flow {
            var offset = loaded
            var total = count
            while (offset < total && config == _serverConfig.value) {
                val page = loadMusicCategoryPage(
                    config, filter, category, search, offset, limit = 500, sort = sort, order = order,
                ).getOrThrow()
                if (page.items.isEmpty() || config != _serverConfig.value) break
                emit(page.items.filter { it.isAudio })
                offset += page.items.size
                total = page.totalRecordCount
            }
        }
    }

    fun loadMore() {
        if (_isLoading.value || _isLoadingMore.value) return
        val currentFilter = currentFilter()
        if (currentFilter is JellyfinLibraryFilter.Resume) return
        if (currentFilter.isMusicOrPlaylistsFilter() &&
            _activeMusicCategory.value == null &&
            _activeSearchQuery.value.isBlank()
        ) return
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
            val result = if (currentFilter.isMusicOrPlaylistsFilter()) {
                loadMusicCategoryPage(
                    config = config,
                    filter = currentFilter,
                    category = _activeMusicCategory.value ?: JellyfinMusicCategory.TRACKS,
                    search = _activeSearchQuery.value.takeIf { it.isNotBlank() },
                    startIndex = currentItems.size,
                )
            } else {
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
                )
            }
            result.onSuccess { page ->
                val existingIds = currentItems.mapTo(HashSet()) { it.id }
                _items.value = currentItems + page.items.filter { it.id !in existingIds }
                _totalCount.value = page.totalRecordCount
            }
            _isLoadingMore.value = false
        }
    }

    private fun seriesMemoryScope(config: JellyfinServerConfig = _serverConfig.value): String =
        "${config.normalizedUrl}|${config.userId}"

    private fun readRememberedSeasonId(seriesId: String, config: JellyfinServerConfig): String? {
        if (lastSelectedSeasonBySeries.containsKey(seriesId)) {
            return lastSelectedSeasonBySeries[seriesId]
        }
        val key = "${seriesMemoryScope(config)}|$seriesId.season"
        return seriesMemoryPrefs.getString(key, null)?.also {
            lastSelectedSeasonBySeries[seriesId] = it
        }
    }

    private fun writeRememberedSeasonId(seriesId: String, seasonId: String?, config: JellyfinServerConfig = _serverConfig.value) {
        lastSelectedSeasonBySeries[seriesId] = seasonId
        val key = "${seriesMemoryScope(config)}|$seriesId.season"
        seriesMemoryPrefs.edit().apply {
            if (seasonId == null) remove(key) else putString(key, seasonId)
        }.apply()
    }

    fun getLastFocusedEpisodeId(seriesId: String, seasonId: String?): String? {
        val pair = seriesId to seasonId
        lastFocusedEpisodeBySeriesSeason[pair]?.let { return it }
        val key = "${seriesMemoryScope()}|$seriesId|${seasonId.orEmpty()}.episode"
        return seriesMemoryPrefs.getString(key, null)?.also {
            lastFocusedEpisodeBySeriesSeason[pair] = it
        }
    }

    fun recordFocusedSeriesEpisode(seriesId: String, seasonId: String?, episodeId: String) {
        val pair = seriesId to seasonId
        if (lastFocusedEpisodeBySeriesSeason[pair] == episodeId &&
            lastSelectedSeasonBySeries[seriesId] == seasonId
        ) {
            return
        }
        lastFocusedEpisodeBySeriesSeason[pair] = episodeId
        lastSelectedSeasonBySeries[seriesId] = seasonId
        val scope = seriesMemoryScope()
        seriesMemoryPrefs.edit()
            .putString("$scope|$seriesId|${seasonId.orEmpty()}.episode", episodeId)
            .apply {
                if (seasonId != null) putString("$scope|$seriesId.season", seasonId)
            }
            .apply()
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
                _seriesErrorMessage.value = context.getString(com.beeregg2001.komorebi.R.string.jellyfin_connection_not_configured)
                _isSeriesLoading.value = false
                return@launch
            }
            val seasonsResult = jellyfinRepository.getSeasons(config, series.id)
            val seasonsList = seasonsResult.getOrElse { emptyList() }
            _seasons.value = seasonsList
            val rememberedSeasonId = readRememberedSeasonId(series.id, config)
                ?.takeIf { savedId -> seasonsList.any { it.id == savedId } }
            val initialSeasonId = rememberedSeasonId
                ?: seasonsList
                    .firstOrNull { !it.played && (it.unplayedItemCount ?: 1) > 0 }
                    ?.id
                ?: seasonsList.firstOrNull()?.id
            _selectedSeasonId.value = initialSeasonId

            jellyfinRepository.getEpisodes(config, series.id, initialSeasonId)
                .onSuccess { eps ->
                    _episodes.value = eps
                    _seriesErrorMessage.value = null
                }
                .onFailure { err ->
                    _seriesErrorMessage.value = err.message ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_episode_fetch_failed)
                }
            _isSeriesLoading.value = false
        }
    }

    fun selectSeason(seasonId: String?) {
        val series = _selectedSeries.value ?: return
        if (_selectedSeasonId.value == seasonId && _episodes.value.isNotEmpty()) return
        _selectedSeasonId.value = seasonId
        writeRememberedSeasonId(series.id, seasonId)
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
                    _seriesErrorMessage.value = err.message ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_episode_fetch_failed)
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

    fun openAlbum(
        album: JellyfinVodItem,
        allowDirectSingleTrack: Boolean = true,
    ) {
        val deferSelection = shouldDeferAlbumSelection(album, allowDirectSingleTrack)
        if (!deferSelection) {
            _selectedAlbum.value = album
            _albumTracks.value = emptyList()
            _albumErrorMessage.value = null
        }

        albumJob?.cancel()
        albumJob = viewModelScope.launch {
            if (!deferSelection) {
                _isAlbumLoading.value = true
            }
            val config = ensureConfig()
            if (!config.isReady) {
                _selectedAlbum.value = album
                _albumTracks.value = emptyList()
                _albumErrorMessage.value = context.getString(com.beeregg2001.komorebi.R.string.jellyfin_connection_not_configured)
                _isAlbumLoading.value = false
                return@launch
            }
            jellyfinRepository.getAlbumTracks(config, album.id)
                .onSuccess { tracks ->
                    if (shouldDirectPlayAlbumTracks(tracks, allowDirectSingleTrack)) {
                        if (_selectedAlbum.value?.id == album.id) {
                            _selectedAlbum.value = null
                            _albumTracks.value = emptyList()
                        }
                        _albumErrorMessage.value = null
                        _directAlbumPlayback.tryEmit(
                            JellyfinDirectAlbumPlayback(album = album, tracks = tracks),
                        )
                    } else {
                        _selectedAlbum.value = album
                        _albumTracks.value = tracks
                        _albumErrorMessage.value = null
                    }
                }
                .onFailure { err ->
                    _selectedAlbum.value = album
                    _albumTracks.value = emptyList()
                    _albumErrorMessage.value = err.message ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_album_tracks_failed)
                }
            _isAlbumLoading.value = false
        }
    }

    fun exitAlbumDetail() {
        albumJob?.cancel()
        _selectedAlbum.value = null
        _albumTracks.value = emptyList()
        _isAlbumLoading.value = false
        _albumErrorMessage.value = null
    }

    fun openArtist(artist: JellyfinVodItem) {
        exitAlbumDetail()
        _selectedArtist.value = artist
        _artistAlbums.value = emptyList()
        _artistTracks.value = emptyList()
        _artistErrorMessage.value = null

        artistJob?.cancel()
        artistJob = viewModelScope.launch {
            _isArtistLoading.value = true
            val config = ensureConfig()
            if (!config.isReady) {
                _artistErrorMessage.value = context.getString(com.beeregg2001.komorebi.R.string.jellyfin_connection_not_configured)
                _isArtistLoading.value = false
                return@launch
            }
            try {
                coroutineScope {
                    val albumsDeferred = async { jellyfinRepository.getArtistAlbums(config, artist.id) }
                    val tracksDeferred = async {
                        jellyfinRepository.getMusicTracks(
                            config = config,
                            artistId = artist.id,
                            limit = 200,
                        )
                    }
                    val albumsResult = albumsDeferred.await()
                    val tracksResult = tracksDeferred.await()
                    albumsResult.onSuccess { _artistAlbums.value = it }
                    tracksResult.onSuccess { _artistTracks.value = it.items }
                    if (albumsResult.isFailure && tracksResult.isFailure) {
                        _artistErrorMessage.value = albumsResult.exceptionOrNull()?.message
                            ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_artist_info_failed)
                    } else {
                        _artistErrorMessage.value = null
                    }
                }
            } finally {
                _isArtistLoading.value = false
            }
        }
    }

    fun openArtistByName(artistName: String) {
        val cleanName = artistName.trim()
        if (cleanName.isEmpty()) return
        viewModelScope.launch {
            val config = ensureConfig()
            if (!config.isReady) return@launch
            val filter = currentFilter() as? JellyfinLibraryFilter.View
            val parentId = filter?.let { resolveMusicParentId(it, JellyfinMusicCategory.ARTISTS) }
            jellyfinRepository.getMusicArtists(
                config = config,
                parentId = parentId,
                searchTerm = cleanName,
                limit = 10,
            ).onSuccess { page ->
                val matched = page.items.firstOrNull { it.name.equals(cleanName, ignoreCase = true) }
                    ?: page.items.firstOrNull()
                if (matched != null) {
                    openArtist(matched)
                } else {
                    _toastMessage.tryEmit(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_artist_not_found, cleanName))
                }
            }.onFailure {
                _toastMessage.tryEmit(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_artist_info_failed_short))
            }
        }
    }

    fun exitArtistDetail() {
        artistJob?.cancel()
        _selectedArtist.value = null
        _artistAlbums.value = emptyList()
        _artistTracks.value = emptyList()
        _isArtistLoading.value = false
        _artistErrorMessage.value = null
    }

    fun openPlaylist(playlist: JellyfinVodItem) {
        _selectedPlaylist.value = playlist
        _playlistTracks.value = emptyList()
        _playlistErrorMessage.value = null

        playlistJob?.cancel()
        playlistJob = viewModelScope.launch {
            _isPlaylistLoading.value = true
            val config = ensureConfig()
            if (!config.isReady) {
                _playlistErrorMessage.value = context.getString(com.beeregg2001.komorebi.R.string.jellyfin_connection_not_configured)
                _isPlaylistLoading.value = false
                return@launch
            }
            jellyfinRepository.getPlaylistItems(config, playlist.id)
                .onSuccess { tracks ->
                    _playlistTracks.value = tracks
                    _playlistErrorMessage.value = null
                }
                .onFailure { err ->
                    _playlistErrorMessage.value = err.message ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_playlist_tracks_failed)
                }
            _isPlaylistLoading.value = false
        }
    }

    fun exitPlaylistDetail() {
        playlistJob?.cancel()
        _selectedPlaylist.value = null
        _playlistTracks.value = emptyList()
        _isPlaylistLoading.value = false
        _playlistErrorMessage.value = null
    }

    fun toggleFavorite(item: JellyfinVodItem) {
        viewModelScope.launch {
            val config = ensureConfig()
            if (!config.isReady) return@launch
            val targetFavorite = !item.isFavorite
            applyFavoriteState(item.id, targetFavorite)
            jellyfinRepository.setItemFavorite(config, item.id, targetFavorite)
                .onSuccess { confirmed ->
                    applyFavoriteState(item.id, confirmed)
                    _toastMessage.tryEmit(
                        if (confirmed) context.getString(com.beeregg2001.komorebi.R.string.jellyfin_favorite_added) else context.getString(com.beeregg2001.komorebi.R.string.jellyfin_favorite_removed)
                    )
                }
                .onFailure {
                    applyFavoriteState(item.id, item.isFavorite)
                    _toastMessage.tryEmit(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_favorite_update_failed))
                }
        }
    }

    private fun applyFavoriteState(itemId: String, isFavorite: Boolean) {
        fun List<JellyfinVodItem>.patch(): List<JellyfinVodItem> =
            map { if (it.id == itemId) it.copy(isFavorite = isFavorite) else it }

        _items.value = _items.value.patch()
        _hubRecentTracks.value = _hubRecentTracks.value.patch()
        _hubAlbums.value = _hubAlbums.value.patch()
        _hubPlaylists.value = _hubPlaylists.value.patch()
        _hubArtists.value = _hubArtists.value.patch()
        _selectedAlbum.value = _selectedAlbum.value?.let {
            if (it.id == itemId) it.copy(isFavorite = isFavorite) else it
        }
        _albumTracks.value = _albumTracks.value.patch()
        _selectedArtist.value = _selectedArtist.value?.let {
            if (it.id == itemId) it.copy(isFavorite = isFavorite) else it
        }
        _artistAlbums.value = _artistAlbums.value.patch()
        _artistTracks.value = _artistTracks.value.patch()
        _selectedPlaylist.value = _selectedPlaylist.value?.let {
            if (it.id == itemId) it.copy(isFavorite = isFavorite) else it
        }
        _playlistTracks.value = _playlistTracks.value.patch()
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

    private fun hasHubContent(): Boolean =
        _hubResumeTrack.value != null || _hubRecentTracks.value.isNotEmpty() ||
            _hubAlbums.value.isNotEmpty() ||
            _hubPlaylists.value.isNotEmpty() ||
            _hubArtists.value.isNotEmpty()

    private fun clearHubState() {
        _hubResumeTrack.value = null
        _hubRecentTracks.value = emptyList()
        _hubAlbums.value = emptyList()
        _hubPlaylists.value = emptyList()
        _hubArtists.value = emptyList()
        _hubAlbumsTotal.value = 0
        _hubArtistsTotal.value = 0
        _hubPlaylistsTotal.value = 0
        _hubTracksTotal.value = 0
    }

    private suspend fun loadMusicHub(
        config: JellyfinServerConfig,
        filter: JellyfinLibraryFilter,
    ) {
        coroutineScope {
            val recentDeferred = async {
                jellyfinRepository.getRecentlyPlayedAudio(
                    config = config,
                    parentId = resolveMusicParentId(filter, null),
                    limit = HUB_ROW_LIMIT,
                )
            }
            val resumeDeferred = async {
                runCatching {
                    val saved = queueResumeRepository.read(config) ?: return@runCatching null
                    jellyfinRepository.getRemoteItem(config, saved.ids[saved.index]).getOrThrow()
                        .copy(playbackPositionTicks = saved.positionMs * 10_000L)
                }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            }
            val albumsDeferred = async {
                jellyfinRepository.getMusicAlbums(
                    config = config,
                    parentId = resolveMusicParentId(filter, JellyfinMusicCategory.ALBUMS),
                    sortBy = "DateCreated",
                    sortOrder = "Descending",
                    startIndex = 0,
                    limit = HUB_ROW_LIMIT,
                )
            }
            val playlistsDeferred = async {
                jellyfinRepository.getPlaylists(
                    config = config,
                    parentId = resolveMusicParentId(filter, JellyfinMusicCategory.PLAYLISTS),
                    sortBy = "SortName",
                    sortOrder = "Ascending",
                    startIndex = 0,
                    limit = HUB_ROW_LIMIT,
                )
            }
            val artistsDeferred = async {
                jellyfinRepository.getMusicArtists(
                    config = config,
                    parentId = resolveMusicParentId(filter, JellyfinMusicCategory.ARTISTS),
                    sortBy = "SortName",
                    sortOrder = "Ascending",
                    startIndex = 0,
                    limit = HUB_ROW_LIMIT,
                )
            }
            val tracksCountDeferred = async {
                jellyfinRepository.getMusicTracks(
                    config = config,
                    parentId = resolveMusicParentId(filter, JellyfinMusicCategory.TRACKS),
                    startIndex = 0,
                    limit = 1,
                )
            }

            val recentResult = recentDeferred.await()
            val savedResumeResult = resumeDeferred.await()
            savedResumeResult.exceptionOrNull()?.let { _toastMessage.tryEmit(context.getString(com.beeregg2001.komorebi.R.string.jellyfin_queue_fetch_failed, it.message)) }
            val savedResume = savedResumeResult.getOrNull()
            val albumsResult = albumsDeferred.await()
            val playlistsResult = playlistsDeferred.await()
            val artistsResult = artistsDeferred.await()
            val tracksCountResult = tracksCountDeferred.await()

            _hubResumeTrack.value = savedResume
            recentResult.onSuccess { _hubRecentTracks.value = it }
            albumsResult.onSuccess { page ->
                _hubAlbums.value = page.items
                _hubAlbumsTotal.value = page.totalRecordCount
            }
            playlistsResult.onSuccess { page ->
                _hubPlaylists.value = page.items
                _hubPlaylistsTotal.value = page.totalRecordCount
            }
            artistsResult.onSuccess { page ->
                _hubArtists.value = page.items
                _hubArtistsTotal.value = page.totalRecordCount
            }
            tracksCountResult.onSuccess { page ->
                _hubTracksTotal.value = page.totalRecordCount
            }

            val allFailed = recentResult.isFailure &&
                albumsResult.isFailure &&
                playlistsResult.isFailure &&
                artistsResult.isFailure &&
                tracksCountResult.isFailure
            if (allFailed) {
                _errorMessage.value = albumsResult.exceptionOrNull()?.message
                    ?: recentResult.exceptionOrNull()?.message
                    ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_music_library_fetch_failed)
            } else {
                _errorMessage.value = null
            }
        }
    }

    private suspend fun loadMusicCategoryPage(
        config: JellyfinServerConfig,
        filter: JellyfinLibraryFilter,
        category: JellyfinMusicCategory,
        search: String?,
        startIndex: Int,
        limit: Int = PAGE_SIZE,
        sort: String = _sortBy.value.apiSortBy,
        order: String = _sortOrder.value.apiSortOrder,
    ) = when (category) {
        JellyfinMusicCategory.ALBUMS -> jellyfinRepository.getMusicAlbums(
            config = config,
            parentId = resolveMusicParentId(filter, category),
            searchTerm = search,
            sortBy = sort,
            sortOrder = order,
            startIndex = startIndex,
            limit = limit,
        )
        JellyfinMusicCategory.ARTISTS -> jellyfinRepository.getMusicArtists(
            config = config,
            parentId = resolveMusicParentId(filter, category),
            searchTerm = search,
            sortBy = sort,
            sortOrder = order,
            startIndex = startIndex,
            limit = limit,
        )
        JellyfinMusicCategory.PLAYLISTS -> jellyfinRepository.getPlaylists(
            config = config,
            parentId = resolveMusicParentId(filter, category),
            searchTerm = search,
            sortBy = sort,
            sortOrder = order,
            startIndex = startIndex,
            limit = limit,
        )
        JellyfinMusicCategory.FAVORITES -> jellyfinRepository.getMusicTracks(
            config = config,
            parentId = resolveMusicParentId(filter, category),
            favoritesOnly = true,
            searchTerm = search,
            sortBy = sort,
            sortOrder = order,
            startIndex = startIndex,
            limit = limit,
        )
        JellyfinMusicCategory.FAVORITES_WITH_LYRICS -> jellyfinRepository.getLyricAudioItems(
                config = config,
                parentId = resolveMusicParentId(filter, category),
                favoritesOnly = true,
                searchTerm = search,
                sortBy = sort,
                sortOrder = order,
                startIndex = startIndex,
                limit = limit,
            )
        JellyfinMusicCategory.TRACKS -> jellyfinRepository.getMusicTracks(
                config = config,
                parentId = resolveMusicParentId(filter, category),
                searchTerm = search,
                sortBy = sort,
                sortOrder = order,
                startIndex = startIndex,
                limit = limit,
            )
    }

    private fun loadItems(reset: Boolean) {
        loadJob?.cancel()
        if (reset) {
            _isLoading.value = true
            _errorMessage.value = null
        }
        loadJob = viewModelScope.launch {
            val config = ensureConfig()
            if (!config.isReady) {
                _errorMessage.value = context.getString(com.beeregg2001.komorebi.R.string.jellyfin_connection_not_configured)
                _isLoading.value = false
                return@launch
            }
            val filter = currentFilter()
            val search = _activeSearchQuery.value.takeIf { it.isNotBlank() }
            val (rememberedSort, rememberedOrder) = sortPreferences.read(config, _mode.value, _selectedFilterId.value, _activeMusicCategory.value)
            _sortBy.value = rememberedSort
            _sortOrder.value = rememberedOrder

            if (filter is JellyfinLibraryFilter.Resume && search == null) {
                jellyfinRepository.getResumeItems(config, limit = PAGE_SIZE)
                    .onSuccess { list ->
                        if (list.isEmpty() && resumeAutoFallback) {
                            resumeAutoFallback = false
                            _selectedFilterId.value = JellyfinLibraryFilter.FILTER_ALL_ID
                            loadItems(reset = true)
                            return@launch
                        }
                        resumeAutoFallback = false
                        _items.value = list
                        _totalCount.value = list.size
                        _errorMessage.value = null
                    }
                    .onFailure { err ->
                        resumeAutoFallback = false
                        _errorMessage.value = err.message ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_current_item_fetch_failed)
                    }
            } else if (_sortBy.value == JellyfinVodSortBy.RANDOM &&
                (!filter.isMusicOrPlaylistsFilter() || _activeMusicCategory.value != null || search != null)) {
                try {
                    val collected = mutableListOf<JellyfinVodItem>()
                    var total: Int
                    do {
                        val page = if (filter.isMusicOrPlaylistsFilter()) {
                            loadMusicCategoryPage(config, filter, _activeMusicCategory.value ?: JellyfinMusicCategory.TRACKS, search, collected.size, 500)
                        } else {
                            jellyfinRepository.getVodItems(
                                config = config,
                                parentId = (filter as? JellyfinLibraryFilter.View)?.id,
                                itemTypes = itemTypesForFilter(filter),
                                searchTerm = search,
                                sortBy = "SortName",
                                sortOrder = "Ascending",
                                startIndex = collected.size,
                                limit = 500,
                            )
                        }.getOrThrow()
                        collected.addAll(page.items)
                        total = page.totalRecordCount
                    } while (page.items.isNotEmpty() && collected.size < total)
                    collected.shuffle()
                    _items.value = collected
                    _totalCount.value = collected.size
                    _errorMessage.value = null
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    _errorMessage.value = error.message ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_library_fetch_failed)
                }
            } else if (filter.isMusicOrPlaylistsFilter()) {
                val category = _activeMusicCategory.value
                if (category == null && search == null) {
                    loadMusicHub(config = config, filter = filter)
                } else {
                    loadMusicCategoryPage(
                        config = config,
                        filter = filter,
                        category = category ?: JellyfinMusicCategory.TRACKS,
                        search = search,
                        startIndex = 0,
                    ).onSuccess { page ->
                        _items.value = page.items
                        _totalCount.value = page.totalRecordCount
                        _errorMessage.value = null
                    }.onFailure { err ->
                        _errorMessage.value = err.message ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_music_library_fetch_failed)
                    }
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
                    _errorMessage.value = err.message ?: context.getString(com.beeregg2001.komorebi.R.string.jellyfin_library_fetch_failed)
                }
            }
            _isLoading.value = false
        }
    }

    companion object {
        private const val PAGE_SIZE = 60
        private const val HUB_ROW_LIMIT = 15
    }
}
