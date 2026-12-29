@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.epg
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import android.view.KeyEvent as NativeKeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.*
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.ui.focus.awaitNextFrame
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.ui.epg.components.EpgSearchResultsScreen
import com.beeregg2001.komorebi.viewmodel.EpgUiState
import com.beeregg2001.komorebi.viewmodel.UiSearchResultItem
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.video.components.RecordSearchHistoryDropdown
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.OffsetDateTime
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun EpgNavigationContainer(
    uiState: EpgUiState,
    logoUrls: List<String>,
    mainTabFocusRequester: FocusRequester,
    topBarFocusRequester: FocusRequester? = null,
    contentRequester: FocusRequester,
    selectedProgram: EpgProgram?,
    onProgramSelected: (EpgProgram?) -> Unit,
    isJumpMenuOpen: Boolean,
    onJumpMenuStateChanged: (Boolean) -> Unit,
    onNavigateToPlayer: (String, String, String) -> Unit,
    settingsViewModel: SettingsViewModel = hiltViewModel(), // ★ ViewModelを取得
    currentType: String,
    onTypeChanged: (String) -> Unit,
    restoreChannelId: String?,
    availableTypes: List<String>,
    onJumpStateChanged: (Boolean) -> Unit,
    reserves: List<ReserveItem>,
    onUpdateTargetTime: (OffsetDateTime) -> Unit,
    searchQuery: String,
    searchHistory: List<String>,
    onSearchQueryChange: (String) -> Unit,
    onExecuteSearch: (String) -> Unit,
    activeSearchQuery: String,
    searchResults: List<UiSearchResultItem>,
    isSearching: Boolean,
    onClearSearch: () -> Unit,
    timeFormat: String,
    onContentReady: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val colors = KomorebiTheme.colors
    val latestUiState by rememberUpdatedState(uiState)

//    val timeFormat by settingsViewModel.timeFormat.collectAsStateWithLifecycle()

    var isInternalJumping by remember { mutableStateOf(false) }

    val gridFocusRequester = remember { FocusRequester() }
    val jumpButtonRequester = remember { FocusRequester() }
    val headerFocusRequester = remember { contentRequester }

    var isSearchBarVisible by remember { mutableStateOf(false) }
    val searchButtonRequester = remember { FocusRequester() }
    val searchInputFocusRequester = remember { FocusRequester() }
    val innerTextFieldFocusRequester = remember { FocusRequester() }
    val searchCloseButtonFocusRequester = remember { FocusRequester() }
    val historyListFocusRequester = remember { FocusRequester() }
    val historyFirstItemFocusRequester = remember { FocusRequester() }

    val searchResultsListRequester = remember { FocusRequester() }
    val searchResultsBackButtonRequester = remember { FocusRequester() }

    val safeHouseRequester = remember { FocusRequester() }
    var wasSearching by remember { mutableStateOf(false) }

    val keyboardController = LocalSoftwareKeyboardController.current
    var isSearchInputFocused by remember { mutableStateOf(false) }
    var isHistoryFocused by remember { mutableStateOf(false) }

    val epgViewModel: com.beeregg2001.komorebi.viewmodel.EpgViewModel =
        androidx.hilt.navigation.compose.hiltViewModel()
    var wasProgramDetailOpen by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(
            false
        )
    }

    androidx.compose.runtime.LaunchedEffect(selectedProgram) {
        if (selectedProgram != null) {
            wasProgramDetailOpen = true
        } else if (wasProgramDetailOpen) {
            wasProgramDetailOpen = false
            if (activeSearchQuery.isEmpty()) {
                epgViewModel.triggerRestore()
            }
        }
    }
    LaunchedEffect(isInternalJumping) { onJumpStateChanged(isInternalJumping) }

    var wasJumpMenuOpen by remember { mutableStateOf(isJumpMenuOpen) }
    LaunchedEffect(isJumpMenuOpen) {
        if (wasJumpMenuOpen && !isJumpMenuOpen && !isInternalJumping) {
            awaitNextFrame()
            if (!jumpButtonRequester.safeRequestFocusWithRetry(
                    tag = "EpgNav_JumpDismiss",
                    maxRetries = 2,
                    delayMillis = 50
                )
            ) {
                gridFocusRequester.safeRequestFocusWithRetry("EpgNav_JumpDismissFallback")
            }
        }
        wasJumpMenuOpen = isJumpMenuOpen
    }

    var wasProgramSelected by remember { mutableStateOf(false) }
    LaunchedEffect(selectedProgram) {
        if (selectedProgram != null) {
            wasProgramSelected = true
        } else if (wasProgramSelected) {
            wasProgramSelected = false
            awaitNextFrame()
            if (activeSearchQuery.isNotEmpty()) {
                if (searchResults.isNotEmpty()) {
                    searchResultsListRequester.safeRequestFocusWithRetry("DetailToSearchResult")
                } else {
                    searchResultsBackButtonRequester.safeRequestFocusWithRetry("DetailToSearchEmpty")
                }
            } else {
                gridFocusRequester.safeRequestFocusWithRetry("DetailToGrid")
            }
        }
    }

    val performSearch = { query: String ->
        safeHouseRequester.safeRequestFocus("EscapeToSafeHouse_Search")
        keyboardController?.hide()
        onExecuteSearch(query)
        scope.launch {
            awaitNextFrame()
            isSearchBarVisible = false
        }
    }

    val handleBackFromSearchResults = {
        safeHouseRequester.safeRequestFocus("EscapeToSafeHouse_Back")
        onClearSearch()
    }

    val closeSearchBar: () -> Unit = {
        isSearchBarVisible = false
        scope.launch {
            if (!searchButtonRequester.safeRequestFocusWithRetry(
                    tag = "SearchClose",
                    maxRetries = 2,
                    delayMillis = 50
                )
            ) {
                gridFocusRequester.safeRequestFocusWithRetry("SearchCloseFallback")
            }
        }
    }

    LaunchedEffect(isSearchBarVisible) {
        if (isSearchBarVisible) {
            awaitNextFrame()
            searchInputFocusRequester.safeRequestFocus("EpgSearchOpen")
        }
    }

    LaunchedEffect(activeSearchQuery) {
        if (activeSearchQuery.isNotEmpty()) {
            wasSearching = true
        } else if (activeSearchQuery.isEmpty() && wasSearching) {
            awaitNextFrame()
            if (!searchButtonRequester.safeRequestFocusWithRetry(
                    tag = "BackFromSearch",
                    maxRetries = 4,
                    delayMillis = 50
                )
            ) {
                gridFocusRequester.safeRequestFocusWithRetry("BackFromSearchFallback")
            }
            wasSearching = false
        }
    }

    LaunchedEffect(isSearching, activeSearchQuery) {
        if (activeSearchQuery.isNotEmpty()) {
            if (isSearching) {
                awaitNextFrame()
                searchResultsBackButtonRequester.safeRequestFocusWithRetry("Searching_BackBtn")
            } else {
                awaitNextFrame()
                if (searchResults.isNotEmpty()) {
                    searchResultsListRequester.safeRequestFocusWithRetry("SearchResults_List")
                } else {
                    searchResultsBackButtonRequester.safeRequestFocusWithRetry("SearchResults_Empty")
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {

        Box(
            modifier = Modifier
                .size(1.dp)
                .alpha(0f)
                .focusRequester(safeHouseRequester)
                .focusProperties {
                    up = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                    left = FocusRequester.Cancel
                    right = FocusRequester.Cancel
                }
                .focusable()
        )

        Box(modifier = Modifier.fillMaxSize()) {
            if (activeSearchQuery.isEmpty()) {
                ModernEpgCanvasEngine_Smooth(
                    uiState = uiState,
                    logoUrls = logoUrls,
                    onProgramSelected = { onProgramSelected(it) },
                    topTabFocusRequester = topBarFocusRequester ?: mainTabFocusRequester,
                    mainTabFocusRequester = mainTabFocusRequester,
                    headerFocusRequester = headerFocusRequester,
                    jumpButtonFocusRequester = jumpButtonRequester,
                    searchButtonFocusRequester = searchButtonRequester,
                    gridFocusRequester = gridFocusRequester,
                    currentType = currentType,
                    onTypeChanged = onTypeChanged,
                    availableTypes = availableTypes,
                    onEpgJumpMenuStateChanged = onJumpMenuStateChanged,
                    onSearchClick = { isSearchBarVisible = true },
                    onContentReady = onContentReady,
                    restoreChannelId = restoreChannelId,
                    reserves = reserves,
                    onUpdateTargetTime = onUpdateTargetTime,
                    onRequestJumpToNow = {
                        scope.launch {
                            isInternalJumping = true
                            val now = OffsetDateTime.now()
                            onUpdateTargetTime(now)

                            withTimeoutOrNull(400L) {
                                snapshotFlow { latestUiState }
                                    .drop(1)
                                    .first { it is EpgUiState.Success }
                            }
                            awaitNextFrame()
                            gridFocusRequester.safeRequestFocusWithRetry("EpgNav_JumpNow")
                            isInternalJumping = false
                        }
                    },
                    timeFormat = timeFormat
                )
            } else {
                BackHandler(enabled = true) { handleBackFromSearchResults() }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.background)
                        .onKeyEvent { event ->
                            if (event.key == Key.Back || event.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_BACK) {
                                if (event.type == KeyEventType.KeyDown) return@onKeyEvent true
                                if (event.type == KeyEventType.KeyUp) {
                                    if (!event.nativeKeyEvent.isCanceled) handleBackFromSearchResults()
                                    return@onKeyEvent true
                                }
                            }
                            false
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 28.dp, end = 28.dp, top = 20.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { handleBackFromSearchResults() },
                            modifier = Modifier
                                .focusRequester(searchResultsBackButtonRequester)
                                .focusProperties {
                                    up = mainTabFocusRequester
                                    left = mainTabFocusRequester
                                    down = searchResultsListRequester
                                },
                            colors = IconButtonDefaults.colors(
                                containerColor = colors.surface.copy(alpha = 0.5f),
                                contentColor = colors.textPrimary,
                                focusedContainerColor = colors.textPrimary,
                                focusedContentColor = if (colors.isDark) Color.Black else Color.White
                            )
                        ) {
                            Icon(Icons.Default.ArrowBack, stringResource(R.string.epg_more_18))
                        }

                        Spacer(Modifier.width(16.dp))

                        Column {
                            Text(
                                text = stringResource(R.string.epg_more_19),
                                style = MaterialTheme.typography.headlineSmall,
                                color = colors.textPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(R.string.epg_search_query, activeSearchQuery),
                                fontSize = 13.sp,
                                color = colors.accent
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        EpgSearchResultsScreen(
                            searchResults = searchResults,
                            isSearching = isSearching,
                            reserves = reserves,
                            onProgramClick = { onProgramSelected(it) },
                            listFocusRequester = searchResultsListRequester,
                            backButtonFocusRequester = searchResultsBackButtonRequester,
                            timeFormat = timeFormat
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isSearchBarVisible,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier
                .zIndex(20f)
                .align(Alignment.TopCenter)
        ) {
            BackHandler(enabled = true) {
                closeSearchBar()
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onKeyEvent { event ->
                        if (event.key == Key.Back || event.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_BACK) {
                            if (event.type == KeyEventType.KeyDown) return@onKeyEvent true
                            if (event.type == KeyEventType.KeyUp) {
                                if (!event.nativeKeyEvent.isCanceled) closeSearchBar()
                                return@onKeyEvent true
                            }
                        }
                        false
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .background(colors.background.copy(alpha = 0.95f))
                        .padding(horizontal = 28.dp, vertical = 12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { closeSearchBar() },
                            modifier = Modifier
                                .focusRequester(searchCloseButtonFocusRequester)
                                .focusProperties {
                                    up = topBarFocusRequester ?: mainTabFocusRequester
                                    left = mainTabFocusRequester
                                },
                            colors = IconButtonDefaults.colors(
                                containerColor = colors.surface.copy(alpha = 0.5f),
                                contentColor = colors.textPrimary,
                                focusedContainerColor = colors.textPrimary,
                                focusedContentColor = if (colors.isDark) Color.Black else Color.White
                            )
                        ) {
                            Icon(Icons.Default.ArrowBack, stringResource(R.string.epg_more_20))
                        }

                        Spacer(Modifier.width(16.dp))

                        Surface(
                            onClick = {
                                innerTextFieldFocusRequester.safeRequestFocus("TextFieldClick")
                                keyboardController?.show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .focusRequester(searchInputFocusRequester)
                                .onFocusChanged {
                                    isSearchInputFocused = it.isFocused || it.hasFocus
                                }
                                .focusProperties {
                                    up = FocusRequester.Cancel
                                    left = searchCloseButtonFocusRequester
                                    down =
                                        if (searchHistory.isNotEmpty()) historyFirstItemFocusRequester else FocusRequester.Cancel
                                },
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = colors.textPrimary.copy(alpha = 0.1f),
                                focusedContainerColor = colors.textPrimary.copy(alpha = 0.15f)
                            ),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.0f),
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(
                                    BorderStroke(
                                        1.dp,
                                        colors.textPrimary.copy(alpha = 0.3f)
                                    )
                                ),
                                focusedBorder = Border(BorderStroke(2.dp, colors.accent))
                            )
                        ) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp)
                            ) {
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = onSearchQueryChange,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(innerTextFieldFocusRequester),
                                    textStyle = TextStyle(
                                        color = colors.textPrimary,
                                        fontSize = 18.sp
                                    ),
                                    cursorBrush = SolidColor(colors.textPrimary),
                                    singleLine = true,
                                    maxLines = 1,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = {
                                        performSearch(
                                            searchQuery
                                        )
                                    }),
                                    decorationBox = { innerTextField ->
                                        if (searchQuery.isEmpty()) {
                                            Text(
                                                text = stringResource(R.string.epg_more_21),
                                                color = colors.textSecondary.copy(alpha = 0.6f),
                                                fontSize = 16.sp
                                            )
                                        }
                                        innerTextField()
                                    }
                                )
                            }
                        }

                        Spacer(Modifier.width(16.dp))

                        IconButton(
                            onClick = { performSearch(searchQuery) },
                            modifier = Modifier.focusProperties {
                                up = FocusRequester.Cancel; right = FocusRequester.Cancel
                            },
                            colors = IconButtonDefaults.colors(
                                containerColor = colors.surface.copy(alpha = 0.5f),
                                contentColor = colors.textPrimary,
                                focusedContainerColor = colors.textPrimary,
                                focusedContentColor = if (colors.isDark) Color.Black else Color.White
                            )
                        ) {
                            Icon(Icons.Default.Search, stringResource(R.string.epg_more_22))
                        }
                    }
                }

                if ((isSearchInputFocused || isHistoryFocused) && searchHistory.isNotEmpty()) {
                    RecordSearchHistoryDropdown(
                        limitedHistory = searchHistory,
                        historyListFocusRequester = historyListFocusRequester,
                        historyFirstItemFocusRequester = historyFirstItemFocusRequester,
                        searchInputFocusRequester = searchInputFocusRequester,
                        firstItemFocusRequester = searchCloseButtonFocusRequester,
                        onExecuteSearch = {
                            onSearchQueryChange(it)
                            performSearch(it)
                        },
                        onFocusChanged = { isHistoryFocused = it },
                        modifier = Modifier
                            .zIndex(150f)
                            .padding(top = 60.dp, start = 84.dp, end = 84.dp)
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = isJumpMenuOpen, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.zIndex(10f)
        ) {
            val now = remember { OffsetDateTime.now() }
            // ★ 修正: ジャンプメニューを開く際、現在フォーカスしている時間を初期値として渡す
            val initialTime =
                remember(isJumpMenuOpen) { epgViewModel.lastFocusedTime ?: OffsetDateTime.now() }

            EpgJumpMenu(
                dates = remember(now) { List(7) { now.plusDays(it.toLong()) } },
                initialTime = initialTime, // ★ 修正: これにより開いた瞬間から見ている時間帯に合う
                timeFormat = timeFormat,
                onSelect = { selectedTime ->
                    scope.launch {
                        isInternalJumping = true
                        onJumpMenuStateChanged(false)

                        onUpdateTargetTime(selectedTime)

                        withTimeoutOrNull(400L) {
                            snapshotFlow { latestUiState }
                                .drop(1)
                                .first { it is EpgUiState.Success }
                        }
                        awaitNextFrame()
                        gridFocusRequester.safeRequestFocusWithRetry("EpgNav_JumpSelect")
                        isInternalJumping = false
                    }
                },
                onDismiss = {
                    onJumpMenuStateChanged(false)
                }
            )
        }
    }
}
