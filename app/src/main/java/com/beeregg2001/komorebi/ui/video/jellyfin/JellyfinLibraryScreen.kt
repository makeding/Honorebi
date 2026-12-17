@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.jellyfin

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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.layout.ContentScale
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
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleGrid
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleListRow
import com.beeregg2001.komorebi.ui.theme.tnum
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryBackAction
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryFilter
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryViewModel
import com.beeregg2001.komorebi.viewmodel.JellyfinVodSortBy
import com.beeregg2001.komorebi.viewmodel.JellyfinVodSortOrder
import com.beeregg2001.komorebi.viewmodel.resolveJellyfinLibraryBackAction
import kotlinx.coroutines.launch

private const val TAG = "JellyfinLibraryScreen"

private val ScreenHorizontalPadding = 28.dp
private val ContentVisualInset = 8.dp
private val TopBarControlHeight = 38.dp
private val FocusedMetaBarHeight = 36.dp
private val PosterMinWidth = 98.dp
private val PillLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.Both,
)

@Composable
fun JellyfinLibraryScreen(
    onBack: () -> Unit,
    onPlayItem: (JellyfinVodItem, List<JellyfinVodItem>) -> Unit,
    viewModel: JellyfinLibraryViewModel = hiltViewModel(),
    isReturningFromPlayer: Boolean = false,
    lastPlayedItemId: String? = null,
    onReturnFocusConsumed: () -> Unit = {},
) {
    val colors = KomorebiTheme.colors
    val scope = rememberCoroutineScope()

    val filters by viewModel.filters.collectAsState()
    val selectedFilterId by viewModel.selectedFilterId.collectAsState()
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

    var isSearchBarVisible by remember { mutableStateOf(false) }
    var isSortMenuOpen by remember { mutableStateOf(false) }
    var focusedItem by remember { mutableStateOf<JellyfinVodItem?>(null) }

    val backButtonRequester = remember { FocusRequester() }
    val searchOpenRequester = remember { FocusRequester() }
    val searchInputRequester = remember { FocusRequester() }
    val sortButtonRequester = remember { FocusRequester() }
    val retryRequester = remember { FocusRequester() }
    val firstGridItemRequester = remember { FocusRequester() }
    val firstEpisodeRequester = remember { FocusRequester() }
    val firstSeasonRequester = remember { FocusRequester() }
    val gridItemRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val episodeRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val gridState = rememberLazyGridState()
    val episodeListState = rememberLazyListState()

    LaunchedEffect(Unit) {
        viewModel.initLibrary()
    }

    // Restore focus on initial load or return from player
    LaunchedEffect(
        isReturningFromPlayer,
        lastPlayedItemId,
        isLoading,
        items.size,
        selectedSeries?.id,
        isSeriesLoading,
        episodes.size,
    ) {
        if (selectedSeries != null) {
            if (!isSeriesLoading) {
                val targetId = if (isReturningFromPlayer) lastPlayedItemId else null
                val targetEp = targetId?.let { id -> episodes.firstOrNull { it.id == id } }
                if (targetEp != null) {
                    val idx = episodes.indexOf(targetEp).coerceAtLeast(0)
                    episodeListState.scrollToItem(maxOf(0, idx - 1))
                    withFrameNanos { }
                    episodeRequesters[targetEp.id]?.safeRequestFocusWithRetry("JellyfinEpReturn")
                    onReturnFocusConsumed()
                } else if (episodes.isNotEmpty()) {
                    withFrameNanos { }
                    firstEpisodeRequester.safeRequestFocusWithRetry("JellyfinEpFirst")
                    if (isReturningFromPlayer) onReturnFocusConsumed()
                } else {
                    withFrameNanos { }
                    (if (seasons.isNotEmpty()) firstSeasonRequester else backButtonRequester)
                        .safeRequestFocusWithRetry("JellyfinSeriesFallback")
                    if (isReturningFromPlayer) onReturnFocusConsumed()
                }
            }
        } else if (!isLoading) {
            if (isReturningFromPlayer && lastPlayedItemId != null) {
                val idx = items.indexOfFirst { it.id == lastPlayedItemId }
                if (idx >= 0) {
                    gridState.scrollToItem(maxOf(0, idx))
                    withFrameNanos { }
                    gridItemRequesters[lastPlayedItemId]?.safeRequestFocusWithRetry("JellyfinGridReturn")
                    onReturnFocusConsumed()
                    return@LaunchedEffect
                }
                onReturnFocusConsumed()
            }
            if (items.isNotEmpty()) {
                withFrameNanos { }
                firstGridItemRequester.safeRequestFocusWithRetry("JellyfinGridFirst")
            } else if (errorMessage != null) {
                withFrameNanos { }
                retryRequester.safeRequestFocusWithRetry("JellyfinRetry")
            } else {
                withFrameNanos { }
                backButtonRequester.safeRequestFocusWithRetry("JellyfinEmptyBack")
            }
        }
    }

    val handleBack: () -> Unit = {
        when (
            resolveJellyfinLibraryBackAction(
                isSortMenuOpen = isSortMenuOpen,
                isSearchBarVisible = isSearchBarVisible,
                activeSearchQuery = activeSearchQuery,
                hasSelectedSeries = selectedSeries != null,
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
            JellyfinLibraryBackAction.EXIT_SERIES_DETAIL -> {
                val seriesId = selectedSeries?.id
                viewModel.exitSeriesDetail()
                scope.launch {
                    withFrameNanos { }
                    val target = seriesId?.let { gridItemRequesters[it] } ?: firstGridItemRequester
                    target.safeRequestFocusWithRetry("JellyfinExitSeries")
                }
            }
            JellyfinLibraryBackAction.CLOSE_LIBRARY -> onBack()
        }
    }

    BackHandler(enabled = true) { handleBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 18.dp, start = ScreenHorizontalPadding, end = ScreenHorizontalPadding),
        ) {
            JellyfinTopBar(
                selectedSeries = selectedSeries,
                filters = filters,
                selectedFilterId = selectedFilterId,
                isSearchBarVisible = isSearchBarVisible,
                searchQuery = searchQuery,
                activeSearchQuery = activeSearchQuery,
                sortBy = sortBy,
                sortOrder = sortOrder,
                backButtonRequester = backButtonRequester,
                searchOpenRequester = searchOpenRequester,
                searchInputRequester = searchInputRequester,
                sortButtonRequester = sortButtonRequester,
                downTargetRequester = if (selectedSeries != null) {
                    if (seasons.isNotEmpty()) firstSeasonRequester else firstEpisodeRequester
                } else {
                    firstGridItemRequester
                },
                onBack = handleBack,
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
                    .padding(horizontal = ContentVisualInset),
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Fixed-height single-line focused item strip (always reserved to prevent jitter)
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

            Spacer(modifier = Modifier.height(8.dp))

            if (selectedSeries != null) {
                JellyfinSeriesDetailContent(
                    series = selectedSeries!!,
                    seasons = seasons,
                    selectedSeasonId = selectedSeasonId,
                    episodes = episodes,
                    isLoading = isSeriesLoading,
                    errorMessage = seriesErrorMessage,
                    serverConfig = serverConfig,
                    getImageUrl = viewModel::getImageUrl,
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
            } else {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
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
                                        imageVector = Icons.Default.VideoLibrary,
                                        contentDescription = null,
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(44.dp),
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = if (activeSearchQuery.isNotBlank()) {
                                            "「$activeSearchQuery」に一致するアイテムがありません"
                                        } else {
                                            "表示できるアイテムがありません"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.textSecondary,
                                    )
                                }
                            }
                        }
                        else -> {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = PosterMinWidth),
                                state = gridState,
                                contentPadding = PaddingValues(
                                    start = ContentVisualInset,
                                    top = 6.dp,
                                    end = ContentVisualInset,
                                    bottom = 24.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { clip = false },
                            ) {
                                itemsIndexed(
                                    items = items,
                                    key = { _, item -> item.id },
                                ) { index, item ->
                                    val cardRequester = if (index == 0) {
                                        firstGridItemRequester
                                    } else {
                                        gridItemRequesters.getOrPut(item.id) { FocusRequester() }
                                    }
                                    LaunchedEffect(index, items.size, totalCount) {
                                        if (index >= items.size - 12 && items.size < totalCount && !isLoadingMore) {
                                            viewModel.loadMore()
                                        }
                                    }
                                    JellyfinPosterCard(
                                        item = item,
                                        imageUrl = viewModel.getImageUrl(item.id),
                                        serverConfig = serverConfig,
                                        modifier = Modifier
                                            .focusRequester(cardRequester)
                                            .onFocusChanged {
                                                if (it.isFocused) focusedItem = item
                                            },
                                        onClick = {
                                            if (item.isSeries) {
                                                viewModel.openSeries(item)
                                            } else {
                                                onPlayItem(item, emptyList())
                                            }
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
    selectedSeries: JellyfinVodItem?,
    filters: List<JellyfinLibraryFilter>,
    selectedFilterId: String,
    isSearchBarVisible: Boolean,
    searchQuery: String,
    activeSearchQuery: String,
    sortBy: JellyfinVodSortBy,
    sortOrder: JellyfinVodSortOrder,
    backButtonRequester: FocusRequester,
    searchOpenRequester: FocusRequester,
    searchInputRequester: FocusRequester,
    sortButtonRequester: FocusRequester,
    downTargetRequester: FocusRequester,
    onBack: () -> Unit,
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
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(TopBarControlHeight)
                    .focusRequester(backButtonRequester)
                    .focusProperties {
                        up = FocusRequester.Cancel
                        down = downTargetRequester
                    },
                colors = iconButtonColors,
            ) {
                Icon(
                    Icons.Default.ArrowBack,
                    contentDescription = "戻る",
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(Modifier.width(12.dp))

            if (selectedSeries != null) {
                Text(
                    text = selectedSeries.name,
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
                        .focusProperties {
                            up = FocusRequester.Cancel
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
                                        text = "タイトルで検索...",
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
                            up = FocusRequester.Cancel
                            down = downTargetRequester
                        },
                    colors = iconButtonColors,
                ) {
                    Icon(Icons.Default.Search, contentDescription = "検索", modifier = Modifier.size(18.dp))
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
                                up = FocusRequester.Cancel
                                down = downTargetRequester
                            },
                        colors = iconButtonColors,
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "クリア", modifier = Modifier.size(18.dp))
                    }
                }
            } else {
                LazyRow(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .graphicsLayer { clip = false },
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    itemsIndexed(filters, key = { _, it -> it.id }) { _, filter ->
                        val isSelected = filter.id == selectedFilterId
                        Surface(
                            onClick = { onSelectFilter(filter.id) },
                            modifier = Modifier
                                .height(TopBarControlHeight)
                                .focusProperties {
                                    up = FocusRequester.Cancel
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
                                    text = filter.label,
                                    style = centeredLabelLarge.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.width(10.dp))

                if (activeSearchQuery.isNotBlank()) {
                    Surface(
                        onClick = onClearSearch,
                        modifier = Modifier
                            .height(TopBarControlHeight)
                            .focusProperties {
                                up = FocusRequester.Cancel
                                down = downTargetRequester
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
                                text = "検索: $activeSearchQuery",
                                style = centeredLabelMedium,
                                maxLines = 1,
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Default.Close, contentDescription = "検索解除", modifier = Modifier.size(14.dp))
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                }

                IconButton(
                    onClick = onToggleSearch,
                    modifier = Modifier
                        .size(TopBarControlHeight)
                        .focusRequester(searchOpenRequester)
                        .focusProperties {
                            up = FocusRequester.Cancel
                            down = downTargetRequester
                        },
                    colors = iconButtonColors,
                ) {
                    Icon(Icons.Default.Search, contentDescription = "検索", modifier = Modifier.size(18.dp))
                }

                Spacer(Modifier.width(8.dp))

                Surface(
                    onClick = onOpenSort,
                    modifier = Modifier
                        .height(TopBarControlHeight)
                        .focusRequester(sortButtonRequester)
                        .focusProperties {
                            up = FocusRequester.Cancel
                            down = downTargetRequester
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
                        Icon(Icons.Default.Sort, contentDescription = "並び替え", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${sortBy.label} (${if (sortOrder == JellyfinVodSortOrder.ASC) "↑" else "↓"})",
                            style = centeredLabelMedium,
                            maxLines = 1,
                        )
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
    val metaParts = remember(item) {
        if (item == null) {
            emptyList()
        } else {
            buildList {
                item.seriesName?.takeIf { it.isNotBlank() && it != item.name }?.let { add(it) }
                if (item.isEpisode && item.indexNumber != null) {
                    val seasonPrefix = item.parentIndexNumber?.let { "S${it} " } ?: ""
                    add("${seasonPrefix}第${item.indexNumber}話")
                }
                item.productionYear?.let { add(it.toString()) }
                val durationMin = (item.durationMs / 60_000L).toInt()
                if (durationMin > 0) add("${durationMin}分")
                if (item.isSeries && (item.unplayedItemCount ?: 0) > 0) {
                    add("未視聴 ${item.unplayedItemCount}話")
                }
                if (item.playbackPositionMs > 5_000L) {
                    val posMin = (item.playbackPositionMs / 60_000L).toInt()
                    add("続きから ${posMin}分")
                } else if (item.played && !item.isSeries) {
                    add("視聴済")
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
private fun JellyfinPosterCard(
    item: JellyfinVodItem,
    imageUrl: String,
    serverConfig: JellyfinServerConfig,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val imageRequest = remember(imageUrl, serverConfig) {
        if (imageUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(imageUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .crossfade(true)
                .build()
        }
    }

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface.copy(alpha = 0.72f),
            contentColor = colors.textPrimary,
            focusedContainerColor = colors.surface,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.borderSubtle)),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent)),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleGrid),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .background(colors.surface.copy(alpha = 0.9f)),
            ) {
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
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

                val badgeText = when {
                    item.isSeries && (item.unplayedItemCount ?: 0) > 0 -> "${item.unplayedItemCount}"
                    item.played -> "視聴済"
                    else -> null
                }
                if (badgeText != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.76f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.tnum.copy(
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = PillLineHeightStyle,
                            ),
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }

                val progress = item.progressFraction
                if (progress != null && progress > 0f) {
                    JellyfinProgressBar(
                        progress = progress,
                        accentColor = colors.accent,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 5.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val sub = when {
                    item.isEpisode && item.seriesName != null -> item.seriesName
                    item.productionYear != null -> item.productionYear.toString()
                    item.isSeries -> "シリーズ"
                    else -> ""
                }
                Text(
                    text = sub.ifBlank { " " },
                    style = MaterialTheme.typography.labelSmall.tnum.copy(
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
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
    val retryRequester = remember { FocusRequester() }

    Column(modifier = modifier.fillMaxWidth()) {
        if (seasons.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = ContentVisualInset, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .graphicsLayer { clip = false },
            ) {
                itemsIndexed(seasons, key = { _, it -> it.id }) { index, season ->
                    val isSelected = season.id == selectedSeasonId
                    val req = if (index == 0) firstSeasonRequester else remember(season.id) { FocusRequester() }
                    Surface(
                        onClick = { onSelectSeason(season.id) },
                        modifier = Modifier
                            .height(TopBarControlHeight)
                            .focusRequester(req)
                            .focusProperties { down = firstEpisodeRequester },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(19.dp)),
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
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = season.name,
                                style = MaterialTheme.typography.labelLarge.copy(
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
            Spacer(Modifier.height(10.dp))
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
                            text = "エピソードがありません",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = episodeListState,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(
                            start = ContentVisualInset,
                            top = 6.dp,
                            end = ContentVisualInset,
                            bottom = 24.dp,
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { clip = false },
                    ) {
                        itemsIndexed(episodes, key = { _, it -> it.id }) { index, ep ->
                            val epRequester = if (index == 0) {
                                firstEpisodeRequester
                            } else {
                                episodeRequesters.getOrPut(ep.id) { FocusRequester() }
                            }
                            val thumbUrl = getImageUrl(ep.id, "Primary", 480, 270)
                            val imageRequest = remember(thumbUrl, serverConfig) {
                                ImageRequest.Builder(context)
                                    .data(thumbUrl)
                                    .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                                    .crossfade(true)
                                    .build()
                            }
                            Surface(
                                onClick = { onEpisodeClick(ep) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp)
                                    .focusRequester(epRequester)
                                    .onFocusChanged { if (it.isFocused) onEpisodeFocus(ep) },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = colors.surface.copy(alpha = 0.72f),
                                    contentColor = colors.textPrimary,
                                    focusedContainerColor = colors.surface,
                                    focusedContentColor = colors.textPrimary,
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = Border(BorderStroke(1.dp, colors.borderSubtle)),
                                    focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent)),
                                ),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.012f),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(150.dp)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(colors.background),
                                    ) {
                                        AsyncImage(
                                            model = imageRequest,
                                            contentDescription = ep.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        val progress = ep.progressFraction
                                        if (progress != null && progress > 0f) {
                                            JellyfinProgressBar(
                                                progress = progress,
                                                accentColor = colors.accent,
                                                modifier = Modifier.align(Alignment.BottomCenter),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(16.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        val epPrefix = ep.indexNumber?.let { "第${it}話 " } ?: ""
                                        Text(
                                            text = "$epPrefix${ep.name}",
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (ep.overview.isNotBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = ep.overview,
                                                style = MaterialTheme.typography.bodySmall,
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
                                            text = "${durationMin}分",
                                            style = MaterialTheme.typography.labelMedium.tnum,
                                            color = colors.textSecondary,
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "再生",
                                        tint = colors.accent,
                                    )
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
                Text("再試行")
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
                    text = "並び替え",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(14.dp))
                JellyfinVodSortBy.entries.forEachIndexed { idx, option ->
                    val isSelected = option == currentSortBy
                    val nextOrder = if (isSelected) {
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
                                text = option.label,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                Text(
                                    text = currentSortOrder.label,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Spacer(Modifier.width(8.dp))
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
                    Text("閉じる")
                }
            }
        }
    }
}
