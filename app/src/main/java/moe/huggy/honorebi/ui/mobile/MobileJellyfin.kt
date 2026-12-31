package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
    BackHandler(nested) { back() }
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
                playback.enterJellyfinAudio(displayed.filter { it.isAudio }, start, origin = origin)
                if (pages != null) onQueuePages(pages)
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
    if (nested) TextButton(onClick = ::back) {
        Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.mobile_back))
        Spacer(Modifier.width(4.dp))
        Text(current?.name ?: stringResource(R.string.mobile_back), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (current == null) {
        if (modes.size > 1) ChoiceStrip(modes.map {
            stringResource(if (it == JellyfinLibraryMode.VIDEO) R.string.mobile_videos else R.string.mobile_music)
        }, modes.indexOf(mode)) { vm.setMode(modes[it]) }
        ChoiceStrip(filters.map {
            when (it) {
                is JellyfinLibraryFilter.View -> it.label
                JellyfinLibraryFilter.Resume -> stringResource(R.string.mobile_resume)
                else -> stringResource(R.string.mobile_all)
            }
        }, filters.indexOfFirst { it.id == filter }) { vm.selectFilter(filters[it].id) }
        if (music) {
            ChoiceStrip(JellyfinMusicCategory.entries.map { stringResource(it.label) }, category?.ordinal ?: -1) {
                vm.openMusicCategory(JellyfinMusicCategory.entries[it])
            }
            if (hub) TextButton(onClick = {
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
            }) { Text(stringResource(R.string.mobile_resume_queue)) }
        }
        if (!hub) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                ChoiceStrip(JellyfinVodSortBy.entries.map { stringResource(it.label) }, sort.ordinal) {
                    vm.setSort(JellyfinVodSortBy.entries[it], order)
                }
            }
            IconButton(onClick = { vm.setSort(sort, if (order == JellyfinVodSortOrder.ASC) JellyfinVodSortOrder.DESC else JellyfinVodSortOrder.ASC) }) {
                Icon(if (order == JellyfinVodSortOrder.ASC) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward, stringResource(order.label))
            }
        }
    } else if (series != null && seasons.isNotEmpty()) {
        ChoiceStrip(seasons.map { it.name }, seasons.indexOfFirst { it.id == season }) { vm.selectSeason(seasons[it].id) }
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    message?.let { Text(it, Modifier.clickable { message = null }.padding(12.dp)) }
    if (failure != null) MobileError(failure) { if (current != null) open(current, 0) else vm.refresh() }
    if (!loading && displayed.isEmpty() && failure == null) Text(stringResource(R.string.mobile_empty), Modifier.padding(12.dp))
    key(current?.id, filter, category, activeQuery) {
        LazyColumn {
            items(displayed.size) { index ->
                val item = displayed[index]
                ListItem(
                    headlineContent = { Text(item.name) },
                    supportingContent = { Text(item.seriesName ?: item.albumName ?: item.displayArtist) },
                    leadingContent = {
                        val image = remember(item.effectiveArtworkItemId, config) {
                            ImageRequest.Builder(context).data(vm.getImageUrl(item.effectiveArtworkItemId))
                                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(config)).build()
                        }
                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            AsyncImage(image, null, Modifier.size(56.dp, 72.dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
                        }
                    },
                    trailingContent = {
                        Row {
                            if (item.isAudio && playback.jellyfinAudioPlayback != null) IconButton(onClick = {
                                playback.session.enqueueJellyfin(listOf(item), false)
                            }) { Icon(Icons.Outlined.PlaylistAdd, stringResource(R.string.mobile_add_queue)) }
                            IconButton(onClick = { vm.toggleFavorite(item) }) {
                                Icon(if (item.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, stringResource(R.string.mobile_favorite))
                            }
                        }
                    },
                    modifier = Modifier.clickable { open(item, index) },
                )
            }
            if (current == null && !hub && data.size < total) item {
                TextButton(enabled = !loading, onClick = vm::loadMore) { Text(stringResource(R.string.mobile_more)) }
            }
        }
    }
    selected?.let { item ->
        MobileDialog(item.name, { selected = null }) {
            Button(onClick = {
                selected = null
                val active = playback.jellyfinPlayback
                val currentId = active?.episodes?.find { it.id == playback.returnState.lastPlayedJellyfinItemId }?.id
                    ?: active?.item?.id
                if (currentId == item.id) playback.exitMiniPlayer()
                else playback.enterJellyfin(item, if (item.isEpisode) episodes else emptyList())
            }) { Text(stringResource(if (item.playbackPositionMs > 0) R.string.mobile_resume else R.string.video_play)) }
            if (item.playbackPositionMs > 0L) {
                OutlinedButton(onClick = {
                    selected = null
                    playback.enterJellyfin(item, if (item.isEpisode) episodes else emptyList(), initialPositionMs = 0L)
                }) { Text(stringResource(R.string.video_play_from_start)) }
            }
            if (item.overview.isNotBlank()) Text(item.overview)
        }
    }
}
