@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.epg
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.util.Log
import android.view.KeyEvent as NativeKeyEvent
import androidx.annotation.RequiresApi
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Schedule
import com.beeregg2001.komorebi.ui.components.EpgGridSkeleton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.*
import coil.compose.rememberAsyncImagePainter
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.ui.epg.engine.*
import com.beeregg2001.komorebi.viewmodel.EpgUiState
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.ui.components.rememberChannelLogoImageLoader
import com.beeregg2001.komorebi.ui.focus.awaitNextFrame
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import java.time.Duration
import java.time.OffsetDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val MAX_CACHED_GUIDE_PAINTERS = 48

@RequiresApi(Build.VERSION_CODES.O)
internal fun collectViewportGuideImageUrls(
    uiChannels: List<UiChannel>,
    scrollX: Float,
    scrollY: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    timeAxisWidthPx: Float,
    channelWidthPx: Float,
    headerHeightPx: Float,
    columnMargin: Int = 1,
    verticalMarginRatio: Float = 0.35f,
): Set<String> {
    if (uiChannels.isEmpty() || channelWidthPx <= 0f || viewportWidthPx <= 0f || viewportHeightPx <= 0f) {
        return emptySet()
    }
    val startCol = (((-scrollX) / channelWidthPx).toInt() - columnMargin).coerceAtLeast(0)
    val endCol = (((-scrollX + viewportWidthPx - timeAxisWidthPx) / channelWidthPx).toInt() + columnMargin)
        .coerceAtMost(uiChannels.lastIndex)
    if (startCol > endCol) return emptySet()

    val verticalMarginPx = viewportHeightPx * verticalMarginRatio
    val visibleTopY = -scrollY - verticalMarginPx
    val visibleBottomY = (viewportHeightPx - headerHeightPx - scrollY) + verticalMarginPx

    val urls = LinkedHashSet<String>()
    for (c in startCol..endCol) {
        for (uiProg in uiChannels[c].uiPrograms) {
            if (uiProg.topY + uiProg.height < visibleTopY) continue
            if (uiProg.topY > visibleBottomY) break
            if (uiProg.height <= 65f) continue
            val url = uiProg.program.gguideImageUrl
            if (!url.isNullOrBlank()) {
                urls.add(url)
            }
        }
    }
    return urls
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun ModernEpgCanvasEngine_Smooth(
    uiState: EpgUiState,
    logoUrls: List<String>,
    topTabFocusRequester: FocusRequester,
    mainTabFocusRequester: FocusRequester = topTabFocusRequester,
    headerFocusRequester: FocusRequester,
    jumpButtonFocusRequester: FocusRequester,
    gridFocusRequester: FocusRequester,
    onProgramSelected: (EpgProgram) -> Unit,
    onEpgJumpMenuStateChanged: (Boolean) -> Unit,
    currentType: String,
    onTypeChanged: (String) -> Unit,
    restoreChannelId: String? = null,
    restoreProgramStartTime: String? = null,
    availableTypes: List<String> = emptyList(),
    reserves: List<ReserveItem> = emptyList(),
    onUpdateTargetTime: (OffsetDateTime) -> Unit,
    onRequestJumpToNow: () -> Unit,
    searchButtonFocusRequester: FocusRequester,
    onSearchClick: () -> Unit,
    onContentReady: () -> Unit = {},
    timeFormat: String,
    settingsViewModel: SettingsViewModel = hiltViewModel()
) {
    val density = LocalDensity.current
    val colors = KomorebiTheme.colors
    val channelLogoImageLoader = rememberChannelLogoImageLoader()

    val hideSubChannels by settingsViewModel.hideSubChannels.collectAsStateWithLifecycle(initialValue = false)
    val epgColumnCountStr by settingsViewModel.epgColumnCount.collectAsStateWithLifecycle()
    val epgFontSizeScaleStr by settingsViewModel.epgFontSizeScale.collectAsStateWithLifecycle()
    val epgVisibleHoursStr by settingsViewModel.epgVisibleHours.collectAsStateWithLifecycle(initialValue = "6")

    val columnCount = remember(epgColumnCountStr) { epgColumnCountStr.toIntOrNull() ?: 7 }
    val fontSizeScale =
        remember(epgFontSizeScaleStr) { epgFontSizeScaleStr.toFloatOrNull() ?: 1.0f }
    val visibleHours = remember(epgVisibleHoursStr) { epgVisibleHoursStr.toIntOrNull() ?: 6 }

    val filteredLogoUrls = remember(uiState, hideSubChannels, logoUrls) {
        if (uiState is EpgUiState.Success) {
            val allChannels = uiState.data
            if (allChannels.size == logoUrls.size) {
                allChannels.mapIndexedNotNull { index, wrapper ->
                    if (hideSubChannels && wrapper.channel.is_subchannel) null else logoUrls[index]
                }
            } else {
                logoUrls
            }
        } else {
            emptyList()
        }
    }

    val filteredLogoPainters = filteredLogoUrls.map { url ->
        rememberAsyncImagePainter(model = url, imageLoader = channelLogoImageLoader)
    }

    val clockPainter = rememberVectorPainter(Icons.Default.Schedule)
    val reserveMap = remember(reserves) { reserves.associateBy { it.program.id } }

    val terrestrialLabel = stringResource(R.string.epg_terrestrial)
    val networkLabel = stringResource(R.string.epg_network)
    val visibleTabs = remember(availableTypes, terrestrialLabel, networkLabel) {
        val all =
            listOf(terrestrialLabel to "GR", "BS" to "BS", "CS" to "CS", "BS4K" to "BS4K", networkLabel to "IPTV", "SKY" to "SKY")
        if (availableTypes.isEmpty()) all else all.filter { it.second in availableTypes }
    }
    val subTabFocusRequesters =
        remember(visibleTabs.size) { List(visibleTabs.size) { FocusRequester() } }

    val epgViewModel: com.beeregg2001.komorebi.viewmodel.EpgViewModel =
        androidx.hilt.navigation.compose.hiltViewModel()

    var isHeaderVisible by remember { mutableStateOf(true) }
    var pendingHeaderFocusIndex by remember { mutableStateOf<Int?>(null) }
    var lastLoadedType by remember { mutableStateOf<String?>(null) }
    var hasRenderedFirstFrame by remember { mutableStateOf(false) }

    var isJumping by remember { mutableStateOf(false) }
    var isLongPressHandled by remember { mutableStateOf(false) }

    var lastRequestedTargetTime by remember { mutableStateOf<OffsetDateTime?>(null) }
    var isNextUpdateSeamless by remember { mutableStateOf(false) }
    val errorOrEmptyFocusRequester = remember { FocusRequester() }
    val context = LocalContext.current

    BoxWithConstraints {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()

        val config = remember(
            density,
            colors,
            hideSubChannels,
            columnCount,
            fontSizeScale,
            visibleHours,
            w,
            h
        ) {
            EpgConfig(
                density,
                colors,
                w,
                h,
                columnCount,
                fontSizeScale,
                visibleHours,
                hideSubChannels
            )
        }
        val epgState = remember(config) { EpgState(config) }
        val textMeasurer = rememberTextMeasurer()
        val paidLabel = stringResource(R.string.epg_paid)
        val drawer = remember(config, textMeasurer, paidLabel) { EpgDrawer(config, textMeasurer, paidLabel) }

        val guidePainters = remember { mutableStateMapOf<String, Painter>() }
        val guideTargetWidthPx = remember(config.cwPx) {
            (config.cwPx - 20f).toInt().coerceIn(64, 512)
        }
        val guideTargetHeightPx = remember(config.cwPx) {
            (config.cwPx * 0.5f).toInt().coerceIn(64, 384)
        }
        val visibleGuideUrls by remember(epgState, config, w, h) {
            derivedStateOf {
                collectViewportGuideImageUrls(
                    uiChannels = epgState.uiChannels,
                    scrollX = epgState.targetScrollX,
                    scrollY = epgState.targetScrollY,
                    viewportWidthPx = w,
                    viewportHeightPx = h,
                    timeAxisWidthPx = config.twPx,
                    channelWidthPx = config.cwPx,
                    headerHeightPx = config.hhAreaPx,
                )
            }
        }
        LaunchedEffect(visibleGuideUrls, guideTargetWidthPx, guideTargetHeightPx) {
            if (guidePainters.size > MAX_CACHED_GUIDE_PAINTERS) {
                val evictKeys = guidePainters.keys.filter { it !in visibleGuideUrls }
                for (key in evictKeys) {
                    if (guidePainters.size <= MAX_CACHED_GUIDE_PAINTERS) break
                    guidePainters.remove(key)
                }
            }
            val missingUrls = visibleGuideUrls.filter { it !in guidePainters }
            if (missingUrls.isEmpty()) return@LaunchedEffect
            val imageLoader = context.imageLoader
            val semaphore = Semaphore(4)
            missingUrls.forEach { url ->
                launch {
                    semaphore.withPermit {
                        val request = ImageRequest.Builder(context)
                            .data(url)
                            .size(guideTargetWidthPx, guideTargetHeightPx)
                            .allowRgb565(true)
                            .build()
                        val result = imageLoader.execute(request)
                        if (result is SuccessResult) {
                            val bitmap = (result.drawable as? BitmapDrawable)?.bitmap
                                ?: runCatching { result.drawable.toBitmap() }.getOrNull()
                            if (bitmap != null) {
                                guidePainters[url] = BitmapPainter(bitmap.asImageBitmap())
                            }
                        }
                    }
                }
            }
        }

        val isEpgError = uiState is EpgUiState.Error
        val isEpgEmpty = uiState is EpgUiState.Success &&
            !epgState.isCalculating &&
            epgState.isInitialized &&
            !epgState.hasData

        LaunchedEffect(w, h) { epgState.updateScreenSize(w, h) }

        LaunchedEffect(epgViewModel.epgRestoreTrigger) {
            val triggerTime = epgViewModel.epgRestoreTrigger
            if (triggerTime > 0L) {
                val targetCh = epgViewModel.lastFocusedChannelId
                val targetTime = epgViewModel.lastFocusedTime
                val now = System.currentTimeMillis()

                if (now - triggerTime < 1000L && targetCh != null && targetTime != null) {
                    epgState.restoreFocus(targetCh, targetTime)
                    awaitNextFrame()
                    gridFocusRequester.safeRequestFocusWithRetry("Epg_RestoreGrid")
                }
                epgViewModel.clearEpgFocus()
            }
        }

        androidx.compose.runtime.LaunchedEffect(
            epgState.focusedCol,
            epgState.focusedMin,
            epgState.currentFocusedProgram
        ) {
            val ch = epgState.uiChannels.getOrNull(epgState.focusedCol)
            val prog = epgState.currentFocusedProgram

            if (ch != null && prog != null && prog.title != "（番組情報なし）") {
                val time = com.beeregg2001.komorebi.ui.epg.EpgDataConverter.safeParseTime(
                    prog.start_time,
                    epgState.baseTime
                )
                epgViewModel.saveEpgFocus(ch.wrapper.channel.id, time)
            }
        }

        LaunchedEffect(epgState.hasData) {
            if (epgState.hasData && !hasRenderedFirstFrame && epgViewModel.lastFocusedChannelId == null) {
                epgState.jumpToNow()
            }
        }

        LaunchedEffect(isHeaderVisible, pendingHeaderFocusIndex) {
            if (isHeaderVisible && pendingHeaderFocusIndex != null) {
                val index = pendingHeaderFocusIndex!!
                awaitNextFrame()
                if (index == -2) topTabFocusRequester.safeRequestFocusWithRetry("Epg_TopTab")
                else if (index in subTabFocusRequesters.indices) subTabFocusRequesters[index].safeRequestFocusWithRetry(
                    "Epg_SubTab"
                )
                pendingHeaderFocusIndex = null
            }
        }

        LaunchedEffect(uiState, hideSubChannels, config) {
            if (uiState is EpgUiState.Success) {
                val isTypeChanged = lastLoadedType != null && lastLoadedType != currentType
                lastLoadedType = currentType
                if (isTypeChanged) hasRenderedFirstFrame = false

                isJumping = true
                lastRequestedTargetTime = null

                val prevChannelId = epgViewModel.lastFocusedChannelId

                epgState.updateData(
                    newData = uiState.data,
                    targetTime = uiState.targetTime,
                    currentType = currentType,
                    resetFocus = isTypeChanged
                )

                if (!isTypeChanged && prevChannelId != null) {
                    val targetTime =
                        uiState.targetTime ?: epgViewModel.lastFocusedTime ?: OffsetDateTime.now()
                    epgState.restoreFocus(prevChannelId, targetTime)
                }

                isNextUpdateSeamless = false

                delay(100)
                isJumping = false
            }
        }
        val animationValues = epgDrawAnimation(
            epgState.targetScrollX, epgState.targetScrollY,
            epgState.targetAnimX, epgState.targetAnimY, epgState.targetAnimH, isJumping
        )

        val currentTypeTabRequester = remember(visibleTabs, currentType, subTabFocusRequesters, jumpButtonFocusRequester) {
            val idx = visibleTabs.indexOfFirst { it.second == currentType }
            if (idx in subTabFocusRequesters.indices) subTabFocusRequesters[idx] else jumpButtonFocusRequester
        }

        Column(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = isHeaderVisible || isEpgError || isEpgEmpty,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                EpgHeaderSection(
                    topTabFocusRequester = topTabFocusRequester,
                    mainTabFocusRequester = mainTabFocusRequester,
                    headerFocusRequester = headerFocusRequester,
                    jumpMenuFocusRequester = jumpButtonFocusRequester,
                    searchButtonFocusRequester = searchButtonFocusRequester,
                    gridFocusRequester = if (isEpgError || isEpgEmpty) errorOrEmptyFocusRequester else gridFocusRequester,
                    subTabFocusRequesters = subTabFocusRequesters,
                    availableBroadcastingTypes = visibleTabs,
                    onEpgJumpMenuStateChanged = onEpgJumpMenuStateChanged,
                    onSearchClick = onSearchClick,
                    onTypeChanged = onTypeChanged,
                    currentType = currentType,
                    onContentReady = onContentReady,
                )
            }

            var isContentFocused by remember { mutableStateOf(false) }

            LaunchedEffect(isEpgError, isEpgEmpty) {
                if (isEpgError || isEpgEmpty) {
                    isHeaderVisible = true
                    onContentReady()
                    if (isContentFocused) {
                        awaitNextFrame()
                        errorOrEmptyFocusRequester.safeRequestFocusWithRetry("Epg_ErrorOrEmpty")
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .focusRequester(gridFocusRequester)
                    .onFocusChanged {
                        isContentFocused = it.isFocused
                        if (it.isFocused) isHeaderVisible = false
                    }
                    .onKeyEvent { event ->
                        if (event.key == Key.Back) {
                            if (event.type == KeyEventType.KeyDown) {
                                if (event.nativeKeyEvent.isLongPress) {
                                    isJumping = true
                                    isLongPressHandled = true
                                    onRequestJumpToNow()
                                    return@onKeyEvent true
                                }
                                return@onKeyEvent true
                            }
                            if (event.type == KeyEventType.KeyUp) {
                                if (isLongPressHandled || event.nativeKeyEvent.isCanceled) {
                                    isLongPressHandled = false
                                    isJumping = false
                                    return@onKeyEvent true
                                } else {
                                    isJumping = false
                                    isHeaderVisible = true
                                    pendingHeaderFocusIndex =
                                        visibleTabs.indexOfFirst { it.second == currentType }
                                            .coerceAtLeast(0)
                                    return@onKeyEvent true
                                }
                            }
                        }

                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.DirectionRight -> {
                                    epgState.updatePositions(
                                        epgState.focusedCol + 1,
                                        epgState.focusedMin
                                    ); true
                                }

                                Key.DirectionLeft -> {
                                    epgState.updatePositions(
                                        epgState.focusedCol - 1,
                                        epgState.focusedMin
                                    ); true
                                }

                                Key.DirectionDown -> {
                                    val next = epgState.currentFocusedProgram?.let {
                                        Duration.between(
                                            epgState.baseTime,
                                            EpgDataConverter.safeParseTime(
                                                it.end_time,
                                                epgState.baseTime
                                            )
                                        ).toMinutes().toInt()
                                    } ?: (epgState.focusedMin + 30)

                                    if (next >= epgState.maxScrollMinutes) {
                                        val currentTarget =
                                            (uiState as? EpgUiState.Success)?.targetTime
                                                ?: OffsetDateTime.now()
                                        val nextDayStart =
                                            epgState.baseTime.plusDays(1).plusHours(1)
                                        if (lastRequestedTargetTime != nextDayStart) {
                                            lastRequestedTargetTime = nextDayStart
                                            onUpdateTargetTime(nextDayStart)
                                        }
                                        true
                                    } else {
                                        epgState.updatePositions(epgState.focusedCol, next); true
                                    }
                                }

                                Key.DirectionUp -> {
                                    val prev = epgState.currentFocusedProgram?.let {
                                        Duration.between(
                                            epgState.baseTime,
                                            EpgDataConverter.safeParseTime(
                                                it.start_time,
                                                epgState.baseTime
                                            )
                                        ).toMinutes().toInt() - 1
                                    } ?: (epgState.focusedMin - 30)

                                    if (prev < 0) {
                                        val todayStart =
                                            OffsetDateTime.now().withHour(4).withMinute(0)
                                                .withSecond(0).withNano(0).let {
                                                    if (OffsetDateTime.now().hour < 4) it.minusDays(
                                                        1
                                                    ) else it
                                                }
                                        if (!epgState.baseTime.isBefore(todayStart)) {
                                            isHeaderVisible = true
                                            pendingHeaderFocusIndex =
                                                visibleTabs.indexOfFirst { it.second == currentType }
                                                    .coerceAtLeast(0)
                                        } else {
                                            val prevDayEnd = epgState.baseTime.minusHours(1)
                                            if (lastRequestedTargetTime != prevDayEnd) {
                                                lastRequestedTargetTime = prevDayEnd
                                                onUpdateTargetTime(prevDayEnd)
                                            }
                                        }
                                        true
                                    } else {
                                        epgState.updatePositions(epgState.focusedCol, prev); true
                                    }
                                }

                                else -> false
                            }
                        } else if (event.type == KeyEventType.KeyUp) {
                            if (event.nativeKeyEvent.isCanceled) return@onKeyEvent true
                            when (event.key) {
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                    epgState.currentFocusedProgram?.let {
                                        if (it.title != "（番組情報なし）") onProgramSelected(it)
                                    }; true
                                }

                                else -> false
                            }
                        } else false
                    }
                    .focusable()
            ) {
                if (epgState.hasData) {
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithCache {
                                onDrawBehind {
                                    // ★ アニメーション値はここ（描画フェーズ）で初めて読む。
                                    //   これにより値の変化は再コンポーズではなく再描画のみを誘発する。
                                    drawer.draw(
                                        drawScope = this,
                                        state = epgState,
                                        animValues = animationValues(),
                                        logoPainters = filteredLogoPainters,
                                        guidePainters = guidePainters,
                                        isGridFocused = isContentFocused || epgState.hasData,
                                        reserveMap = reserveMap,
                                        clockPainter = clockPainter,
                                        timeFormat = timeFormat
                                    )
                                    // 初回フレーム到達フラグ。毎フレーム書き込むと
                                    // 描画フェーズからの state 書き込みが繰り返されるためガードする。
                                    if (!hasRenderedFirstFrame) hasRenderedFirstFrame = true
                                }
                            })
                }

                if (isEpgError) {
                    val errorReason = (uiState as EpgUiState.Error).message
                        .ifBlank { stringResource(R.string.epg_load_error_reason_default) }
                    EpgStatusPanel(
                        title = stringResource(R.string.epg_load_error_title),
                        detail = errorReason,
                        actionLabel = stringResource(R.string.epg_retry),
                        actionFocusRequester = errorOrEmptyFocusRequester,
                        upFocusRequester = currentTypeTabRequester,
                        leftFocusRequester = mainTabFocusRequester,
                        onAction = { epgViewModel.refreshEpgData() },
                    )
                } else if (isEpgEmpty) {
                    EpgStatusPanel(
                        title = stringResource(R.string.epg_empty_title),
                        detail = stringResource(R.string.epg_empty_hint),
                        actionLabel = stringResource(R.string.epg_reload),
                        actionFocusRequester = errorOrEmptyFocusRequester,
                        upFocusRequester = currentTypeTabRequester,
                        leftFocusRequester = mainTabFocusRequester,
                        onAction = { epgViewModel.refreshEpgData() },
                    )
                } else if (uiState is EpgUiState.Loading || epgState.isCalculating || (!hasRenderedFirstFrame && !isJumping)) {
                    EpgGridSkeleton()
                }
            }
        }
    }
}

