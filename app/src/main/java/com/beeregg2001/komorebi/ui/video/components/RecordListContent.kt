@file:OptIn(ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.components

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.annotation.SuppressLint
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.*
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import androidx.tv.material3.*
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.video.FocusTicket
import com.beeregg2001.komorebi.ui.video.FocusTicketManager
import com.beeregg2001.komorebi.util.TitleNormalizer
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@SuppressLint("RememberInComposition")
@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun RecordListContent(
    pagedRecordings: LazyPagingItems<RecordedProgram>,
    konomiIp: String,
    konomiPort: String,
    settingViewModel: SettingsViewModel = hiltViewModel(),
    isSearchBarVisible: Boolean,
    isKeyboardActive: Boolean,
    firstItemFocusRequester: FocusRequester,
    contentContainerFocusRequester: FocusRequester,
    searchInputFocusRequester: FocusRequester,
    backButtonFocusRequester: FocusRequester,
    onProgramClick: (RecordedProgram, Double?) -> Unit,
    onProgramLongClick: ((RecordedProgram) -> Unit)? = null,
    onSeriesSearch: (String) -> Unit,
    isDetailVisible: Boolean,
    onDetailStateChange: (Boolean) -> Unit,
    onBackPress: () -> Unit,
    ticketManager: FocusTicketManager,
    listState: LazyListState = rememberLazyListState(),
    fetchedProgramDetail: RecordedProgram? = null,
    onFetchDetail: (Int) -> Unit = {},
    onClearDetail: () -> Unit = {},
    onFirstItemBound: (Boolean) -> Unit = {},
    onFocusedItemChanged: (RecordedProgram?) -> Unit = {},
    onOpenNavPane: () -> Unit = {},
    onTopBarDownRequesterChanged: (FocusRequester) -> Unit = {},
    timeFormat: String = "24H",
    // ★ 追加: 自動予約用のキーワードリストと、予約ボタン押下時のコールバック
    autoReserveKeywords: List<String> = emptyList(),
    onAutoReserveClick: (RecordedProgram) -> Unit = {},
    mylistProgramIds: Set<Int> = emptySet(),
    onToggleMylist: ((RecordedProgram) -> Unit)? = null,
) {
    val colors = KomorebiTheme.colors
    val scope = rememberCoroutineScope()

    var focusedProgram by remember { mutableStateOf<RecordedProgram?>(null) }
    var detailProgram by remember { mutableStateOf<RecordedProgram?>(null) }
    var isSideMenuOpen by remember { mutableStateOf(false) }
    val backendType by settingViewModel.backendType.collectAsStateWithLifecycle()

    val itemFocusRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    val menuFirstItemRequester = remember { FocusRequester() }
    val detailButtonFocusRequester = remember { FocusRequester() }
    val detailPanelFocusRequester = remember { FocusRequester() }
    val menuAnchorRequester = remember { FocusRequester() }

    val isAnyMenuOpen = isSideMenuOpen || isDetailVisible
    val menuTransitionState =
        remember { MutableTransitionState(false) }.apply { targetState = isAnyMenuOpen }
    val isScrollInProgress = listState.isScrollInProgress

    val firstVisibleItemIndex by remember { derivedStateOf { listState.firstVisibleItemIndex } }
    LaunchedEffect(firstVisibleItemIndex, pagedRecordings.itemCount) {
        val firstVisibleId = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? Int
        val requester = if (firstVisibleId != null) {
            itemFocusRequesters[firstVisibleId] ?: firstItemFocusRequester
        } else {
            firstItemFocusRequester
        }
        onTopBarDownRequesterChanged(requester)
    }

    // 🌟 修正1: pagedRecordings.itemCount をキーに含めることで、非同期ロード後にも再評価されるようにする
    LaunchedEffect(
        ticketManager.currentTicket,
        ticketManager.requestGeneration,
        pagedRecordings.itemCount
    ) {
        if (ticketManager.currentTicket == FocusTicket.TARGET_ID) {
            val targetId = ticketManager.targetProgramId
            val index = (0 until pagedRecordings.itemCount).firstOrNull {
                pagedRecordings.peek(it)?.id == targetId
            }
            if (index != null && listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                // 対象アイテムの1つ上から見えるようにスクロールする(フォーカス要求と同じ列挙順)。
                listState.scrollToItem(maxOf(0, index - 1))
            }
        } else if (ticketManager.currentTicket == FocusTicket.LIST_TOP) {
            listState.scrollToItem(0)
        }
    }

    LaunchedEffect(pagedRecordings.itemCount) {
        if (pagedRecordings.itemCount == 0) focusedProgram = null
    }

    LaunchedEffect(isSideMenuOpen, menuTransitionState.isIdle) {
        if (isSideMenuOpen && !isDetailVisible && menuTransitionState.isIdle) {
            menuFirstItemRequester.safeRequestFocus("SideMenuOpened")
        }
    }

    LaunchedEffect(isDetailVisible) {
        if (isDetailVisible) {
            delay(100); detailPanelFocusRequester.safeRequestFocus("DetailPanelOpened")
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 12.dp, top = 16.dp, end = 28.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { clip = false }
                .focusRequester(contentContainerFocusRequester)
                .focusGroup()
                .focusProperties { canFocus = !isAnyMenuOpen }
                .onKeyEvent { if (!menuTransitionState.isIdle) true else false }
                .simpleVerticalScrollbar(state = listState, color = colors.textPrimary)
        ) {
            items(
                count = pagedRecordings.itemCount,
                key = pagedRecordings.itemKey { it.id },
                contentType = pagedRecordings.itemContentType { "program_list" }
            ) { index ->
                val program = pagedRecordings[index]

                if (program != null) {
                    val specificRequester =
                        itemFocusRequesters.getOrPut(program.id) { FocusRequester() }

                    val targetGeneration by remember(program.id, ticketManager) {
                        derivedStateOf {
                            if (ticketManager.currentTicket == FocusTicket.TARGET_ID &&
                                ticketManager.targetProgramId == program.id
                            ) {
                                ticketManager.requestGeneration
                            } else {
                                null
                            }
                        }
                    }

                    LaunchedEffect(targetGeneration) {
                        val generation = targetGeneration ?: return@LaunchedEffect
                        ticketManager.restore(FocusTicket.TARGET_ID, generation, specificRequester, "Ticket_TARGET_ID")
                    }

                    RecordListItem(
                        program = program, konomiIp = konomiIp, konomiPort = konomiPort,
                        backendType = backendType,
                        onClick = { onProgramClick(program, null) },
                        onLongClick = onProgramLongClick?.let { cb -> { cb(program) } },
                        isPersistentFocused = (isSideMenuOpen || isDetailVisible) &&
                                (if (isDetailVisible) detailProgram?.id == program.id else focusedProgram?.id == program.id),
                        modifier = Modifier
                            .focusRequester(specificRequester)
                            .then(if (index == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier)
                            .focusProperties {
                                left = FocusRequester.Cancel; right = FocusRequester.Cancel
                            }
                            .onFocusChanged {
                                if (it.isFocused) {
                                    if (!isSideMenuOpen && !isDetailVisible) {
                                        focusedProgram = program
                                        onFocusedItemChanged(program)
                                    }
                                }
                            }
                            .onKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown) {
                                    if (event.key == Key.DirectionRight) {
                                        if (!isScrollInProgress) isSideMenuOpen = true
                                        return@onKeyEvent true
                                    } else if (event.key == Key.DirectionLeft) {
                                        if (!isScrollInProgress) onOpenNavPane()
                                        return@onKeyEvent true
                                    }
                                    if (event.key == Key.Back || event.key == Key.Escape) {
                                        onBackPress(); return@onKeyEvent true
                                    }
                                }
                                false
                            },
                        timeFormat = timeFormat
                    )
                } else {
                    // ★ 追加: まだ読み込まれていない場所用のプレースホルダー（空箱）
                    // ★ 修正: 実アイテムと同じ 56dp（RecordListItem の行高）に合わせる。
                    // アイテム間の 6dp 余白は縦方向 spacing が担当するため含めない。
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .background(
                                colors.textPrimary.copy(alpha = 0.05f),
                                RoundedCornerShape(8.dp)
                            )
                    )
                }
            }
        }

        val overlayWidth by animateDpAsState(
            targetValue = when {
                isDetailVisible -> 350.dp; isSideMenuOpen -> 230.dp; else -> 0.dp
            },
            animationSpec = tween(250), label = "OverlayWidth"
        )

        AnimatedVisibility(
            visibleState = menuTransitionState,
            enter = slideInHorizontally(animationSpec = tween(250)) { it },
            exit = slideOutHorizontally(animationSpec = tween(250)) { it } + fadeOut(
                animationSpec = tween(
                    150
                )
            ),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .zIndex(50f)
        ) {
            Surface(
                modifier = Modifier
                    .width(overlayWidth)
                    .fillMaxHeight()
                    .focusRequester(menuAnchorRequester)
                    .focusable()
                    .focusGroup()
                    .focusProperties { left = FocusRequester.Cancel }
                    .onKeyEvent { event ->
                        if (!menuTransitionState.isIdle) return@onKeyEvent true

                        if (event.type == KeyEventType.KeyDown) {
                            val isLeftKey = event.key == Key.DirectionLeft
                            val isBackAction = event.key == Key.Back || event.key == Key.Escape

                            if (isLeftKey || isBackAction) {
                                if (isDetailVisible) {
                                    menuAnchorRequester.safeRequestFocus()
                                    onDetailStateChange(false)
                                    onClearDetail()
                                    scope.launch { delay(50); detailButtonFocusRequester.safeRequestFocus() }
                                } else {
                                    isSideMenuOpen = false
                                    val id = focusedProgram?.id
                                    if (id != null) {
                                        ticketManager.issue(FocusTicket.TARGET_ID, id)
                                    } else {
                                        ticketManager.issue(FocusTicket.LIST_TOP)
                                    }
                                }
                                return@onKeyEvent true
                            }
                        }
                        false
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
                        if (isDetailVisible) {
                            RecordDetailPanel(
                                program = fetchedProgramDetail ?: detailProgram,
                                konomiIp = konomiIp,
                                konomiPort = konomiPort,
                                focusRequester = detailPanelFocusRequester,
                                onClose = {
                                    menuAnchorRequester.safeRequestFocus(); onDetailStateChange(
                                    false
                                ); onClearDetail()
                                    scope.launch { delay(50); detailButtonFocusRequester.safeRequestFocus() }
                                },
                                modifier = Modifier.fillMaxSize(),
                                timeFormat = timeFormat
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                // ★ 自動予約済みかの判定ロジック
                                val displayTitle = focusedProgram?.title?.let {
                                    TitleNormalizer.extractDisplayTitle(it)
                                } ?: ""
                                val isAlreadyAutoReserved = autoReserveKeywords.any { kw ->
                                    kw.isNotBlank() && displayTitle.contains(kw, ignoreCase = true)
                                }

                                SideMenuItem(
                                    icon = Icons.Default.PlayArrow,
                                    label = stringResource(R.string.video_ui_a5e8404bd205),
                                    isExpanded = true,
                                    modifier = Modifier
                                        .focusRequester(menuFirstItemRequester)
                                        .focusProperties {
                                            up = FocusRequester.Cancel; right =
                                            FocusRequester.Cancel
                                        },
                                    onClick = { focusedProgram?.let { onProgramClick(it, null) } })
                                Spacer(Modifier.height(12.dp))
                                SideMenuItem(
                                    icon = Icons.Default.Replay,
                                    label = stringResource(R.string.video_ui_1dff0ba0b3cd),
                                    isExpanded = true,
                                    modifier = Modifier.focusProperties {
                                        right = FocusRequester.Cancel
                                    },
                                    onClick = { focusedProgram?.let { onProgramClick(it, 0.0) } })
                                Spacer(Modifier.height(12.dp))
                                SideMenuItem(
                                    icon = Icons.Default.Info,
                                    label = stringResource(R.string.video_ui_dbe3b73f6ed6),
                                    isExpanded = true,
                                    modifier = Modifier
                                        .focusRequester(detailButtonFocusRequester)
                                        .focusProperties { right = FocusRequester.Cancel },
                                    onClick = {
                                        detailProgram = focusedProgram; focusedProgram?.id?.let {
                                        onFetchDetail(it)
                                    }; detailPanelFocusRequester.safeRequestFocus(); onDetailStateChange(
                                        true
                                    )
                                    })
                                Spacer(Modifier.height(12.dp))
                                SideMenuItem(
                                    icon = Icons.Default.LibraryBooks,
                                    label = stringResource(R.string.video_ui_d157ac324677),
                                    isExpanded = true,
                                    modifier = Modifier.focusProperties {
                                        right = FocusRequester.Cancel
                                    },
                                    onClick = {
                                        focusedProgram?.let {
                                            val keyword =
                                                TitleNormalizer.toSqlSearchQuery(displayTitle)
                                            onSeriesSearch(keyword)
                                            isSideMenuOpen = false
                                        }
                                    })
                                Spacer(Modifier.height(12.dp))
                                // ★ 新規追加: マイリストボタン
                                if (onToggleMylist != null && focusedProgram != null) {
                                    val inMylist = focusedProgram!!.id in mylistProgramIds
                                    SideMenuItem(
                                        icon = if (inMylist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                        label = stringResource(if (inMylist) R.string.video_mylist_remove else R.string.video_mylist_add),
                                        isExpanded = true,
                                        modifier = Modifier.focusProperties {
                                            right = FocusRequester.Cancel
                                        },
                                        onClick = {
                                            focusedProgram?.let { onToggleMylist(it) }
                                        }
                                    )
                                    Spacer(Modifier.height(12.dp))
                                }
                                // ★ 新規追加: 自動予約ボタン
                                SideMenuItem(
                                    icon = if (isAlreadyAutoReserved) Icons.Default.Check else Icons.Default.Schedule,
                                    label = stringResource(if (isAlreadyAutoReserved) R.string.video_auto_reserved else R.string.video_auto_reserve),
                                    isExpanded = true,
                                    modifier = Modifier.focusProperties {
                                        right = FocusRequester.Cancel
                                    },
                                    enabled = !isAlreadyAutoReserved,
                                    onClick = {
                                        focusedProgram?.let {
                                            if (!isAlreadyAutoReserved && displayTitle.isNotBlank()) {
                                                isSideMenuOpen = false
                                                onAutoReserveClick(it)
                                            }
                                        }
                                    })
                                Spacer(Modifier.height(12.dp))
                                SideMenuItem(
                                    icon = Icons.Default.Delete,
                                    label = stringResource(R.string.video_ui_146915ec6ba4),
                                    isExpanded = true,
                                    modifier = Modifier.focusProperties {
                                        down = FocusRequester.Cancel; right = FocusRequester.Cancel
                                    },
                                    enabled = false,
                                    onClick = { })
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SideMenuItem(
    icon: ImageVector,
    label: String,
    isExpanded: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = KomorebiTheme.colors
    Surface(
        onClick = onClick, enabled = enabled,
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .alpha(if (enabled) 1f else 0.5f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = colors.textPrimary,
            contentColor = colors.accent, // ★ 非アクティブ（予約済み）のときも少し目立たせるため
            focusedContentColor = if (colors.isDark) Color.Black else Color.White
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
                // ★ 予約済みの場合は色を変える
                tint = if (enabled) LocalContentColor.current else colors.accent
            )
            if (isExpanded) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = 13.sp,
                    maxLines = 1,
                    // ★ 予約済みの場合は色を変える
                    color = if (enabled) LocalContentColor.current else colors.accent
                )
            }
        }
    }
}

private fun Modifier.simpleVerticalScrollbar(
    state: LazyListState,
    color: Color,
    width: Dp = 4.dp,
    paddingEnd: Dp = 4.dp
): Modifier = drawWithContent {
    drawContent()
    val totalItems = state.layoutInfo.totalItemsCount
    val visibleItems = state.layoutInfo.visibleItemsInfo.size
    if (totalItems == 0 || visibleItems == 0 || visibleItems >= totalItems) return@drawWithContent

    val firstVisible = state.layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0
    val thumbHeightRatio = (visibleItems.toFloat() / totalItems.toFloat()).coerceIn(0.05f, 0.8f)
    val thumbHeight = size.height * thumbHeightRatio
    val thumbOffsetRatio =
        (firstVisible.toFloat() / (totalItems - visibleItems).coerceAtLeast(1).toFloat()).coerceIn(
            0f,
            1f
        )
    val thumbY = (size.height - thumbHeight) * thumbOffsetRatio

    drawRoundRect(
        color = color.copy(alpha = 0.5f),
        topLeft = Offset(size.width - width.toPx() - paddingEnd.toPx(), thumbY),
        size = Size(width.toPx(), thumbHeight),
        cornerRadius = CornerRadius(width.toPx() / 2f, width.toPx() / 2f)
    )
}
