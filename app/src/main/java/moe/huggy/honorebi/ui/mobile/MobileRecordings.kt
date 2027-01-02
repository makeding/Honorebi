package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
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
import moe.huggy.honorebi.data.honolink.LinkState
import moe.huggy.honorebi.ui.setting.LocalHonoLinkState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.paging.LoadState
import androidx.paging.filter
import androidx.paging.compose.collectAsLazyPagingItems
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.common.userFacingFailure
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.components.isRecordingInProgress
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.ui.video.components.label
import moe.huggy.honorebi.data.BackendCapabilities
import kotlinx.coroutines.flow.map
import java.time.OffsetDateTime
import java.time.ZoneId

@Composable
internal fun MobileRecordings(
    caps: BackendCapabilities, settings: SettingsViewModel, logos: Map<String, String>, play: (RecordedProgram) -> Unit,
    vm: RecordViewModel = hiltViewModel(),
) {
    val selected by vm.selectedCategory.collectAsStateWithLifecycle()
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
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    val bookmarks by vm.mylistEntries.collectAsStateWithLifecycle()
    val download = LocalOfflineDownload.current
    val seriesDownload = LocalOfflineSeriesDownload.current
    val categories = RecordCategory.entries.filter { caps.extras || it !in listOf(RecordCategory.MYLIST, RecordCategory.CAPTURES) }
    val heading = categories.map { stringResource(it.label) }
    fun select(c: RecordCategory) {
        if (search.isNotEmpty()) vm.clearSearch()
        searchOpen = false
        category = c
        val backendCategory = if (c == RecordCategory.UNWATCHED || c == RecordCategory.TIME) RecordCategory.ALL else c
        if (vm.selectedCategory.value != backendCategory) {
            vm.updateCategory(backendCategory)
        }
    }
    fun clearSearch() {
        vm.clearSearch()
        searchOpen = false
        category = vm.selectedCategory.value
    }
    if (category != RecordCategory.CAPTURES) {
        RegisterMobileSearch(
            active = searchOpen || search.isNotEmpty(),
            field = rememberMobileSearchInput(vm.searchQuery),
            onQueryChange = vm::updateSearchQuery,
            onSubmit = {
                if (it.isBlank()) clearSearch() else { category = RecordCategory.ALL; vm.searchRecordings(it) }
            },
            onOpen = { searchOpen = true },
            onClose = ::clearSearch,
        )
    }
    BackHandler(search.isNotBlank() || searchOpen || (category == RecordCategory.CHANNEL && channelId != null) || category != RecordCategory.ALL) {
        when {
            search.isNotBlank() || searchOpen -> clearSearch()
            category == RecordCategory.CHANNEL && channelId != null -> vm.updateChannel(null)
            else -> select(RecordCategory.ALL)
        }
    }
    LaunchedEffect(vm) { vm.triggerSmartSync() }
    LaunchedEffect(search) { if (search.isNotEmpty() && category == RecordCategory.CAPTURES) category = RecordCategory.ALL }
    val recovery by vm.recoveryVersion.collectAsStateWithLifecycle()
    LaunchedEffect(recovery) { if (recovery > 0) vm.refreshIndexesAfterRecovery() }
    Column(Modifier.fillMaxSize()) {
        val selectedIndex = categories.indexOf(category).coerceAtLeast(0)
        val pagerState = rememberSyncedPagerState(categories.size, selectedIndex) { page ->
            val target = categories[page]
            if (target != category) select(target)
        }
        WebTabStrip(heading, pagerState.currentPage) {
            select(categories[it])
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) { page ->
            val pageCategory = categories[page]
            if (pageCategory != category) {
                Box(Modifier.fillMaxSize())
                return@HorizontalPager
            }
            Column(Modifier.fillMaxSize()) {
        if (category == RecordCategory.CAPTURES) {
            MobileCaptures(vm)
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(Modifier.weight(1f)) {
                val activeChannelName = remember(category, channelId, channels) {
                    if (category == RecordCategory.CHANNEL && channelId != null) {
                        channels.values.flatten().firstOrNull { it.second == channelId }?.first
                    } else null
                }
                if (title != null) {
                    val activeSeriesId = search.removePrefix("series:").toIntOrNull().takeIf { search.startsWith("series:") }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        InputChip(
                            selected = true,
                            onClick = ::clearSearch,
                            modifier = Modifier.weight(1f, fill = false),
                            label = { Text(title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = { Icon(Icons.Outlined.Clear, stringResource(R.string.components_close), Modifier.size(16.dp)) },
                        )
                        if (seriesDownload != null && activeSeriesId != null) {
                            IconButton(
                                onClick = { seriesDownload(activeSeriesId, title.orEmpty(), 0) },
                                modifier = Modifier.size(34.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Download,
                                    stringResource(R.string.mobile_offline_download_series),
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                } else if (activeChannelName != null) {
                    InputChip(
                        selected = true,
                        onClick = { vm.updateChannel(null) },
                        label = { Text(activeChannelName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = { Icon(Icons.Outlined.Clear, stringResource(R.string.components_close), Modifier.size(16.dp)) },
                    )
                }
            }
            Surface(
                onClick = { vm.setSort(RecordSortType.DATE, if (order == RecordSortOrder.ASC) RecordSortOrder.DESC else RecordSortOrder.ASC) },
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        if (order == RecordSortOrder.ASC) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward,
                        contentDescription = stringResource(if (order == RecordSortOrder.ASC) R.string.jellyfin_sort_ascending else R.string.jellyfin_sort_descending),
                        modifier = Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(if (order == RecordSortOrder.ASC) R.string.jellyfin_sort_ascending else R.string.jellyfin_sort_descending),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(
                onClick = { vm.updateListView(!list) },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(
                    if (list) Icons.Outlined.GridView else Icons.AutoMirrored.Outlined.List,
                    stringResource(if (list) R.string.mobile_grid else R.string.mobile_list),
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        when (category) {
            RecordCategory.SERIES -> {
                val series by vm.groupedSeries.collectAsStateWithLifecycle()
                val busy by vm.isSeriesLoading.collectAsStateWithLifecycle()
                val failure by vm.seriesError.collectAsStateWithLifecycle()
                val ip by settings.konomiIp.collectAsStateWithLifecycle()
                val port by settings.konomiPort.collectAsStateWithLifecycle()
                RegisterMobileRefresh(enabled = !busy, onClick = vm::retrySeries)
                val linkState = LocalHonoLinkState.current
                val flatSeries = remember(series) { series.values.flatten().distinctBy { it.seriesId ?: it.displayTitle } }
                if (flatSeries.isEmpty() && (busy || linkState is LinkState.Connecting)) {
                    MobileSeriesSkeleton()
                    return@Column
                }
                failure?.let { MobileError(it, vm::retrySeries) }
                key(list) {
                LazyVerticalGrid(
                    columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(170.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(if (list) 8.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(flatSeries, key = { it.seriesId?.toString() ?: it.displayTitle }) { item ->
                        val thumbId = item.thumbnailVideoIds.firstOrNull() ?: item.representativeVideoId
                        val thumbUrl = item.directThumbnailUrl ?: item.apiThumbnailUrl
                            ?: UrlBuilder.getThumbnailUrl(caps.backend, ip, port, thumbId.toString())
                        val openSeries = {
                            category = RecordCategory.ALL
                            val id = item.seriesId
                            if (id != null) vm.openSeriesRecordings(id, item.displayTitle) else vm.searchRecordings(item.searchKeyword)
                        }
                        if (list) {
                            Surface(
                                onClick = openSeries,
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier.size(104.dp, 58.dp).clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    ) {
                                        AsyncImage(thumbUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                        Box(
                                            Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(Color.Black.copy(alpha = 0.72f))
                                                .padding(horizontal = 5.dp, vertical = 1.dp),
                                        ) {
                                            Text("${item.programCount}件", fontSize = 9.5.sp, color = Color.White)
                                        }
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        DecoratedProgramText(
                                            text = item.displayTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (item.description.isNotBlank()) {
                                            Text(
                                                item.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    val sid = item.seriesId
                                    if (seriesDownload != null && sid != null) {
                                        IconButton(
                                            onClick = { seriesDownload(sid, item.displayTitle, item.programCount) },
                                            modifier = Modifier.size(36.dp),
                                        ) {
                                            Icon(Icons.Outlined.Download, stringResource(R.string.mobile_offline_download_series))
                                        }
                                    }
                                }
                            }
                        } else {
                            Column(Modifier.clickable(onClick = openSeries)) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                ) {
                                    AsyncImage(thumbUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    Box(
                                        Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Color.Black.copy(alpha = 0.72f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    ) {
                                        Text("${item.programCount}件", fontSize = 9.5.sp, color = Color.White)
                                    }
                                    val sid = item.seriesId
                                    if (seriesDownload != null && sid != null) {
                                        Surface(
                                            onClick = { seriesDownload(sid, item.displayTitle, item.programCount) },
                                            shape = RoundedCornerShape(6.dp),
                                            color = Color.Black.copy(alpha = 0.62f),
                                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp).size(28.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Outlined.Download,
                                                    stringResource(R.string.mobile_offline_download_series),
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                DecoratedProgramText(
                                    text = item.displayTitle,
                                    modifier = Modifier.padding(top = 6.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
                }
                return@Column
            }
            RecordCategory.GENRE -> {
                ChoiceStrip(genres, genres.indexOf(genre)) { vm.updateGenre(genres[it]) }
                if (genre == null) return@Column
            }
            RecordCategory.CHANNEL -> {
                if (channelId == null) {
                    val channelItems = remember(channels) {
                        channels.entries.flatMap { (group, listItems) ->
                            listItems.map { (name, id) -> Triple(group, name, id) }
                        }.distinctBy { it.third }
                    }
                    val busy by vm.isSeriesLoading.collectAsStateWithLifecycle()
                    val linkState = LocalHonoLinkState.current
                    RegisterMobileRefresh(enabled = !busy, onClick = vm::refreshIndexesAfterRecovery)
                    if (channelItems.isEmpty() && (busy || linkState is LinkState.Connecting)) {
                        MobileRecordingsSkeleton(list = list)
                        return@Column
                    }
                    if (channelItems.isEmpty()) {
                        Text(stringResource(R.string.mobile_empty), Modifier.padding(16.dp))
                        return@Column
                    }
                    key(list) {
                        LazyVerticalGrid(
                            columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(156.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(if (list) 8.dp else 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(channelItems, key = { it.third }) { (group, name, id) ->
                                val isIptv = group.equals("IPTV", ignoreCase = true)
                                Surface(
                                    onClick = { vm.updateChannel(id) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    if (list) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            ChannelLogoBox(
                                                logoUrl = logos[id].orEmpty(),
                                                isIptv = isIptv,
                                                fallbackText = name.take(4),
                                                width = 48.dp,
                                                height = 28.dp,
                                                cornerRadius = 4.dp,
                                            )
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    name,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    group,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                )
                                            }
                                            Icon(
                                                Icons.Outlined.ChevronRight,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    } else {
                                        Column(
                                            Modifier.fillMaxWidth().padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                ChannelLogoBox(
                                                    logoUrl = logos[id].orEmpty(),
                                                    isIptv = isIptv,
                                                    fallbackText = name.take(4),
                                                    width = 46.dp,
                                                    height = 26.dp,
                                                    cornerRadius = 4.dp,
                                                )
                                                Text(
                                                    group,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                )
                                            }
                                            Text(
                                                name,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    return@Column
                }
            }
            RecordCategory.TIME -> ChoiceStrip(stringArrayResource(R.array.epg_weekdays_short).toList(), weekday) { weekday = it }
            RecordCategory.MYLIST -> {
                val mylist by vm.mylistPrograms.collectAsStateWithLifecycle()
                val failure by vm.mylistError.collectAsStateWithLifecycle()
                val busy by vm.isMylistLoading.collectAsStateWithLifecycle()
                val ip by settings.konomiIp.collectAsStateWithLifecycle()
                val port by settings.konomiPort.collectAsStateWithLifecycle()
                RegisterMobileRefresh(enabled = !busy, onClick = vm::loadMylistPrograms)
                failure?.let { MobileError(it.message, vm::loadMylistPrograms) }
                key(list) {
                LazyVerticalGrid(
                    columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(170.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(if (list) 8.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(mylist, key = { it.id }) { show ->
                        val playable = show.isPlayableForBrowse()
                        val url = show.directThumbnailUrl ?: show.apiThumbnailUrl
                            ?: UrlBuilder.getThumbnailUrl(caps.backend, ip, port, show.id.toString())
                        val durationMin = (show.recordedVideo.duration / 60.0).toInt()
                        val ch = show.channel
                        if (list) {
                            Surface(
                                onClick = { if (playable) play(show) },
                                enabled = playable,
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier.size(112.dp, 63.dp).clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    ) {
                                        AsyncImage(show.recordedThumbnailModel(url), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                        if (durationMin > 0) {
                                            Box(
                                                Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                                    .background(Color.Black.copy(alpha = 0.72f))
                                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                                            ) {
                                                Text("${durationMin}分", fontSize = 9.5.sp, color = Color.White)
                                            }
                                        }
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        DecoratedProgramText(
                                            text = show.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            if (ch != null) {
                                                ChannelLogoBox(
                                                    logoUrl = logos[ch.id].orEmpty(),
                                                    isIptv = ch.type.equals("IPTV", ignoreCase = true),
                                                    fallbackText = ch.channelNumber,
                                                    width = 28.dp,
                                                    height = 16.dp,
                                                    cornerRadius = 2.dp,
                                                )
                                                Text(
                                                    if (ch.type.equals("IPTV", ignoreCase = true)) ch.name else "Ch: ${ch.channelNumber} ${ch.name}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Text(
                                            mobileTime(show.startTime),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                    if (download != null && !show.isRecordingInProgress()) {
                                        IconButton(onClick = { download(show) }, modifier = Modifier.size(36.dp)) {
                                            Icon(Icons.Outlined.Download, stringResource(R.string.mobile_offline_download))
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            vm.toggleMylist(show) { result ->
                                                if (result.isSuccess) vm.loadMylistPrograms()
                                            }
                                        },
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Icon(Icons.Outlined.Delete, stringResource(R.string.appstrings_button_delete))
                                    }
                                }
                            }
                        } else {
                            Column(Modifier.clickable(enabled = playable) { play(show) }) {
                                Box(
                                    Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                ) {
                                    AsyncImage(show.recordedThumbnailModel(url), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    if (durationMin > 0) {
                                        Box(
                                            Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                                .clip(RoundedCornerShape(3.dp))
                                                .background(Color.Black.copy(alpha = 0.72f))
                                                .padding(horizontal = 4.dp, vertical = 1.dp),
                                        ) {
                                            Text("${durationMin}分", fontSize = 9.5.sp, color = Color.White)
                                        }
                                    }
                                    if (download != null && !show.isRecordingInProgress()) {
                                        Surface(
                                            onClick = { download(show) },
                                            shape = RoundedCornerShape(6.dp),
                                            color = Color.Black.copy(alpha = 0.62f),
                                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp).size(28.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Outlined.Download,
                                                    stringResource(R.string.mobile_offline_download),
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        onClick = {
                                            vm.toggleMylist(show) { result ->
                                                if (result.isSuccess) vm.loadMylistPrograms()
                                            }
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color.Black.copy(alpha = 0.62f),
                                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Outlined.Delete,
                                                stringResource(R.string.appstrings_button_delete),
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                                DecoratedProgramText(
                                    text = show.title,
                                    modifier = Modifier.padding(top = 6.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    if (ch != null) {
                                        ChannelLogoBox(
                                            logoUrl = logos[ch.id].orEmpty(),
                                            isIptv = ch.type.equals("IPTV", ignoreCase = true),
                                            fallbackText = ch.channelNumber,
                                            width = 24.dp,
                                            height = 14.dp,
                                            cornerRadius = 2.dp,
                                        )
                                    }
                                    val meta = listOfNotNull(
                                        ch?.name?.takeIf { it.isNotBlank() },
                                        mobileTime(show.startTime).takeIf { it.isNotBlank() },
                                    ).joinToString(" · ")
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
                        }
                    }
                }
                }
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
        val linkState = LocalHonoLinkState.current
        fun retry() {
            if (caps.honomi) moe.huggy.honorebi.data.honolink.HonoLinkRoute.retryPermission()
            programs.retry()
        }
        RegisterMobileRefresh(enabled = refresh !is LoadState.Loading) {
            if (caps.honomi) moe.huggy.honorebi.data.honolink.HonoLinkRoute.retryPermission()
            vm.refreshIndexesAfterRecovery()
            programs.refresh()
        }
        if (programs.itemCount == 0 && (refresh is LoadState.Loading || linkState is LinkState.Connecting)) {
            MobileRecordingsSkeleton(list = list)
            return@Column
        }
        if (refresh is LoadState.Error) MobileError(userFacingFailure(refresh.error, "RECORDINGS").message, ::retry)
        if (refresh is LoadState.NotLoading && programs.itemCount == 0) Text(stringResource(R.string.mobile_empty), Modifier.padding(16.dp))
        key(category, search, channelId, genre, weekday, order, list) {
            LazyVerticalGrid(
                columns = if (list) GridCells.Fixed(1) else GridCells.Adaptive(170.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(if (list) 8.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(programs.itemCount) { index ->
                    val program = programs[index] ?: return@items
                    val url = program.directThumbnailUrl ?: program.apiThumbnailUrl ?: UrlBuilder.getThumbnailUrl(caps.backend, ip, port, program.id.toString())
                    val image = program.recordedThumbnailModel(url)
                    val progress = if (program.playbackPosition > 0.0 && program.recordedVideo.duration > 0.0) {
                        (program.playbackPosition / program.recordedVideo.duration).toFloat().coerceIn(0f, 1f)
                    } else 0f
                    val durationMin = (program.recordedVideo.duration / 60.0).toInt()
                    val ch = program.channel
                    @Composable
                    fun ThumbnailBox(modifier: Modifier, corner: RoundedCornerShape) {
                        Surface(shape = corner, color = MaterialTheme.colorScheme.surfaceVariant, modifier = modifier) {
                            Box(Modifier.fillMaxSize()) {
                                AsyncImage(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                if (program.recordedVideo.status == "Recording") {
                                    Surface(
                                        shape = RoundedCornerShape(3.dp),
                                        color = Color(0xFFD32F2F).copy(alpha = 0.9f),
                                        modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                                    ) {
                                        Text("追いかけ再生", fontSize = 9.sp, color = Color.White,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                    }
                                } else if (program.isPartiallyRecorded) {
                                    Surface(
                                        shape = RoundedCornerShape(3.dp),
                                        color = Color(0xFFE65100).copy(alpha = 0.9f),
                                        modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                                    ) {
                                        Text("一部のみ録画", fontSize = 9.sp, color = Color.White,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                                    }
                                }
                                if (durationMin > 0) {
                                    Box(
                                        Modifier.align(Alignment.BottomEnd).padding(4.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Color.Black.copy(alpha = 0.72f))
                                            .padding(horizontal = 4.dp, vertical = 1.dp),
                                    ) {
                                        Text("${durationMin}分", fontSize = 9.5.sp, color = Color.White)
                                    }
                                }
                                if (progress > 0f) {
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp),
                                    )
                                }
                            }
                        }
                    }
                    val playable = program.isPlayableForBrowse()
                    val inMylist = bookmarks.any { it.id == program.id && it.type == "RecordedProgram" }
                    if (list) {
                        Surface(
                            onClick = { if (playable) play(program) },
                            enabled = playable,
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ThumbnailBox(Modifier.size(124.dp, 70.dp), RoundedCornerShape(6.dp))
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    DecoratedProgramText(
                                        text = program.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        if (ch != null) {
                                            ChannelLogoBox(
                                                logoUrl = logos[ch.id].orEmpty(),
                                                isIptv = ch.type.equals("IPTV", ignoreCase = true),
                                                fallbackText = ch.channelNumber,
                                                width = 28.dp,
                                                height = 16.dp,
                                                cornerRadius = 2.dp,
                                            )
                                            Text(
                                                if (ch.type.equals("IPTV", ignoreCase = true)) ch.name else "Ch: ${ch.channelNumber} ${ch.name}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Text(
                                        mobileTime(program.startTime),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                if (caps.extras) {
                                    IconButton(
                                        onClick = { vm.toggleMylist(program) {} },
                                        modifier = Modifier.size(36.dp),
                                    ) {
                                        Icon(
                                            if (inMylist) Icons.Outlined.Check else Icons.Outlined.Add,
                                            stringResource(R.string.video_category_mylist),
                                            tint = if (inMylist) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (download != null && !program.isRecordingInProgress()) {
                                    IconButton(onClick = { download(program) }, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Outlined.Download, stringResource(R.string.mobile_offline_download))
                                    }
                                }
                            }
                        }
                    } else Column(Modifier.clickable(enabled = playable) { play(program) }) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                            ThumbnailBox(Modifier.fillMaxSize(), RoundedCornerShape(8.dp))
                            if (caps.extras) {
                                Surface(
                                    onClick = { vm.toggleMylist(program) {} },
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.Black.copy(alpha = 0.62f),
                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            if (inMylist) Icons.Outlined.Check else Icons.Outlined.Add,
                                            stringResource(R.string.video_category_mylist),
                                            tint = if (inMylist) MaterialTheme.colorScheme.primary else Color.White,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                            if (download != null && !program.isRecordingInProgress()) {
                                Surface(
                                    onClick = { download(program) },
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.Black.copy(alpha = 0.62f),
                                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp).size(28.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Outlined.Download, stringResource(R.string.mobile_offline_download),
                                            tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                        DecoratedProgramText(
                            text = program.title,
                            modifier = Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            if (ch != null) {
                                ChannelLogoBox(
                                    logoUrl = logos[ch.id].orEmpty(),
                                    isIptv = ch.type.equals("IPTV", ignoreCase = true),
                                    fallbackText = ch.channelNumber,
                                    width = 24.dp,
                                    height = 14.dp,
                                    cornerRadius = 2.dp,
                                )
                            }
                            val meta = listOfNotNull(
                                ch?.name?.takeIf { it.isNotBlank() },
                                mobileTime(program.startTime).takeIf { it.isNotBlank() },
                            ).joinToString(" · ")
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
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    when (val append = programs.loadState.append) {
                        is LoadState.Error -> MobileError(userFacingFailure(append.error, "RECORDINGS").message, ::retry)
                        is LoadState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        else -> Unit
                    }
                }
            }
        }
            }
        }
    }
}
