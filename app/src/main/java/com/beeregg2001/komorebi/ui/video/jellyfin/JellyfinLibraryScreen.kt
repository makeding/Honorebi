@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.jellyfin


import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.ui.components.MediaOverlayCard
import com.beeregg2001.komorebi.ui.components.tvConfirmOrMenuAction
import com.beeregg2001.komorebi.ui.home.components.JellyfinItemActionDialog
import com.beeregg2001.komorebi.ui.home.components.formatDurationBadge
import com.beeregg2001.komorebi.ui.home.TAB_RENDER_COALESCE_MS
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleGrid
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleListRow
import com.beeregg2001.komorebi.ui.theme.tnum
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryBackAction
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryEntry
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryFilter
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryMode
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryViewModel
import com.beeregg2001.komorebi.viewmodel.JellyfinMusicCategory
import com.beeregg2001.komorebi.viewmodel.JellyfinVodSortBy
import com.beeregg2001.komorebi.viewmodel.JellyfinVodSortOrder
import com.beeregg2001.komorebi.viewmodel.resolveJellyfinLibraryBackAction
import com.beeregg2001.komorebi.viewmodel.shouldReturnToDeepLinkOrigin
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

private const val TAG = "JellyfinLibraryScreen"

private val ScreenHorizontalPadding = 20.dp
private val ContentVisualInset = 8.dp
private val TopBarControlHeight = 38.dp
private val FocusedMetaBarHeight = 36.dp
private val OverlayCardMinWidth = 196.dp
private val PillLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.Both,
)

