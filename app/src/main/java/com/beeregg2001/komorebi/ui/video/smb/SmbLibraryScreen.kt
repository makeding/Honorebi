package com.beeregg2001.komorebi.ui.video.smb

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.ui.focus.awaitNextFrame
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.ui.components.ignoreUnpairedConfirmKeyUp
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.video.*
import com.beeregg2001.komorebi.viewmodel.SmbSortOrder
import com.beeregg2001.komorebi.viewmodel.SmbSortType
import com.beeregg2001.komorebi.viewmodel.SmbViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val smbLastModifiedFormat = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss")

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun SmbLibraryScreen(
    onBack: () -> Unit,
    onFileClick: (SmbItem, Long, Boolean) -> Unit,
    viewModel: SmbViewModel = hiltViewModel(),
    isReturningFromPlayer: Boolean = false,
    lastPlayedPath: String? = null,
    onReturnFocusConsumed: () -> Unit = {}
) {
    val colors = KomorebiTheme.colors
    val scope = rememberCoroutineScope()

    val fileList by viewModel.fileList.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val activeSearchQuery by viewModel.activeSearchQuery.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()

    val sortType by viewModel.sortType.collectAsState()
    val sortOrder by viewModel.sortOrder.collectAsState()
    val displayFileList = remember(fileList, sortType, sortOrder) {
        if (sortType == SmbSortType.NAME) {
            SmbEpisodeResolver.sortByEpisode(fileList, ascending = sortOrder == SmbSortOrder.ASC)
        } else {
            fileList
        }
    }

    val pinnedFolders by viewModel.pinnedFolders.collectAsState()
    val noHistoryFolders by viewModel.noHistoryFolders.collectAsState()
    val smbHistoryByPath by viewModel.smbHistoryByPath.collectAsState()
    val drives by viewModel.drives.collectAsState()
    val currentPath by viewModel.currentPath.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val retryRequester = remember { FocusRequester() }

    val focuses = rememberRecordListFocusRequesters()
    val ticketManager = rememberFocusTicketManager()

    var isListView by remember { mutableStateOf(true) }
    var isRightMenuOpen by remember { mutableStateOf(false) }
    var isDetailOpen by remember { mutableStateOf(false) }
    var isSortMenuOpen by remember { mutableStateOf(false) }
    var selectedItemForMenu by remember { mutableStateOf<SmbItem?>(null) }
    var isLeftMenuOverlayOpen by remember { mutableStateOf(false) }
    var lastFocusedPath by remember { mutableStateOf<String?>(null) }

    var isSearchBarVisible by remember { mutableStateOf(false) }
    var isBackButtonFocused by remember { mutableStateOf(false) }
    val sortButtonRequester = remember { FocusRequester() }
    val historyFirstItemRequester = remember { FocusRequester() }

    val showToast = LocalShowToast.current

    val isAnyOverlayOpen =
        isRightMenuOpen || isDetailOpen || isLeftMenuOverlayOpen || isSortMenuOpen
    var topBarDownRequester by remember { mutableStateOf(focuses.firstItem) }

    LaunchedEffect(Unit) {
        if (isReturningFromPlayer && lastPlayedPath != null) {
            lastFocusedPath = lastPlayedPath
            viewModel.initSmb(lastPlayedPath)
            ticketManager.issue(FocusTicket.TARGET_ID, path = lastPlayedPath)
            onReturnFocusConsumed()
        } else {
            val rememberedDir = viewModel.lastDirectory()
            val rememberedItem = rememberedDir?.let { viewModel.focusedPathForDirectory(it) }
            viewModel.initSmb()
            if (rememberedItem != null) {
                lastFocusedPath = rememberedItem
                ticketManager.issue(FocusTicket.TARGET_ID, path = rememberedItem)
            } else {
                ticketManager.issue(FocusTicket.LIST_TOP)
            }
        }
    }

    LaunchedEffect(ticketManager.currentTicket, ticketManager.requestGeneration, isLoading, fileList.isEmpty(), errorMessage, currentPath) {
        val ticket = ticketManager.currentTicket
        if (!isLoading && currentPath.isNotBlank() && fileList.isEmpty() && (ticket == FocusTicket.LIST_TOP || ticket == FocusTicket.TARGET_ID)) {
            ticketManager.restore(ticket, ticketManager.requestGeneration,
                if (errorMessage != null) retryRequester else focuses.backButton, "SMB_Empty")
        }
    }

    val handleBackPress: () -> Unit = {
        when {
            isDetailOpen -> {
                isDetailOpen = false
                if (lastFocusedPath != null) ticketManager.issue(
                    FocusTicket.TARGET_ID,
                    path = lastFocusedPath
                )
            }

            isRightMenuOpen -> {
                isRightMenuOpen = false
                if (lastFocusedPath != null) ticketManager.issue(
                    FocusTicket.TARGET_ID,
                    path = lastFocusedPath
                )
            }

            isSortMenuOpen -> {
                isSortMenuOpen = false
                sortButtonRequester.safeRequestFocus("CloseSort")
            }

            isLeftMenuOverlayOpen -> {
                isLeftMenuOverlayOpen = false
                if (lastFocusedPath != null) ticketManager.issue(
                    FocusTicket.TARGET_ID,
                    path = lastFocusedPath
                )
            }

            isSearchBarVisible -> {
                isSearchBarVisible = false
                scope.launch {
                    awaitNextFrame()
                    if (activeSearchQuery.isNotEmpty()) focuses.contentContainer.safeRequestFocus("SearchHide")
                    else ticketManager.issue(FocusTicket.LIST_TOP)
                }
            }

            activeSearchQuery.isNotEmpty() -> {
                viewModel.clearSearch()
                ticketManager.issue(FocusTicket.LIST_TOP)
            }

            isBackButtonFocused -> onBack()
            else -> {
                focuses.loadingSafeHouse.safeRequestFocus("Back_SafeHouse")
                val exitedDirPath = currentPath.trimEnd('/') + "/"
                if (!viewModel.navigateUp()) {
                    onBack()
                } else {
                    val parentPath = viewModel.currentPath.value
                    val restoreTarget = viewModel.focusedPathForDirectory(parentPath) ?: exitedDirPath
                    lastFocusedPath = restoreTarget
                    ticketManager.issue(FocusTicket.TARGET_ID, path = restoreTarget)
                }
            }
        }
    }
    BackHandler { handleBackPress() }

    val displayTitle = remember(currentPath, drives) {
        if (currentPath == "smb://") "ファイルライブラリ (SMB)"
        else {
            val matchingDrive = drives.find { currentPath.startsWith(it.path) }
            if (matchingDrive != null) {
                val relativePath = currentPath.removePrefix(matchingDrive.path)
                if (relativePath.isEmpty()) matchingDrive.name
                else "${matchingDrive.name} - /$relativePath"
            } else currentPath.replace("smb://", "")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Box(
            modifier = Modifier
                .size(1.dp)
                .alpha(0f)
                .focusRequester(focuses.loadingSafeHouse)
                .focusable()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 88.dp)
        ) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (isListView) {
                    Box(
                        modifier = Modifier
                            .zIndex(2f)
                            .width(240.dp)
                            .fillMaxHeight()
                            .padding(start = 28.dp, bottom = 20.dp)
                    ) {
                        SmbNavigationPaneContent(
                            drives = drives,
                            pinnedFolders = pinnedFolders,
                            onFolderClick = { path ->
                                viewModel.loadDirectory(path)
                                ticketManager.issue(FocusTicket.LIST_TOP)
                            },
                            focuses = focuses,
                            isOverlay = false,
                            onRightKey = {
                                if (lastFocusedPath != null) ticketManager.issue(
                                    FocusTicket.TARGET_ID,
                                    path = lastFocusedPath
                                )
                                else ticketManager.issue(FocusTicket.LIST_TOP)
                            }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(
                            start = if (isListView) 16.dp else 28.dp,
                            end = 28.dp,
                            bottom = 20.dp
                        )
                        .focusProperties {
                            if (isAnyOverlayOpen) {
                                up = FocusRequester.Cancel; down = FocusRequester.Cancel
                                left = FocusRequester.Cancel; right = FocusRequester.Cancel
                            }
                        }
                ) {
                    Box(Modifier.fillMaxSize()) {
                        if (isListView) {
                            SmbListContent(
                                items = displayFileList,
                                historyByPath = smbHistoryByPath,
                                onItemClick = { item ->
                                    if (item.isDirectory) {
                                        viewModel.recordFocusedPath(currentPath, item.path)
                                        focuses.loadingSafeHouse.safeRequestFocus("DirClick")
                                        viewModel.loadDirectory(item.path)
                                        val savedChild = viewModel.focusedPathForDirectory(item.path)
                                        if (savedChild != null) {
                                            lastFocusedPath = savedChild
                                            ticketManager.issue(FocusTicket.TARGET_ID, path = savedChild)
                                        } else {
                                            ticketManager.issue(FocusTicket.LIST_TOP)
                                        }
                                    } else {
                                        viewModel.recordFocusedPath(currentPath, item.path)
                                        onFileClick(item, viewModel.resumePositionMs(item.path), true)
                                    }
                                },
                                focuses = focuses,
                                ticketManager = ticketManager,
                                onOpenRightMenu = { selectedItemForMenu = it; isRightMenuOpen = true },
                                onLeftKey = { if (!isAnyOverlayOpen) focuses.navPane.safeRequestFocus("MoveToNav") },
                                onFocusedItemChanged = {
                                    lastFocusedPath = it.path
                                    viewModel.recordFocusedPath(currentPath, it.path)
                                },
                                isMenuOpen = isAnyOverlayOpen,
                                onBackPress = { handleBackPress() },
                                onTopBarDownRequesterChanged = { topBarDownRequester = it }
                            )
                        } else {
                            SmbGridContent(
                                items = displayFileList,
                                historyByPath = smbHistoryByPath,
                                onItemClick = { item ->
                                    if (item.isDirectory) {
                                        viewModel.recordFocusedPath(currentPath, item.path)
                                        focuses.loadingSafeHouse.safeRequestFocus("GridDirClick")
                                        viewModel.loadDirectory(item.path)
                                        val savedChild = viewModel.focusedPathForDirectory(item.path)
                                        if (savedChild != null) {
                                            lastFocusedPath = savedChild
                                            ticketManager.issue(FocusTicket.TARGET_ID, path = savedChild)
                                        } else {
                                            ticketManager.issue(FocusTicket.LIST_TOP)
                                        }
                                    } else {
                                        viewModel.recordFocusedPath(currentPath, item.path)
                                        onFileClick(item, viewModel.resumePositionMs(item.path), true)
                                    }
                                },
                                focuses = focuses,
                                ticketManager = ticketManager,
                                onOpenRightMenu = { selectedItemForMenu = it; isRightMenuOpen = true },
                                onLeftKey = { if (!isAnyOverlayOpen) isLeftMenuOverlayOpen = true },
                                onFocusedItemChanged = {
                                    lastFocusedPath = it.path
                                    viewModel.recordFocusedPath(currentPath, it.path)
                                },
                                isMenuOpen = isAnyOverlayOpen,
                                onBackPress = { handleBackPress() },
                                onTopBarDownRequesterChanged = { topBarDownRequester = it }
                            )
                        }

                    }
                    key(currentPath, activeSearchQuery) {
                        LibraryFeedback(
                            hasContent = displayFileList.isNotEmpty(),
                            loading = isLoading,
                            error = errorMessage,
                            failureTitle = if (activeSearchQuery.isNotEmpty()) "ファイルを検索できませんでした" else "フォルダーを読み込めませんでした",
                            emptyTitle = if (activeSearchQuery.isNotEmpty()) "一致するファイルがありません" else "ファイルがありません",
                            retryRequester = retryRequester,
                            onRetry = viewModel::retryCurrentRequest,
                            onRecovery = {
                                if (displayFileList.isNotEmpty()) ticketManager.issue(FocusTicket.LIST_TOP)
                                else focuses.backButton.safeRequestFocus("SmbEmptyRecovery")
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }

        // ★ 修正: TopBarの zIndex を 100f から 5f に下げることで、詳細オーバーレイ(21f)に被らないようにする
        SmbTopBar(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 20.dp)
                .zIndex(5f)
                .focusProperties {
                    up = FocusRequester.Cancel
                    if (isAnyOverlayOpen) {
                        down = FocusRequester.Cancel; left = FocusRequester.Cancel; right =
                            FocusRequester.Cancel
                    }
                },
            isSearchBarVisible = isSearchBarVisible,
            searchQuery = searchQuery,
            activeSearchQuery = activeSearchQuery,
            currentDisplayTitle = displayTitle,
            searchHistory = searchHistory,
            hasHistory = searchHistory.isNotEmpty(),
            isListView = isListView,
            searchCloseButtonFocusRequester = focuses.searchCloseButton,
            searchInputFocusRequester = focuses.searchInput,
            innerTextFieldFocusRequester = focuses.innerTextField,
            historyListFocusRequester = focuses.historyList,
            historyFirstItemFocusRequester = historyFirstItemRequester,
            firstItemFocusRequester = if (fileList.isEmpty() && errorMessage != null) retryRequester else topBarDownRequester,
            backButtonFocusRequester = focuses.backButton,
            searchOpenButtonFocusRequester = focuses.searchOpenButton,
            viewToggleButtonFocusRequester = focuses.viewToggleButton,
            sortButtonFocusRequester = sortButtonRequester,
            onSearchQueryChange = { viewModel.updateSearchQuery(it) },
            onExecuteSearch = {
                viewModel.searchFiles(it)
                isSearchBarVisible = false
                ticketManager.issue(FocusTicket.LIST_TOP)
            },
            onBackPress = handleBackPress,
            onSearchOpen = { isSearchBarVisible = true },
            onViewToggle = { isListView = !isListView },
            onSortOpen = { isSortMenuOpen = true },
            onKeyboardActiveClick = { },
            onBackButtonFocusChanged = { isBackButtonFocused = it }
        )

        // --- オーバーレイ群 ---
        val selectedNoHistoryDirect = remember(selectedItemForMenu, noHistoryFolders) {
            selectedItemForMenu?.takeIf { it.isDirectory }
                ?.let { viewModel.isDirectNoHistoryFolder(it.path) } ?: false
        }
        val selectedNoHistoryEffective = remember(selectedItemForMenu, noHistoryFolders) {
            selectedItemForMenu?.takeIf { it.isDirectory }
                ?.let { viewModel.isHistoryDisabledForPath(it.path) } ?: false
        }
        val selectedResumePositionMs = remember(selectedItemForMenu, smbHistoryByPath) {
            selectedItemForMenu
                ?.takeUnless { it.isDirectory }
                ?.let { item ->
                    val sec = smbHistoryByPath[item.path]?.playbackPositionSec ?: 0.0
                    if (sec > 5.0) (sec * 1000.0).toLong().coerceAtLeast(0L) else 0L
                } ?: 0L
        }
        SmbRightMenuOverlay(
            isOpen = isRightMenuOpen,
            item = selectedItemForMenu,
            isPinned = selectedItemForMenu?.let { viewModel.isPinned(it.path) } ?: false,
            resumePositionMs = selectedResumePositionMs,
            isNoHistoryDirect = selectedNoHistoryDirect,
            isNoHistoryEffective = selectedNoHistoryEffective,
            onClose = { handleBackPress() },
            onPlayClick = { item, initialPositionMs, saveHistory ->
                isRightMenuOpen = false
                if (item.isDirectory) {
                    viewModel.loadDirectory(item.path)
                    ticketManager.issue(FocusTicket.LIST_TOP)
                } else {
                    onFileClick(item, initialPositionMs, saveHistory)
                }
            },
            onDetailClick = { isRightMenuOpen = false; isDetailOpen = true },
            onPinToggle = { item ->
                val added = viewModel.togglePin(item)
                showToast(if (added) "ピン留めしました" else "ピン留めを解除しました")
            },
            onNoHistoryToggle = { item ->
                if (!selectedNoHistoryDirect && selectedNoHistoryEffective) {
                    showToast("親フォルダの設定により視聴履歴はオフになっています")
                } else {
                    val disabled = viewModel.toggleNoHistoryFolder(item)
                    showToast(
                        if (disabled) "このフォルダの視聴履歴を記録しない設定にしました"
                        else "このフォルダの視聴履歴の記録を再開しました",
                    )
                }
            },
        )

        SmbFileDetailOverlay(
            isOpen = isDetailOpen,
            item = selectedItemForMenu,
            onClose = { handleBackPress() }
        )

        SmbSortMenuOverlay(
            isOpen = isSortMenuOpen,
            currentType = sortType,
            currentOrder = sortOrder,
            onClose = { handleBackPress() },
            onSelect = { newType, newOrder ->
                viewModel.setSort(newType, newOrder)
                isSortMenuOpen = false
                sortButtonRequester.safeRequestFocus("CloseSort")
            }
        )

        if (!isListView) {
            SmbLeftNavPaneOverlay(
                isOpen = isLeftMenuOverlayOpen,
                drives = drives,
                pinnedFolders = pinnedFolders,
                onClose = { handleBackPress() },
                onFolderClick = { path ->
                    isLeftMenuOverlayOpen = false
                    viewModel.loadDirectory(path)
                    ticketManager.issue(FocusTicket.LIST_TOP)
                },
                focuses = focuses
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun BoxScope.SmbSortMenuOverlay(
    isOpen: Boolean,
    currentType: SmbSortType,
    currentOrder: SmbSortOrder,
    onClose: () -> Unit,
    onSelect: (SmbSortType, SmbSortOrder) -> Unit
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
                        text = "並び替え",
                        color = colors.textSecondary,
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 16.dp, start = 8.dp)
                    )

                    val options = listOf(
                        Triple(SmbSortType.NAME, SmbSortOrder.ASC, "名前 (A→Z)"),
                        Triple(SmbSortType.NAME, SmbSortOrder.DESC, "名前 (Z→A)"),
                        Triple(SmbSortType.DATE, SmbSortOrder.DESC, "更新日時 (新しい順)"),
                        Triple(SmbSortType.DATE, SmbSortOrder.ASC, "更新日時 (古い順)"),
                        Triple(SmbSortType.SIZE, SmbSortOrder.DESC, "サイズ (大きい順)"),
                        Triple(SmbSortType.SIZE, SmbSortOrder.ASC, "サイズ (小さい順)")
                    )

                    var isFirstItem = true
                    options.forEach { (type, order, label) ->
                        val isSelected = currentType == type && currentOrder == order
                        val reqModifier =
                            if (isSelected || (isFirstItem && !options.any { it.first == currentType && it.second == currentOrder })) {
                                isFirstItem = false
                                Modifier.focusRequester(focusRequester)
                            } else Modifier

                        SmbSideMenuItem(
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
fun SmbNavigationPaneContent(
    drives: List<SmbItem>,
    pinnedFolders: List<SmbItem>,
    onFolderClick: (String) -> Unit,
    focuses: RecordListFocusRequesters,
    isOverlay: Boolean,
    onRightKey: () -> Unit = {}
) {
    val colors = KomorebiTheme.colors
    val scrollState = rememberScrollState()

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isOverlay) Modifier.focusRequester(focuses.navPane) else Modifier),
        colors = SurfaceDefaults.colors(
            containerColor = colors.surface.copy(alpha = if (isOverlay) 0.98f else 0.85f),
            contentColor = colors.textPrimary
        ),
        shape = RoundedCornerShape(
            topEnd = 16.dp,
            bottomEnd = 16.dp,
            topStart = if (isOverlay) 16.dp else 0.dp,
            bottomStart = if (isOverlay) 16.dp else 0.dp
        ),
        border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.1f)))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = 16.dp),
            horizontalAlignment = Alignment.Start
        ) {
            var isFirstFocusableSet = false

            Column(modifier = Modifier.verticalScroll(scrollState)) {
                Text(
                    text = "ドライブ",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 16.dp, start = 24.dp)
                )

                drives.forEach { drive ->
                    val reqModifier = if (!isFirstFocusableSet) {
                        isFirstFocusableSet = true
                        Modifier.focusRequester(focuses.navPane)
                    } else Modifier

                    SmbMenuButton(
                        label = drive.name,
                        icon = Icons.Default.Storage,
                        onClick = { onFolderClick(drive.path) },
                        modifier = reqModifier.onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight && !isOverlay) {
                                onRightKey(); true
                            } else false
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    text = "ピン留めフォルダ",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 16.dp, start = 24.dp)
                )

                if (pinnedFolders.isEmpty()) {
                    val reqModifier = if (!isFirstFocusableSet) {
                        isFirstFocusableSet = true
                        Modifier.focusRequester(focuses.navPane)
                    } else Modifier

                    Box(
                        modifier = reqModifier
                            .fillMaxWidth()
                            .focusable()
                            .padding(horizontal = 24.dp)
                            .onKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight && !isOverlay) {
                                    onRightKey(); true
                                } else false
                            }
                    ) {
                        Text(
                            text = "ピン留めはありません",
                            color = colors.textSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                } else {
                    pinnedFolders.forEach { folder ->
                        val reqModifier = if (!isFirstFocusableSet) {
                            isFirstFocusableSet = true
                            Modifier.focusRequester(focuses.navPane)
                        } else Modifier

                        SmbMenuButton(
                            label = folder.name,
                            icon = Icons.Default.Folder,
                            onClick = { onFolderClick(folder.path) },
                            modifier = reqModifier.onKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight && !isOverlay) {
                                    onRightKey(); true
                                } else false
                            }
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
private fun SmbMenuButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KomorebiTheme.colors
    var isFocused by remember { mutableStateOf(false) }

    val inverseColor = if (colors.isDark) Color.Black else Color.White
    val contentColor = if (isFocused) inverseColor else colors.textPrimary

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 12.dp)
            .onFocusChanged { isFocused = it.isFocused },
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = colors.textPrimary,
            contentColor = colors.textPrimary,
            focusedContentColor = inverseColor
        ),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = contentColor
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = label,
                fontSize = 15.sp,
                maxLines = 1,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                modifier = Modifier.then(if (isFocused) Modifier.basicMarquee() else Modifier)
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SmbSideMenuItem(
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

    // ★ 修正: 透明が指定されている場合は、フォーカス時も透明を維持する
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

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalAnimationApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun BoxScope.SmbFileDetailOverlay(isOpen: Boolean, item: SmbItem?, onClose: () -> Unit) {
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
        modifier = Modifier.zIndex(20f)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f))
        )
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = isOpen,
        enter = slideInHorizontally { it } + fadeIn(),
        exit = slideOutHorizontally { it } + fadeOut(),
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .zIndex(21f)) {
        if (item != null) {
            Surface(
                modifier = Modifier
                    .width(350.dp)
                    .fillMaxHeight()
                    .focusRequester(focusRequester)
                    .focusable()
                    .onKeyEvent {
                        if (it.type == KeyEventType.KeyDown && (it.key == Key.Back || it.key == Key.Escape || it.key == Key.DirectionLeft)) {
                            onClose(); true
                        } else false
                    },
                colors = SurfaceDefaults.colors(containerColor = colors.surface.copy(alpha = 0.98f)),
                shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
                border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.1f)))
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(start = 36.dp, top = 32.dp, end = 16.dp, bottom = 16.dp)
                ) {
                    Text(
                        text = if (item.isDirectory) "フォルダ情報" else "ファイル情報",
                        color = colors.textSecondary,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        fontSize = 16.sp,
                        lineHeight = 22.sp
                    )
                    Spacer(Modifier.height(24.dp))
                    HorizontalDivider(modifier = Modifier.alpha(0.1f), color = colors.textSecondary)
                    Spacer(Modifier.height(24.dp))
                    DetailRow(label = "フルパス", value = item.path.replace("smb://", ""))
                    if (!item.isDirectory) DetailRow(
                        label = "サイズ",
                        value = formatFileSize(item.size)
                    )
                    val lastModifiedText = remember(item.lastModified) {
                        Instant.ofEpochMilli(item.lastModified)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDateTime()
                            .format(smbLastModifiedFormat)
                    }
                    DetailRow(
                        label = "更新日時",
                        value = lastModifiedText
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    val colors = KomorebiTheme.colors
    Column(modifier = Modifier.padding(bottom = 16.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.accent,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp
        )
        Text(
            text = value,
            color = colors.textPrimary,
            lineHeight = 18.sp,
            fontSize = 13.sp,
            modifier = Modifier.padding(bottom = 8.dp)
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun BoxScope.SmbRightMenuOverlay(
    isOpen: Boolean,
    item: SmbItem?,
    isPinned: Boolean,
    resumePositionMs: Long = 0L,
    isNoHistoryDirect: Boolean = false,
    isNoHistoryEffective: Boolean = false,
    onClose: () -> Unit,
    onPlayClick: (SmbItem, Long, Boolean) -> Unit,
    onDetailClick: () -> Unit,
    onPinToggle: (SmbItem) -> Unit,
    onNoHistoryToggle: (SmbItem) -> Unit = {},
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
            .zIndex(11f)) {
        Surface(
            modifier = Modifier
                .width(260.dp)
                .fillMaxHeight()
                .ignoreUnpairedConfirmKeyUp()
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 28.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        val isDirectory = item?.isDirectory == true
                        val hasResume = !isDirectory && resumePositionMs > 0L
                        SmbSideMenuItem(
                            icon = if (isDirectory) Icons.Default.FolderOpen else Icons.Default.PlayArrow,
                            label = when {
                                isDirectory -> "開く"
                                hasResume -> "続きから再生"
                                else -> "再生する"
                            },
                            onClick = {
                                item?.let { onPlayClick(it, if (hasResume) resumePositionMs else 0L, true) }
                            },
                            modifier = Modifier.focusRequester(focusRequester)
                        )
                        if (item != null && !item.isDirectory) {
                            Spacer(Modifier.height(12.dp))
                            SmbSideMenuItem(
                                icon = Icons.Default.Replay,
                                label = "最初から再生",
                                onClick = { onPlayClick(item, 0L, true) },
                            )
                            Spacer(Modifier.height(12.dp))
                            SmbSideMenuItem(
                                icon = Icons.Default.VisibilityOff,
                                label = "履歴を保存せず再生",
                                onClick = { onPlayClick(item, 0L, false) },
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        SmbSideMenuItem(
                            icon = Icons.Default.Info,
                            label = "ファイル詳細",
                            onClick = onDetailClick
                        )
                        Spacer(Modifier.height(12.dp))
                        SmbSideMenuItem(
                            icon = Icons.Default.PushPin,
                            label = if (isPinned) "ピン留め解除" else "ピン留めする",
                            onClick = { item?.let { onPinToggle(it) } })
                        if (item?.isDirectory == true) {
                            Spacer(Modifier.height(12.dp))
                            val noHistoryLabel = when {
                                isNoHistoryDirect -> "視聴履歴の記録を再開"
                                isNoHistoryEffective -> "履歴OFF（親フォルダ設定）"
                                else -> "視聴履歴を記録しない"
                            }
                            SmbSideMenuItem(
                                icon = if (isNoHistoryEffective) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                iconTint = if (isNoHistoryEffective) colors.accent else Color.Unspecified,
                                label = noHistoryLabel,
                                onClick = { onNoHistoryToggle(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun BoxScope.SmbLeftNavPaneOverlay(
    isOpen: Boolean,
    drives: List<SmbItem>,
    pinnedFolders: List<SmbItem>,
    onClose: () -> Unit,
    onFolderClick: (String) -> Unit,
    focuses: RecordListFocusRequesters
) {
    LaunchedEffect(isOpen) {
        if (isOpen) {
            delay(150); try {
                focuses.navPane.requestFocus()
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
        enter = slideInHorizontally { -it } + fadeIn(),
        exit = slideOutHorizontally { -it } + fadeOut(),
        modifier = Modifier
            .align(Alignment.CenterStart)
            .zIndex(11f)) {
        Box(
            modifier = Modifier
                .width(240.dp)
                .fillMaxHeight()
                .padding(start = 28.dp, bottom = 20.dp, top = 88.dp)
                .focusProperties { left = FocusRequester.Cancel; right = FocusRequester.Cancel }
                .onKeyEvent {
                    if (it.type == KeyEventType.KeyDown && (it.key == Key.DirectionRight || it.key == Key.Back || it.key == Key.Escape)) {
                        onClose(); true
                    } else false
                }
        ) {
            SmbNavigationPaneContent(
                drives = drives,
                pinnedFolders = pinnedFolders,
                onFolderClick = onFolderClick,
                focuses = focuses,
                isOverlay = true
            )
        }
    }
}

private fun formatFileSize(size: Long): String {
    if (size <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var digit = size.toDouble();
    var unitIndex = 0
    while (digit >= 1024 && unitIndex < units.size - 1) {
        digit /= 1024; unitIndex++
    }
    return "%.1f %s".format(digit, units[unitIndex])
}
