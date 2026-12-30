@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.jellyfin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sort
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.ui.home.TAB_RENDER_COALESCE_MS
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleListRow
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryFilter
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryMode
import com.beeregg2001.komorebi.viewmodel.JellyfinVodSortBy
import com.beeregg2001.komorebi.viewmodel.JellyfinVodSortOrder
import kotlinx.coroutines.delay

private const val TOP_BAR_TAG = "JellyfinLibraryScreen"

@Composable
internal fun JellyfinTopBar(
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
    attachContentFirstItemToBack: Boolean = true,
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
                        .then(if (attachContentFirstItemToBack) Modifier.focusRequester(contentFirstItemRequester) else Modifier)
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
                        innerFieldRequester.safeRequestFocus(TOP_BAR_TAG)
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