@Composable
private fun EpgStatusPanel(
    title: String,
    detail: String,
    actionLabel: String,
    actionFocusRequester: FocusRequester,
    upFocusRequester: FocusRequester,
    leftFocusRequester: FocusRequester,
    onAction: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 48.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = detail,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 600.dp),
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onAction,
            modifier = Modifier
                .focusRequester(actionFocusRequester)
                .focusProperties {
                    up = upFocusRequester
                    left = leftFocusRequester
                    right = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                },
        ) {
            Text(text = actionLabel)
        }
    }
}

@Composable
fun EpgHeaderSection(
    topTabFocusRequester: FocusRequester,
    mainTabFocusRequester: FocusRequester = topTabFocusRequester,
    headerFocusRequester: FocusRequester,
    jumpMenuFocusRequester: FocusRequester,
    searchButtonFocusRequester: FocusRequester,
    gridFocusRequester: FocusRequester,
    subTabFocusRequesters: List<FocusRequester>,
    availableBroadcastingTypes: List<Pair<String, String>>,
    onEpgJumpMenuStateChanged: (Boolean) -> Unit,
    onSearchClick: () -> Unit,
    onTypeChanged: (String) -> Unit,
    currentType: String,
    onContentReady: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val currentTypeIndex = remember(
        currentType,
        availableBroadcastingTypes
    ) { availableBroadcastingTypes.indexOfFirst { it.second == currentType }.coerceAtLeast(0) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(72.dp)
            .background(colors.surface.copy(alpha = 0.95f))
            .padding(top = 16.dp, bottom = 8.dp, start = 12.dp, end = 248.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            var isJumpBtnFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .width(92.dp)
                    .fillMaxHeight()
                    .onFocusChanged { isJumpBtnFocused = it.isFocused }
                    .then(
                        if (availableBroadcastingTypes.isEmpty()) {
                            Modifier
                                .focusRequester(headerFocusRequester)
                                .onGloballyPositioned { onContentReady() }
                        } else Modifier
                    )
                    .focusRequester(jumpMenuFocusRequester)
                    .focusProperties {
                        left = mainTabFocusRequester
                        right =
                            if (subTabFocusRequesters.isNotEmpty()) subTabFocusRequesters[0] else searchButtonFocusRequester
                        down = gridFocusRequester; up = topTabFocusRequester
                    }
                    .onKeyEvent { event ->
                        if (event.key == Key.Back || event.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_BACK) {
                            if (event.type == KeyEventType.KeyDown) return@onKeyEvent true
                            if (event.type == KeyEventType.KeyUp) {
                                if (!event.nativeKeyEvent.isCanceled) topTabFocusRequester.safeRequestFocus("EpgJump_Back")
                                return@onKeyEvent true
                            }
                        }
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.DirectionUp -> {
                                    topTabFocusRequester.safeRequestFocus("EpgJump_Up"); return@onKeyEvent true
                                }

                                Key.DirectionCenter, Key.Enter -> {
                                    onEpgJumpMenuStateChanged(true); return@onKeyEvent true
                                }
                            }
                        }
                        false
                    }
                    .focusable()
                    .background(
                        if (isJumpBtnFocused) colors.textPrimary else Color.Transparent,
                        RoundedCornerShape(8.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.epg_jump),
                    color = if (isJumpBtnFocused) (if (colors.isDark) Color.Black else Color.White) else colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
            }

            availableBroadcastingTypes.forEachIndexed { index, (label, apiValue) ->
                var isTabFocused by remember { mutableStateOf(false) }
                val requester = subTabFocusRequesters[index]
                val isTarget = index == currentTypeIndex

                Box(
                    modifier = Modifier
                        .width(76.dp)
                        .fillMaxHeight()
                        .onFocusChanged { isTabFocused = it.isFocused }
                        .then(if (isTarget) Modifier.focusRequester(headerFocusRequester) else Modifier)
                        .then(if (isTarget) Modifier.onGloballyPositioned { onContentReady() } else Modifier)
                        .focusRequester(requester)
                        .focusProperties {
                            left =
                                if (index == 0) jumpMenuFocusRequester else subTabFocusRequesters[index - 1]
                            right =
                                if (index == availableBroadcastingTypes.size - 1) searchButtonFocusRequester else subTabFocusRequesters[index + 1]
                            down = gridFocusRequester
                            up = topTabFocusRequester
                        }
                        .onKeyEvent { event ->
                            if (event.key == Key.Back || event.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_BACK) {
                                if (event.type == KeyEventType.KeyDown) return@onKeyEvent true
                                if (event.type == KeyEventType.KeyUp) {
                                    if (!event.nativeKeyEvent.isCanceled) topTabFocusRequester.safeRequestFocus("EpgHeader_Back")
                                    return@onKeyEvent true
                                }
                            }
                            if (event.type == KeyEventType.KeyDown) {
                                when (event.key) {
                                    Key.DirectionUp -> {
                                        topTabFocusRequester.safeRequestFocus("EpgHeader_Up"); return@onKeyEvent true
                                    }

                                    Key.DirectionCenter, Key.Enter -> {
                                        onTypeChanged(apiValue); return@onKeyEvent true
                                    }
                                }
                            }
                            false
                        }
                        .focusable()
                        .background(
                            if (isTabFocused) colors.textPrimary else Color.Transparent,
                            RoundedCornerShape(8.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = if (isTabFocused) (if (colors.isDark) Color.Black else Color.White) else colors.textPrimary,
                        fontSize = 15.sp
                    )
                    if (currentType == apiValue && !isTabFocused) Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(0.6f)
                            .height(3.dp)
                            .background(colors.accent, RoundedCornerShape(1.5.dp))
                    )
                }
            }

            var isSearchBtnFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .fillMaxHeight()
                    .onFocusChanged { isSearchBtnFocused = it.isFocused }
                    .focusRequester(searchButtonFocusRequester)
                    .focusProperties {
                        left =
                            if (subTabFocusRequesters.isNotEmpty()) subTabFocusRequesters.last() else jumpMenuFocusRequester
                        right = topTabFocusRequester
                        down = gridFocusRequester
                        up = topTabFocusRequester
                    }
                    .onKeyEvent { event ->
                        if (event.key == Key.Back || event.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_BACK) {
                            if (event.type == KeyEventType.KeyDown) return@onKeyEvent true
                            if (event.type == KeyEventType.KeyUp) {
                                if (!event.nativeKeyEvent.isCanceled) topTabFocusRequester.safeRequestFocus("EpgSearch_Back")
                                return@onKeyEvent true
                            }
                        }
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.DirectionUp -> {
                                    topTabFocusRequester.safeRequestFocus("EpgSearch_Up"); return@onKeyEvent true
                                }

                                Key.DirectionCenter, Key.Enter -> {
                                    onSearchClick(); return@onKeyEvent true
                                }
                            }
                        }
                        false
                    }
                    .focusable()
                    .background(
                        if (isSearchBtnFocused) colors.textPrimary else Color.Transparent,
                        RoundedCornerShape(8.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = stringResource(R.string.epg_search),
                    tint = if (isSearchBtnFocused) (if (colors.isDark) Color.Black else Color.White) else colors.textPrimary
                )
            }
        }
    }
}
