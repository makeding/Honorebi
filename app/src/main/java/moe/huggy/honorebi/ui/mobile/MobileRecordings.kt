package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.viewmodel.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.paging.LoadState
import androidx.paging.filter
import androidx.paging.compose.collectAsLazyPagingItems
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.common.userFacingFailure
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.ui.video.components.label
import moe.huggy.honorebi.data.BackendCapabilities
import kotlinx.coroutines.flow.map
import java.time.OffsetDateTime
import java.time.ZoneId

@Composable
internal fun MobileRecordings(
    caps: BackendCapabilities, settings: SettingsViewModel, play: (RecordedProgram) -> Unit,
    vm: RecordViewModel = hiltViewModel(),
) {
    val selected by vm.selectedCategory.collectAsStateWithLifecycle()
    val query by vm.searchQuery.collectAsStateWithLifecycle()
    val search by vm.activeSearchQuery.collectAsStateWithLifecycle()
    val title by vm.activeSeriesTitle.collectAsStateWithLifecycle()
    val list by vm.isListView.collectAsStateWithLifecycle()
    val order by vm.sortOrder.collectAsStateWithLifecycle()
    val channels by vm.groupedChannels.collectAsStateWithLifecycle()
    val genres by vm.availableGenres.collectAsStateWithLifecycle()
    val genre by vm.selectedGenre.collectAsStateWithLifecycle()
    val channelId by vm.selectedChannelId.collectAsStateWithLifecycle()
    var weekday by rememberSaveable { mutableIntStateOf(0) }
    var category by rememberSaveable { mutableStateOf(selected) }
    var onAir by rememberSaveable { mutableStateOf(false) }
    var detail by remember { mutableStateOf<RecordedProgram?>(null) }
    val categories = RecordCategory.entries.filter { caps.extras || it !in listOf(RecordCategory.MYLIST, RecordCategory.CAPTURES) }
    val heading = categories.map { stringResource(it.label) } + if (caps.extras) listOf(stringResource(R.string.home_tab_on_air)) else emptyList()
    fun select(c: RecordCategory) {
        if (search.isNotEmpty()) vm.clearSearch()
        onAir = false
        category = c
        vm.updateCategory(if (c == RecordCategory.UNWATCHED || c == RecordCategory.TIME) RecordCategory.ALL else c)
    }
    fun clearSearch() {
        vm.clearSearch()
        category = vm.selectedCategory.value
    }
    BackHandler(search.isNotBlank() || onAir || category != RecordCategory.ALL) {
        if (search.isNotBlank()) clearSearch() else select(RecordCategory.ALL)
    }
    LaunchedEffect(vm) { vm.triggerSmartSync() }
    val recovery by vm.recoveryVersion.collectAsStateWithLifecycle()
    LaunchedEffect(recovery) { if (recovery > 0) vm.refreshIndexesAfterRecovery() }
    Column(Modifier.fillMaxSize()) {
        ChoiceStrip(heading, if (onAir) categories.size else categories.indexOf(category)) {
            if (it == categories.size) onAir = true else select(categories[it])
        }
        if (onAir) {
            MobileOnAir { detail = it }
            return@Column
        }
        if (category == RecordCategory.CAPTURES) {
            MobileCaptures(vm)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (title != null) TextButton(onClick = ::clearSearch) { Text(title.orEmpty()) }
                else MobileSearch(query, vm::updateSearchQuery, {
                    if (it.isBlank()) clearSearch() else { category = RecordCategory.ALL; vm.searchRecordings(it) }
                }, ::clearSearch)
            }
            IconButton(onClick = { vm.setSort(RecordSortType.DATE, if (order == RecordSortOrder.ASC) RecordSortOrder.DESC else RecordSortOrder.ASC) }) {
                Icon(if (order == RecordSortOrder.ASC) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward,
                    stringResource(if (order == RecordSortOrder.ASC) R.string.jellyfin_sort_ascending else R.string.jellyfin_sort_descending))
            }
            IconButton(onClick = { vm.updateListView(!list) }) {
                Icon(if (list) Icons.Outlined.GridView else Icons.Outlined.List,
                    stringResource(if (list) R.string.mobile_grid else R.string.mobile_list))
            }
        }
        when (category) {
            RecordCategory.SERIES -> {
                val series by vm.groupedSeries.collectAsStateWithLifecycle()
                val busy by vm.isSeriesLoading.collectAsStateWithLifecycle()
                val failure by vm.seriesError.collectAsStateWithLifecycle()
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                failure?.let { MobileError(it, vm::retrySeries) }
                LazyColumn {
                    items(series.values.flatten().distinctBy { it.seriesId ?: it.displayTitle }) { item ->
                        ListItem(
                            modifier = Modifier.clickable {
                                category = RecordCategory.ALL
                                val id = item.seriesId
                                if (id != null) vm.openSeriesRecordings(id, item.displayTitle) else vm.searchRecordings(item.searchKeyword)
                            },
                            headlineContent = { Text(item.displayTitle) },
                            supportingContent = { Text(item.description, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                            trailingContent = { Text(item.programCount.toString()) },
                        )
                    }
                }
                return@Column
            }
            RecordCategory.GENRE -> {
                ChoiceStrip(genres, genres.indexOf(genre)) { vm.updateGenre(genres[it]) }
                if (genre == null) return@Column
            }
            RecordCategory.CHANNEL -> {
                val stations = channels.values.flatten()
                ChoiceStrip(stations.map { it.first }, stations.indexOfFirst { it.second == channelId }) { vm.updateChannel(stations[it].second) }
                if (channelId == null) return@Column
            }
            RecordCategory.TIME -> ChoiceStrip(stringArrayResource(R.array.epg_weekdays_short).toList(), weekday) { weekday = it }
            RecordCategory.MYLIST -> {
                val mylist by vm.mylistPrograms.collectAsStateWithLifecycle()
                val failure by vm.mylistError.collectAsStateWithLifecycle()
                val busy by vm.isMylistLoading.collectAsStateWithLifecycle()
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                failure?.let { MobileError(it.message, vm::loadMylistPrograms) }
                LazyColumn { items(mylist) { show -> ListItem(headlineContent = { Text(show.title) }, modifier = Modifier.clickable { detail = show }) } }
                return@Column
            }
            else -> Unit
        }
        val history = if (category == RecordCategory.UNWATCHED) {
            val home: HomeViewModel = hiltViewModel()
            home.watchHistory.collectAsStateWithLifecycle().value.mapNotNull { it.program.id.toIntOrNull() }.toSet()
        } else emptySet()
        val paging = remember(category, weekday, history) {
            val chosen = category
            val day = weekday
            vm.pagedRecordings.map { data ->
                when (chosen) {
                    RecordCategory.UNWATCHED -> data.filter { it.id !in history && it.playbackPosition <= 0.0 }
                    RecordCategory.TIME -> data.filter { OffsetDateTime.parse(it.startTime).atZoneSameInstant(ZoneId.systemDefault()).dayOfWeek.value % 7 == day }
                    else -> data
                }
            }
        }
        val programs = paging.collectAsLazyPagingItems()
        val ip by settings.konomiIp.collectAsStateWithLifecycle()
        val port by settings.konomiPort.collectAsStateWithLifecycle()
        val refresh = programs.loadState.refresh
        if (refresh is LoadState.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (refresh is LoadState.Error) MobileError(userFacingFailure(refresh.error, "RECORDINGS").message, programs::retry)
        if (refresh is LoadState.NotLoading && programs.itemCount == 0) Text(stringResource(R.string.mobile_empty), Modifier.padding(16.dp))
        key(category, search, channelId, genre, weekday, order) {
            LazyVerticalGrid(
                columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(170.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (list) 4.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(programs.itemCount) { index ->
                    val program = programs[index] ?: return@items
                    val url = program.directThumbnailUrl ?: program.apiThumbnailUrl ?: UrlBuilder.getThumbnailUrl(caps.backend, ip, port, program.id.toString())
                    val image = program.recordedThumbnailModel(url)
                    val progress = if (program.playbackPosition > 0.0 && program.recordedVideo.duration > 0.0) {
                        (program.playbackPosition / program.recordedVideo.duration).toFloat().coerceIn(0f, 1f)
                    } else 0f
                    val meta = listOfNotNull(
                        program.channel?.name?.takeIf { it.isNotBlank() },
                        mobileTime(program.startTime).takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (list) ListItem(
                        headlineContent = { Text(program.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { if (meta.isNotEmpty()) Text(meta, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = {
                            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                Box(Modifier.size(104.dp, 58.dp)) {
                                    AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    if (progress > 0f) {
                                        LinearProgressIndicator(
                                            progress = { progress },
                                            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp),
                                        )
                                    }
                                }
                            }
                        },
                        modifier = Modifier.clickable { detail = program },
                    ) else Column(Modifier.clickable { detail = program }) {
                        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                                AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                if (progress > 0f) {
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            program.title,
                            modifier = Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (meta.isNotEmpty()) {
                            Text(
                                meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    when (val append = programs.loadState.append) {
                        is LoadState.Error -> MobileError(userFacingFailure(append.error, "RECORDINGS").message, programs::retry)
                        is LoadState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        else -> Unit
                    }
                }
            }
        }
    }
    detail?.let { program ->
        var failure by remember { mutableStateOf<String?>(null) }
        val bookmarks by vm.mylistEntries.collectAsStateWithLifecycle()
        MobileDialog(program.title, { detail = null }) {
            Text(mobileTime(program.startTime) + " · " + program.channel?.name.orEmpty())
            Button(enabled = program.isPlayableForBrowse(), onClick = { detail = null; play(program) }) { Text(stringResource(R.string.video_play)) }
            if (caps.extras) TextButton(onClick = {
                vm.toggleMylist(program) { result ->
                    failure = result.exceptionOrNull()?.let { userFacingFailure(it, "MYLIST").message }
                    if (result.isSuccess && category == RecordCategory.MYLIST) vm.loadMylistPrograms()
                }
            }) {
                Icon(if (bookmarks.any { it.id == program.id && it.type == "RecordedProgram" }) Icons.Outlined.Check else Icons.Outlined.Add, null)
                Text(stringResource(R.string.video_category_mylist))
            }
            failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text(program.description)
            program.detail?.forEach { (label, value) -> Text(label, style = MaterialTheme.typography.titleSmall); Text(value) }
        }
    }
}

@Composable
private fun MobileOnAir(vm: OnAirViewModel = hiltViewModel(), onProgram: (RecordedProgram) -> Unit) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    DisposableEffect(vm) { vm.onEnterPage(); onDispose { vm.onLeavePage() } }
    val expanded = state.expanded
    BackHandler(expanded != null) { vm.collapseSeries() }
    ChoiceStrip(state.seasons.map { it.seasonLabel }, state.seasons.indexOfFirst { it.seasonId == state.selectedSeasonId }) {
        vm.selectSeason(state.seasons[it].seasonId)
    }
    ChoiceStrip(stringArrayResource(R.array.onair_weekdays).toList(), state.selectedWeekday) { vm.selectWeekday(it) }
    when (val status = state.listStatus) {
        is OnAirLoadState.Error -> MobileError(status.message, vm::retryList)
        OnAirLoadState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        else -> Unit
    }
    LazyColumn {
        items(state.visibleSeries, key = { it.id }) { series ->
            ListItem(headlineContent = { Text(series.title) }, supportingContent = { Text(series.broadcastTime) },
                modifier = Modifier.clickable { if (expanded?.seriesId == series.id) vm.collapseSeries() else vm.expandSeries(series.id) })
            if (expanded?.seriesId == series.id) {
                when (val status = expanded.programsStatus) {
                    is OnAirLoadState.Error -> MobileError(status.message, vm::retryPrograms)
                    OnAirLoadState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> Unit
                }
                expanded.programs.forEach { episode ->
                    TextButton(onClick = { onProgram(episode) }) { Text(episode.subtitle ?: episode.title) }
                }
            }
        }
    }
}
