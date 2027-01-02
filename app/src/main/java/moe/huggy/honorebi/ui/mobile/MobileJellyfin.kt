package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.viewmodel.*
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.media.session.AudioRepeatMode
import com.beeregg2001.komorebi.media.session.JellyfinAudioOrigin
import moe.huggy.honorebi.ui.player.PlayerPresentationState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal typealias MusicQueuePages = kotlinx.coroutines.flow.Flow<List<JellyfinVodItem>>

@Composable
internal fun MobileJellyfin(
    playback: PlayerPresentationState,
    onQueuePages: (MusicQueuePages) -> Unit,
    searchEnabled: Boolean,
    vm: JellyfinLibraryViewModel = hiltViewModel(),
) {
    val modes by vm.availableModes.collectAsStateWithLifecycle()
    val mode by vm.mode.collectAsStateWithLifecycle()
    val filters by vm.modeFilters.collectAsStateWithLifecycle()
    val filter by vm.selectedFilterId.collectAsStateWithLifecycle()
    val category by vm.activeMusicCategory.collectAsStateWithLifecycle()
    val activeQuery by vm.activeSearchQuery.collectAsStateWithLifecycle()
    val data by vm.items.collectAsStateWithLifecycle()
    val total by vm.totalCount.collectAsStateWithLifecycle()
    val busy by vm.isLoading.collectAsStateWithLifecycle()
    val more by vm.isLoadingMore.collectAsStateWithLifecycle()
    val error by vm.errorMessage.collectAsStateWithLifecycle()
    val order by vm.sortOrder.collectAsStateWithLifecycle()
    val sort by vm.sortBy.collectAsStateWithLifecycle()
    val series by vm.selectedSeries.collectAsStateWithLifecycle()
    val seasons by vm.seasons.collectAsStateWithLifecycle()
    val season by vm.selectedSeasonId.collectAsStateWithLifecycle()
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val album by vm.selectedAlbum.collectAsStateWithLifecycle()
    val songs by vm.albumTracks.collectAsStateWithLifecycle()
    val artist by vm.selectedArtist.collectAsStateWithLifecycle()
    val artistAlbums by vm.artistAlbums.collectAsStateWithLifecycle()
    val artistTracks by vm.artistTracks.collectAsStateWithLifecycle()
    val playlist by vm.selectedPlaylist.collectAsStateWithLifecycle()
    val tracks by vm.playlistTracks.collectAsStateWithLifecycle()
    val recent by vm.hubRecentTracks.collectAsStateWithLifecycle()
    val albums by vm.hubAlbums.collectAsStateWithLifecycle()
    val artists by vm.hubArtists.collectAsStateWithLifecycle()
    val lists by vm.hubPlaylists.collectAsStateWithLifecycle()
    val config by vm.serverConfig.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val externalDisplayCast = moe.huggy.honorebi.ui.display.LocalExternalDisplayCast.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var selected by remember(config) { mutableStateOf<JellyfinVodItem?>(null) }
    val current = album ?: playlist ?: artist ?: series
    val music = mode == JellyfinLibraryMode.MUSIC
    val hub = music && category == null && current == null && activeQuery.isBlank()
    val displayed = when {
        album != null -> songs
        playlist != null -> tracks
        artist != null -> artistAlbums + artistTracks
        series != null -> episodes
        hub -> recent + albums + artists + lists
        else -> data
    }
    val loading = when {
        album != null -> vm.isAlbumLoading.collectAsStateWithLifecycle().value
        playlist != null -> vm.isPlaylistLoading.collectAsStateWithLifecycle().value
        artist != null -> vm.isArtistLoading.collectAsStateWithLifecycle().value
        series != null -> vm.isSeriesLoading.collectAsStateWithLifecycle().value
        else -> busy || more
    }
    val failure = when {
        album != null -> vm.albumErrorMessage.collectAsStateWithLifecycle().value
        playlist != null -> vm.playlistErrorMessage.collectAsStateWithLifecycle().value
        artist != null -> vm.artistErrorMessage.collectAsStateWithLifecycle().value
        series != null -> vm.seriesErrorMessage.collectAsStateWithLifecycle().value
        else -> error
    }
    fun back() {
        when {
            album != null -> vm.exitAlbumDetail()
            playlist != null -> vm.exitPlaylistDetail()
            artist != null -> vm.exitArtistDetail()
            series != null -> vm.exitSeriesDetail()
            activeQuery.isNotEmpty() -> vm.clearSearch()
            else -> vm.exitMusicCategory()
        }
    }
    val nested = current != null || activeQuery.isNotEmpty() || category != null
    BackHandler(searchEnabled && nested) { back() }
    LaunchedEffect(vm) { vm.ensureLibraryLoaded() }
    LaunchedEffect(vm) { vm.toastMessage.collect { message = it } }
    fun open(item: JellyfinVodItem, index: Int) {
        when {
            item.isSeries -> vm.openSeries(item)
            item.isSeason -> vm.selectSeason(item.id)
            item.isMusicAlbum -> vm.openAlbum(item, allowDirectSingleTrack = false)
            item.isMusicArtist -> vm.openArtist(item)
            item.isPlaylist -> vm.openPlaylist(item)
            item.isAudio -> {
                val start = displayed.take(index).count { it.isAudio }
                val origin = when {
                    playlist != null -> JellyfinAudioOrigin.LIBRARY_PLAYLIST
                    album != null -> JellyfinAudioOrigin.LIBRARY_ALBUM
                    artist != null -> JellyfinAudioOrigin.LIBRARY_ARTIST
                    else -> JellyfinAudioOrigin.LIBRARY_TRACKS
                }
                val pages = when {
                    current != null -> vm.remainingDetailTracks(current, displayed.count { it.isAudio })
                    !hub && music && data.size < total -> vm.remainingMusicPages()
                    else -> null
                }
                val audioQueue = displayed.filter { it.isAudio }
                if (externalDisplayCast != null) {
                    externalDisplayCast.onHandoff(
                        moe.huggy.honorebi.ui.display.ExternalPlaybackSnapshot(
                            target = com.beeregg2001.komorebi.media.session.PlaybackTarget.JellyfinAudio(
                                queue = audioQueue,
                                currentIndex = start.coerceIn(0, (audioQueue.size - 1).coerceAtLeast(0)),
                                origin = origin,
                                unshuffledQueue = audioQueue,
                            ),
                            positionMs = 0L,
                            title = item.name,
                        ),
                    )
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.mobile_cast_sent, externalDisplayCast.displayName),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    playback.enterJellyfinAudio(audioQueue, start, origin = origin)
                    if (pages != null) onQueuePages(pages)
                }
            }
            else -> {
                val active = playback.jellyfinPlayback
                val currentId = active?.episodes?.find { it.id == playback.returnState.lastPlayedJellyfinItemId }?.id
                    ?: active?.item?.id
                if (currentId == item.id) playback.exitMiniPlayer()
                else selected = item
            }
        }
    }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    if (searchEnabled) {
        RegisterMobileRefresh(enabled = !loading) {
            if (current != null) open(current, 0) else vm.refresh()
        }
        RegisterMobileSearch(
            active = searchOpen || activeQuery.isNotEmpty(),
            field = rememberMobileSearchInput(vm.searchQuery),
            onQueryChange = vm::updateSearchQuery,
            onSubmit = vm::executeSearch,
            onOpen = { searchOpen = true },
            onClose = {
                searchOpen = false
                vm.clearSearch()
            },
        )
    }
    fun resumeQueue() {
        scope.launch {
            try {
                val restored = vm.restoredAudioQueue()
                if (restored == null) {
                    message = context.getString(R.string.mobile_empty)
                } else {
                    val (saved, loaded) = restored
                    val byId = loaded.associateBy { it.id }
                    playback.enterJellyfinAudio(
                        tracks = saved.ids.map(byId::getValue), startIndex = saved.index,
                        initialPositionMs = saved.positionMs, repeatMode = AudioRepeatMode.valueOf(saved.repeatMode),
                        origin = JellyfinAudioOrigin.LIBRARY_RECENT, restoredShuffled = saved.shuffled,
                        restoredOriginal = saved.originalIds.map(byId::getValue),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                message = context.getString(R.string.components_queue_error, e.message)
            }
        }
    
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (nested) {
            IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.mobile_back)) }
            Text(current?.name ?: activeQuery.ifBlank { category?.let { stringResource(it.label) }.orEmpty() },
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else if (modes.size > 1) {
            Row(Modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(3.dp)) {
                modes.forEach { choice ->
                    val active = mode == choice
                    Text(
                        stringResource(if (choice == JellyfinLibraryMode.VIDEO) R.string.mobile_videos else R.string.mobile_music),
                        Modifier.clip(RoundedCornerShape(22.dp))
                            .background(if (active) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .clickable { vm.setMode(choice) }.padding(horizontal = 16.dp, vertical = 9.dp),
                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
        if (current == null) {
            val labels = filters.map {
                when (it) {
                    is JellyfinLibraryFilter.View -> it.label
                    JellyfinLibraryFilter.Resume -> stringResource(R.string.mobile_resume)
                    else -> stringResource(R.string.mobile_all)
                }
            }
            var choosing by remember { mutableStateOf(false) }
            Box(if (nested) Modifier else Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = { choosing = true }) {
                    if (!nested) Text(labels.getOrNull(filters.indexOfFirst { it.id == filter }).orEmpty(),
                        Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(if (nested) Icons.Outlined.FilterList else Icons.Outlined.ExpandMore, stringResource(R.string.mobile_library))
                }
                DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
                    filters.forEachIndexed { i, option ->
                        DropdownMenuItem(text = { Text(labels[i]) }, trailingIcon = {
                            if (option.id == filter) Icon(Icons.Outlined.Check, null)
                        }, onClick = { choosing = false; vm.selectFilter(option.id) })
                    }
                }
            }
            if (hub) IconButton(onClick = ::resumeQueue) {
                Icon(Icons.Outlined.Restore, stringResource(R.string.mobile_resume_queue))
            } else if (filters.none { it.id == filter && it is JellyfinLibraryFilter.Resume }) {
                var sorting by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { sorting = true }) { Icon(Icons.Outlined.Sort, stringResource(R.string.mobile_sort)) }
                    DropdownMenu(expanded = sorting, onDismissRequest = { sorting = false }) {
                        JellyfinVodSortBy.entries.forEach { by ->
                            DropdownMenuItem(text = { Text(stringResource(by.label)) }, trailingIcon = {
                                if (by == sort) Icon(Icons.Outlined.Check, null)
                            }, onClick = { sorting = false; vm.setSort(by, order) })
                        }
                        HorizontalDivider()
                        JellyfinVodSortOrder.entries.forEach { direction ->
                            DropdownMenuItem(text = { Text(stringResource(direction.label)) }, trailingIcon = {
                                if (order == direction) Icon(Icons.Outlined.Check, null)
                            }, onClick = { sorting = false; vm.setSort(sort, direction) })
                        }
                    }
                }
            }
        }
    }
    if (series != null && seasons.isNotEmpty()) {
        ChoiceStrip(seasons.map { it.name }, seasons.indexOfFirst { it.id == season }) { vm.selectSeason(seasons[it].id) }
    }
    message?.let { Text(it, Modifier.clickable { message = null }.padding(12.dp)) }
    if (failure != null) MobileError(failure) { if (current != null) open(current, 0) else vm.refresh() }
    if (loading && displayed.isEmpty() && failure == null) {
        val isResume = filter == JellyfinLibraryFilter.Resume.id
        val skeletonPosters = !music && series == null && !isResume
        val skeletonArtists = music && category == JellyfinMusicCategory.ARTISTS && current == null
        val skeletonGrid = (skeletonPosters || category == JellyfinMusicCategory.ALBUMS || skeletonArtists) && current == null
        MobileJellyfinSkeleton(
            grid = skeletonGrid,
            posters = skeletonPosters,
            music = music,
            hub = hub,
            artists = skeletonArtists,
        )
        return
    }
    if (!hub && !loading && displayed.isEmpty() && failure == null) Text(stringResource(R.string.mobile_empty), Modifier.padding(12.dp))
    val artwork: @Composable (JellyfinVodItem, Modifier) -> Unit = { item, modifier ->
        val request = remember(item.effectiveArtworkItemId, config) {
            ImageRequest.Builder(context).data(vm.getImageUrl(item.effectiveArtworkItemId))
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(config)).build()
        }
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(if (music) Icons.Outlined.MusicNote else Icons.Outlined.Movie, null, tint = MaterialTheme.colorScheme.outline)
            AsyncImage(request, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        }
    }
    val actions: @Composable (JellyfinVodItem) -> Unit = { item ->
        var menu by remember(item.id) { mutableStateOf(false) }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Outlined.MoreHoriz, stringResource(R.string.video_more))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(if (item.isFavorite) R.string.video_favorite_remove else R.string.video_favorite_add)) },
                    leadingIcon = { Icon(if (item.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, null) },
                    onClick = { menu = false; vm.toggleFavorite(item) })
                if (item.isAudio && playback.jellyfinAudioPlayback != null) DropdownMenuItem(
                    text = { Text(stringResource(R.string.mobile_add_queue)) },
                    leadingIcon = { Icon(Icons.Outlined.PlaylistAdd, null) },
                    onClick = { menu = false; playback.session.enqueueJellyfin(listOf(item), false) },
                )
            }
        }
    }
    key(current?.id, filter, category, activeQuery, mode, season) {
        if (hub) {
            JellyfinMusicHome(recent, albums, artists, lists, vm::openMusicCategory, ::open, artwork, actions)
        } else {
            val posters = !music && series == null && displayed.none { it.isEpisode }
            val tiled = posters || category == JellyfinMusicCategory.ALBUMS || category == JellyfinMusicCategory.ARTISTS
            val grid = tiled && current == null
            LazyVerticalGrid(
                columns = if (grid) GridCells.Adaptive(144.dp) else GridCells.Fixed(1),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(if (grid) 16.dp else 4.dp),
            ) {
                items(displayed.size) { index ->
                    val item = displayed[index]
                    if (grid) JellyfinTile(item, posters, { open(item, index) }, artwork, actions)
                    else Row(
                        Modifier.fillMaxWidth().clickable { open(item, index) }.padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box {
                            artwork(item, Modifier.size(if (music) 56.dp else 108.dp, if (music) 56.dp else 64.dp).clip(RoundedCornerShape(8.dp)))
                            if (!music) item.progressFraction?.let { fraction ->
                                Box(Modifier.align(Alignment.BottomStart).width(108.dp * fraction).height(3.dp).background(MaterialTheme.colorScheme.primary))
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val subtitle = item.seriesName ?: item.displayArtist.ifBlank { item.albumName.orEmpty() }
                            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        actions(item)
                    }
                }
                if (current == null && data.size < total) item(span = { GridItemSpan(maxLineSpan) }) {
                    TextButton(enabled = !loading, onClick = vm::loadMore) { Text(stringResource(R.string.mobile_more)) }
                }
            }
        }
    }
    selected?.let { item ->
        MobileDialog(item.name, { selected = null }) {
            Button(onClick = {
                selected = null
                val epList = if (item.isEpisode && series != null) episodes else emptyList()
                if (externalDisplayCast != null) {
                    externalDisplayCast.onHandoff(
                        moe.huggy.honorebi.ui.display.ExternalPlaybackSnapshot(
                            target = com.beeregg2001.komorebi.media.session.PlaybackTarget.Jellyfin(item, epList),
                            positionMs = item.playbackPositionMs,
                            title = item.name,
                        ),
                    )
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.mobile_cast_sent, externalDisplayCast.displayName),
                        android.widget.Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    val active = playback.jellyfinPlayback
                    val currentId = active?.episodes?.find { it.id == playback.returnState.lastPlayedJellyfinItemId }?.id
                        ?: active?.item?.id
                    if (currentId == item.id) playback.exitMiniPlayer()
                    else playback.enterJellyfin(item, epList)
                }
            }) { Text(stringResource(if (item.playbackPositionMs > 0) R.string.mobile_resume else R.string.video_play)) }
            if (item.playbackPositionMs > 0L) {
                OutlinedButton(onClick = {
                    selected = null
                    val epList = if (item.isEpisode) episodes else emptyList()
                    if (externalDisplayCast != null) {
                        externalDisplayCast.onHandoff(
                            moe.huggy.honorebi.ui.display.ExternalPlaybackSnapshot(
                                target = com.beeregg2001.komorebi.media.session.PlaybackTarget.Jellyfin(item, epList),
                                positionMs = 0L,
                                title = item.name,
                            ),
                        )
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.mobile_cast_sent, externalDisplayCast.displayName),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        playback.enterJellyfin(item, epList, initialPositionMs = 0L)
                    }
                }) { Text(stringResource(R.string.video_play_from_start)) }
            }
            if (item.overview.isNotBlank()) Text(item.overview)
        }
    }
}
