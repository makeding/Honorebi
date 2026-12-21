@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.onair

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.stringArrayResource
import com.beeregg2001.komorebi.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.OnAirSeries
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.SeriesProgram
import com.beeregg2001.komorebi.ui.components.ChannelLogoBadge
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.video.components.SeriesEpisodeChannelRow
import com.beeregg2001.komorebi.ui.video.components.SeriesEpisodeMatrix
import com.beeregg2001.komorebi.ui.video.components.buildSeriesEpisodeMatrix
import com.beeregg2001.komorebi.ui.video.components.episodeSlotsFor
import com.beeregg2001.komorebi.viewmodel.*
import kotlinx.coroutines.launch
import kotlin.math.abs

/** HonomiTV の SeriesEpisodeList と同じ 16:9 セル幅。行は 108dp（99dp 可視 + 8dp 下余白）。 */
private val SLOT_WIDTH = 176.dp
private val ROW_HEIGHT = 108.dp
private val CHANNEL_LOGO_WIDTH = 60.dp
private val CHANNEL_NAME_WIDTH = 96.dp
private val CHANNEL_COL_WIDTH = CHANNEL_LOGO_WIDTH + CHANNEL_NAME_WIDTH

@Composable
internal fun OnAirDetail(
    series: OnAirSeries, detail: OnAirExpandedSeries, state: OnAirUiState, viewModel: OnAirViewModel,
    ip: String, port: String,
    timeFormat: String,
    showBangumiChineseInfo: Boolean = true,
    returnCell: String?, onRestored: () -> Unit, onProgram: (RecordedProgram) -> Unit, onBack: () -> Unit, modifier: Modifier,
    waitingForPlayerReturn: Boolean = false,
    leftNavFocusRequester: FocusRequester = FocusRequester.Cancel,
    entryFocusRequester: FocusRequester? = null,
) {
    val colors = KomorebiTheme.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val localeConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val matrix = remember(detail.programs, localeConfig) { buildSeriesEpisodeMatrix(context, detail.programs) }
    val summaryFocus = remember(series.id) { FocusRequester() }
    val horizontal = rememberScrollState(state.matrixHorizontalScroll)
    val vertical = rememberScrollState(state.matrixVerticalScroll)
    val scope = rememberCoroutineScope()
    LaunchedEffect(horizontal) { snapshotFlow { horizontal.value }.collect(viewModel::saveMatrixHorizontalScroll) }
    LaunchedEffect(vertical) { snapshotFlow { vertical.value }.collect(viewModel::saveMatrixVerticalScroll) }

    val playableKeysByRow = remember(matrix, series.id) {
        matrix.rows.map { row ->
            row.programs.mapIndexed { index, program ->
                program?.takeIf(::canPlayOnAirRecording)
                    ?.let { onAirCellKey(series.id, row.channelId, matrix.slots[index].key, it.id) }
            }
        }
    }
    val cellRequesters = remember(series.id) { mutableMapOf<String, FocusRequester>() }
    playableKeysByRow.forEach { row -> row.filterNotNull().forEach { cellRequesters.getOrPut(it) { FocusRequester() } } }
    val firstCellKey = playableKeysByRow.firstNotNullOfOrNull { row -> row.firstOrNull { it != null } }
    val firstCell = firstCellKey?.let { cellRequesters.getValue(it) }
    // Preserve the chosen entry point: newest playable episode, preferring the top station.
    val latestCellKey = remember(playableKeysByRow, matrix, series.id) {
        (matrix.slots.lastIndex downTo 0).firstNotNullOfOrNull { slotIndex ->
            playableKeysByRow.firstNotNullOfOrNull { row -> row.getOrNull(slotIndex) }
        }
    }
    val latestCell = latestCellKey?.let { cellRequesters.getValue(it) }
    val defaultCell = latestCell ?: firstCell
    // 再試行チップ（エラー時だけ表示）。hero・マトリクス最上段から D-pad で到達できるようにする。
    val summaryRetryFocus = remember(series.id) { FocusRequester() }
    val programsRetryFocus = remember(series.id) { FocusRequester() }
    val upFromMatrixTop = if (detail.programsStatus is OnAirLoadState.Error) programsRetryFocus else summaryFocus
    val heroDown = when {
        detail.programsStatus is OnAirLoadState.Error -> programsRetryFocus
        else -> defaultCell ?: FocusRequester.Cancel
    }
    val heroUp = if (detail.summaryStatus is OnAirLoadState.Error) summaryRetryFocus else FocusRequester.Cancel

    // HonomiTV と同じ欠番/完全録画判定: 作品全体で未録画の話数は 1 行目にだけ「未録画」を出す。
    val missingSlotKeys = remember(matrix) {
        val recorded = matrix.rows.flatMapTo(mutableSetOf()) { row ->
            row.programs.mapIndexedNotNull { index, program -> if (program != null) matrix.slots[index].key else null }
        }
        matrix.slots.filter { it.key.startsWith("episode:") && it.key !in recorded }.map { it.key }.toSet()
    }
    val completeSlotKeys = remember(matrix) {
        matrix.slots.mapIndexed { index, slot ->
            if (slot.key.startsWith("episode:") && matrix.rows.any { it.programs.getOrNull(index)?.isPartiallyRecorded == false }) slot.key else null
        }.filterNotNull().toSet()
    }
    val partialWarningProgramIds = remember(detail.programs, completeSlotKeys) {
        detail.programs.filter { program ->
            program.isPartiallyRecorded && run {
                val keys = episodeSlotsFor(context, program).filter { it.key.startsWith("episode:") }
                keys.isEmpty() || keys.any { it.key !in completeSlotKeys }
            }
        }.map { it.id }.toSet()
    }

    fun requesterAt(row: Int, column: Int): FocusRequester? =
        playableKeysByRow.getOrNull(row)?.getOrNull(column)?.let { cellRequesters[it] }

    fun leftOf(row: Int, column: Int): FocusRequester {
        for (c in column - 1 downTo 0) requesterAt(row, c)?.let { return it }
        return summaryFocus
    }

    fun rightOf(row: Int, column: Int): FocusRequester? {
        for (c in column + 1 until playableKeysByRow[row].size) requesterAt(row, c)?.let { return it }
        return null
    }

    // 上下は同じ列を優先し、無ければ近い列へ。あまり離れた列へ横方向に飛ばないよう ±1 列を優先する。
    fun nearestInRow(row: Int, column: Int): FocusRequester? {
        val candidates = playableKeysByRow.getOrNull(row)?.indices?.filter { playableKeysByRow[row][it] != null } ?: return null
        if (candidates.isEmpty()) return null
        val chosen = candidates.filter { abs(it - column) <= 1 }.minByOrNull { abs(it - column) }
            ?: candidates.minWithOrNull(compareBy({ abs(it - column) }, { it }))
        return requesterAt(row, requireNotNull(chosen))
    }

    fun upOf(row: Int, column: Int): FocusRequester =
        if (row == 0) upFromMatrixTop else nearestInRow(row - 1, column) ?: summaryFocus

    fun downOf(row: Int, column: Int): FocusRequester? =
        if (row >= playableKeysByRow.lastIndex) null else nearestInRow(row + 1, column)

    // 左右移動の起点となる局（行）。横方向の回り道では更新せず、縦移動や入口での移動でのみ更新する。
    var focusedCellPosition by remember(series.id) { mutableStateOf<Pair<Int, Int>?>(null) }
    var horizontalOriginRow by remember(series.id) { mutableStateOf<Int?>(null) }
    var pendingHop by remember(series.id) { mutableStateOf<Pair<Int, Int>?>(null) }

    fun nearestRowWithProgram(originRow: Int, column: Int): Int? =
        playableKeysByRow.indices
            .filter { playableKeysByRow[it].getOrNull(column) != null }
            .minByOrNull { abs(it - originRow) }

    /**
     * 左右は時系列（話数）に沿って進む: 自局に録画がなければその話数を持つ最も近い局へ回り、
     * 以降は自局に録画があれば元の局へ戻る。両局とも無い話数は列ごとスキップする。
     */
    fun walkHorizontally(originRow: Int, startColumn: Int, step: Int): Pair<Int, Int>? {
        var column = startColumn
        while (column in 0 until matrix.slots.size) {
            if (playableKeysByRow.getOrNull(originRow)?.getOrNull(column) != null) return originRow to column
            nearestRowWithProgram(originRow, column)?.let { return it to column }
            column += step
        }
        return null
    }

    var autoFocused by remember(series.id) { mutableStateOf(false) }
    var wasWaitingForPlayerReturn by remember(series.id) { mutableStateOf(waitingForPlayerReturn) }
    LaunchedEffect(series.id, detail.programsStatus, returnCell, waitingForPlayerReturn) {
        if (waitingForPlayerReturn) {
            wasWaitingForPlayerReturn = true
        }
        if (returnCell != null) {
            if (detail.programsStatus != OnAirLoadState.Ready) return@LaunchedEffect
            autoFocused = true
            wasWaitingForPlayerReturn = false
            if ((cellRequesters[returnCell] ?: defaultCell ?: summaryFocus).safeRequestFocusWithRetry("OnAirEpisodeReturn")) onRestored()
        } else if (!waitingForPlayerReturn && wasWaitingForPlayerReturn) {
            when (detail.programsStatus) {
                OnAirLoadState.Ready -> {
                    if ((defaultCell ?: summaryFocus).safeRequestFocusWithRetry("OnAirEpisodeReturnFallback")) {
                        autoFocused = true
                        wasWaitingForPlayerReturn = false
                    }
                }
                is OnAirLoadState.Error -> {
                    if (summaryFocus.safeRequestFocusWithRetry("OnAirEpisodeReturnErrorFallback")) {
                        autoFocused = true
                        wasWaitingForPlayerReturn = false
                    }
                }
                OnAirLoadState.Loading, OnAirLoadState.Idle -> Unit
            }
        } else if (!autoFocused && !waitingForPlayerReturn) {
            // 録画を待つ間に hero へ仮フォーカスを置かない。Ready 後に末尾スロットを
            // 上から順に探す latestCellKey へ一度だけ入るため、同一話数の局は行順先頭が選ばれる。
            when (detail.programsStatus) {
                OnAirLoadState.Ready -> {
                    if ((defaultCell ?: summaryFocus).safeRequestFocusWithRetry("OnAirOpenLatestEpisode")) {
                        autoFocused = true
                    }
                }
                is OnAirLoadState.Error -> {
                    if (summaryFocus.safeRequestFocusWithRetry("OnAirOpenDetailFallback")) {
                        autoFocused = true
                    }
                }
                OnAirLoadState.Loading, OnAirLoadState.Idle -> Unit
            }
        }
    }

    // Back は常に一覧へ戻り、確認前のカードへフォーカスを復元する（OnAirScreen の closeDetail）。
    BackHandler(enabled = true) { onBack() }

    Surface(
        modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && (event.key == Key.Back || event.key == Key.Escape)) {
                onBack()
                true
            } else false
        },
        colors = SurfaceDefaults.colors(containerColor = Color.Transparent),
        shape = RoundedCornerShape(0.dp),
    ) {
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // タイトル行は廃止（hero 内にのみ表示）。余った高さは録画マトリクスのカードに回す。
                val heroHeight = (maxHeight * 0.30f).coerceIn(156.dp, 196.dp)
                val heroExpandedMax = (maxHeight * 0.72f)
                Column(Modifier.fillMaxSize()) {
                    DetailStatus(
                        detail.summaryStatus, stringResource(R.string.onair_work_info), viewModel::retrySummary, Modifier.padding(bottom = 6.dp),
                        chipFocusRequester = summaryRetryFocus,
                        chipDown = summaryFocus,
                        chipLeft = leftNavFocusRequester,
                    )
                    SeriesSummaryPanel(
                        series = series,
                        detail = detail,
                        timeFormat = timeFormat,
                        showBangumiChineseInfo = showBangumiChineseInfo,
                        expanded = state.summaryExpanded,
                        scope = scope,
                        focusRequester = summaryFocus,
                        upRequester = heroUp,
                        downRequester = heroDown,
                        leftRequester = leftNavFocusRequester,
                        onToggleExpanded = { viewModel.setSummaryExpanded(!state.summaryExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (entryFocusRequester != null) Modifier.focusRequester(entryFocusRequester)
                                else Modifier
                            )
                            .then(
                                if (state.summaryExpanded) Modifier.heightIn(min = heroHeight, max = heroExpandedMax)
                                else Modifier.height(heroHeight)
                            )
                            .animateContentSize(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.weight(1f).fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(R.string.onair_recorded_episodes),
                                color = colors.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            if (matrix.rows.isNotEmpty()) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.onair_matrix_size, matrix.rows.size, matrix.slots.size),
                                    color = colors.textSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        DetailStatus(
                            detail.programsStatus, stringResource(R.string.onair_recordings), viewModel::retryPrograms, Modifier.padding(bottom = 6.dp),
                            chipFocusRequester = programsRetryFocus,
                            chipUp = if (detail.summaryStatus is OnAirLoadState.Error) summaryRetryFocus else summaryFocus,
                            chipDown = defaultCell ?: FocusRequester.Cancel,
                            chipLeft = leftNavFocusRequester,
                        )
                        if (matrix.rows.isEmpty()) {
                            when (detail.programsStatus) {
                                OnAirLoadState.Loading, OnAirLoadState.Idle -> OnAirDetailMatrixSkeleton(Modifier.weight(1f).fillMaxWidth())
                                is OnAirLoadState.Error -> OnAirEmpty(stringResource(R.string.onair_recordings_error), modifier = Modifier.weight(1f))
                                else -> OnAirEmpty(stringResource(R.string.onair_no_recordings), modifier = Modifier.weight(1f))
                            }
                        } else {
                            // 話数ヘッダーは縦スクロールの外に固定し、横スクロールだけに参加させる。
                            Row(
                                Modifier.fillMaxWidth().height(24.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(stringResource(R.string.onair_station), Modifier.width(CHANNEL_COL_WIDTH).testTag("onair-station-header").padding(end = 8.dp),
                                    color = colors.textSecondary, fontSize = 11.sp, textAlign = TextAlign.Center)
                                Row(Modifier.weight(1f).horizontalScroll(horizontal).padding(horizontal = 4.dp)) {
                                    matrix.slots.forEach { slot ->
                                        Text(slot.label, Modifier.width(SLOT_WIDTH), color = colors.textPrimary,
                                            fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1)
                                    }
                                }
                            }
                            Row(
                                Modifier.weight(1f).fillMaxWidth().verticalScroll(vertical)
                                    .onPreviewKeyEvent { event ->
                                        // 左右は時系列に歩く: 欠けている話数は他局の同じ話数へ回り道し、
                                        // 再び自局に録画があれば元の局へ戻る。
                                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                        when (event.key) {
                                            Key.DirectionLeft, Key.DirectionRight -> {
                                                val position = focusedCellPosition ?: return@onPreviewKeyEvent false
                                                val step = if (event.key == Key.DirectionRight) 1 else -1
                                                val origin = horizontalOriginRow ?: position.first
                                                when (val target = walkHorizontally(origin, position.second + step, step)) {
                                                    null -> if (step < 0) {
                                                        scope.launch { summaryFocus.safeRequestFocusWithRetry("OnAirMatrixLeftEdge") }
                                                        true
                                                    } else false
                                                    else -> {
                                                        val requester = requesterAt(target.first, target.second)
                                                            ?: return@onPreviewKeyEvent false
                                                        pendingHop = target
                                                        scope.launch { requester.safeRequestFocusWithRetry("OnAirMatrixWalk") }
                                                        true
                                                    }
                                                }
                                            }
                                            else -> false
                                        }
                                    },
                            ) {
                                Column(Modifier.width(CHANNEL_COL_WIDTH).padding(vertical = 4.dp)) {
                                    matrix.rows.forEach { row ->
                                        ChannelCell(row, matrix, Modifier.height(ROW_HEIGHT).testTag("onair-station-${row.channelId}"), ip, port)
                                    }
                                }
                                Column(Modifier.horizontalScroll(horizontal).padding(4.dp)) {
                                    matrix.rows.forEachIndexed { rowIndex, row ->
                                        Row(Modifier.height(ROW_HEIGHT)) {
                                            row.programs.forEachIndexed { index, program ->
                                                val slotKey = matrix.slots[index].key
                                                val cellKey = program?.takeIf(::canPlayOnAirRecording)
                                                    ?.let { onAirCellKey(series.id, row.channelId, slotKey, it.id) }
                                                key(row.channelId, slotKey, program?.id) {
                                                    val cellModifier = Modifier.width(SLOT_WIDTH).fillMaxHeight()
                                                        .padding(end = 8.dp, bottom = 8.dp)
                                                    when {
                                                        cellKey != null -> {
                                                            val playableProgram = requireNotNull(program)
                                                            Surface(
                                                                onClick = {
                                                                    viewModel.saveFocusedEpisodeCell(cellKey)
                                                                    viewModel.saveFocusedSeries(series.id)
                                                                    onProgram(playableProgram)
                                                                },
                                                                modifier = cellModifier
                                                                    .focusRequester(cellRequesters.getValue(cellKey))
                                                                    .testTag("onair-episode-$cellKey")
                                                                    .onFocusChanged {
                                                                        if (it.isFocused) {
                                                                            val pending = pendingHop
                                                                            if (pending != null && pending.first == rowIndex && pending.second == index) {
                                                                                // 横方向の回り道で到達した場合も起点局は変えない。
                                                                                pendingHop = null
                                                                            } else {
                                                                                horizontalOriginRow = rowIndex
                                                                            }
                                                                            focusedCellPosition = rowIndex to index
                                                                            viewModel.saveFocusedEpisodeCell(cellKey)
                                                                        }
                                                                    }
                                                                    .focusProperties {
                                                                        left = leftOf(rowIndex, index)
                                                                        right = rightOf(rowIndex, index) ?: FocusRequester.Cancel
                                                                        up = upOf(rowIndex, index)
                                                                        down = downOf(rowIndex, index) ?: FocusRequester.Cancel
                                                                    },
                                                                colors = ClickableSurfaceDefaults.colors(
                                                                    containerColor = colors.surface, contentColor = Color.White,
                                                                    focusedContainerColor = colors.surface, focusedContentColor = Color.White),
                                                                border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(2.dp, colors.accent))),
                                                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                                                            ) {
                                                                EpisodeCellContent(
                                                                    playableProgram, ip, port,
                                                                    showPartialWarning = playableProgram.id in partialWarningProgramIds,
                                                                    timeFormat = timeFormat,
                                                                    modifier = Modifier.fillMaxSize(),
                                                                )
                                                            }
                                                        }
                                                        else -> EpisodePlaceholder(
                                                            missing = rowIndex == 0 && slotKey in missingSlotKeys,
                                                            analyzing = program != null,
                                                            modifier = cellModifier,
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
                }
            }
        }
    }
}

/** 局名セル: ロゴ + 局名、右上にその局の録画カバー表示（HonomiTV の channel-name セル）。 */
@Composable
private fun ChannelCell(
    row: SeriesEpisodeChannelRow,
    matrix: SeriesEpisodeMatrix,
    modifier: Modifier,
    ip: String,
    port: String,
) {
    val colors = KomorebiTheme.colors
    val coveredEpisodes = matrix.slots.countIndexed { index, slot ->
        slot.key.startsWith("episode:") && row.programs.getOrNull(index) != null
    }
    Column(
        modifier
            .padding(end = 8.dp, bottom = 8.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surface.copy(alpha = 0.65f))
            .border(1.dp, colors.textPrimary.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        // ロゴ・カバー数・局名は独立したスロットに置き、長い局名とも重ねない。
        Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            row.channelId?.let { channel ->
                ChannelLogoBadge(
                    logoUrl = UrlBuilder.getKonomiTvLogoUrl(ip, port, channel),
                    width = 42.dp,
                    height = 26.dp,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)),
                    crop = true,
                )
            }
            Text(if (coveredEpisodes > 0) stringResource(R.string.onair_episode_recorded_count, coveredEpisodes) else stringResource(R.string.onair_item_count, row.programs.count { it != null }),
                color = colors.textPrimary, fontSize = 10.sp, maxLines = 1,
                textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(start = 4.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(row.channelName, color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 14.sp)
    }
}

private inline fun <T> List<T>.countIndexed(predicate: (Int, T) -> Boolean): Int {
    var count = 0
    forEachIndexed { index, item -> if (predicate(index, item)) count++ }
    return count
}

/**
 * 録画のないスロット。作品全体で未録画の話数（1 行目のみ）は注意色、
 * ある局だけの欠けは低コントラスト、解析中はその旨を出す（HonomiTV の placeholder）。
 */
@Composable
private fun EpisodePlaceholder(missing: Boolean, analyzing: Boolean, modifier: Modifier) {
    val colors = KomorebiTheme.colors
    val borderColor = if (missing) OnAirWarningColor.copy(alpha = 0.3f) else colors.textPrimary.copy(alpha = 0.18f)
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (missing) OnAirWarningColor.copy(alpha = 0.07f) else colors.textPrimary.copy(alpha = 0.05f))
            .border(1.dp, borderColor, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            missing -> Text(stringResource(R.string.onair_missing), color = OnAirWarningColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            analyzing -> Text(stringResource(R.string.onair_analyzing), color = colors.textSecondary, fontSize = 11.sp, textAlign = TextAlign.Center)
        }
    }
}

/**
 * 作品情報パネル。HonomiTV の bangumi ブロックと同じく、
 * ポスター + 邦題 / 中文題 + あらすじ（日本語・中国語）を横並びで表示する。
 * 操作は OK（展開 / 収納）のみ。全文表示中で長文のときだけ上下スクロールにフォールバックする。
 */
@Composable
private fun SeriesSummaryPanel(
    series: OnAirSeries,
    detail: OnAirExpandedSeries,
    timeFormat: String,
    showBangumiChineseInfo: Boolean = true,
    expanded: Boolean,
    scope: kotlinx.coroutines.CoroutineScope,
    focusRequester: FocusRequester,
    upRequester: FocusRequester,
    downRequester: FocusRequester,
    leftRequester: FocusRequester = FocusRequester.Cancel,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val scrollState = rememberScrollState()
    val summary = detail.summary
    val summaryReady = detail.summaryStatus == OnAirLoadState.Ready
    val summaryLoading = detail.summaryStatus == OnAirLoadState.Loading || detail.summaryStatus == OnAirLoadState.Idle
    val jpTitle = summary?.bangumiSubjectName?.takeIf(String::isNotBlank) ?: series.title
    val cnTitle = if (showBangumiChineseInfo) summary?.bangumiSubjectNameCn?.takeIf(String::isNotBlank) else null
    val jpSummary = resolveJapaneseSummary(summary, showBangumiChineseInfo)
    val poster = summary?.bangumiSubjectImageUrl?.takeIf(String::isNotBlank)
    val weekdayName = stringArrayResource(R.array.onair_weekdays)
        .getOrElse(displayBroadcastWeekday(series.weekday, series.broadcastTime, timeFormat)) { "" }

    Surface(
        onClick = onToggleExpanded,
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester).testTag("onair-summary")
            .focusProperties {
                up = upRequester
                left = leftRequester
                right = downRequester
                down = downRequester
            }
            .onPreviewKeyEvent { event ->
                // 収納時は OK 展開のみで、Down はそのままマトリクス（局選択）へ進む。
                // 全文表示中で内容があふれたときだけ上下でスクロールする。
                if (!expanded || event.type != KeyEventType.KeyDown) false
                else when {
                    event.key == Key.DirectionDown && scrollState.value < scrollState.maxValue -> {
                        scope.launch { scrollState.scrollTo((scrollState.value + 120).coerceAtMost(scrollState.maxValue)) }; true
                    }
                    event.key == Key.DirectionUp && scrollState.value > 0 -> {
                        scope.launch { scrollState.scrollTo((scrollState.value - 120).coerceAtLeast(0)) }; true
                    }
                    else -> false
                }
            },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface,
            contentColor = colors.textPrimary,
            focusedContainerColor = colors.surface,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.08f))),
            focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(scrollState).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 126.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.width(90.dp).height(126.dp).clip(RoundedCornerShape(6.dp))
                        .background(colors.textPrimary.copy(alpha = .06f))
                        .border(1.dp, colors.textPrimary.copy(alpha = 0.08f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (summaryReady && poster == null) {
                        Text(stringResource(R.string.onair_no_poster), color = colors.textSecondary, fontSize = 11.sp, textAlign = TextAlign.Center)
                    }
                    poster?.let { AsyncImage(it, stringResource(R.string.onair_poster), Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        // HonomiTV と同じく収納時は 1 行で省略、展開時だけ 2 行まで見せる。
                        Text(
                            jpTitle, fontWeight = FontWeight.Bold, fontSize = 20.sp,
                            maxLines = if (expanded) 2 else 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (jpSummary != null) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                if (expanded) stringResource(R.string.onair_close) else stringResource(R.string.onair_show_full),
                                color = colors.textSecondary,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .background(colors.textPrimary.copy(alpha = 0.07f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            )
                        }
                    }
                    if (cnTitle != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(cnTitle, color = colors.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val weeklyLabel = stringResource(R.string.onair_weekly, weekdayName)
                        val unknownTime = stringResource(R.string.onair_unknown_time)
                        val scheduleLabel = buildString {
                            if (weekdayName.isNotEmpty()) append(weeklyLabel)
                            append(displayBroadcastTime(series.broadcastTime, timeFormat, unknownTime))
                        }
                        Text(
                            scheduleLabel,
                            color = colors.textPrimary.copy(alpha = 0.88f),
                            fontSize = 11.sp,
                            modifier = Modifier
                                .background(colors.textPrimary.copy(alpha = 0.08f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                        Text(
                            if (series.recordedEpisodesCount > 0) stringResource(R.string.onair_episode_recorded_count, series.recordedEpisodesCount) else stringResource(R.string.onair_no_recording_info),
                            color = colors.textPrimary.copy(alpha = 0.88f),
                            fontSize = 11.sp,
                            modifier = Modifier
                                .background(colors.textPrimary.copy(alpha = 0.08f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                        if (series.missingEpisodesCount > 0) {
                            Text(
                                stringResource(R.string.onair_episode_missing_count, series.missingEpisodesCount),
                                color = OnAirWarningColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .background(OnAirWarningColor.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    if (summaryLoading) {
                        val bone = colors.textPrimary.copy(alpha = 0.08f)
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.fillMaxWidth(0.92f).height(11.dp).background(bone, RoundedCornerShape(3.dp)))
                            Box(Modifier.fillMaxWidth(0.76f).height(11.dp).background(bone, RoundedCornerShape(3.dp)))
                        }
                    } else {
                        (jpSummary ?: if (summaryReady) stringResource(R.string.onair_no_summary) else null)?.let { summaryText ->
                            Text(
                                summaryText,
                                color = colors.textSecondary, fontSize = 13.sp, lineHeight = 18.sp,
                                maxLines = if (expanded) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // 中文あらすじは展開時のみ（収納時は高さを確保して Down をマトリクスへ通す）。
                    if (expanded && showBangumiChineseInfo) {
                        cnSummary(summary, jpSummary)?.let { cnText ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                cnText,
                                color = colors.textSecondary.copy(alpha = 0.82f), fontSize = 12.sp, lineHeight = 16.sp,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnAirDetailMatrixSkeleton(modifier: Modifier = Modifier) {
    val colors = KomorebiTheme.colors
    val bone = colors.textPrimary.copy(alpha = 0.08f)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(CHANNEL_COL_WIDTH - 8.dp).height(12.dp).background(bone, RoundedCornerShape(3.dp)))
            Spacer(Modifier.width(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) {
                    Box(Modifier.width(SLOT_WIDTH - 8.dp).height(12.dp).background(bone, RoundedCornerShape(3.dp)))
                }
            }
        }
        repeat(2) {
            Row(Modifier.fillMaxWidth().height(ROW_HEIGHT)) {
                Box(
                    Modifier.width(CHANNEL_COL_WIDTH - 8.dp).fillMaxHeight()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surface.copy(alpha = 0.65f))
                        .border(1.dp, colors.textPrimary.copy(alpha = 0.07f), RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(4) {
                        Box(
                            Modifier.width(SLOT_WIDTH - 8.dp).fillMaxHeight()
                                .padding(bottom = 8.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.textPrimary.copy(alpha = 0.07f), RoundedCornerShape(8.dp)),
                        )
                    }
                }
            }
        }
    }
}

private val BANGUMI_ORIGINAL_SUMMARY_REGEX = Regex("""(?:【|\[)(?:简|簡)介原文(?:】|\])""")

private fun resolveJapaneseSummary(summary: SeriesProgram?, showBangumiChineseInfo: Boolean): String? {
    val bangumiSummary = summary?.bangumiSubjectSummary?.trim()?.takeIf(String::isNotEmpty)
    if (bangumiSummary != null) {
        val parts = bangumiSummary.split(BANGUMI_ORIGINAL_SUMMARY_REGEX, limit = 2)
        val original = parts.getOrNull(1)?.trim()?.takeIf(String::isNotEmpty)
        if (original != null) return original
        if (showBangumiChineseInfo) return bangumiSummary
    }
    return summary?.description?.trim()?.takeIf(String::isNotEmpty)
}

/** HonomiTV と同じ【簡介原文】分割: 中文パートだけを別段落で出す。 */
private fun cnSummary(summary: SeriesProgram?, jpSummary: String?): String? {
    val bangumiSummary = summary?.bangumiSubjectSummary?.trim().takeUnless { it.isNullOrEmpty() } ?: return null
    val parts = bangumiSummary.split(BANGUMI_ORIGINAL_SUMMARY_REGEX, limit = 2)
    val chinese = parts.getOrNull(0)?.trim().takeUnless { it.isNullOrEmpty() } ?: return null
    return if (chinese != jpSummary?.trim()) chinese else null
}

@Composable
private fun DetailStatus(
    status: OnAirLoadState,
    label: String,
    retry: () -> Unit,
    modifier: Modifier,
    chipFocusRequester: FocusRequester? = null,
    chipUp: FocusRequester = FocusRequester.Cancel,
    chipDown: FocusRequester = FocusRequester.Cancel,
    chipLeft: FocusRequester = FocusRequester.Cancel,
) {
    val error = status as? OnAirLoadState.Error ?: return
    Row(modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${label}: ${error.message} [${error.code}]",
            Modifier.weight(1f), color = KomorebiTheme.colors.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Surface(
            onClick = retry,
            modifier = Modifier.height(24.dp)
                .then(if (chipFocusRequester != null) Modifier.focusRequester(chipFocusRequester) else Modifier)
                .focusProperties {
                    up = chipUp
                    down = chipDown
                    left = chipLeft
                    right = FocusRequester.Cancel
                },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(5.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = KomorebiTheme.colors.surface,
                contentColor = KomorebiTheme.colors.textPrimary,
                focusedContainerColor = KomorebiTheme.colors.accent,
                focusedContentColor = onAccentColor(KomorebiTheme.colors.accent),
            ),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(1.dp, KomorebiTheme.colors.textPrimary))),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        ) {
            Text(stringResource(R.string.onair_retry), Modifier.padding(horizontal = 8.dp), fontSize = 10.sp)
        }
    }
}

internal fun canPlayOnAirRecording(program: RecordedProgram): Boolean =
    program.recordedVideo.hasKeyFrames != false || program.isRecording || program.recordedVideo.status == "Recording"

internal fun onAirCellKey(seriesId: Int, channelId: String?, slot: String, recordingId: Int) =
    "$seriesId:${channelId ?: "unknown"}:$slot:$recordingId"
