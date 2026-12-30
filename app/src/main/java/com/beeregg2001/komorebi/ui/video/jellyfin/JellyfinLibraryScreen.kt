@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.jellyfin


import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryBackAction
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryEntry
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryMode
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryViewModel
import com.beeregg2001.komorebi.viewmodel.JellyfinMusicCategory
import com.beeregg2001.komorebi.viewmodel.resolveJellyfinLibraryBackAction
import com.beeregg2001.komorebi.viewmodel.shouldReturnToDeepLinkOrigin
import kotlinx.coroutines.launch

private const val TAG = "JellyfinLibraryScreen"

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

    val mode by viewModel.mode.collectAsStateWithLifecycle()
    val availableModes by viewModel.availableModes.collectAsStateWithLifecycle()
    val modeFilters by viewModel.modeFilters.collectAsStateWithLifecycle()
    val deepLinkEntry by viewModel.deepLinkEntry.collectAsStateWithLifecycle()
    val selectedFilterId by viewModel.selectedFilterId.collectAsStateWithLifecycle()
    val isMusicViewSelected by viewModel.isMusicViewSelected.collectAsStateWithLifecycle()
    val activeMusicCategory by viewModel.activeMusicCategory.collectAsStateWithLifecycle()
    val hubRecentTracks by viewModel.hubRecentTracks.collectAsStateWithLifecycle()
    val hubResumeTrack by viewModel.hubResumeTrack.collectAsStateWithLifecycle()
    val hubAlbums by viewModel.hubAlbums.collectAsStateWithLifecycle()
    val hubPlaylists by viewModel.hubPlaylists.collectAsStateWithLifecycle()
    val hubArtists by viewModel.hubArtists.collectAsStateWithLifecycle()
    val hubAlbumsTotal by viewModel.hubAlbumsTotal.collectAsStateWithLifecycle()
    val hubArtistsTotal by viewModel.hubArtistsTotal.collectAsStateWithLifecycle()
    val hubPlaylistsTotal by viewModel.hubPlaylistsTotal.collectAsStateWithLifecycle()
    val hubTracksTotal by viewModel.hubTracksTotal.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val totalCount by viewModel.totalCount.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.isLoadingMore.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val activeSearchQuery by viewModel.activeSearchQuery.collectAsStateWithLifecycle()
    val sortBy by viewModel.sortBy.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()
    val serverConfig by viewModel.serverConfig.collectAsStateWithLifecycle()

    val selectedSeries by viewModel.selectedSeries.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val selectedSeasonId by viewModel.selectedSeasonId.collectAsStateWithLifecycle()
    val episodes by viewModel.episodes.collectAsStateWithLifecycle()
    val isSeriesLoading by viewModel.isSeriesLoading.collectAsStateWithLifecycle()
    val seriesErrorMessage by viewModel.seriesErrorMessage.collectAsStateWithLifecycle()

    val selectedAlbum by viewModel.selectedAlbum.collectAsStateWithLifecycle()
    val albumTracks by viewModel.albumTracks.collectAsStateWithLifecycle()
    val isAlbumLoading by viewModel.isAlbumLoading.collectAsStateWithLifecycle()
    val albumErrorMessage by viewModel.albumErrorMessage.collectAsStateWithLifecycle()

    val selectedArtist by viewModel.selectedArtist.collectAsStateWithLifecycle()
    val artistAlbums by viewModel.artistAlbums.collectAsStateWithLifecycle()
    val artistTracks by viewModel.artistTracks.collectAsStateWithLifecycle()
    val isArtistLoading by viewModel.isArtistLoading.collectAsStateWithLifecycle()
    val artistErrorMessage by viewModel.artistErrorMessage.collectAsStateWithLifecycle()

    val selectedPlaylist by viewModel.selectedPlaylist.collectAsStateWithLifecycle()
    val playlistTracks by viewModel.playlistTracks.collectAsStateWithLifecycle()
    val isPlaylistLoading by viewModel.isPlaylistLoading.collectAsStateWithLifecycle()
    val playlistErrorMessage by viewModel.playlistErrorMessage.collectAsStateWithLifecycle()

    var isSearchBarVisible by remember { mutableStateOf(false) }
    var isSortMenuOpen by remember { mutableStateOf(false) }
    var contentHasFocus by remember { mutableStateOf(false) }
    var topBarHasFocus by remember { mutableStateOf(false) }
    var entryFocusPending by remember { mutableStateOf(false) }
    var focusedItem by remember { mutableStateOf<JellyfinVodItem?>(null) }
    var lastLaunchedFromMusicHero by remember { mutableStateOf(false) }
    var pendingBackFocusId by remember { mutableStateOf<String?>(null) }
    var pendingBackMusicCategory by remember { mutableStateOf<JellyfinMusicCategory?>(null) }
    val lastFocusedTrackByContainer = remember { mutableStateMapOf<String, String>() }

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
                    val albumId = selectedAlbum!!.id
                    val targetId = (if (isReturningFromPlayer) lastPlayedItemId else null)
                        ?: lastFocusedTrackByContainer[albumId]
                    val targetIdx = targetId?.let { id -> albumTracks.indexOfFirst { it.id == id } } ?: -1
                    if (targetIdx >= 0) {
                        albumTrackListState.scrollToItem(maxOf(0, targetIdx - 1))
                        withFrameNanos { }
                        albumTrackRequesters[targetId]?.safeRequestFocusWithRetry("JellyfinAlbumTrackReturn")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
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
                    val playlistId = selectedPlaylist!!.id
                    val targetId = (if (isReturningFromPlayer) lastPlayedItemId else null)
                        ?: lastFocusedTrackByContainer[playlistId]
                    val targetIdx = targetId?.let { id -> playlistTracks.indexOfFirst { it.id == id } } ?: -1
                    if (targetIdx >= 0) {
                        playlistTrackListState.scrollToItem(maxOf(0, targetIdx - 1))
                        withFrameNanos { }
                        playlistTrackRequesters[targetId]?.safeRequestFocusWithRetry("JellyfinPlaylistTrackReturn")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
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
                    val seriesId = selectedSeries!!.id
                    val returnTargetId = if (isReturningFromPlayer) lastPlayedItemId else null
                    val rememberedId = viewModel.getLastFocusedEpisodeId(seriesId, selectedSeasonId)
                    val targetEp = returnTargetId?.let { id -> episodes.firstOrNull { it.id == id } }
                        ?: rememberedId?.let { id -> episodes.firstOrNull { it.id == id } }
                        ?: episodes.firstOrNull { !it.played && (it.progressFraction ?: 0f) > 0f }
                        ?: episodes.firstOrNull { !it.played }
                        ?: episodes.firstOrNull()
                    if (targetEp != null) {
                        if (returnTargetId == targetEp.id) {
                            viewModel.recordFocusedSeriesEpisode(seriesId, selectedSeasonId, targetEp.id)
                        }
                        val headerItemCount = if (seasons.size > 1) 2 else 1
                        val idx = episodes.indexOf(targetEp).coerceAtLeast(0)
                        val scrollIndex = if (idx == 0) 0 else (headerItemCount + idx - 1).coerceAtLeast(0)
                        episodeListState.scrollToItem(scrollIndex)
                        withFrameNanos { }
                        (episodeRequesters[targetEp.id] ?: firstEpisodeRequester)
                            .safeRequestFocusWithRetry("JellyfinEpTarget")
                        if (isReturningFromPlayer) onReturnFocusConsumed()
                    } else {
                        episodeListState.scrollToItem(0)
                        withFrameNanos { }
                        (if (seasons.size > 1) firstSeasonRequester else backButtonRequester)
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
            episodes.isNotEmpty() -> {
                if (episodeListState.firstVisibleItemIndex == 0) {
                    seriesHeroPlayRequester
                } else {
                    val visibleKeys = episodeListState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }.toSet()
                    val rememberedId = viewModel.getLastFocusedEpisodeId(selectedSeries!!.id, selectedSeasonId)
                    val targetId = rememberedId?.takeIf { it in visibleKeys }
                        ?: episodes.firstOrNull { it.id in visibleKeys }?.id
                    targetId?.let { episodeRequesters[it] } ?: firstEpisodeRequester
                }
            }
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
                attachContentFirstItemToBack = selectedSeries == null || episodes.isEmpty(),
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
                        onTrackFocus = { track ->
                            focusedItem = track
                            (selectedAlbum ?: selectedPlaylist)?.id?.let { lastFocusedTrackByContainer[it] = track.id }
                        },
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
                        onTrackFocus = { track ->
                            focusedItem = track
                            (selectedAlbum ?: selectedPlaylist)?.id?.let { lastFocusedTrackByContainer[it] = track.id }
                        },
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
                        contentEntryRequester = contentFirstItemRequester,
                        rememberedEpisodeId = viewModel.getLastFocusedEpisodeId(selectedSeries!!.id, selectedSeasonId),
                        episodeRequesters = episodeRequesters,
                        episodeListState = episodeListState,
                        onSelectSeason = viewModel::selectSeason,
                        onEpisodeClick = { episode ->
                            viewModel.recordFocusedSeriesEpisode(selectedSeries!!.id, selectedSeasonId, episode.id)
                            onPlayItem(episode, episodes)
                        },
                        onEpisodeFocus = { episode ->
                            focusedItem = episode
                            viewModel.recordFocusedSeriesEpisode(selectedSeries!!.id, selectedSeasonId, episode.id)
                        },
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
