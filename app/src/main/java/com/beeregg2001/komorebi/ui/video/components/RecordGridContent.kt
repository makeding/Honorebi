package com.beeregg2001.komorebi.ui.video.components

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.RecordedCard
import com.beeregg2001.komorebi.ui.focus.awaitNextFrame
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.video.FocusTicket
import com.beeregg2001.komorebi.ui.video.FocusTicketManager
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun RecordGridContent(
    pagedRecordings: LazyPagingItems<RecordedProgram>,
    konomiIp: String,
    konomiPort: String,
    settingViewModel: SettingsViewModel = hiltViewModel(),
    gridState: LazyGridState,
    isSearchBarVisible: Boolean,
    isKeyboardActive: Boolean,
    firstItemFocusRequester: FocusRequester,
    contentContainerFocusRequester: FocusRequester,
    searchInputFocusRequester: FocusRequester,
    backButtonFocusRequester: FocusRequester,
    onProgramClick: (RecordedProgram, Double?) -> Unit,
    onProgramLongClick: ((RecordedProgram) -> Unit)? = null,
    onOpenNavPane: () -> Unit,
    ticketManager: FocusTicketManager,
    onFirstItemBound: (Boolean) -> Unit = {},
    onFocusedItemChanged: (RecordedProgram?) -> Unit = {}
) {
    val isListReady by remember { derivedStateOf { gridState.layoutInfo.visibleItemsInfo.isNotEmpty() } }
    val backendType by settingViewModel.backendType.collectAsStateWithLifecycle()

    LaunchedEffect(isListReady, pagedRecordings.itemCount) {
        onFirstItemBound(isListReady && pagedRecordings.itemCount > 0)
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
            if (index != null && gridState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                // グリッドの場合、対象アイテムの1行（4アイテム）上が見えるようにスクロールする
                val targetRowFirstIndex = index - (index % 4)
                gridState.scrollToItem(maxOf(0, targetRowFirstIndex - 4))
            }
            // 🌟 修正2: else ブロック( scrollToItem(0) )を削除。
            // データがまだロードされていない時に強制的に一番上に戻されてしまうバグを防止します。

        } else if (ticketManager.currentTicket == FocusTicket.LIST_TOP) {
            gridState.scrollToItem(0)
        }
    }

    var isFastScrolling by remember { mutableStateOf(false) }
    val isScrollInProgress = gridState.isScrollInProgress

    LaunchedEffect(isScrollInProgress) {
        if (isScrollInProgress) {
            delay(300); isFastScrolling = true
        } else {
            isFastScrolling = false
        }
    }
    val isScrollingLambda = remember { { isFastScrolling } }

    val upFocusTarget =
        if (isSearchBarVisible) searchInputFocusRequester else backButtonFocusRequester

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(4),
        contentPadding = PaddingValues(start = 12.dp, top = 16.dp, end = 28.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { clip = false }
            .focusRequester(contentContainerFocusRequester)
            // 🌟 修正3: focusRestorer を削除し、安全な focusGroup() に変更。
            // 画面外の FocusRequester を参照しようとして発生するクラッシュを完全に防ぎます。
            .focusGroup()
            .simpleGridVerticalScrollbar(state = gridState, color = KomorebiTheme.colors.textPrimary)
    ) {
        items(
            count = pagedRecordings.itemCount,
            key = pagedRecordings.itemKey { it.id },
            contentType = pagedRecordings.itemContentType { "program" }
        ) { index ->
            val program = pagedRecordings[index]
            if (program != null) {
                var itemModifier = Modifier.aspectRatio(16f / 9f)
                val specificRequester = remember { FocusRequester() }

                // 複数の FocusRequester を繋げる形に修正
                if (index == 0) itemModifier = itemModifier.focusRequester(firstItemFocusRequester)
                itemModifier = itemModifier.focusRequester(specificRequester)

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
                    // 🌟 修正4: レイアウト完了フレームを待ってから確実にフォーカスを要求する
                    awaitNextFrame()
                    ticketManager.restore(FocusTicket.TARGET_ID, generation, specificRequester, "Ticket_TARGET_ID_Grid")
                }

                if (index < 4) itemModifier = itemModifier.focusProperties { up = upFocusTarget }
                if (index % 4 == 0) {
                    itemModifier = itemModifier
                        .focusProperties { left = FocusRequester.Cancel }
                        .onKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                if (!isScrollInProgress) {
                                    onOpenNavPane()
                                }
                                return@onKeyEvent true
                            }
                            false
                        }
                }

                RecordedCard(
                    program = program,
                    konomiIp = konomiIp,
                    konomiPort = konomiPort,
                    backendType = backendType,
                    isScrolling = isScrollingLambda,
                    onClick = { onProgramClick(program, null) },
                    onLongClick = onProgramLongClick?.let { cb -> { cb(program) } },
                    modifier = itemModifier
                        .onFocusChanged {
                            if (it.isFocused) {
                                onFocusedItemChanged(program)
                            }
                        }
                )
            } else {
                Box(
                    modifier = Modifier
                        .aspectRatio(16f / 9f)
                        .background(KomorebiTheme.colors.textPrimary.copy(alpha = 0.05f), RoundedCornerShape(8.dp))
                )
            }
        }
    }
}

private fun Modifier.simpleGridVerticalScrollbar(
    state: LazyGridState,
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
    val thumbOffsetRatio = (firstVisible.toFloat() / (totalItems - visibleItems).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    val thumbY = (size.height - thumbHeight) * thumbOffsetRatio

    drawRoundRect(
        color = color.copy(alpha = 0.5f),
        topLeft = Offset(size.width - width.toPx() - paddingEnd.toPx(), thumbY),
        size = Size(width.toPx(), thumbHeight),
        cornerRadius = CornerRadius(width.toPx() / 2f, width.toPx() / 2f)
    )
}