@Composable
fun JellyfinLibraryScreen(
    onPlayItem: (JellyfinVodItem, List<JellyfinVodItem>) -> Unit,
    onPlayAudioQueue: (tracks: List<JellyfinVodItem>, startIndex: Int, shuffle: Boolean, origin: String) -> Unit = { _, _, _, _ -> },
    viewModel: JellyfinLibraryViewModel = hiltViewModel(),
    isReturningFromPlayer: Boolean = false,
    lastPlayedItemId: String? = null,
    onReturnFocusConsumed: () -> Unit = {},
    leftNavFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    contentFirstItemRequester: FocusRequester,
    isCurrentSnapshot: Boolean = true,
    onExitToRail: () -> Unit,
    onExitDeepLink: (() -> Unit)? = null,
    onContentReady: () -> Unit = {},
) {
    val colors = KomorebiTheme.colors
    val scope = rememberCoroutineScope()
    val showToast = LocalShowToast.current

    val mode by viewModel.mode.collectAsState()
    val availableModes by viewModel.availableModes.collectAsState()
    val modeFilters by viewModel.modeFilters.collectAsState()
    val deepLinkEntry by viewModel.deepLinkEntry.collectAsState()
    val selectedFilterId by viewModel.selectedFilterId.collectAsState()
    val isMusicViewSelected by viewModel.isMusicViewSelected.collectAsState()
    val activeMusicCategory by viewModel.activeMusicCategory.collectAsState()
    val hubRecentTracks by viewModel.hubRecentTracks.collectAsState()
    val hubResumeTrack by viewModel.hubResumeTrack.collectAsState()
    val hubAlbums by viewModel.hubAlbums.collectAsState()
    val hubPlaylists by viewModel.hubPlaylists.collectAsState()
    val hubArtists by viewModel.hubArtists.collectAsState()
    val hubAlbumsTotal by viewModel.hubAlbumsTotal.collectAsState()
    val hubArtistsTotal by viewModel.hubArtistsTotal.collectAsState()
    val hubPlaylistsTotal by viewModel.hubPlaylistsTotal.collectAsState()
    val hubTracksTotal by viewModel.hubTracksTotal.collectAsState()
    val items by viewModel.items.collectAsState()
    val totalCount by viewModel.totalCount.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val isLoadingMore by viewModel.isLoadingMore.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val activeSearchQuery by viewModel.activeSearchQuery.collectAsState()
    val sortBy by viewModel.sortBy.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val serverConfig by viewModel.serverConfig.collectAsState()

    val selectedSeries by viewModel.selectedSeries.collectAsState()
    val seasons by viewModel.seasons.collectAsState()
    val selectedSeasonId by viewModel.selectedSeasonId.collectAsState()
    val episodes by viewModel.episodes.collectAsState()
    val isSeriesLoading by viewModel.isSeriesLoading.collectAsState()
    val seriesErrorMessage by viewModel.seriesErrorMessage.collectAsState()

    val selectedAlbum by viewModel.selectedAlbum.collectAsState()
    val albumTracks by viewModel.albumTracks.collectAsState()
    val isAlbumLoading by viewModel.isAlbumLoading.collectAsState()
    val albumErrorMessage by viewModel.albumErrorMessage.collectAsState()

    val selectedArtist by viewModel.selectedArtist.collectAsState()
    val artistAlbums by viewModel.artistAlbums.collectAsState()
    val artistTracks by viewModel.artistTracks.collectAsState()
    val isArtistLoading by viewModel.isArtistLoading.collectAsState()
    val artistErrorMessage by viewModel.artistErrorMessage.collectAsState()

    val selectedPlaylist by viewModel.selectedPlaylist.collectAsState()
    val playlistTracks by viewModel.playlistTracks.collectAsState()
    val isPlaylistLoading by viewModel.isPlaylistLoading.collectAsState()
    val playlistErrorMessage by viewModel.playlistErrorMessage.collectAsState()

    var isSearchBarVisible by remember { mutableStateOf(false) }
    var isSortMenuOpen by remember { mutableStateOf(false) }
    var contentHasFocus by remember { mutableStateOf(false) }
    var topBarHasFocus by remember { mutableStateOf(false) }
    var entryFocusPending by remember { mutableStateOf(false) }
    var focusedItem by remember { mutableStateOf<JellyfinVodItem?>(null) }
    var lastLaunchedFromMusicHero by remember { mutableStateOf(false) }
    var pendingBackFocusId by remember { mutableStateOf<String?>(null) }
    var pendingBackMusicCategory by remember { mutableStateOf<JellyfinMusicCategory?>(null) }

    val backButtonRequester = remember { FocusRequester() }
    val activeFilterRequester = remember { FocusRequester() }
    val searchOpenRequester = remember { FocusRequester() }
    val searchInputRequester = remember { FocusRequester() }
    val sortButtonRequester = remember { FocusRequester() }
    val retryRequester = remember { FocusRequester() }
    val firstGridItemRequester = remember { FocusRequester() }
    val firstMusicTrackRequester = remember { FocusRequester() }
    val firstEpisodeRequester = remember { FocusRequester() }
    val firstSeasonRequester = remember { FocusRequester() }
    val seriesHeroPlayRequester = remember { FocusRequester() }
    val albumPlayRequester = remember { FocusRequester() }
    val firstAlbumTrackRequester = remember { FocusRequester() }
    val artistPlayRequester = remember { FocusRequester() }
    val firstArtistAlbumRequester = remember { FocusRequester() }
    val firstArtistTrackRequester = remember { FocusRequester() }
    val playlistPlayRequester = remember { FocusRequester() }
    val firstPlaylistTrackRequester = remember { FocusRequester() }
    val musicHeroRequester = remember { FocusRequester() }
    val firstHubRecentRequester = remember { FocusRequester() }
    val firstHubAlbumRequester = remember { FocusRequester() }
    val firstHubPlaylistRequester = remember { FocusRequester() }
    val firstHubArtistRequester = remember { FocusRequester() }

    val musicCategoryTileRequesters = remember {
        JellyfinMusicCategory.entries.associateWith { FocusRequester() }
    }
    val hubRecentRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val hubAlbumRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val hubPlaylistRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val hubArtistRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val gridItemRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val musicTrackRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val episodeRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val albumTrackRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val artistAlbumRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val artistTrackRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val playlistTrackRequesters = remember { mutableStateMapOf<String, FocusRequester>() }

    val gridState = rememberLazyGridState()
    val hubListState = rememberLazyListState()
    val hubRecentRowState = rememberLazyListState()
    val hubAlbumsRowState = rememberLazyListState()
    val hubPlaylistsRowState = rememberLazyListState()
    val hubArtistsRowState = rememberLazyListState()
    val musicTrackListState = rememberLazyListState()
    val episodeListState = rememberLazyListState()
    val albumTrackListState = rememberLazyListState()
    val artistListState = rememberLazyListState()
    val playlistTrackListState = rememberLazyListState()

    LaunchedEffect(Unit) {
        viewModel.ensureLibraryLoaded()
    }

    LaunchedEffect(deepLinkEntry, isCurrentSnapshot) {
        if (isCurrentSnapshot && viewModel.consumePendingEntryFocus()) {
            entryFocusPending = true
        }
    }

    LaunchedEffect(selectedSeries?.id) {
        if (selectedSeries != null) {
            entryFocusPending = true
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.toastMessage.collect { message ->
            showToast(message)
        }
    }

    val activeDetailTitle = selectedAlbum?.name
        ?: selectedArtist?.name
        ?: selectedPlaylist?.name
        ?: selectedSeries?.name
    val isMusicHub = isMusicViewSelected &&
        activeMusicCategory == null &&
        activeDetailTitle == null &&
        activeSearchQuery.isBlank()
    val displayMusicCategory = if (isMusicViewSelected && activeDetailTitle == null) {
        activeMusicCategory ?: if (activeSearchQuery.isNotBlank()) JellyfinMusicCategory.TRACKS else null
    } else {
        null
    }
    val isTrackListMode = displayMusicCategory == JellyfinMusicCategory.TRACKS || displayMusicCategory == JellyfinMusicCategory.FAVORITES || displayMusicCategory == JellyfinMusicCategory.FAVORITES_WITH_LYRICS
    val hasHubContent = hubResumeTrack != null || hubRecentTracks.isNotEmpty() ||
        hubAlbums.isNotEmpty() ||
        hubPlaylists.isNotEmpty() ||
        hubArtists.isNotEmpty()

    var pendingArtistAlbumFocusId by remember { mutableStateOf<String?>(null) }

    // Restore focus on explicit entry, drill-down, return from player, or when focus is already inside
    LaunchedEffect(
        isCurrentSnapshot,
        entryFocusPending,
        isReturningFromPlayer,
        lastPlayedItemId,
        isLoading,
        items.size,
        selectedFilterId,
        activeMusicCategory,
        activeSearchQuery,
        hasHubContent,
        selectedSeries?.id,
        isSeriesLoading,
        episodes.size,
        selectedAlbum?.id,
        isAlbumLoading,
        albumTracks.size,
        selectedArtist?.id,
        isArtistLoading,
        artistAlbums.size,
        artistTracks.size,
        selectedPlaylist?.id,
        isPlaylistLoading,
        playlistTracks.size,
    ) {
        val canRequestFocus = isCurrentSnapshot && (
            isReturningFromPlayer ||
                pendingBackFocusId != null ||
                pendingBackMusicCategory != null ||
                pendingArtistAlbumFocusId != null ||
                entryFocusPending ||
                (contentHasFocus && !topBarHasFocus && !isSortMenuOpen)
            )
        if (!canRequestFocus) return@LaunchedEffect

        when {
            selectedAlbum != null -> {
                if (!isAlbumLoading) {
                    entryFocusPending = false
                    val targetId = if (isReturningFromPlayer) lastPlayedItemId else null
                    val targetIdx = targetId?.let { id -> albumTracks.indexOfFirst { it.id == id } } ?: -1
                    if (targetIdx >= 0) {
                        albumTrackListState.scrollToItem(maxOf(0, targetIdx - 1))
                        withFrameNanos { }
                        albumTrackRequesters[targetId]?.safeRequestFocusWithRetry("JellyfinAlbumTrackReturn")
                        onReturnFocusConsumed()
                    } else if (albumTracks.isNotEmpty()) {
                        withFrameNanos { }
                        albumPlayRequester.safeRequestFocusWithRetry("JellyfinAlbumPlay")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
                    } else {
                        withFrameNanos { }
                        backButtonRequester.safeRequestFocusWithRetry("JellyfinAlbumFallback")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
                    }
                }
            }
            selectedArtist != null -> {
                if (!isArtistLoading) {
                    entryFocusPending = false
                    val targetAlbumId = if (isReturningFromPlayer) pendingArtistAlbumFocusId else null
                    val targetId = if (isReturningFromPlayer) lastPlayedItemId else null
                    val targetTrackIdx = targetId?.let { id -> artistTracks.indexOfFirst { it.id == id } } ?: -1
                    if (targetAlbumId != null) {
                        pendingArtistAlbumFocusId = null
                        val albumIdx = artistAlbums.indexOfFirst { it.id == targetAlbumId }
                        if (albumIdx >= 0) {
                            artistListState.scrollToItem(0)
                            withFrameNanos { }
                            (artistAlbumRequesters[targetAlbumId] ?: artistPlayRequester)
                                .safeRequestFocusWithRetry("JellyfinArtistAlbumReturn")
                        } else {
                            withFrameNanos { }
                            artistPlayRequester.safeRequestFocusWithRetry("JellyfinArtistAlbumFallback")
                        }
                        onReturnFocusConsumed()
                    } else if (targetTrackIdx >= 0) {
                        val offset = if (artistAlbums.isNotEmpty()) 2 else 0
                        artistListState.scrollToItem(maxOf(0, targetTrackIdx + offset))
                        withFrameNanos { }
                        artistTrackRequesters[targetId]?.safeRequestFocusWithRetry("JellyfinArtistTrackReturn")
                        onReturnFocusConsumed()
                    } else if (artistTracks.isNotEmpty() || artistAlbums.isNotEmpty()) {
                        withFrameNanos { }
                        artistPlayRequester.safeRequestFocusWithRetry("JellyfinArtistPlay")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
                    } else {
                        withFrameNanos { }
                        backButtonRequester.safeRequestFocusWithRetry("JellyfinArtistFallback")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
                    }
                }
            }
            selectedPlaylist != null -> {
                if (!isPlaylistLoading) {
                    entryFocusPending = false
                    val targetId = if (isReturningFromPlayer) lastPlayedItemId else null
                    val targetIdx = targetId?.let { id -> playlistTracks.indexOfFirst { it.id == id } } ?: -1
                    if (targetIdx >= 0) {
                        playlistTrackListState.scrollToItem(maxOf(0, targetIdx - 1))
                        withFrameNanos { }
                        playlistTrackRequesters[targetId]?.safeRequestFocusWithRetry("JellyfinPlaylistTrackReturn")
                        onReturnFocusConsumed()
                    } else if (playlistTracks.isNotEmpty()) {
                        withFrameNanos { }
                        playlistPlayRequester.safeRequestFocusWithRetry("JellyfinPlaylistPlay")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
                    } else {
                        withFrameNanos { }
                        backButtonRequester.safeRequestFocusWithRetry("JellyfinPlaylistFallback")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
                    }
                }
            }
            selectedSeries != null -> {
                if (!isSeriesLoading) {
                    entryFocusPending = false
                    val returnTargetId = if (isReturningFromPlayer) lastPlayedItemId else null
                    val targetEp = returnTargetId?.let { id -> episodes.firstOrNull { it.id == id } }
                        ?: episodes.firstOrNull { !it.played && (it.progressFraction ?: 0f) > 0f }
                        ?: episodes.firstOrNull { !it.played }
                        ?: episodes.firstOrNull()
                    if (targetEp != null) {
                        val idx = episodes.indexOf(targetEp).coerceAtLeast(0)
                        episodeListState.scrollToItem(maxOf(0, idx - 1))
                        withFrameNanos { }
                        (episodeRequesters[targetEp.id] ?: firstEpisodeRequester)
                            .safeRequestFocusWithRetry("JellyfinEpTarget")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
                    } else {
                        withFrameNanos { }
                        (if (seasons.isNotEmpty()) firstSeasonRequester else backButtonRequester)
                            .safeRequestFocusWithRetry("JellyfinSeriesFallback")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
                    }
                }
            }
            isMusicHub -> {
                if (!isLoading || hasHubContent) {
                    val focusOnEntry = entryFocusPending || isReturningFromPlayer
                    entryFocusPending = false
                    val returnAlbumId = if (isReturningFromPlayer) pendingBackFocusId else null
                    if (returnAlbumId != null) {
                        pendingBackFocusId = null
                        val albumIdx = hubAlbums.indexOfFirst { it.id == returnAlbumId }
                        if (albumIdx >= 0) {
                            val recentOffset = if (hubRecentTracks.isNotEmpty()) 1 else 0
                            hubListState.scrollToItem(1 + recentOffset)
                            hubAlbumsRowState.scrollToItem(maxOf(0, albumIdx - 1))
                            withFrameNanos { }
                            (hubAlbumRequesters[returnAlbumId] ?: musicHeroRequester)
                                .safeRequestFocusWithRetry("JellyfinHubAlbumReturn")
                            onReturnFocusConsumed()
                            return@LaunchedEffect
                        }
                    }
                    if (isReturningFromPlayer && pendingBackFocusId == null && lastPlayedItemId != null) {
                        if (lastLaunchedFromMusicHero) {
                            lastLaunchedFromMusicHero = false
                            hubListState.scrollToItem(0)
                            withFrameNanos { }
                            musicHeroRequester.safeRequestFocusWithRetry("JellyfinHubHeroReturn")
                        } else {
                            val recentIdx = hubRecentTracks.indexOfFirst { it.id == lastPlayedItemId }
                            if (recentIdx >= 0) {
                                hubListState.scrollToItem(1)
                                hubRecentRowState.scrollToItem(maxOf(0, recentIdx - 1))
                                withFrameNanos { }
                                (hubRecentRequesters[lastPlayedItemId] ?: musicHeroRequester)
                                    .safeRequestFocusWithRetry("JellyfinHubRecentReturn")
                            } else {
                                withFrameNanos { }
                                musicHeroRequester.safeRequestFocusWithRetry("JellyfinHubHeroReturnFallback")
                            }
                        }
                        onReturnFocusConsumed()
                        return@LaunchedEffect
                    }
                    if (isReturningFromPlayer) {
                        onReturnFocusConsumed()
                    }
                    val backCat = pendingBackMusicCategory
                    if (backCat != null) {
                        pendingBackMusicCategory = null
                        hubListState.scrollToItem(0)
                        withFrameNanos { }
                        (musicCategoryTileRequesters[backCat] ?: musicHeroRequester)
                            .safeRequestFocusWithRetry("JellyfinExitCategory")
                        return@LaunchedEffect
                    }
                    val backId = pendingBackFocusId
                    if (backId != null) {
                        pendingBackFocusId = null
                        val albumIdx = hubAlbums.indexOfFirst { it.id == backId }
                        val playlistIdx = hubPlaylists.indexOfFirst { it.id == backId }
                        val artistIdx = hubArtists.indexOfFirst { it.id == backId }
                        val recentOffset = if (hubRecentTracks.isNotEmpty()) 1 else 0
                        val albumsOffset = if (hubAlbums.isNotEmpty()) 1 else 0
                        val playlistsOffset = if (hubPlaylists.isNotEmpty()) 1 else 0
                        when {
                            albumIdx >= 0 -> {
                                hubListState.scrollToItem(1 + recentOffset)
                                hubAlbumsRowState.scrollToItem(maxOf(0, albumIdx - 1))
                                withFrameNanos { }
                                (hubAlbumRequesters[backId] ?: musicHeroRequester)
                                    .safeRequestFocusWithRetry("JellyfinHubAlbumBack")
                            }
                            playlistIdx >= 0 -> {
                                hubListState.scrollToItem(1 + recentOffset + albumsOffset)
                                hubPlaylistsRowState.scrollToItem(maxOf(0, playlistIdx - 1))
                                withFrameNanos { }
                                (hubPlaylistRequesters[backId] ?: musicHeroRequester)
                                    .safeRequestFocusWithRetry("JellyfinHubPlaylistBack")
                            }
                            artistIdx >= 0 -> {
                                hubListState.scrollToItem(1 + recentOffset + albumsOffset + playlistsOffset)
                                hubArtistsRowState.scrollToItem(maxOf(0, artistIdx - 1))
                                withFrameNanos { }
                                (hubArtistRequesters[backId] ?: musicHeroRequester)
                                    .safeRequestFocusWithRetry("JellyfinHubArtistBack")
                            }
                            else -> {
                                withFrameNanos { }
                                musicHeroRequester.safeRequestFocusWithRetry("JellyfinHubBackFallback")
                            }
                        }
                        return@LaunchedEffect
                    }
                    if (focusOnEntry) {
                        withFrameNanos { }
                        musicHeroRequester.safeRequestFocusWithRetry("JellyfinMusicHubHero")
                    }
                } else if (errorMessage != null) {
                    withFrameNanos { }
                    retryRequester.safeRequestFocusWithRetry("JellyfinHubRetry")
                }
            }
            !isLoading -> {
                entryFocusPending = false
                val returnTargetId = pendingBackFocusId ?: lastPlayedItemId
                if (isReturningFromPlayer && returnTargetId != null) {
                    val idx = items.indexOfFirst { it.id == returnTargetId }
                    if (idx >= 0) {
                        pendingBackFocusId = null
                        if (isTrackListMode) {
                            musicTrackListState.scrollToItem(maxOf(0, idx - 1))
                            withFrameNanos { }
                            musicTrackRequesters[returnTargetId]?.safeRequestFocusWithRetry("JellyfinTrackReturn")
                        } else {
                            gridState.scrollToItem(maxOf(0, idx))
                            withFrameNanos { }
                            gridItemRequesters[returnTargetId]?.safeRequestFocusWithRetry("JellyfinGridReturn")
                        }
                        onReturnFocusConsumed()
                        return@LaunchedEffect
                    }
                    onReturnFocusConsumed()
                }
                val backId = pendingBackFocusId
                if (backId != null) {
                    pendingBackFocusId = null
                    val idx = items.indexOfFirst { it.id == backId }
                    if (idx >= 0) {
                        gridState.scrollToItem(idx)
                        withFrameNanos { }
                        (gridItemRequesters[backId] ?: firstGridItemRequester)
                            .safeRequestFocusWithRetry("JellyfinGridBack")
                        return@LaunchedEffect
                    }
                }
                if (items.isNotEmpty()) {
                    withFrameNanos { }
                    if (isTrackListMode) {
                        firstMusicTrackRequester.safeRequestFocusWithRetry("JellyfinTrackFirst")
                    } else {
                        firstGridItemRequester.safeRequestFocusWithRetry("JellyfinGridFirst")
                    }
                } else if (errorMessage != null) {
                    withFrameNanos { }
                    retryRequester.safeRequestFocusWithRetry("JellyfinRetry")
                } else {
                    withFrameNanos { }
                    val fallbackRequester = if (activeDetailTitle != null || displayMusicCategory != null) {
                        backButtonRequester
                    } else {
                        contentFirstItemRequester
                    }
                    fallbackRequester.safeRequestFocusWithRetry("JellyfinEmptyFallback")
                }
            }
        }
    }

    val handleBack: () -> Unit = handleBack@{
        when (
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = isSortMenuOpen,
                isSearchBarVisible = isSearchBarVisible,
                activeSearchQuery = activeSearchQuery,
                hasSelectedSeries = selectedSeries != null,
                hasSelectedAlbum = selectedAlbum != null,
                hasSelectedArtist = selectedArtist != null,
                hasSelectedPlaylist = selectedPlaylist != null,
                hasActiveMusicCategory = activeMusicCategory != null,
            )
        ) {
            JellyfinLibraryBackAction.CLOSE_SORT_MENU -> {
                isSortMenuOpen = false
                sortButtonRequester.safeRequestFocus(TAG)
            }
            JellyfinLibraryBackAction.HIDE_SEARCH_BAR -> {
                isSearchBarVisible = false
                searchOpenRequester.safeRequestFocus(TAG)
            }
            JellyfinLibraryBackAction.CLEAR_SEARCH -> {
                viewModel.clearSearch()
            }
            JellyfinLibraryBackAction.EXIT_ALBUM_DETAIL -> {
                if (
                    onExitDeepLink != null &&
                    shouldReturnToDeepLinkOrigin(
                        entry = deepLinkEntry,
                        selectedSeriesId = selectedSeries?.id,
                        selectedAlbumId = selectedAlbum?.id,
                        selectedArtistId = selectedArtist?.id,
                        selectedPlaylistId = selectedPlaylist?.id,
                    )
                ) {
                    viewModel.exitAlbumDetail()
                    viewModel.clearDeepLinkEntry()
                    onExitDeepLink()
                    return@handleBack
                }
                val albumId = selectedAlbum?.id
                val returningToArtist = selectedArtist != null
                if (!returningToArtist) {
                    pendingBackFocusId = albumId
                }
                viewModel.exitAlbumDetail()
                if (returningToArtist) {
                    scope.launch {
                        withFrameNanos { }
                        val target = albumId?.let { artistAlbumRequesters[it] } ?: artistPlayRequester
                        target.safeRequestFocusWithRetry("JellyfinExitAlbum")
                    }
                }
            }
            JellyfinLibraryBackAction.EXIT_ARTIST_DETAIL -> {
                if (
                    onExitDeepLink != null &&
                    shouldReturnToDeepLinkOrigin(
                        entry = deepLinkEntry,
                        selectedSeriesId = selectedSeries?.id,
                        selectedAlbumId = selectedAlbum?.id,
                        selectedArtistId = selectedArtist?.id,
                        selectedPlaylistId = selectedPlaylist?.id,
                    )
                ) {
                    viewModel.exitArtistDetail()
                    viewModel.clearDeepLinkEntry()
                    onExitDeepLink()
                    return@handleBack
                }
                pendingBackFocusId = selectedArtist?.id
                viewModel.exitArtistDetail()
            }
            JellyfinLibraryBackAction.EXIT_PLAYLIST_DETAIL -> {
                if (
                    onExitDeepLink != null &&
                    shouldReturnToDeepLinkOrigin(
                        entry = deepLinkEntry,
                        selectedSeriesId = selectedSeries?.id,
                        selectedAlbumId = selectedAlbum?.id,
                        selectedArtistId = selectedArtist?.id,
                        selectedPlaylistId = selectedPlaylist?.id,
                    )
                ) {
                    viewModel.exitPlaylistDetail()
                    viewModel.clearDeepLinkEntry()
                    onExitDeepLink()
                    return@handleBack
                }
                pendingBackFocusId = selectedPlaylist?.id
                viewModel.exitPlaylistDetail()
            }
            JellyfinLibraryBackAction.EXIT_MUSIC_CATEGORY -> {
                pendingBackMusicCategory = activeMusicCategory
                viewModel.exitMusicCategory()
            }
            JellyfinLibraryBackAction.EXIT_SERIES_DETAIL -> {
                if (
                    onExitDeepLink != null &&
                    shouldReturnToDeepLinkOrigin(
                        entry = deepLinkEntry,
                        selectedSeriesId = selectedSeries?.id,
                        selectedAlbumId = selectedAlbum?.id,
                        selectedArtistId = selectedArtist?.id,
                        selectedPlaylistId = selectedPlaylist?.id,
                    )
                ) {
                    viewModel.exitSeriesDetail()
                    viewModel.clearDeepLinkEntry()
                    onExitDeepLink()
                    return@handleBack
                }
                pendingBackFocusId = selectedSeries?.id
                viewModel.exitSeriesDetail()
            }
            JellyfinLibraryBackAction.EXIT_TO_LAUNCHER -> {
                if (deepLinkEntry is JellyfinLibraryEntry.Root && onExitDeepLink != null) {
                    viewModel.clearDeepLinkEntry()
                    onExitDeepLink()
                } else {
                    onExitToRail()
                }
            }
        }
    }

    val hasLocalBackAction = isSortMenuOpen ||
        isSearchBarVisible ||
        activeSearchQuery.isNotBlank() ||
        selectedSeries != null ||
        selectedAlbum != null ||
        selectedArtist != null ||
        selectedPlaylist != null ||
        activeMusicCategory != null
    BackHandler(enabled = isCurrentSnapshot && hasLocalBackAction) {
        handleBack()
    }

    LaunchedEffect(viewModel) {
        viewModel.directAlbumPlayback.collect { request ->
            if (selectedArtist != null) {
                pendingArtistAlbumFocusId = request.album.id
            } else {
                pendingBackFocusId = request.album.id
            }
            onPlayAudioQueue(request.tracks, 0, false, "LIBRARY_ALBUM")
        }
    }

    val contentFirstRequester = when {
        selectedAlbum != null -> albumPlayRequester
        selectedArtist != null -> artistPlayRequester
        selectedPlaylist != null -> playlistPlayRequester
        selectedSeries != null -> when {
            episodes.isNotEmpty() -> seriesHeroPlayRequester
            seasons.size > 1 -> firstSeasonRequester
            seriesErrorMessage != null -> retryRequester
            else -> FocusRequester.Default
        }
        isMusicHub -> musicHeroRequester
        isTrackListMode -> firstMusicTrackRequester
        else -> firstGridItemRequester
    }
    val musicCategoryTitle = if (displayMusicCategory != null) {
        stringResource(R.string.video_music_category_title, stringResource(displayMusicCategory.label))
    } else {
        null
    }
    val showShuffleAction = isTrackListMode && activeDetailTitle == null && items.isNotEmpty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { onContentReady() }
            .onFocusChanged { contentHasFocus = it.hasFocus }
            .onPreviewKeyEvent { event ->
                val isBackOrEscape = event.key == Key.Back ||
                    event.key == Key.Escape ||
                    event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BACK ||
                    event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE
                if (isBackOrEscape) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        handleBack()
                    }
                    true
                } else {
                    false
                }
            },
    ) {
        val isRootTopBar = !isSearchBarVisible && musicCategoryTitle == null && activeDetailTitle == null
        val topInset = 14.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topInset, start = ScreenHorizontalPadding, end = ScreenHorizontalPadding),
        ) {
            val showRootFilterRow = isRootTopBar && !(mode == JellyfinLibraryMode.MUSIC && modeFilters.size <= 1)
            val topFilterOrBackRequester = when {
                showRootFilterRow && modeFilters.any { it.id == selectedFilterId } -> activeFilterRequester
                isRootTopBar && availableModes.size >= 2 -> contentFirstItemRequester
                else -> backButtonRequester
            }

            JellyfinTopBar(
                detailTitle = activeDetailTitle,
                musicCategoryTitle = musicCategoryTitle,
                showShuffleAction = showShuffleAction,
                showSortButton = !isMusicHub,
                mode = mode,
                availableModes = availableModes,
                modeFilters = modeFilters,
                selectedFilterId = selectedFilterId,
                isSearchBarVisible = isSearchBarVisible,
                searchQuery = searchQuery,
                activeSearchQuery = activeSearchQuery,
                sortBy = sortBy,
                sortOrder = sortOrder,
                backButtonRequester = backButtonRequester,
                activeFilterRequester = activeFilterRequester,
                contentFirstItemRequester = contentFirstItemRequester,
                leftNavFocusRequester = leftNavFocusRequester,
                topBarFocusRequester = topBarFocusRequester,
                searchOpenRequester = searchOpenRequester,
                searchInputRequester = searchInputRequester,
                sortButtonRequester = sortButtonRequester,
                downTargetRequester = contentFirstRequester,
                onBack = handleBack,
                onShufflePlay = { onPlayAudioQueue(items, 0, true, "LIBRARY_TRACKS") },
                onSelectMode = { viewModel.setMode(it) },
                onSelectFilter = { viewModel.selectFilter(it) },
                onToggleSearch = {
                    isSearchBarVisible = !isSearchBarVisible
                    if (isSearchBarVisible) {
                        scope.launch {
                            withFrameNanos { }
                            searchInputRequester.safeRequestFocus(TAG)
                        }
                    }
                },
                onSearchQueryChange = viewModel::updateSearchQuery,
                onExecuteSearch = { q ->
                    viewModel.executeSearch(q)
                    isSearchBarVisible = false
                },
                onClearSearch = viewModel::clearSearch,
                onOpenSort = { isSortMenuOpen = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { topBarHasFocus = it.hasFocus }
                    .padding(
                        start = ContentVisualInset,
                        end = ContentVisualInset + if (isRootTopBar) 0.dp else 320.dp,
                    ),
            )

            val isOverlayCardView = !isMusicViewSelected && activeDetailTitle == null
            val showFocusedMetaBar = !isMusicViewSelected &&
                !isOverlayCardView &&
                selectedSeries == null &&
                selectedAlbum == null &&
                selectedArtist == null &&
                selectedPlaylist == null &&
                !isTrackListMode
            if (showFocusedMetaBar) {
                Spacer(modifier = Modifier.height(8.dp))

                // Fixed-height single-line focused item strip (always reserved on grids to prevent jitter)
                val headerItem = if (selectedSeries != null) {
                    focusedItem?.takeIf { it.isEpisode } ?: selectedSeries
                } else {
                    focusedItem
                }
                JellyfinFocusedMetadataBar(
                    item = headerItem,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ContentVisualInset),
                )
            }

            Spacer(modifier = Modifier.height(if (isMusicHub) 10.dp else 8.dp))

            when {
                selectedAlbum != null -> {
                    JellyfinAlbumDetailContent(
                        album = selectedAlbum!!,
                        tracks = albumTracks,
                        isLoading = isAlbumLoading,
                        errorMessage = albumErrorMessage,
                        serverConfig = serverConfig,
                        getImageUrl = viewModel::getImageUrl,
                        playButtonRequester = albumPlayRequester,
                        firstTrackRequester = firstAlbumTrackRequester,
                        trackRequesters = albumTrackRequesters,
                        trackListState = albumTrackListState,
                        onPlayQueue = { tracks, startIndex, shuffle ->
                            onPlayAudioQueue(tracks, startIndex, shuffle, "LIBRARY_ALBUM")
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onArtistClick = { name ->
                            viewModel.clearDeepLinkEntry()
                            viewModel.openArtistByName(name)
                        },
                        onTrackFocus = { focusedItem = it },
                        onRetry = { viewModel.refresh() },
                        modifier = Modifier.weight(1f),
                    )
                }
                selectedArtist != null -> {
                    JellyfinArtistDetailContent(
                        artist = selectedArtist!!,
                        albums = artistAlbums,
                        tracks = artistTracks,
                        isLoading = isArtistLoading,
                        errorMessage = artistErrorMessage,
                        serverConfig = serverConfig,
                        getImageUrl = viewModel::getImageUrl,
                        playButtonRequester = artistPlayRequester,
                        firstAlbumRequester = firstArtistAlbumRequester,
                        firstTrackRequester = firstArtistTrackRequester,
                        albumRequesters = artistAlbumRequesters,
                        trackRequesters = artistTrackRequesters,
                        listState = artistListState,
                        onAlbumClick = { album ->
                            viewModel.clearDeepLinkEntry()
                            viewModel.openAlbum(album)
                        },
                        onPlayQueue = { tracks, startIndex, shuffle ->
                            onPlayAudioQueue(tracks, startIndex, shuffle, "LIBRARY_ARTIST")
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onItemFocus = { focusedItem = it },
                        onRetry = { viewModel.refresh() },
                        modifier = Modifier.weight(1f),
                    )
                }
                selectedPlaylist != null -> {
                    JellyfinPlaylistDetailContent(
                        playlist = selectedPlaylist!!,
                        tracks = playlistTracks,
                        isLoading = isPlaylistLoading,
                        errorMessage = playlistErrorMessage,
                        serverConfig = serverConfig,
                        getImageUrl = viewModel::getImageUrl,
                        playButtonRequester = playlistPlayRequester,
                        firstTrackRequester = firstPlaylistTrackRequester,
                        trackRequesters = playlistTrackRequesters,
                        trackListState = playlistTrackListState,
                        onPlayQueue = { tracks, startIndex, shuffle ->
                            onPlayAudioQueue(tracks, startIndex, shuffle, "LIBRARY_PLAYLIST")
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onTrackFocus = { focusedItem = it },
                        onRetry = { viewModel.refresh() },
                        modifier = Modifier.weight(1f),
                    )
                }
                selectedSeries != null -> {
                    JellyfinSeriesDetailContent(
                        series = selectedSeries!!,
                        seasons = seasons,
                        selectedSeasonId = selectedSeasonId,
                        episodes = episodes,
                        isLoading = isSeriesLoading,
                        errorMessage = seriesErrorMessage,
                        serverConfig = serverConfig,
                        getImageUrl = viewModel::getImageUrl,
                        heroPlayRequester = seriesHeroPlayRequester,
                        backButtonRequester = backButtonRequester,
                        leftNavFocusRequester = leftNavFocusRequester,
                        retryRequester = retryRequester,
                        firstSeasonRequester = firstSeasonRequester,
                        firstEpisodeRequester = firstEpisodeRequester,
                        episodeRequesters = episodeRequesters,
                        episodeListState = episodeListState,
                        onSelectSeason = viewModel::selectSeason,
                        onEpisodeClick = { episode -> onPlayItem(episode, episodes) },
                        onEpisodeFocus = { focusedItem = it },
                        onRetry = { viewModel.refresh() },
                        modifier = Modifier.weight(1f),
                    )
                }
                else -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            isMusicHub -> {
                                when {
                                    isLoading && !hasHubContent -> {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator(color = colors.accent)
                                        }
                                    }
                                    errorMessage != null && !hasHubContent -> {
                                        JellyfinErrorState(
                                            message = errorMessage!!,
                                            retryRequester = retryRequester,
                                            onRetry = { viewModel.refresh() },
                                        )
                                    }
                                    else -> {
                                        JellyfinMusicHubContent(
                                            recentTracks = hubRecentTracks,
                                            resumeTrack = hubResumeTrack,
                                            albums = hubAlbums,
                                            playlists = hubPlaylists,
                                            artists = hubArtists,
                                            albumsTotal = hubAlbumsTotal,
                                            artistsTotal = hubArtistsTotal,
                                            playlistsTotal = hubPlaylistsTotal,
                                            tracksTotal = hubTracksTotal,
                                            serverConfig = serverConfig,
                                            getImageUrl = viewModel::getImageUrl,
                                            hubListState = hubListState,
                                            recentRowState = hubRecentRowState,
                                            albumsRowState = hubAlbumsRowState,
                                            playlistsRowState = hubPlaylistsRowState,
                                            artistsRowState = hubArtistsRowState,
                                            heroRequester = musicHeroRequester,
                                            topBarRequester = topFilterOrBackRequester,
                                            leftNavRequester = leftNavFocusRequester,
                                            categoryTileRequesters = musicCategoryTileRequesters,
                                            recentRequesters = hubRecentRequesters,
                                            albumRequesters = hubAlbumRequesters,
                                            playlistRequesters = hubPlaylistRequesters,
                                            artistRequesters = hubArtistRequesters,
                                            firstRecentRequester = firstHubRecentRequester,
                                            firstAlbumRequester = firstHubAlbumRequester,
                                            firstPlaylistRequester = firstHubPlaylistRequester,
                                            firstArtistRequester = firstHubArtistRequester,
                                            onPlayRecent = { startIndex, fromHero ->
                                                lastLaunchedFromMusicHero = fromHero
                                                val tracks = if (fromHero && hubResumeTrack != null) listOf(hubResumeTrack!!) else hubRecentTracks
                                                onPlayAudioQueue(tracks, startIndex, false, if (fromHero) "LIBRARY_RESUME" else "LIBRARY_RECENT")
                                            },
                                            onOpenCategory = { category ->
                                                entryFocusPending = true
                                                viewModel.openMusicCategory(category)
                                                scope.launch { musicTrackListState.scrollToItem(0); gridState.scrollToItem(0) }
                                            },
                                            onAlbumClick = { album ->
                                                viewModel.clearDeepLinkEntry()
                                                viewModel.openAlbum(album)
                                            },
                                            onPlaylistClick = { playlist ->
                                                viewModel.clearDeepLinkEntry()
                                                viewModel.openPlaylist(playlist)
                                            },
                                            onArtistClick = { artist ->
                                                viewModel.clearDeepLinkEntry()
                                                viewModel.openArtist(artist)
                                            },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            }
                            isLoading && items.isEmpty() -> {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = colors.accent)
                                }
                            }
                            errorMessage != null && items.isEmpty() -> {
                                JellyfinErrorState(
                                    message = errorMessage!!,
                                    retryRequester = retryRequester,
                                    onRetry = { viewModel.refresh() },
                                )
                            }
                            items.isEmpty() -> {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = if (isMusicViewSelected) Icons.Default.MusicNote else Icons.Default.VideoLibrary,
                                            contentDescription = null,
                                            tint = colors.textSecondary,
                                            modifier = Modifier.size(44.dp),
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        Text(
                                            text = if (activeSearchQuery.isNotBlank()) {
                                                stringResource(R.string.video_no_search_match, activeSearchQuery)
                                            } else {
                                                stringResource(R.string.video_no_items)
                                            },
                                            style = MaterialTheme.typography.titleMedium,
                                            color = colors.textSecondary,
                                        )
                                    }
                                }
                            }
                            isTrackListMode -> {
                                LazyColumn(
                                    state = musicTrackListState,
                                    contentPadding = PaddingValues(
                                        start = ContentVisualInset,
                                        top = 6.dp,
                                        end = ContentVisualInset,
                                        bottom = 24.dp,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { clip = false },
                                ) {
                                    itemsIndexed(
                                        items = items,
                                        key = { _, item -> item.id },
                                    ) { index, item ->
                                        val trackRequester = musicTrackRequesters.getOrPut(item.id) { FocusRequester() }
                                        LaunchedEffect(index, items.size, totalCount) {
                                            if (index >= items.size - 12 &&
                                                items.size < totalCount &&
                                                !isLoadingMore
                                            ) {
                                                viewModel.loadMore()
                                            }
                                        }
                                        JellyfinMusicTrackRow(
                                            track = item,
                                            trackNumberLabel = (index + 1).toString(),
                                            imageUrl = viewModel.getImageUrl(item.effectiveArtworkItemId, "Primary", 160, 160),
                                            serverConfig = serverConfig,
                                            rowRequester = trackRequester,
                                            secondaryRowRequester = if (index == 0) firstMusicTrackRequester else null,
                                            leftRequester = leftNavFocusRequester,
                                            upRequester = if (index == 0) topFilterOrBackRequester else null,
                                            onClick = {
                                                onPlayAudioQueue(items, index, false, "LIBRARY_TRACKS")
                                            },
                                            onToggleFavorite = { viewModel.toggleFavorite(item) },
                                            onFocus = { focusedItem = item },
                                        )
                                    }
                                }
                            }
                            isMusicViewSelected -> {
                                val minCardWidth = when {
                                    displayMusicCategory == JellyfinMusicCategory.ARTISTS -> 108.dp
                                    else -> 114.dp
                                }
                                val gridHeaderOffset = 0
                                val gridTopRowIndices by remember(gridState, gridHeaderOffset) {
                                    derivedStateOf<Set<Int>> {
                                        if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset > 4) {
                                            emptySet()
                                        } else {
                                            val visible = gridState.layoutInfo.visibleItemsInfo
                                            val minY = visible.filter { it.index >= gridHeaderOffset }.minOfOrNull { it.offset.y }
                                            if (minY == null) emptySet()
                                            else visible.filter { it.index >= gridHeaderOffset && it.offset.y == minY }
                                                .map { it.index - gridHeaderOffset }
                                                .toSet()
                                        }
                                    }
                                }
                                val gridLeftColIndices by remember(gridState, gridHeaderOffset) {
                                    derivedStateOf<Set<Int>> {
                                        val visible = gridState.layoutInfo.visibleItemsInfo.filter { it.index >= gridHeaderOffset }
                                        val minX = visible.minOfOrNull { it.offset.x }
                                        if (minX == null) emptySet()
                                        else visible.filter { it.offset.x == minX }
                                            .map { it.index - gridHeaderOffset }
                                            .toSet()
                                    }
                                }
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = minCardWidth),
                                    state = gridState,
                                    contentPadding = PaddingValues(
                                        start = ContentVisualInset,
                                        top = 8.dp,
                                        end = ContentVisualInset,
                                        bottom = 24.dp,
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { clip = false },
                                ) {
                                    itemsIndexed(
                                        items = items,
                                        key = { _, item -> item.id },
                                    ) { index, item ->
                                        val cardRequester = gridItemRequesters.getOrPut(item.id) { FocusRequester() }
                                        LaunchedEffect(index, items.size, totalCount) {
                                            if (index >= items.size - 12 && items.size < totalCount && !isLoadingMore) {
                                                viewModel.loadMore()
                                            }
                                        }
                                        val focusModifier = Modifier
                                            .focusRequester(cardRequester)
                                            .then(if (index == 0) Modifier.focusRequester(firstGridItemRequester) else Modifier)
                                            .then(
                                                if (index in gridTopRowIndices || index in gridLeftColIndices) {
                                                    Modifier.focusProperties {
                                                        if (index in gridTopRowIndices) up = topFilterOrBackRequester
                                                        if (index in gridLeftColIndices) left = leftNavFocusRequester
                                                    }
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .onFocusChanged {
                                                if (it.isFocused || it.hasFocus) focusedItem = item
                                            }

                                        when {
                                            displayMusicCategory == JellyfinMusicCategory.ARTISTS -> {
                                                JellyfinMusicArtistCard(
                                                    item = item,
                                                    imageUrl = viewModel.getImageUrl(item.effectiveArtworkItemId, "Primary", 480, 480),
                                                    serverConfig = serverConfig,
                                                    modifier = focusModifier,
                                                    onClick = {
                                                        viewModel.clearDeepLinkEntry()
                                                        viewModel.openArtist(item)
                                                    },
                                                )
                                            }
                                            displayMusicCategory == JellyfinMusicCategory.PLAYLISTS -> {
                                                JellyfinMusicSquareCard(
                                                    item = item,
                                                    imageUrl = viewModel.getImageUrl(item.effectiveArtworkItemId, "Primary", 480, 480),
                                                    serverConfig = serverConfig,
                                                    fallbackIcon = Icons.Default.QueueMusic,
                                                    modifier = focusModifier,
                                                    onClick = {
                                                        viewModel.clearDeepLinkEntry()
                                                        viewModel.openPlaylist(item)
                                                    },
                                                )
                                            }
                                            else -> {
                                                JellyfinMusicSquareCard(
                                                    item = item,
                                                    imageUrl = viewModel.getImageUrl(item.effectiveArtworkItemId, "Primary", 480, 480),
                                                    serverConfig = serverConfig,
                                                    modifier = focusModifier,
                                                    onClick = {
                                                        viewModel.clearDeepLinkEntry()
                                                        viewModel.openAlbum(item)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {
                                val videoGridTopRowIndices by remember(gridState) {
                                    derivedStateOf<Set<Int>> {
                                        if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset > 4) {
                                            emptySet()
                                        } else {
                                            val visible = gridState.layoutInfo.visibleItemsInfo
                                            val minY = visible.minOfOrNull { it.offset.y }
                                            if (minY == null) emptySet()
                                            else visible.filter { it.offset.y == minY }.map { it.index }.toSet()
                                        }
                                    }
                                }
                                val videoGridLeftColIndices by remember(gridState) {
                                    derivedStateOf<Set<Int>> {
                                        val visible = gridState.layoutInfo.visibleItemsInfo
                                        val minX = visible.minOfOrNull { it.offset.x }
                                        if (minX == null) emptySet()
                                        else visible.filter { it.offset.x == minX }.map { it.index }.toSet()
                                    }
                                }
                                val onVideoItemClick: (JellyfinVodItem) -> Unit = { item ->
                                    when {
                                        item.isSeries -> {
                                            viewModel.clearDeepLinkEntry()
                                            viewModel.openSeries(item)
                                        }
                                        item.isMusicAlbum -> {
                                            viewModel.clearDeepLinkEntry()
                                            viewModel.openAlbum(item)
                                        }
                                        item.isMusicArtist -> {
                                            viewModel.clearDeepLinkEntry()
                                            viewModel.openArtist(item)
                                        }
                                        item.isPlaylist -> {
                                            viewModel.clearDeepLinkEntry()
                                            viewModel.openPlaylist(item)
                                        }
                                        item.isAudio -> onPlayAudioQueue(listOf(item), 0, false, "LIBRARY_TRACKS")
                                        else -> onPlayItem(item, emptyList())
                                    }
                                }
                                var actionMenuItem by remember { mutableStateOf<JellyfinVodItem?>(null) }
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = OverlayCardMinWidth),
                                    state = gridState,
                                    contentPadding = PaddingValues(
                                        start = ContentVisualInset,
                                        top = 8.dp,
                                        end = ContentVisualInset,
                                        bottom = 24.dp,
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer { clip = false },
                                ) {
                                    itemsIndexed(
                                        items = items,
                                        key = { _, item -> item.id },
                                    ) { index, item ->
                                        val cardRequester = gridItemRequesters.getOrPut(item.id) { FocusRequester() }
                                        LaunchedEffect(index, items.size, totalCount) {
                                            if (index >= items.size - 12 && items.size < totalCount && !isLoadingMore) {
                                                viewModel.loadMore()
                                            }
                                        }
                                        val itemModifier = Modifier
                                            .focusRequester(cardRequester)
                                            .then(if (index == 0) Modifier.focusRequester(firstGridItemRequester) else Modifier)
                                            .then(
                                                if (index in videoGridTopRowIndices || index in videoGridLeftColIndices) {
                                                    Modifier.focusProperties {
                                                        if (index in videoGridTopRowIndices) up = topFilterOrBackRequester
                                                        if (index in videoGridLeftColIndices) left = leftNavFocusRequester
                                                    }
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .onFocusChanged {
                                                if (it.isFocused || it.hasFocus) focusedItem = item
                                            }
                                        val isSquareMusic = item.isAudio || item.isMusicAlbum || item.isMusicArtist || item.isPlaylist
                                        val imageUrl = if (item.hasBackdropImage && !isSquareMusic) {
                                            viewModel.getImageUrl(
                                                itemId = item.id,
                                                imageType = "Backdrop",
                                                maxWidth = 480,
                                                maxHeight = 300,
                                            )
                                        } else {
                                            viewModel.getImageUrl(
                                                itemId = item.effectiveArtworkItemId,
                                                imageType = "Primary",
                                                maxWidth = 480,
                                                maxHeight = if (isSquareMusic) 480 else 300,
                                            )
                                        }
                                        val fallbackUrl = if (item.hasBackdropImage && !isSquareMusic) {
                                            viewModel.getImageUrl(
                                                itemId = item.effectiveArtworkItemId,
                                                imageType = "Primary",
                                                maxWidth = 480,
                                                maxHeight = 300,
                                            )
                                        } else {
                                            ""
                                        }
                                        JellyfinOverlayCard(
                                            item = item,
                                            imageUrl = imageUrl,
                                            fallbackImageUrl = fallbackUrl,
                                            serverConfig = serverConfig,
                                            onClick = { onVideoItemClick(item) },
                                            onLongClick = { actionMenuItem = item },
                                            modifier = itemModifier,
                                        )
                                    }
                                }
                                actionMenuItem?.let { target ->
                                    JellyfinItemActionDialog(
                                        item = target,
                                        onPlay = {
                                            actionMenuItem = null
                                            if (target.isAudio) {
                                                onPlayAudioQueue(listOf(target), 0, false, "LIBRARY_TRACKS")
                                            } else {
                                                onPlayItem(target, emptyList())
                                            }
                                        },
                                        onOpenSeries = { seriesTarget ->
                                            actionMenuItem = null
                                            viewModel.clearDeepLinkEntry()
                                            viewModel.openSeries(seriesTarget)
                                        },
                                        onDismiss = {
                                            actionMenuItem = null
                                            gridItemRequesters[target.id]?.safeRequestFocus(TAG)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isSortMenuOpen) {
            JellyfinSortDialog(
                currentSortBy = sortBy,
                currentSortOrder = sortOrder,
                onSelectSort = { newSortBy, newSortOrder ->
                    viewModel.setSort(newSortBy, newSortOrder)
                    isSortMenuOpen = false
                    sortButtonRequester.safeRequestFocus(TAG)
                },
                onDismiss = {
                    isSortMenuOpen = false
                    sortButtonRequester.safeRequestFocus(TAG)
                },
            )
        }
    }
}

@Composable
private fun JellyfinTopBar(
    detailTitle: String?,
    musicCategoryTitle: String?,
    showShuffleAction: Boolean,
    showSortButton: Boolean,
    mode: JellyfinLibraryMode,
    availableModes: List<JellyfinLibraryMode>,
    modeFilters: List<JellyfinLibraryFilter>,
    selectedFilterId: String,
    isSearchBarVisible: Boolean,
    searchQuery: String,
    activeSearchQuery: String,
    sortBy: JellyfinVodSortBy,
    sortOrder: JellyfinVodSortOrder,
    backButtonRequester: FocusRequester,
    activeFilterRequester: FocusRequester,
    contentFirstItemRequester: FocusRequester,
    leftNavFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester,
    searchOpenRequester: FocusRequester,
    searchInputRequester: FocusRequester,
    sortButtonRequester: FocusRequester,
    downTargetRequester: FocusRequester,
    onBack: () -> Unit,
    onShufflePlay: () -> Unit,
    onSelectMode: (JellyfinLibraryMode) -> Unit,
    onSelectFilter: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onExecuteSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onOpenSort: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val keyboardController = LocalSoftwareKeyboardController.current
    val innerFieldRequester = remember { FocusRequester() }
    val showBackButton = detailTitle != null || musicCategoryTitle != null
    val showModeToggle = !showBackButton && !isSearchBarVisible && availableModes.size >= 2
    val showFilterChips = !showBackButton && !isSearchBarVisible && !(mode == JellyfinLibraryMode.MUSIC && modeFilters.size <= 1)
    var focusedFilterId by remember(mode, showFilterChips) { mutableStateOf<String?>(null) }
    LaunchedEffect(focusedFilterId, selectedFilterId) {
        val focused = focusedFilterId
        if (focused != null && focused != selectedFilterId) {
            delay(TAB_RENDER_COALESCE_MS)
            onSelectFilter(focused)
        }
    }
    val row1DownRequester = if (showFilterChips && modeFilters.any { it.id == selectedFilterId }) {
        activeFilterRequester
    } else {
        downTargetRequester
    }

    val iconButtonColors = IconButtonDefaults.colors(
        containerColor = colors.surface.copy(alpha = 0.6f),
        contentColor = colors.textPrimary,
        focusedContainerColor = colors.textPrimary,
        focusedContentColor = if (colors.isDark) Color.Black else Color.White,
    )
    val centeredLabelMedium = MaterialTheme.typography.labelMedium.copy(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = PillLineHeightStyle,
    )
    val centeredLabelLarge = MaterialTheme.typography.labelLarge.copy(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = PillLineHeightStyle,
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBackButton) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(TopBarControlHeight)
                        .focusRequester(backButtonRequester)
                        .focusRequester(contentFirstItemRequester)
                        .focusProperties {
                            left = leftNavFocusRequester
                            up = topBarFocusRequester
                            down = downTargetRequester
                        },
                    colors = iconButtonColors,
                ) {
                    Icon(
                        Icons.Default.ArrowBack,
                        contentDescription = stringResource(R.string.video_library_8fc7f899161b),
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(Modifier.width(12.dp))
            }

            if (detailTitle != null) {
                Text(
                    text = detailTitle,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else if (isSearchBarVisible) {
                Surface(
                    onClick = {
                        innerFieldRequester.safeRequestFocus(TAG)
                        keyboardController?.show()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(TopBarControlHeight)
                        .focusRequester(searchInputRequester)
                        .then(if (!showBackButton) Modifier.focusRequester(contentFirstItemRequester) else Modifier)
                        .focusProperties {
                            left = leftNavFocusRequester
                            up = topBarFocusRequester
                            down = downTargetRequester
                        },
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = colors.textPrimary.copy(alpha = 0.1f),
                        focusedContainerColor = colors.textPrimary.copy(alpha = 0.16f),
                    ),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, colors.borderSubtle)),
                        focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(innerFieldRequester),
                            textStyle = TextStyle(color = colors.textPrimary, fontSize = 15.sp),
                            cursorBrush = SolidColor(colors.textPrimary),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    onExecuteSearch(searchQuery)
                                    keyboardController?.hide()
                                },
                            ),
                            decorationBox = { inner ->
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.video_library_af34c49c0cb3),
                                        color = colors.textSecondary.copy(alpha = 0.65f),
                                        fontSize = 14.sp,
                                    )
                                }
                                inner()
                            },
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                IconButton(
                    onClick = { onExecuteSearch(searchQuery) },
                    modifier = Modifier
                        .size(TopBarControlHeight)
                        .focusProperties {
                            up = topBarFocusRequester
                            down = downTargetRequester
                        },
                    colors = iconButtonColors,
                ) {
                    Icon(Icons.Default.Search, contentDescription = stringResource(R.string.video_library_1b6b1a6f8931), modifier = Modifier.size(18.dp))
                }
                if (searchQuery.isNotEmpty() || activeSearchQuery.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            onClearSearch()
                            onToggleSearch()
                        },
                        modifier = Modifier
                            .size(TopBarControlHeight)
                            .focusProperties {
                                up = topBarFocusRequester
                                down = downTargetRequester
                            },
                        colors = iconButtonColors,
                    ) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.video_library_df8b14c87ba1), modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                if (musicCategoryTitle != null) {
                    Text(
                        text = musicCategoryTitle,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    if (showModeToggle) {
                        Row(
                            modifier = Modifier
                                .height(TopBarControlHeight)
                                .background(colors.surface.copy(alpha = 0.55f), RoundedCornerShape(19.dp))
                                .padding(3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            availableModes.forEachIndexed { idx, entryMode ->
                                val isActive = entryMode == mode
                                Surface(
                                    onClick = { onSelectMode(entryMode) },
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .then(if (isActive) Modifier.focusRequester(contentFirstItemRequester) else Modifier)
                                        .focusProperties {
                                            if (idx == 0) left = leftNavFocusRequester
                                            up = topBarFocusRequester
                                            down = row1DownRequester
                                        },
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(16.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = if (isActive) colors.accent.copy(alpha = 0.28f) else Color.Transparent,
                                        contentColor = if (isActive) colors.accent else colors.textSecondary,
                                        focusedContainerColor = colors.textPrimary,
                                        focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                                    ),
                                    border = ClickableSurfaceDefaults.border(
                                        border = Border.None,
                                        focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
                                    ),
                                    scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = entryMode.label,
                                            style = centeredLabelLarge.copy(
                                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                }

                if (showShuffleAction) {
                    Surface(
                        onClick = onShufflePlay,
                        modifier = Modifier
                            .height(TopBarControlHeight)
                            .focusProperties {
                                up = topBarFocusRequester
                                down = row1DownRequester
                            },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(19.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = colors.accentSoft,
                            contentColor = colors.accent,
                            focusedContainerColor = colors.textPrimary,
                            focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(BorderStroke(1.dp, colors.accent.copy(alpha = 0.45f))),
                            focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.video_library_619a6a6d7e32),
                                style = centeredLabelMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }

                if (activeSearchQuery.isNotBlank()) {
                    Surface(
                        onClick = onClearSearch,
                        modifier = Modifier
                            .height(TopBarControlHeight)
                            .focusProperties {
                                up = topBarFocusRequester
                                down = row1DownRequester
                            },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(19.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = colors.accent.copy(alpha = 0.2f),
                            contentColor = colors.accent,
                            focusedContainerColor = colors.textPrimary,
                            focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.video_search_query, activeSearchQuery),
                                style = centeredLabelMedium,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.video_library_d563888a939c), modifier = Modifier.size(14.dp))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }

                IconButton(
                    onClick = onToggleSearch,
                    modifier = Modifier
                        .size(TopBarControlHeight)
                        .focusRequester(searchOpenRequester)
                        .then(if (!showBackButton && !showModeToggle && !showFilterChips) Modifier.focusRequester(contentFirstItemRequester) else Modifier)
                        .focusProperties {
                            if (!showModeToggle && !showBackButton && !showShuffleAction && activeSearchQuery.isBlank()) {
                                left = leftNavFocusRequester
                            }
                            up = topBarFocusRequester
                            down = row1DownRequester
                            if (!showSortButton) right = topBarFocusRequester
                        },
                    colors = iconButtonColors,
                ) {
                    Icon(Icons.Default.Search, contentDescription = stringResource(R.string.video_library_1b6b1a6f8931), modifier = Modifier.size(18.dp))
                }

                if (showSortButton) {
                    Spacer(Modifier.width(8.dp))

                    Surface(
                        onClick = onOpenSort,
                        modifier = Modifier
                            .height(TopBarControlHeight)
                            .focusRequester(sortButtonRequester)
                            .focusProperties {
                                up = topBarFocusRequester
                                down = row1DownRequester
                                right = topBarFocusRequester
                            },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(19.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = colors.surface.copy(alpha = 0.6f),
                            contentColor = colors.textPrimary,
                            focusedContainerColor = colors.textPrimary,
                            focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(BorderStroke(1.dp, colors.borderSubtle)),
                            focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Sort, contentDescription = stringResource(R.string.video_library_c39159201743), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (sortBy == JellyfinVodSortBy.RANDOM) stringResource(sortBy.label) else "${stringResource(sortBy.label)} (${if (sortOrder == JellyfinVodSortOrder.ASC) "↑" else "↓"})",
                                style = centeredLabelMedium,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (!showBackButton && !isSearchBarVisible) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        if (showFilterChips) {
            Spacer(Modifier.height(6.dp))
            val filterRowState = rememberLazyListState()
            LazyRow(
                state = filterRowState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .graphicsLayer { clip = false },
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(modeFilters, key = { _, it -> it.id }) { idx, filter ->
                    val isSelected = filter.id == selectedFilterId
                    Surface(
                        onClick = { focusedFilterId = filter.id; onSelectFilter(filter.id) },
                        modifier = Modifier
                            .height(TopBarControlHeight)
                            .then(if (isSelected) Modifier.focusRequester(activeFilterRequester) else Modifier)
                            .then(if (!showModeToggle && isSelected) Modifier.focusRequester(contentFirstItemRequester) else Modifier)
                            .onFocusChanged { if (it.isFocused) focusedFilterId = filter.id }
                            .focusProperties {
                                if (idx == 0) left = leftNavFocusRequester
                                if (idx == modeFilters.lastIndex) right = FocusRequester.Cancel
                                up = if (showModeToggle) contentFirstItemRequester else searchOpenRequester
                                down = downTargetRequester
                            },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(19.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) colors.accent.copy(alpha = 0.25f) else colors.surface.copy(alpha = 0.55f),
                            contentColor = if (isSelected) colors.accent else colors.textPrimary,
                            focusedContainerColor = colors.textPrimary,
                            focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                BorderStroke(
                                    width = 1.dp,
                                    color = if (isSelected) colors.accent else colors.borderSubtle,
                                ),
                            ),
                            focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 15.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = when (filter) {
                                    JellyfinLibraryFilter.Resume -> stringResource(R.string.jellyfin_filter_resume)
                                    JellyfinLibraryFilter.All, JellyfinLibraryFilter.AllMusic -> stringResource(R.string.jellyfin_filter_all)
                                    is JellyfinLibraryFilter.View -> filter.label
                                },
                                style = centeredLabelLarge.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JellyfinFocusedMetadataBar(
    item: JellyfinVodItem?,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val localeConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val metaParts = remember(item, localeConfig) {
        if (item == null) {
            emptyList()
        } else {
            buildList {
                when {
                    item.isAudio -> {
                        item.displayArtist.takeIf { it.isNotBlank() }?.let { add(it) }
                        item.albumName?.takeIf { it.isNotBlank() }?.let { add(it) }
                        formatAudioSpecBadge(item, includeSampleRate = true)?.let { add(it) }
                        formatTrackDuration(item.durationMs).takeIf { it.isNotBlank() }?.let { add(it) }
                        if (item.isFavorite) add(context.getString(R.string.video_favorite_badge))
                    }
                    item.isMusicAlbum -> {
                        item.displayArtist.takeIf { it.isNotBlank() }?.let { add(it) }
                        item.productionYear?.let { add(it.toString()) }
                        item.childCount?.takeIf { it > 0 }?.let { add(context.getString(R.string.video_tracks_count, it)) }
                        if (item.isFavorite) add(context.getString(R.string.video_favorite_badge))
                    }
                    item.isMusicArtist -> {
                        add(context.getString(R.string.video_artist))
                        item.childCount?.takeIf { it > 0 }?.let { add(context.getString(R.string.video_albums_count_compact, it)) }
                        if (item.isFavorite) add(context.getString(R.string.video_favorite_badge))
                    }
                    item.isPlaylist -> {
                        add(context.getString(R.string.video_playlist))
                        item.childCount?.takeIf { it > 0 }?.let { add(context.getString(R.string.video_tracks_count, it)) }
                        if (item.isFavorite) add(context.getString(R.string.video_favorite_badge))
                    }
                    else -> {
                        item.seriesName?.takeIf { it.isNotBlank() && it != item.name }?.let { add(it) }
                        if (item.isEpisode && item.indexNumber != null) {
                            val seasonPrefix = item.parentIndexNumber?.let { "S${it} " } ?: ""
                            add(seasonPrefix + context.getString(R.string.video_episode_number, item.indexNumber))
                        }
                        item.productionYear?.let { add(it.toString()) }
                        val durationMin = (item.durationMs / 60_000L).toInt()
                        if (durationMin > 0) add(context.getString(R.string.video_minutes, durationMin))
                        if (item.isSeries && (item.unplayedItemCount ?: 0) > 0) {
                            add(context.getString(R.string.video_unwatched_count, item.unplayedItemCount))
                        }
                        if (item.playbackPositionMs > 5_000L) {
                            val posMin = (item.playbackPositionMs / 60_000L).toInt()
                            add(context.getString(R.string.video_resume_minutes, posMin))
                        } else if (item.played && !item.isSeries) {
                            add(context.getString(R.string.video_watched))
                        }
                    }
                }
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(FocusedMetaBarHeight)
            .background(colors.surface.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (item != null) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = PillLineHeightStyle,
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium.tnum.copy(
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = PillLineHeightStyle,
                    ),
                    color = colors.accent,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun JellyfinProgressBar(
    progress: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(Color.Black.copy(alpha = 0.55f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(accentColor),
        )
    }
}

@Composable
private fun JellyfinOverlayCard(
    item: JellyfinVodItem,
    imageUrl: String,
    fallbackImageUrl: String = "",
    serverConfig: JellyfinServerConfig,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    var activeImageUrl by remember(item.id, imageUrl) { mutableStateOf(imageUrl) }

    val imageRequest = remember(activeImageUrl, serverConfig) {
        if (activeImageUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(activeImageUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .crossfade(true)
                .build()
        }
    }

    val displayTitle = remember(item) {
        if (item.isEpisode && !item.seriesName.isNullOrBlank()) {
            item.seriesName
        } else {
            item.name
        }
    }
    val durationBadge = remember(item.durationMs) {
        if (item.durationMs > 0L) formatDurationBadge(item.durationMs / 1000.0) else ""
    }
    val localeConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val subtitleText = remember(item, durationBadge, localeConfig) {
        when {
            item.isEpisode -> listOfNotNull(
                item.indexNumber?.let { context.getString(R.string.video_episode_number, it) },
                item.name.takeIf { it.isNotBlank() && !item.seriesName.isNullOrBlank() },
            ).joinToString(" · ")
            item.isSeries -> item.productionYear?.toString().orEmpty()
            else -> listOfNotNull(
                item.productionYear?.toString(),
                durationBadge.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
        }
    }
    val progress = item.progressFraction?.takeIf { it > 0f }
    val topEndBadge = remember(item, localeConfig) {
        when {
            item.isSeries && (item.unplayedItemCount ?: 0) > 0 -> context.getString(R.string.video_unwatched_count, item.unplayedItemCount)
            item.isEpisode && item.indexNumber != null && !item.played -> context.getString(R.string.video_episode_number, item.indexNumber)
            item.played -> context.getString(R.string.video_watched)
            else -> null
        }
    }
    val bottomEndText = remember(item, durationBadge) {
        when {
            item.isEpisode && durationBadge.isNotBlank() -> durationBadge
            item.isSeries && (item.communityRating ?: 0f) > 0f -> "★ %.1f".format(item.communityRating)
            else -> null
        }
    }

    MediaOverlayCard(
        title = displayTitle,
        subtitle = subtitleText,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        accentBarVisible = false,
        topEndBadge = topEndBadge,
        topEndBadgeHighlighted = false,
        bottomProgress = if (item.played) null else progress,
        showGradient = imageRequest != null,
        bottomEndContent = if (bottomEndText != null) {
            {
                Text(
                    text = bottomEndText,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.labelSmall.tnum,
                    maxLines = 1,
                )
            }
        } else null,
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = {
                    if (activeImageUrl == imageUrl && fallbackImageUrl.isNotBlank() && fallbackImageUrl != imageUrl) {
                        activeImageUrl = fallbackImageUrl
                    }
                },
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
private fun JellyfinSeriesDetailContent(
    series: JellyfinVodItem,
    seasons: List<JellyfinVodItem>,
    selectedSeasonId: String?,
    episodes: List<JellyfinVodItem>,
    isLoading: Boolean,
    errorMessage: String?,
    serverConfig: JellyfinServerConfig,
    getImageUrl: (String, String, Int, Int) -> String,
    heroPlayRequester: FocusRequester,
    backButtonRequester: FocusRequester,
    leftNavFocusRequester: FocusRequester,
    retryRequester: FocusRequester,
    firstSeasonRequester: FocusRequester,
    firstEpisodeRequester: FocusRequester,
    episodeRequesters: MutableMap<String, FocusRequester>,
    episodeListState: androidx.compose.foundation.lazy.LazyListState,
    onSelectSeason: (String?) -> Unit,
    onEpisodeClick: (JellyfinVodItem) -> Unit,
    onEpisodeFocus: (JellyfinVodItem) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current

    val primaryActionEpisode = remember(episodes) {
        episodes.firstOrNull { !it.played && (it.progressFraction ?: 0f) > 0f }
            ?: episodes.firstOrNull { !it.played }
            ?: episodes.firstOrNull()
    }
    val localeConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val primaryActionLabel = remember(primaryActionEpisode, localeConfig) {
        val ep = primaryActionEpisode ?: return@remember context.getString(R.string.video_play)
        val prefix = ep.indexNumber?.let { context.getString(R.string.video_episode_number, it) } ?: ep.name
        when {
            !ep.played && (ep.progressFraction ?: 0f) > 0f -> context.getString(R.string.video_resume_episode, prefix)
            !ep.played -> context.getString(R.string.video_play_episode, prefix)
            else -> context.getString(R.string.video_play_from_start)
        }
    }

    val backdropUrl = remember(series.id, series.hasBackdropImage, serverConfig) {
        if (series.hasBackdropImage) getImageUrl(series.id, "Backdrop", 1280, 720) else ""
    }
    val posterUrl = remember(series.effectiveArtworkItemId, serverConfig) {
        getImageUrl(series.effectiveArtworkItemId, "Primary", 360, 540)
    }
    val backdropRequest = remember(backdropUrl, serverConfig) {
        if (backdropUrl.isBlank()) null else {
            ImageRequest.Builder(context)
                .data(backdropUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .crossfade(true)
                .build()
        }
    }
    val posterRequest = remember(posterUrl, serverConfig) {
        if (posterUrl.isBlank()) null else {
            ImageRequest.Builder(context)
                .data(posterUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .crossfade(true)
                .build()
        }
    }
    val watchedCount = remember(episodes) { episodes.count { it.played } }
    val seriesMetaLine = remember(series, episodes.size, watchedCount, localeConfig) {
        val durationMin = (series.durationMs / 60_000L).toInt()
        listOfNotNull(
            series.productionYear?.toString(),
            series.communityRating?.takeIf { it > 0f }?.let { "★ %.1f".format(it) },
            durationMin.takeIf { it > 0 }?.let { context.getString(R.string.video_minutes, it) },
            when {
                episodes.isNotEmpty() && watchedCount > 0 -> context.getString(R.string.video_watched_count, watchedCount, episodes.size)
                (series.unplayedItemCount ?: 0) > 0 -> context.getString(R.string.video_unwatched_count, series.unplayedItemCount)
                episodes.isNotEmpty() -> context.getString(R.string.video_all_episodes, episodes.size)
                else -> null
            },
        ).joinToString(" · ")
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Compact Series Hero Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ContentVisualInset)
                .height(172.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface.copy(alpha = 0.85f)),
        ) {
            if (backdropRequest != null) {
                AsyncImage(
                    model = backdropRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    alpha = 0.55f,
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                            0f to colors.surface.copy(alpha = 0.94f),
                            0.55f to colors.surface.copy(alpha = 0.78f),
                            1f to colors.surface.copy(alpha = 0.35f),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.7f to Color.Black.copy(alpha = 0.12f),
                            1f to Color.Black.copy(alpha = 0.45f),
                        ),
                    ),
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(94.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.background.copy(alpha = 0.6f)),
                ) {
                    if (posterRequest != null) {
                        AsyncImage(
                            model = posterRequest,
                            contentDescription = series.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.align(Alignment.Center).size(28.dp),
                        )
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (seriesMetaLine.isNotBlank()) {
                            Text(
                                text = seriesMetaLine,
                                style = MaterialTheme.typography.labelMedium.tnum.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                color = colors.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (series.overview.isNotBlank()) {
                            Text(
                                text = series.overview,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = colors.textPrimary.copy(alpha = 0.86f),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (primaryActionEpisode != null) {
                            Surface(
                                onClick = { onEpisodeClick(primaryActionEpisode) },
                                modifier = Modifier
                                    .height(36.dp)
                                    .focusRequester(heroPlayRequester)
                                    .focusProperties {
                                        up = backButtonRequester
                                        left = leftNavFocusRequester
                                        down = when {
                                            seasons.size > 1 -> firstSeasonRequester
                                            episodes.isNotEmpty() -> firstEpisodeRequester
                                            else -> FocusRequester.Default
                                        }
                                    },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = colors.accent,
                                    contentColor = if (colors.isDark) Color.Black else Color.White,
                                    focusedContainerColor = colors.textPrimary,
                                    focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                                ),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxHeight().padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = primaryActionLabel,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            lineHeightStyle = PillLineHeightStyle,
                                        ),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Season switcher (only show pills when multiple seasons exist; otherwise a subtle header row)
        if (seasons.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = ContentVisualInset, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .graphicsLayer { clip = false },
            ) {
                itemsIndexed(seasons, key = { _, it -> it.id }) { index, season ->
                    val isSelected = season.id == selectedSeasonId
                    val req = if (index == 0) firstSeasonRequester else remember(season.id) { FocusRequester() }
                    Surface(
                        onClick = { onSelectSeason(season.id) },
                        modifier = Modifier
                            .height(34.dp)
                            .focusRequester(req)
                            .focusProperties {
                                if (index == 0) left = leftNavFocusRequester
                                up = if (primaryActionEpisode != null) heroPlayRequester else backButtonRequester
                                down = if (episodes.isNotEmpty()) firstEpisodeRequester else FocusRequester.Default
                            },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(17.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) colors.accent.copy(alpha = 0.25f) else colors.surface.copy(alpha = 0.6f),
                            contentColor = if (isSelected) colors.accent else colors.textPrimary,
                            focusedContainerColor = colors.textPrimary,
                            focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(BorderStroke(1.dp, if (isSelected) colors.accent else colors.borderSubtle)),
                            focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = season.name,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    lineHeightStyle = PillLineHeightStyle,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        } else if (seasons.isNotEmpty() || episodes.isNotEmpty()) {
            val episodeLabel = stringResource(R.string.video_episodes)
            val countLabel = stringResource(R.string.video_episode_total, episodes.size)
            val sectionTitle = buildString {
                if (seasons.isNotEmpty()) append(seasons.first().name) else append(episodeLabel)
                if (episodes.isNotEmpty()) append(" · ").append(countLabel)
            }
            Text(
                text = sectionTitle,
                style = MaterialTheme.typography.labelMedium.tnum.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = ContentVisualInset + 2.dp, vertical = 2.dp),
            )
            Spacer(Modifier.height(4.dp))
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading && episodes.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                }
                errorMessage != null && episodes.isEmpty() -> {
                    JellyfinErrorState(
                        message = errorMessage,
                        retryRequester = retryRequester,
                        onRetry = onRetry,
                    )
                }
                episodes.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.video_library_dc49740d6d73),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = episodeListState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(
                            start = ContentVisualInset,
                            top = 4.dp,
                            end = ContentVisualInset,
                            bottom = 24.dp,
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { clip = false },
                    ) {
                        itemsIndexed(episodes, key = { _, it -> it.id }) { index, ep ->
                            val epRequester = episodeRequesters.getOrPut(ep.id) { FocusRequester() }
                            var isEpFocused by remember { mutableStateOf(false) }
                            val candidateThumbUrls = remember(
                                ep.id,
                                ep.hasPrimaryImage,
                                series.id,
                                series.hasBackdropImage,
                                series.effectiveArtworkItemId,
                                series.hasPrimaryImage,
                                serverConfig,
                            ) {
                                buildList {
                                    if (ep.hasPrimaryImage) {
                                        add(getImageUrl(ep.id, "Primary", 480, 270))
                                    }
                                    if (series.hasBackdropImage) {
                                        add(getImageUrl(series.id, "Backdrop", 480, 270))
                                    }
                                    if (series.hasPrimaryImage) {
                                        add(getImageUrl(series.effectiveArtworkItemId, "Primary", 480, 270))
                                    }
                                }.filter { it.isNotBlank() }.distinct()
                            }
                            var thumbAttemptIndex by remember(ep.id, candidateThumbUrls) { mutableStateOf(0) }
                            val activeThumbUrl = candidateThumbUrls.getOrNull(thumbAttemptIndex)
                            val imageRequest = remember(activeThumbUrl, serverConfig) {
                                activeThumbUrl?.let { url ->
                                    ImageRequest.Builder(context)
                                        .data(url)
                                        .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                                        .crossfade(true)
                                        .build()
                                }
                            }
                            Surface(
                                onClick = { onEpisodeClick(ep) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(92.dp)
                                    .focusRequester(epRequester)
                                    .then(if (index == 0) Modifier.focusRequester(firstEpisodeRequester) else Modifier)
                                    .focusProperties {
                                        left = leftNavFocusRequester
                                        if (index == 0) {
                                            up = when {
                                                seasons.size > 1 -> firstSeasonRequester
                                                primaryActionEpisode != null -> heroPlayRequester
                                                else -> backButtonRequester
                                            }
                                        }
                                    }
                                    .onFocusChanged {
                                        isEpFocused = it.isFocused || it.hasFocus
                                        if (it.isFocused) onEpisodeFocus(ep)
                                    },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = colors.surface.copy(alpha = 0.42f),
                                    contentColor = colors.textPrimary,
                                    focusedContainerColor = colors.surface,
                                    focusedContentColor = colors.textPrimary,
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.05f))),
                                    focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent)),
                                ),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(136.dp)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(colors.background),
                                    ) {
                                        if (imageRequest != null) {
                                            AsyncImage(
                                                model = imageRequest,
                                                contentDescription = ep.name,
                                                contentScale = ContentScale.Crop,
                                                alpha = if (ep.played && !isEpFocused) 0.6f else 1f,
                                                modifier = Modifier.fillMaxSize(),
                                                onError = {
                                                    if (thumbAttemptIndex < candidateThumbUrls.size) {
                                                        thumbAttemptIndex += 1
                                                    }
                                                },
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Movie,
                                                contentDescription = null,
                                                tint = colors.textSecondary,
                                                modifier = Modifier.align(Alignment.Center).size(24.dp),
                                            )
                                        }
                                        if (ep.played) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(4.dp)
                                                    .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.video_library_493f4da75144),
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 10.sp,
                                                        lineHeight = 12.sp,
                                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                                        lineHeightStyle = PillLineHeightStyle,
                                                    ),
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                        val progress = ep.progressFraction
                                        if (progress != null && progress > 0f && !ep.played) {
                                            JellyfinProgressBar(
                                                progress = progress,
                                                accentColor = colors.accent,
                                                modifier = Modifier.align(Alignment.BottomCenter),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        val epPrefix = ep.indexNumber?.let { stringResource(R.string.video_episode_number, it) + " " } ?: ""
                                        Text(
                                            text = "$epPrefix${ep.name}",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = if (ep.played && !isEpFocused) colors.textSecondary else colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (ep.overview.isNotBlank()) {
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = ep.overview,
                                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                                                color = colors.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    val durationMin = (ep.durationMs / 60_000L).toInt()
                                    if (durationMin > 0) {
                                        Text(
                                            text = stringResource(R.string.video_minutes, durationMin),
                                            style = MaterialTheme.typography.labelMedium.tnum,
                                            color = if (isEpFocused) colors.textPrimary else colors.textSecondary,
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    when {
                                        isEpFocused -> Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = stringResource(R.string.video_library_d25e1490afd4),
                                            tint = colors.accent,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        ep.played -> Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = stringResource(R.string.video_library_493f4da75144),
                                            tint = colors.textSecondary.copy(alpha = 0.7f),
                                            modifier = Modifier.size(18.dp),
                                        )
                                        else -> Spacer(Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JellyfinErrorState(
    message: String,
    retryRequester: FocusRequester,
    onRetry: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                modifier = Modifier.focusRequester(retryRequester),
                colors = ButtonDefaults.colors(
                    containerColor = colors.surface,
                    contentColor = colors.textPrimary,
                    focusedContainerColor = colors.textPrimary,
                    focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                ),
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.video_text_fb6cc190949d))
            }
        }
    }
}

@Composable
private fun JellyfinSortDialog(
    currentSortBy: JellyfinVodSortBy,
    currentSortOrder: JellyfinVodSortOrder,
    onSelectSort: (JellyfinVodSortBy, JellyfinVodSortOrder) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val firstOptionRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        firstOptionRequester.safeRequestFocus(TAG)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .zIndex(20f),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.width(380.dp),
            shape = RoundedCornerShape(14.dp),
            colors = SurfaceDefaults.colors(
                containerColor = colors.surface,
                contentColor = colors.textPrimary,
            ),
            border = Border(BorderStroke(1.dp, colors.borderSubtle)),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.video_library_c39159201743),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(14.dp))
                JellyfinVodSortBy.entries.forEachIndexed { idx, option ->
                    val isSelected = option == currentSortBy
                    val nextOrder = if (isSelected && option != JellyfinVodSortBy.RANDOM) {
                        if (currentSortOrder == JellyfinVodSortOrder.ASC) JellyfinVodSortOrder.DESC else JellyfinVodSortOrder.ASC
                    } else {
                        JellyfinVodSortOrder.ASC
                    }
                    Surface(
                        onClick = { onSelectSort(option, nextOrder) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .then(if (idx == 0) Modifier.focusRequester(firstOptionRequester) else Modifier),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) colors.accent.copy(alpha = 0.2f) else Color.Transparent,
                            contentColor = colors.textPrimary,
                            focusedContainerColor = colors.textPrimary,
                            focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(option.label),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                if (option != JellyfinVodSortBy.RANDOM) {
                                    Text(
                                        text = stringResource(currentSortOrder.label),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End),
                    colors = ButtonDefaults.colors(
                        containerColor = colors.surface,
                        contentColor = colors.textPrimary,
                        focusedContainerColor = colors.textPrimary,
                        focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                    ),
                ) {
                    Text(stringResource(R.string.video_text_f6c244f98893))
                }
            }
        }
    }
}
