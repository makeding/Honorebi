@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video

import com.beeregg2001.komorebi.common.libraryFailureMessage
import com.beeregg2001.komorebi.data.model.RecordCategory
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.tv.material3.Button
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.home.SeriesJumpTarget
import com.beeregg2001.komorebi.ui.components.CardActionDialog
import com.beeregg2001.komorebi.ui.components.CardActionItem
import com.beeregg2001.komorebi.ui.components.CardActionRole
import com.beeregg2001.komorebi.ui.home.resolveSeriesJumpTarget
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.video.components.*
import com.beeregg2001.komorebi.viewmodel.RecordSortOrder
import com.beeregg2001.komorebi.viewmodel.RecordSortType
import com.beeregg2001.komorebi.viewmodel.RecordViewModel
import com.beeregg2001.komorebi.viewmodel.SeriesInfo
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@androidx.annotation.OptIn(UnstableApi::class)
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun RecordListScreen(
    viewModel: RecordViewModel = hiltViewModel(),
    settingViewModel: SettingsViewModel = hiltViewModel(),
    konomiIp: String,
    konomiPort: String,
    customTitle: String? = null,
    onProgramClick: (RecordedProgram, Double?) -> Unit,
    onBack: () -> Unit,
    onOfflineSelect: (() -> Unit)? = null,
    isFromVideoTabSearch: Boolean = false,
    isReturningFromPlayer: Boolean = false,
    lastPlayedProgramId: Int? = null,
    onReturnFocusConsumed: () -> Unit = {},
    timeFormat: String = "24H",
    autoReserveKeywords: List<String> = emptyList(),
    onAutoReserveClick: (RecordedProgram) -> Unit = {},
    aiFocusReturnTick: Int = 0,
    onAiReturnConsumed: () -> Unit = {}
) {
    val colors = KomorebiTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val syncProgress by viewModel.syncProgress.collectAsStateWithLifecycle()

    if (syncProgress.isInitialSyncPhase) {
        val blockFocusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(100); blockFocusRequester.safeRequestFocus("InitialSyncBlock") }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .focusRequester(blockFocusRequester)
                .focusable(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                if (onOfflineSelect != null) {
                    Button(onClick = onOfflineSelect) { Text(stringResource(R.string.offline_tv_title)) }
                }
                CircularProgressIndicator(
                    color = colors.accent,
                    modifier = Modifier.size(64.dp),
                    strokeWidth = 6.dp
                )
                Text(
                    text = stringResource(R.string.video_ui_dd6e2602490d),
                    color = colors.textPrimary,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    colors = SurfaceDefaults.colors(containerColor = colors.surface.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        if (syncProgress.total > 0) {
                            Text(
                                text = stringResource(R.string.video_sync_progress_total, syncProgress.current, syncProgress.total),
                                color = colors.textSecondary,
                                style = MaterialTheme.typography.titleMedium
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.video_sync_progress, syncProgress.current),
                                color = colors.textSecondary,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.video_sync_explanation),
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.bodyLarge,
                            textAlign = TextAlign.Center,
                            lineHeight = 24.sp
                        )
                    }
                }
            }
        }
        return
    }

    val pagedRecordings = viewModel.pagedRecordings.collectAsLazyPagingItems()
    val recoveryVersion by viewModel.recoveryVersion.collectAsStateWithLifecycle()
    var observedRecoveryVersion by remember { mutableIntStateOf(recoveryVersion) }
    LaunchedEffect(recoveryVersion) {
        if (observedRecoveryVersion != recoveryVersion) {
            observedRecoveryVersion = recoveryVersion
            pagedRecordings.refresh()
            viewModel.refreshIndexesAfterRecovery()
        }
    }
    val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
    val groupedChannels by viewModel.groupedChannels.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val selectedGenre by viewModel.selectedGenre.collectAsStateWithLifecycle()
    val selectedDay by viewModel.selectedDay.collectAsStateWithLifecycle()
    val availableGenres by viewModel.availableGenres.collectAsStateWithLifecycle()
    val groupedSeries by viewModel.groupedSeries.collectAsStateWithLifecycle()
    val expandedSeries by viewModel.expandedSeries.collectAsStateWithLifecycle()

    // ★ 追加: ViewModelからソート状態を取得
    val sortType by viewModel.sortType.collectAsStateWithLifecycle()
    val sortOrder by viewModel.sortOrder.collectAsStateWithLifecycle()

    val isSeriesLoading by viewModel.isSeriesLoading.collectAsStateWithLifecycle()
    val seriesError by viewModel.seriesError.collectAsStateWithLifecycle()
    val mylistEntries by viewModel.mylistEntries.collectAsStateWithLifecycle()
    val mylistProgramIds = remember(mylistEntries) {
        mylistEntries.filter { it.type == "RecordedProgram" }.map { it.id }.toSet()
    }
    val mylistPrograms by viewModel.mylistPrograms.collectAsStateWithLifecycle()
    val backendType by settingViewModel.backendType.collectAsStateWithLifecycle()
    var actionMenuProgram by remember { mutableStateOf<RecordedProgram?>(null) }
    val isMylistLoading by viewModel.isMylistLoading.collectAsStateWithLifecycle()
    val mylistError by viewModel.mylistError.collectAsStateWithLifecycle()
    val captures by viewModel.captures.collectAsStateWithLifecycle()
    val capturePrograms by viewModel.capturePrograms.collectAsStateWithLifecycle()
    val captureAlbums by viewModel.captureAlbums.collectAsStateWithLifecycle()
    val captureTags by viewModel.captureTags.collectAsStateWithLifecycle()
    val selectedCaptureProgramId by viewModel.selectedCaptureProgramId.collectAsStateWithLifecycle()
    val captureFavoriteOnly by viewModel.captureFavoriteOnly.collectAsStateWithLifecycle()
    val selectedCaptureTagId by viewModel.selectedCaptureTagId.collectAsStateWithLifecycle()
    val captureSearchQuery by viewModel.captureSearchQuery.collectAsStateWithLifecycle()
    val capturesNextCursor by viewModel.capturesNextCursor.collectAsStateWithLifecycle()
    val isLoadingMoreCaptures by viewModel.isLoadingMoreCaptures.collectAsStateWithLifecycle()
    val isCapturesLoading by viewModel.isCapturesLoading.collectAsStateWithLifecycle()
    val capturesError by viewModel.capturesError.collectAsStateWithLifecycle()
    val retryRequester = remember { FocusRequester() }
    val activeSearchQuery by viewModel.activeSearchQuery.collectAsStateWithLifecycle()
    val activeSeriesTitle by viewModel.activeSeriesTitle.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isListView by viewModel.isListView.collectAsStateWithLifecycle()
    val activeSeriesId = activeSearchQuery.takeIf { it.startsWith("series:") }
        ?.removePrefix("series:")
        ?.toIntOrNull()
    val showOnAirSeriesDetail = selectedCategory == RecordCategory.ALL && activeSeriesId != null
    val onAirViewModel: com.beeregg2001.komorebi.viewmodel.OnAirViewModel = hiltViewModel()
    val onAirState by onAirViewModel.uiState.collectAsStateWithLifecycle()
    val showBangumiChineseInfo by onAirViewModel.showBangumiChineseInfo.collectAsStateWithLifecycle()
    var onAirReturnCell by remember(activeSeriesId) { mutableStateOf<String?>(null) }
    LaunchedEffect(activeSeriesId, showOnAirSeriesDetail) {
        if (showOnAirSeriesDetail && activeSeriesId != null) {
            onAirViewModel.expandSeries(activeSeriesId)
        }
    }
    LaunchedEffect(isReturningFromPlayer, showOnAirSeriesDetail) {
        if (isReturningFromPlayer && showOnAirSeriesDetail) {
            onAirReturnCell = onAirState.focusedEpisodeCellKey
        }
    }
    val selectedSeriesGenre by viewModel.selectedSeriesGenre.collectAsStateWithLifecycle()
    val programDetail by viewModel.programDetail.collectAsStateWithLifecycle()
    val isRecLoading by viewModel.isRecordingLoading.collectAsStateWithLifecycle()

    val menuState = rememberRecordListMenuState()
    val focuses = rememberRecordListFocusRequesters()
    val ticketManager = rememberFocusTicketManager()

    var focusedProgram by remember { mutableStateOf<RecordedProgram?>(null) }
    var focusedSeries by remember { mutableStateOf<SeriesInfo?>(null) }
    var savedFocusProgramId by remember { mutableStateOf<Int?>(null) }

    var lastKnownFocusedId by remember { mutableStateOf<Int?>(null) }

    val paneTransitionState =
        remember { MutableTransitionState(false) }.apply { targetState = menuState.isPaneOpen }

    val lifecycleOwner = LocalLifecycleOwner.current
    // ★ 修正: LifecycleEventObserver は状態変化で再起動しないため、ON_RESUME 内で
    // 参照する値は rememberUpdatedState 経由で最新を読む。
    val currentCategory by rememberUpdatedState(selectedCategory)
    val currentIsReturningFromPlayer by rememberUpdatedState(isReturningFromPlayer)
    val currentLastPlayedProgramId by rememberUpdatedState(lastPlayedProgramId)
    val currentPagedRecordings by rememberUpdatedState(pagedRecordings)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && currentCategory == RecordCategory.UNWATCHED) {
                if (currentIsReturningFromPlayer) {
                    // ★ 修正: 再生からの復帰が保留中の場合は、refresh + LIST_TOP が
                    // 復帰先のスクロール位置とフォーカスを破壊するため発行しない。
                    // 代わりに最後に再生した番組へ TARGET_ID で復帰する
                    // (ON_RESUME 直後の初回フォーカス要求パスと同じ方式)。
                    if (currentLastPlayedProgramId != null) {
                        ticketManager.issue(FocusTicket.TARGET_ID, currentLastPlayedProgramId)
                        onReturnFocusConsumed()
                    }
                } else {
                    focuses.navPane.safeRequestFocus("RetreatToNav")
                    currentPagedRecordings.refresh()
                    ticketManager.issue(FocusTicket.LIST_TOP)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val seriesFallback = stringResource(R.string.video_category_series_short)
    val resolvedSeriesTitle = remember(activeSearchQuery, activeSeriesTitle, groupedSeries, seriesFallback) {
        val seriesId = activeSearchQuery.takeIf { it.startsWith("series:") }
            ?.removePrefix("series:")
            ?.toIntOrNull()
        if (seriesId == null) null
        else activeSeriesTitle
            ?: groupedSeries.values.flatten().firstOrNull { it.seriesId == seriesId }?.displayTitle
            ?: seriesFallback
    }

    val seriesGenreTitle = selectedSeriesGenre
    val genreTitle = selectedGenre
    val dayTitle = selectedDay
    val currentDisplayTitle = when (selectedCategory) {
        RecordCategory.ALL -> customTitle ?: resolvedSeriesTitle ?: stringResource(R.string.video_record_list)
        RecordCategory.UNWATCHED -> stringResource(R.string.video_unwatched_record_list)
        RecordCategory.MYLIST -> stringResource(R.string.video_category_mylist)
        RecordCategory.CAPTURES -> stringResource(R.string.video_category_captures)
        RecordCategory.SERIES -> if (!seriesGenreTitle.isNullOrEmpty()) stringResource(R.string.video_genre_series_list, seriesGenreTitle) else stringResource(R.string.video_series_list)
        RecordCategory.GENRE -> if (!genreTitle.isNullOrEmpty()) stringResource(R.string.video_named_record_list, genreTitle) else stringResource(R.string.video_genre_record_list)
        RecordCategory.TIME -> if (!dayTitle.isNullOrEmpty()) stringResource(R.string.video_named_record_list, dayTitle) else stringResource(R.string.video_day_record_list)
        RecordCategory.CHANNEL -> stringResource(R.string.video_channel_record_list)
        else -> customTitle ?: stringResource(R.string.video_record_list)
    }

    // ★ 修正: ソート状態の変更時にリストを再構築させるため stateKey に追加
    val stateKey = remember(
        selectedCategory,
        selectedGenre,
        selectedDay,
        selectedSeriesGenre,
        activeSearchQuery,
        sortType,
        sortOrder,
        ticketManager.forceResetTick
    ) {
        "${selectedCategory.name}_${selectedGenre}_${selectedDay}_${selectedSeriesGenre}_${activeSearchQuery}_${sortType}_${sortOrder}_${ticketManager.forceResetTick}"
    }

    val listState = remember(stateKey) { LazyListState() }
    val gridState = remember(stateKey) { LazyGridState() }
    val seriesListState = remember(stateKey) { LazyListState() }

    val isListFirstItemReady by remember(
        selectedCategory, isListView, pagedRecordings.itemCount, groupedSeries
    ) {
        derivedStateOf {
            if (isListView) {
                if (selectedCategory == RecordCategory.SERIES) seriesListState.layoutInfo.visibleItemsInfo.isNotEmpty()
                else listState.layoutInfo.visibleItemsInfo.isNotEmpty()
            } else gridState.layoutInfo.visibleItemsInfo.isNotEmpty()
        }
    }

    val isCategoryImplemented = remember(selectedCategory) {
        selectedCategory == RecordCategory.ALL ||
            selectedCategory == RecordCategory.UNWATCHED ||
            selectedCategory == RecordCategory.MYLIST ||
            selectedCategory == RecordCategory.CAPTURES ||
            selectedCategory == RecordCategory.GENRE ||
            selectedCategory == RecordCategory.SERIES ||
            selectedCategory == RecordCategory.CHANNEL ||
            selectedCategory == RecordCategory.TIME
    }

    val hasContent by remember(
        selectedCategory,
        pagedRecordings.itemCount,
        groupedSeries,
        selectedSeriesGenre,
        mylistPrograms,
        captures,
        isCategoryImplemented
    ) {
        derivedStateOf {
            if (!isCategoryImplemented) false
            else {
                when (selectedCategory) {
                    RecordCategory.SERIES -> (if (!selectedSeriesGenre.isNullOrEmpty()) groupedSeries[selectedSeriesGenre]
                        ?: emptyList() else groupedSeries.values.flatten()).isNotEmpty()
                    RecordCategory.MYLIST -> mylistPrograms.isNotEmpty()
                    RecordCategory.CAPTURES -> captures.isNotEmpty()
                    else -> pagedRecordings.itemCount > 0
                }
            }
        }
    }

    val isLoadingAny by remember(
        isRecLoading, isSeriesLoading, isMylistLoading, isCapturesLoading, pagedRecordings.loadState.refresh
    ) {
        derivedStateOf {
            isRecLoading || isSeriesLoading || isMylistLoading || isCapturesLoading ||
                pagedRecordings.loadState.refresh is LoadState.Loading
        }
    }

    val loadFailure = when (selectedCategory) {
        RecordCategory.SERIES -> seriesError
        RecordCategory.MYLIST -> mylistError?.message
        RecordCategory.CAPTURES -> capturesError?.message
        else -> {
            ((pagedRecordings.loadState.refresh as? LoadState.Error)?.error
                ?: (pagedRecordings.loadState.append as? LoadState.Error)?.error)?.let { libraryFailureMessage(context, it) }
        }
    }
    val feedbackLoading = when (selectedCategory) {
        RecordCategory.SERIES -> isSeriesLoading
        RecordCategory.MYLIST -> isMylistLoading
        RecordCategory.CAPTURES -> isCapturesLoading
        else -> pagedRecordings.loadState.refresh is LoadState.Loading || pagedRecordings.loadState.append is LoadState.Loading
    }

    var listContentDownRequester by remember { mutableStateOf<FocusRequester>(focuses.firstItem) }

    val topBarDownRequester = if (!hasContent && loadFailure != null) retryRequester else if (isListView && hasContent && isCategoryImplemented) {
        listContentDownRequester
    } else if (!isCategoryImplemented || !hasContent) {
        if (isListView) focuses.navPane else focuses.searchOpenButton
    } else {
        focuses.contentContainer
    }

    val isNavOverlayVisible = !isListView && menuState.isNavPaneOpen

    val currentTicket = ticketManager.currentTicket
    val requestGeneration = ticketManager.requestGeneration

    LaunchedEffect(aiFocusReturnTick) {
        if (aiFocusReturnTick > 0) {
            delay(400)

            if (lastKnownFocusedId != null) {
                ticketManager.issue(FocusTicket.TARGET_ID, lastKnownFocusedId)
            } else {
                ticketManager.issue(FocusTicket.LIST_TOP)
            }
            onAiReturnConsumed()
        }
    }

    LaunchedEffect(currentTicket, requestGeneration, isListFirstItemReady, hasContent, isLoadingAny, loadFailure) {
        when (currentTicket) {
            FocusTicket.LIST_TOP -> {
                if (hasContent && isListFirstItemReady && !isLoadingAny) {
                    delay(150)
                    ticketManager.restore(FocusTicket.LIST_TOP, requestGeneration, focuses.firstItem, "Ticket_LIST_TOP")
                } else if (!hasContent && !isLoadingAny) {
                    delay(150)
                    ticketManager.restore(FocusTicket.LIST_TOP, requestGeneration,
                        if (loadFailure != null) retryRequester else if (isListView) focuses.navPane else focuses.searchOpenButton, "Ticket_Empty")
                }
            }

            FocusTicket.TARGET_ID -> {
                if (!hasContent && !isLoadingAny && loadFailure != null) {
                    ticketManager.restore(FocusTicket.TARGET_ID, requestGeneration, retryRequester, "Ticket_FailedReturn")
                }
            }

            else -> {}
        }
    }

    LaunchedEffect(Unit) {
        if (menuState.isInitialFocusRequested) {
            if (isReturningFromPlayer && lastPlayedProgramId != null) {
                ticketManager.issue(FocusTicket.TARGET_ID, lastPlayedProgramId)
                onReturnFocusConsumed()
            } else {
                val initialTicketGeneration = ticketManager.requestGeneration
                delay(200)
                if (initialTicketGeneration > 0L || ticketManager.requestGeneration != initialTicketGeneration) {
                    // ON_RESUME or a user action already selected the destination.
                } else {
                    ticketManager.issue(FocusTicket.LIST_TOP)
                }
            }
            menuState.isInitialFocusRequested = false
        }
    }

    val executeSearch: (String) -> Unit = { query ->
        savedFocusProgramId = null
        focusedProgram = null
        focusedSeries = null
        lastKnownFocusedId = null
        viewModel.searchRecordings(query)
        menuState.isSearchBarVisible = false; menuState.isDetailActive = false
        ticketManager.issue(FocusTicket.LIST_TOP)
    }

    val handleCategorySelect: (RecordCategory) -> Unit = { category ->
        val isSameCategory = selectedCategory == category
        menuState.isSelectionMade = false
        savedFocusProgramId = null
        focusedProgram = null
        focusedSeries = null
        lastKnownFocusedId = null

        if (isSameCategory) {
            when (category) {
                RecordCategory.GENRE -> {
                    menuState.isGenrePaneOpen = true; ticketManager.issue(FocusTicket.PANE)
                }

                RecordCategory.CHANNEL -> {
                    menuState.isChannelPaneOpen = true; ticketManager.issue(FocusTicket.PANE)
                }

                RecordCategory.SERIES -> {
                    menuState.isSeriesGenrePaneOpen = true; ticketManager.issue(FocusTicket.PANE)
                }

                RecordCategory.TIME -> {
                    menuState.isDayPaneOpen = true; ticketManager.issue(FocusTicket.PANE)
                }

                else -> {
                    ticketManager.triggerHardReset()
                    pagedRecordings.refresh()
                    ticketManager.issue(FocusTicket.LIST_TOP)
                    menuState.isNavPaneOpen = false
                }
            }
        } else {
            focuses.loadingSafeHouse.safeRequestFocus("SafeHouse_CategoryChange")
            viewModel.updateCategory(category)

            if (!category.isPaneCategory) {
                menuState.isGenrePaneOpen = false; menuState.isChannelPaneOpen =
                    false; menuState.isSeriesGenrePaneOpen = false; menuState.isDayPaneOpen = false
                ticketManager.issue(FocusTicket.LIST_TOP)
                menuState.isNavPaneOpen = false
            } else {
                menuState.isGenrePaneOpen = (category == RecordCategory.GENRE)
                menuState.isChannelPaneOpen = (category == RecordCategory.CHANNEL)
                menuState.isSeriesGenrePaneOpen = (category == RecordCategory.SERIES)
                menuState.isDayPaneOpen = (category == RecordCategory.TIME)
                ticketManager.issue(FocusTicket.PANE)
            }
        }
    }

    val handleOpenNavPane = {
        if (selectedCategory == RecordCategory.SERIES) {
            savedFocusProgramId = focusedSeries?.representativeVideoId
        } else {
            savedFocusProgramId = focusedProgram?.id
        }
        menuState.isNavPaneOpen = true
        ticketManager.issue(FocusTicket.NAV_PANE)
    }

    val onRightKeyFromNav = {
        if (savedFocusProgramId != null) {
            ticketManager.issue(FocusTicket.TARGET_ID, savedFocusProgramId)
            savedFocusProgramId = null
        } else {
            ticketManager.issue(FocusTicket.LIST_TOP)
        }
    }

    val handleBackPress: () -> Unit = {
        when {
            expandedSeries.seriesId != null -> {
                val representativeId = focusedSeries?.representativeVideoId
                viewModel.collapseSeries()
                if (representativeId != null) ticketManager.issue(FocusTicket.TARGET_ID, representativeId)
            }
            menuState.isDetailActive -> {
                menuState.isDetailActive = false
                if (lastKnownFocusedId != null) {
                    ticketManager.issue(FocusTicket.TARGET_ID, lastKnownFocusedId)
                } else {
                    ticketManager.issue(FocusTicket.LIST_TOP)
                }
            }
            // ★ 追加: ソートメニューを閉じる処理
            menuState.isSortMenuOpen -> {
                menuState.isSortMenuOpen = false
                focuses.sortButton.safeRequestFocus("CloseSort")
            }

            menuState.isGenrePaneOpen -> {
                menuState.isGenrePaneOpen = false; ticketManager.issue(FocusTicket.NAV_PANE)
            }

            menuState.isChannelPaneOpen -> {
                menuState.isChannelPaneOpen = false; ticketManager.issue(FocusTicket.NAV_PANE)
            }

            menuState.isDayPaneOpen -> {
                menuState.isDayPaneOpen = false; ticketManager.issue(FocusTicket.NAV_PANE)
            }

            menuState.isSeriesGenrePaneOpen -> {
                menuState.isSeriesGenrePaneOpen = false; ticketManager.issue(FocusTicket.NAV_PANE)
            }

            menuState.isNavPaneOpen -> {
                menuState.isNavPaneOpen = false; onRightKeyFromNav()
            }

            menuState.isSearchBarVisible -> {
                menuState.isSearchBarVisible = false
                scope.launch {
                    delay(50)
                    if (activeSearchQuery.isNotEmpty()) focuses.contentContainer.safeRequestFocus("SearchHide")
                    else if (isListView) ticketManager.issue(FocusTicket.NAV_PANE)
                    else focuses.contentContainer.safeRequestFocus("SearchHideGrid")
                }
            }

            activeSearchQuery.isNotEmpty() -> {
                viewModel.clearSearch()
                ticketManager.issue(if (isListView && selectedCategory != RecordCategory.SERIES) FocusTicket.NAV_PANE else FocusTicket.LIST_TOP)
            }

            menuState.isBackButtonFocused -> onBack()
            isListView && !menuState.isNavFocused -> ticketManager.issue(FocusTicket.NAV_PANE)
            else -> onBack()
        }
    }

    BackHandler(enabled = true) { handleBackPress() }

    val contentStartPadding by animateDpAsState(
        targetValue = if (isListView && !menuState.isSearchBarVisible && activeSearchQuery.isEmpty()) 268.dp else 28.dp,
        animationSpec = tween(350, easing = FastOutSlowInEasing), label = "ContentStartPadding"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .size(1.dp)
                .alpha(0f)
                .focusRequester(focuses.loadingSafeHouse)
                .focusable()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 88.dp)
                .onKeyEvent { if (!paneTransitionState.isIdle) true else false }) {

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = contentStartPadding, bottom = 20.dp)
                    .focusProperties {
                        // ★ 修正: ソートメニューが開いている時は背後のフォーカスをブロック
                        if (menuState.isPaneOpen || menuState.isDetailActive || isNavOverlayVisible || menuState.isSortMenuOpen) {
                            up = FocusRequester.Cancel; down = FocusRequester.Cancel; left =
                                FocusRequester.Cancel; right = FocusRequester.Cancel
                        }
                    }) {

                Box(Modifier.fillMaxSize()) {
                    if (showOnAirSeriesDetail && activeSeriesId != null) {
                        val detail = onAirState.expanded?.takeIf { it.seriesId == activeSeriesId }
                            ?: com.beeregg2001.komorebi.viewmodel.OnAirExpandedSeries(
                                seriesId = activeSeriesId,
                                summaryStatus = com.beeregg2001.komorebi.viewmodel.OnAirLoadState.Loading,
                                programsStatus = com.beeregg2001.komorebi.viewmodel.OnAirLoadState.Loading,
                            )
                        val summary = detail.summary
                        val series = onAirState.series.firstOrNull { it.id == activeSeriesId }
                            ?: com.beeregg2001.komorebi.data.model.OnAirSeries(
                                id = activeSeriesId,
                                title = summary?.title ?: resolvedSeriesTitle ?: currentDisplayTitle,
                                thumbnailRecordedProgramIdsValue = summary?.thumbnailRecordedProgramIds
                                    ?: detail.programs.map { it.id }.take(1),
                                channelIdsValue = summary?.channelIds
                                    ?: detail.programs.mapNotNull { it.channel?.id }.distinct(),
                                recordedEpisodesCount = summary?.recordedProgramsCount ?: detail.programs.size,
                                weekday = 0,
                                broadcastTime = "",
                                latestBroadcastAt = detail.programs.firstOrNull()?.startTime.orEmpty(),
                            )
                        key(activeSeriesId) {
                            com.beeregg2001.komorebi.ui.onair.OnAirDetail(
                                series = series,
                                detail = detail,
                                state = onAirState,
                                viewModel = onAirViewModel,
                                ip = konomiIp,
                                port = konomiPort,
                                timeFormat = timeFormat,
                                showBangumiChineseInfo = showBangumiChineseInfo,
                                returnCell = onAirReturnCell,
                                waitingForPlayerReturn = isReturningFromPlayer,
                                onRestored = {
                                    onAirReturnCell = null
                                    onReturnFocusConsumed()
                                },
                                onProgram = { program -> onProgramClick(program, null) },
                                onBack = {
                                    onAirViewModel.collapseSeries()
                                    handleBackPress()
                                },
                                leftNavFocusRequester = focuses.navPane,
                                entryFocusRequester = focuses.firstItem,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp, vertical = 8.dp),
                            )
                        }
                    } else {
                    key(stateKey, isListView) {
                        if (isListView) {
                            when (selectedCategory) {
                                RecordCategory.MYLIST -> {
                                    RecordMylistContent(
                                        programs = mylistPrograms,
                                        konomiIp = konomiIp,
                                        konomiPort = konomiPort,
                                        timeFormat = timeFormat,
                                        gridState = gridState,
                                        firstItemFocusRequester = focuses.firstItem,
                                        backButtonFocusRequester = focuses.backButton,
                                        onOpenNavPane = handleOpenNavPane,
                                        onProgramClick = onProgramClick,
                                        onRemoveFromMylist = { viewModel.toggleMylist(it) },
                                        ticketManager = ticketManager,
                                        onFocusedItemChanged = {
                                            focusedProgram = it
                                            if (it != null) lastKnownFocusedId = it.id
                                        },
                                        onOpenSeries = { seriesId, title -> viewModel.openSeriesRecordings(seriesId, title) },
                                        onSeriesSearch = { query -> viewModel.searchRecordings(query) },
                                    )
                                }

                                RecordCategory.CAPTURES -> {
                                    RecordCapturesContent(
                                        captures = captures,
                                        capturePrograms = capturePrograms,
                                        captureAlbums = captureAlbums,
                                        captureTags = captureTags,
                                        selectedProgramId = selectedCaptureProgramId,
                                        favoriteOnly = captureFavoriteOnly,
                                        selectedTagId = selectedCaptureTagId,
                                        searchQuery = captureSearchQuery,
                                        hasMoreCaptures = capturesNextCursor != null,
                                        isLoadingMore = isLoadingMoreCaptures,
                                        timeFormat = timeFormat,
                                        gridState = gridState,
                                        firstItemFocusRequester = focuses.firstItem,
                                        resolveImageUrl = { cid, hash -> viewModel.getCaptureImageUrl(cid, hash) },
                                        onSelectProgram = { viewModel.selectCaptureProgram(it) },
                                        onToggleFavoriteFilter = { viewModel.toggleCaptureFavoriteFilter() },
                                        onSelectTag = { viewModel.selectCaptureTag(it) },
                                        onSearchQueryChange = { viewModel.setCaptureSearchQuery(it) },
                                        onResetFilters = { viewModel.resetCaptureFilters() },
                                        onLoadMore = { viewModel.loadMoreCaptures() },
                                        onToggleCaptureFavorite = { c, cb -> viewModel.toggleCaptureFavorite(c, cb) },
                                        onToggleCaptureTag = { c, tid, cb -> viewModel.toggleCaptureTag(c, tid, cb) },
                                        onCreateCaptureTag = { name, cid, cb -> viewModel.createCaptureTag(name, cid, cb) },
                                        onDeleteCapture = { cid, cb -> viewModel.deleteCapture(cid, cb) },
                                        onOpenNavPane = handleOpenNavPane,
                                    )
                                }

                                RecordCategory.SERIES -> {
                                    val list =
                                        if (!selectedSeriesGenre.isNullOrEmpty()) groupedSeries[selectedSeriesGenre]
                                            ?: emptyList() else groupedSeries.values.flatten()
                                    RecordSeriesContent(
                                        seriesList = list,
                                        konomiIp = konomiIp,
                                        konomiPort = konomiPort,
                                        expandedSeries = expandedSeries,
                                        onSeriesClick = { series -> series.seriesId?.let(viewModel::toggleSeries) },
                                        onProgramClick = onProgramClick,
                                        onOpenNavPane = handleOpenNavPane,
                                        isListView = true,
                                        firstItemFocusRequester = focuses.firstItem,
                                        contentContainerFocusRequester = focuses.contentContainer,
                                        searchInputFocusRequester = focuses.searchInput,
                                        backButtonFocusRequester = focuses.backButton,
                                        isSearchBarVisible = menuState.isSearchBarVisible,
                                        onBackPress = handleBackPress,
                                        listState = seriesListState,
                                        ticketManager = ticketManager,
                                        onFocusedSeriesChanged = {
                                            focusedSeries = it
                                            if (it != null) lastKnownFocusedId =
                                                it.representativeVideoId
                                        },
                                        onTopBarDownRequesterChanged = {
                                            listContentDownRequester = it
                                        }
                                    )
                                }

                                else -> {
                                    RecordListContent(
                                        pagedRecordings = pagedRecordings,
                                        konomiIp = konomiIp,
                                        konomiPort = konomiPort,
                                        isSearchBarVisible = menuState.isSearchBarVisible,
                                        isKeyboardActive = false,
                                        firstItemFocusRequester = focuses.firstItem,
                                        contentContainerFocusRequester = focuses.contentContainer,
                                        searchInputFocusRequester = focuses.searchInput,
                                        backButtonFocusRequester = focuses.backButton,
                                        onProgramClick = onProgramClick,
                                        onProgramLongClick = { actionMenuProgram = it },
                                        onSeriesSearch = { keyword ->
                                            executeSearch(keyword); focusedProgram?.id?.let {
                                            ticketManager.issue(
                                                FocusTicket.TARGET_ID,
                                                it
                                            )
                                        }
                                        },
                                        isDetailVisible = menuState.isDetailActive,
                                        onDetailStateChange = {
                                            menuState.isDetailActive = it
                                            if (!it) {
                                                if (lastKnownFocusedId != null) {
                                                    ticketManager.issue(FocusTicket.TARGET_ID, lastKnownFocusedId)
                                                } else {
                                                    ticketManager.issue(FocusTicket.LIST_TOP)
                                                }
                                            }
                                        },
                                        onBackPress = handleBackPress,
                                        ticketManager = ticketManager,
                                        listState = listState,
                                        fetchedProgramDetail = programDetail,
                                        onFetchDetail = { viewModel.fetchProgramDetail(it) },
                                        onClearDetail = { viewModel.clearProgramDetail() },
                                        onFocusedItemChanged = {
                                            focusedProgram = it
                                            if (it != null) lastKnownFocusedId = it.id
                                        },
                                        onOpenNavPane = handleOpenNavPane,
                                        onTopBarDownRequesterChanged = {
                                            listContentDownRequester = it
                                        },
                                        timeFormat = timeFormat,
                                        autoReserveKeywords = autoReserveKeywords,
                                        onAutoReserveClick = onAutoReserveClick,
                                        mylistProgramIds = mylistProgramIds,
                                        onToggleMylist = { viewModel.toggleMylist(it) },
                                    )
                                }
                            }
                        } else {
                            when (selectedCategory) {
                                RecordCategory.MYLIST -> {
                                    RecordMylistContent(
                                        programs = mylistPrograms,
                                        konomiIp = konomiIp,
                                        konomiPort = konomiPort,
                                        timeFormat = timeFormat,
                                        gridState = gridState,
                                        firstItemFocusRequester = focuses.firstItem,
                                        backButtonFocusRequester = focuses.backButton,
                                        onOpenNavPane = handleOpenNavPane,
                                        onProgramClick = onProgramClick,
                                        onRemoveFromMylist = { viewModel.toggleMylist(it) },
                                        ticketManager = ticketManager,
                                        onFocusedItemChanged = {
                                            focusedProgram = it
                                            if (it != null) lastKnownFocusedId = it.id
                                        },
                                        onOpenSeries = { seriesId, title -> viewModel.openSeriesRecordings(seriesId, title) },
                                        onSeriesSearch = { query -> viewModel.searchRecordings(query) },
                                    )
                                }

                                RecordCategory.CAPTURES -> {
                                    RecordCapturesContent(
                                        captures = captures,
                                        capturePrograms = capturePrograms,
                                        captureAlbums = captureAlbums,
                                        captureTags = captureTags,
                                        selectedProgramId = selectedCaptureProgramId,
                                        favoriteOnly = captureFavoriteOnly,
                                        selectedTagId = selectedCaptureTagId,
                                        searchQuery = captureSearchQuery,
                                        hasMoreCaptures = capturesNextCursor != null,
                                        isLoadingMore = isLoadingMoreCaptures,
                                        timeFormat = timeFormat,
                                        gridState = gridState,
                                        firstItemFocusRequester = focuses.firstItem,
                                        resolveImageUrl = { cid, hash -> viewModel.getCaptureImageUrl(cid, hash) },
                                        onSelectProgram = { viewModel.selectCaptureProgram(it) },
                                        onToggleFavoriteFilter = { viewModel.toggleCaptureFavoriteFilter() },
                                        onSelectTag = { viewModel.selectCaptureTag(it) },
                                        onSearchQueryChange = { viewModel.setCaptureSearchQuery(it) },
                                        onResetFilters = { viewModel.resetCaptureFilters() },
                                        onLoadMore = { viewModel.loadMoreCaptures() },
                                        onToggleCaptureFavorite = { c, cb -> viewModel.toggleCaptureFavorite(c, cb) },
                                        onToggleCaptureTag = { c, tid, cb -> viewModel.toggleCaptureTag(c, tid, cb) },
                                        onCreateCaptureTag = { name, cid, cb -> viewModel.createCaptureTag(name, cid, cb) },
                                        onDeleteCapture = { cid, cb -> viewModel.deleteCapture(cid, cb) },
                                        onOpenNavPane = handleOpenNavPane,
                                    )
                                }

                                RecordCategory.SERIES -> {
                                    val list =
                                        if (!selectedSeriesGenre.isNullOrEmpty()) groupedSeries[selectedSeriesGenre]
                                            ?: emptyList() else groupedSeries.values.flatten()
                                    RecordSeriesGridContent(
                                        seriesList = list,
                                        konomiIp = konomiIp,
                                        konomiPort = konomiPort,
                                        expandedSeries = expandedSeries,
                                        onSeriesClick = { series -> series.seriesId?.let(viewModel::toggleSeries) },
                                        onProgramClick = onProgramClick,
                                        onOpenNavPane = handleOpenNavPane,
                                        firstItemFocusRequester = focuses.firstItem,
                                        contentContainerFocusRequester = focuses.contentContainer,
                                        searchInputFocusRequester = focuses.searchInput,
                                        backButtonFocusRequester = focuses.backButton,
                                        isSearchBarVisible = menuState.isSearchBarVisible,
                                        onBackPress = handleBackPress,
                                        gridState = gridState,
                                        ticketManager = ticketManager,
                                        onFocusedSeriesChanged = {
                                            focusedSeries = it
                                            if (it != null) lastKnownFocusedId =
                                                it.representativeVideoId
                                        }
                                    )
                                }

                                else -> {
                                    RecordGridContent(
                                        pagedRecordings = pagedRecordings,
                                        konomiIp = konomiIp,
                                        konomiPort = konomiPort,
                                        gridState = gridState,
                                        isSearchBarVisible = menuState.isSearchBarVisible,
                                        isKeyboardActive = false,
                                        firstItemFocusRequester = focuses.firstItem,
                                        contentContainerFocusRequester = focuses.contentContainer,
                                        searchInputFocusRequester = focuses.searchInput,
                                        backButtonFocusRequester = focuses.backButton,
                                        onProgramClick = onProgramClick,
                                        onProgramLongClick = { actionMenuProgram = it },
                                        onOpenNavPane = handleOpenNavPane,
                                        ticketManager = ticketManager,
                                        onFocusedItemChanged = {
                                            focusedProgram = it
                                            if (it != null) lastKnownFocusedId = it.id
                                        }
                                    )
                                }
                            }
                        }
                    }
                    }

                }
                key(stateKey) {
                    LibraryFeedback(
                        hasContent = hasContent,
                        loading = feedbackLoading,
                        error = loadFailure,
                        failureTitle = stringResource(R.string.video_record_list_error),
                        emptyTitle = stringResource(if (activeSearchQuery.isNotEmpty()) R.string.video_no_matching_recordings else R.string.video_no_recordings),
                        retryRequester = retryRequester,
                        onRetry = {
                            if (selectedCategory == RecordCategory.SERIES) viewModel.retrySeries()
                            else pagedRecordings.retry()
                        },
                        onRecovery = {
                            if (hasContent) ticketManager.issue(FocusTicket.LIST_TOP)
                            else focuses.backButton.safeRequestFocus("RecordEmptyRecovery")
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .zIndex(5f)
                    .fillMaxSize()
            ) {
                RecordListOverlay(
                    menuState = menuState,
                    focuses = focuses,
                    ticketManager = ticketManager,
                    selectedCategory = selectedCategory,
                    availableGenres = availableGenres,
                    selectedGenre = selectedGenre,
                    groupedChannels = groupedChannels,
                    selectedDay = selectedDay,
                    groupedSeries = groupedSeries,
                    selectedSeriesGenre = selectedSeriesGenre,
                    isListView = isListView,
                    isSearchActive = activeSearchQuery.isNotEmpty() || menuState.isSearchBarVisible,
                    isNavOverlayVisible = isNavOverlayVisible,
                    paneTransitionState = paneTransitionState,
                    hasContent = hasContent,
                    onOfflineSelect = onOfflineSelect,
                    onCategorySelect = handleCategorySelect,
                    onGenreSelect = { viewModel.updateGenre(it) },
                    onChannelSelect = { viewModel.updateChannel(it) },
                    onDaySelect = { viewModel.updateDay(it) },
                    onSeriesGenreSelect = { viewModel.updateSeriesGenre(it) },
                    onRightKeyFromNav = onRightKeyFromNav
                )
            }

            // ★ 追加: 新しいソートメニューのオーバーレイ
            RecordSortMenuOverlay(
                isOpen = menuState.isSortMenuOpen,
                currentType = sortType,
                currentOrder = sortOrder,
                allowAdvancedSort = selectedCategory == RecordCategory.UNWATCHED,
                onClose = { handleBackPress() },
                onSelect = { newType, newOrder ->
                    viewModel.setSort(newType, newOrder)
                    pagedRecordings.refresh() // ソート条件が変わったらPagingをリフレッシュ
                    menuState.isSortMenuOpen = false
                    focuses.sortButton.safeRequestFocus("CloseSort")
                }
            )

            var reanalyzeChannelPicker by remember {
                mutableStateOf<Pair<RecordedProgram, List<com.beeregg2001.komorebi.data.model.VideoAvailableChannel>>?>(null)
            }
            val startReanalyze: (RecordedProgram, Int?) -> Unit = { targetProgram, serviceId ->
                Toast.makeText(
                    context,
                    context.getString(R.string.video_reanalyze_started),
                    Toast.LENGTH_SHORT,
                ).show()
                viewModel.reanalyzeVideo(targetProgram.id, serviceId) { result ->
                    if (result.isSuccess) {
                        pagedRecordings.refresh()
                        Toast.makeText(
                            context,
                            context.getString(R.string.video_reanalyze_completed),
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.video_reanalyze_failed),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }

            actionMenuProgram?.let { program ->
                val isTifBackend = backendType.equals("TIF", ignoreCase = true)
                val seriesTarget = if (!isTifBackend) {
                    resolveSeriesJumpTarget(
                        rawTitle = program.title,
                        explicitSeriesId = program.seriesId,
                        explicitSeriesName = program.seriesName,
                        groupedSeries = groupedSeries,
                    )
                } else {
                    null
                }
                val inMylist = program.id in mylistProgramIds
                val actions = buildList {
                    add(
                        CardActionItem(
                            id = "play",
                            label = if (program.playbackPosition > 5.0) {
                                stringResource(R.string.home_detail_5)
                            } else {
                                stringResource(R.string.home_detail_6)
                            },
                            icon = Icons.Default.PlayArrow,
                            role = CardActionRole.PRIMARY,
                            onClick = {
                                actionMenuProgram = null
                                onProgramClick(program, null)
                            },
                        )
                    )
                    if (seriesTarget != null) {
                        add(
                            CardActionItem(
                                id = "series",
                                label = if (seriesTarget is SeriesJumpTarget.BySeriesId) {
                                    stringResource(R.string.home_conditional_3)
                                } else {
                                    stringResource(R.string.home_conditional_4)
                                },
                                subtitle = seriesTarget.displayTitle,
                                icon = Icons.Default.VideoLibrary,
                                onClick = {
                                    actionMenuProgram = null
                                    when (seriesTarget) {
                                        is SeriesJumpTarget.BySeriesId -> {
                                            viewModel.openSeriesRecordings(
                                                seriesTarget.seriesId,
                                                seriesTarget.displayTitle,
                                            )
                                        }
                                        is SeriesJumpTarget.ByKeyword -> {
                                            executeSearch(seriesTarget.query)
                                        }
                                    }
                                },
                            )
                        )
                    }
                    val channelId = program.channel?.id?.takeIf { it.isNotBlank() }
                    if (channelId != null && !isTifBackend) {
                        add(
                            CardActionItem(
                                id = "channel_recordings",
                                label = stringResource(R.string.home_extra_1),
                                subtitle = program.channel?.name,
                                icon = Icons.Default.LiveTv,
                                onClick = {
                                    actionMenuProgram = null
                                    viewModel.updateChannel(channelId)
                                },
                            )
                        )
                    }
                    if (backendType == "KONOMITV") {
                        add(
                            CardActionItem(
                                id = "mylist",
                                label = if (inMylist) {
                                    stringResource(R.string.home_conditional_5)
                                } else {
                                    stringResource(R.string.home_conditional_6)
                                },
                                icon = if (inMylist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                onClick = {
                                    actionMenuProgram = null
                                    viewModel.toggleMylist(program)
                                    Toast.makeText(
                                        context,
                                        context.getString(
                                            if (inMylist) R.string.home_mylist_removed else R.string.home_mylist_added
                                        ),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                },
                            )
                        )
                        if (!program.isRecording && program.recordedVideo.status != "Recording") {
                            add(
                                CardActionItem(
                                    id = "reanalyze",
                                    label = stringResource(R.string.video_reanalyze_action),
                                    subtitle = stringResource(R.string.video_reanalyze_subtitle),
                                    icon = Icons.Default.Refresh,
                                    onClick = {
                                        actionMenuProgram = null
                                        viewModel.fetchVideoAvailableChannels(program.id) { channelsResult ->
                                            val channels = channelsResult.getOrDefault(emptyList())
                                            if (channels.size > 1) {
                                                reanalyzeChannelPicker = program to channels
                                            } else {
                                                startReanalyze(program, null)
                                            }
                                        }
                                    },
                                )
                            )
                        }
                    }
                }
                CardActionDialog(
                    title = program.title,
                    subtitle = program.channel?.name?.takeIf { it.isNotBlank() },
                    actions = actions,
                    onDismiss = {
                        actionMenuProgram = null
                        ticketManager.issue(FocusTicket.TARGET_ID, program.id)
                    },
                )
            }

            reanalyzeChannelPicker?.let { (program, channels) ->
                val pickerActions = buildList {
                    add(
                        CardActionItem(
                            id = "reanalyze_auto",
                            label = stringResource(R.string.video_reanalyze_channel_auto),
                            icon = Icons.Default.Refresh,
                            role = CardActionRole.PRIMARY,
                            onClick = {
                                reanalyzeChannelPicker = null
                                startReanalyze(program, null)
                            },
                        )
                    )
                    channels.forEach { ch ->
                        val subLabel = buildString {
                            if (ch.channelType.isNotBlank()) append(ch.channelType).append(" · ")
                            append("SID ").append(ch.serviceId)
                            if (ch.isSubchannel) append(" · ").append(context.getString(R.string.video_reanalyze_subchannel))
                        }
                        add(
                            CardActionItem(
                                id = "reanalyze_sid_${ch.serviceId}",
                                label = ch.channelName.ifBlank { "SID ${ch.serviceId}" },
                                subtitle = subLabel,
                                icon = Icons.Default.LiveTv,
                                onClick = {
                                    reanalyzeChannelPicker = null
                                    startReanalyze(program, ch.serviceId)
                                },
                            )
                        )
                    }
                }
                CardActionDialog(
                    title = stringResource(R.string.video_reanalyze_select_channel_title),
                    subtitle = program.title,
                    actions = pickerActions,
                    onDismiss = {
                        reanalyzeChannelPicker = null
                        ticketManager.issue(FocusTicket.TARGET_ID, program.id)
                    },
                )
            }
        }

        RecordScreenTopBar(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 20.dp)
                .zIndex(100f)
                .focusProperties {
                    up = FocusRequester.Cancel
                    // ★ 修正: ソートメニューが開いている時はTopBarのフォーカス移動をブロック
                    if (menuState.isPaneOpen || menuState.isDetailActive || isNavOverlayVisible || menuState.isSortMenuOpen) {
                        down = FocusRequester.Cancel; left = FocusRequester.Cancel; right =
                            FocusRequester.Cancel
                    }
                },
            isSearchBarVisible = menuState.isSearchBarVisible,
            searchQuery = searchQuery,
            activeSearchQuery = activeSearchQuery,
            currentDisplayTitle = currentDisplayTitle,
            searchHistory = searchHistory,
            hasHistory = searchHistory.isNotEmpty(),
            isListView = isListView,
            selectedCategory = selectedCategory, // ★ 追加
            searchCloseButtonFocusRequester = focuses.searchCloseButton,
            searchInputFocusRequester = focuses.searchInput,
            innerTextFieldFocusRequester = focuses.innerTextField,
            historyListFocusRequester = focuses.historyList,
            firstItemFocusRequester = topBarDownRequester,
            backButtonFocusRequester = focuses.backButton,
            searchOpenButtonFocusRequester = focuses.searchOpenButton,
            viewToggleButtonFocusRequester = focuses.viewToggleButton,
            sortButtonFocusRequester = focuses.sortButton, // ★ 追加
            onSearchQueryChange = { viewModel.updateSearchQuery(it) },
            onExecuteSearch = executeSearch,
            onBackPress = handleBackPress,
            onSearchOpen = { menuState.isSearchBarVisible = true },
            onViewToggle = {
                val nextListView = !isListView; viewModel.updateListView(nextListView)
                menuState.isNavPaneOpen = false; ticketManager.issue(FocusTicket.LIST_TOP)
            },
            onSortOpen = { menuState.isSortMenuOpen = true }, // ★ 追加
            onKeyboardActiveClick = { },
            onBackButtonFocusChanged = { menuState.isBackButtonFocused = it }
        )
    }
}

// =========================================================================================
// ★ 追加: 新しいソートメニューのオーバーレイと専用アイテムコンポーネント
// =========================================================================================
@OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun BoxScope.RecordSortMenuOverlay(
    isOpen: Boolean,
    currentType: RecordSortType,
    currentOrder: RecordSortOrder,
    allowAdvancedSort: Boolean,
    onClose: () -> Unit,
    onSelect: (RecordSortType, RecordSortOrder) -> Unit
) {
    val colors = KomorebiTheme.colors
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isOpen) {
        if (isOpen) {
            delay(150); try {
                focusRequester.requestFocus()
            } catch (e: Exception) {
            }
        }
    }

    androidx.compose.animation.AnimatedVisibility(
        visible = isOpen,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.zIndex(10f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
        )
    }

    androidx.compose.animation.AnimatedVisibility(
        visible = isOpen,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut(),
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .zIndex(11f)
    ) {
        Surface(
            modifier = Modifier
                .width(280.dp)
                .fillMaxHeight()
                .focusProperties { left = FocusRequester.Cancel; right = FocusRequester.Cancel }
                .onKeyEvent {
                    if (it.type == KeyEventType.KeyDown && (it.key == Key.DirectionLeft || it.key == Key.Back || it.key == Key.Escape)) {
                        onClose(); true
                    } else false
                },
            colors = SurfaceDefaults.colors(containerColor = colors.surface.copy(alpha = 0.98f)),
            shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
            border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.1f)))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowLeft,
                    contentDescription = null,
                    tint = colors.textPrimary.copy(alpha = 0.4f),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 4.dp)
                        .size(24.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 28.dp, top = 24.dp, end = 12.dp, bottom = 24.dp)
                        .graphicsLayer { clip = false },
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = stringResource(R.string.video_ui_c39159201743),
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 16.dp, start = 8.dp)
                    )

                    val options = buildList {
                        add(Triple(RecordSortType.DATE, RecordSortOrder.DESC, stringResource(R.string.video_sort_date_new)))
                        add(Triple(RecordSortType.DATE, RecordSortOrder.ASC, stringResource(R.string.video_sort_date_old)))
                        if (allowAdvancedSort) {
                            add(Triple(RecordSortType.TITLE, RecordSortOrder.ASC, stringResource(R.string.video_sort_name_asc)))
                            add(Triple(RecordSortType.TITLE, RecordSortOrder.DESC, stringResource(R.string.video_sort_name_desc)))
                            add(Triple(RecordSortType.DURATION, RecordSortOrder.DESC, stringResource(R.string.video_sort_duration_long)))
                            add(Triple(RecordSortType.DURATION, RecordSortOrder.ASC, stringResource(R.string.video_sort_duration_short)))
                        }
                    }

                    var isFirstItem = true
                    options.forEach { (type, order, label) ->
                        val isSelected = currentType == type && currentOrder == order
                        val reqModifier =
                            if (isSelected || (isFirstItem && !options.any { it.first == currentType && it.second == currentOrder })) {
                                isFirstItem = false
                                Modifier.focusRequester(focusRequester)
                            } else Modifier

                        SortMenuItem(
                            icon = if (isSelected) Icons.Default.Check else Icons.Default.Circle,
                            iconTint = if (isSelected) colors.accent else Color.Transparent,
                            label = label,
                            onClick = { onSelect(type, order) },
                            modifier = reqModifier
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SortMenuItem(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    iconTint: Color = Color.Unspecified,
    onClick: () -> Unit
) {
    val colors = KomorebiTheme.colors
    var isFocused by remember { mutableStateOf(false) }

    val inverseColor = if (colors.isDark) Color.Black else Color.White
    val contentColor = if (isFocused) inverseColor else colors.textPrimary

    val finalIconTint = when {
        iconTint == Color.Transparent -> Color.Transparent
        isFocused -> inverseColor
        iconTint != Color.Unspecified -> iconTint
        else -> colors.textPrimary
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .onFocusChanged { isFocused = it.isFocused },
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = colors.textPrimary,
            contentColor = colors.textPrimary,
            focusedContentColor = inverseColor
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(4.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(24.dp),
                tint = finalIconTint
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 13.sp,
                maxLines = 1,
                color = contentColor,
                modifier = Modifier.then(if (isFocused) Modifier.basicMarquee() else Modifier)
            )
        }
    }
}
