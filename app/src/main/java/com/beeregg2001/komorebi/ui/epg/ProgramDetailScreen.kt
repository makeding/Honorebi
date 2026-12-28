@file:OptIn(UnstableApi::class)

package com.beeregg2001.komorebi.ui.epg

import android.os.Build
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import androidx.tv.material3.*
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.model.ToruCount
import com.beeregg2001.komorebi.data.model.ToruCountLevel
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.common.UserFacingFailure
import com.beeregg2001.komorebi.data.util.toDeviceTime
import com.beeregg2001.komorebi.ui.theme.SystemFontFamily
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.ui.focus.awaitNextFrame
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.reserve.EpgReserveDialog
import com.beeregg2001.komorebi.util.TitleNormalizer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ProgramDetailMode {
    EPG, RESERVE
}

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun ProgramDetailScreen(
    program: EpgProgram,
    mode: ProgramDetailMode = ProgramDetailMode.EPG,
    isReserved: Boolean = false,
    isReadOnly: Boolean = false,
    onPlayClick: (EpgProgram) -> Unit = {},
    onRecordClick: (EpgProgram) -> Unit = {},
    recordFailure: UserFacingFailure? = null,
    isRecordSubmitting: Boolean = false,
    onRecordDetailClick: (EpgProgram) -> Unit = {},
    onEpgReserveClick: (
        program: EpgProgram, keyword: String, daysOfWeek: Set<Int>, startHour: Int, startMin: Int, endHour: Int, endMin: Int,
        excludeKeyword: String, isTitleOnly: Boolean, broadcastType: String,
        isFuzzySearch: Boolean, duplicateScope: String, priority: Int,
        isEventRelay: Boolean, isExactRecord: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _, _, _, _, _ -> },
    onEditReserveClick: (EpgProgram) -> Unit = {},
    onDeleteReserveClick: (EpgProgram) -> Unit = {},
    onBackClick: () -> Unit,
    initialFocusRequester: FocusRequester,
    timeFormat: String = "24H", // ★ 追加: 12H/24H フォーマットを受け取る
    toruCount: ToruCount? = null,
) {
    // 軽量化された番組データ(ID欠落)の場合、channel_id から自動的に補完する
    val safeProgram = remember(program) {
        var nId = program.network_id
        var sId = program.service_id

        if (nId == 0 || sId == 0) {
            val nidMatch = Regex("NID(\\d+)").find(program.channel_id)
            val sidMatch = Regex("SID(\\d+)").find(program.channel_id)

            if (nId == 0) nId = nidMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (sId == 0) sId = sidMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
        }

        program.copy(
            network_id = nId,
            service_id = sId
        )
    }

    val now = OffsetDateTime.now()
    val startTime = try {
        OffsetDateTime.parse(safeProgram.start_time)
    } catch (e: Exception) {
        now
    }
    val endTime = try {
        OffsetDateTime.parse(safeProgram.end_time)
    } catch (e: Exception) {
        now
    }
    val colors = KomorebiTheme.colors

    val isPast = endTime.isBefore(now)
    val isBroadcasting = now.isAfter(startTime) && now.isBefore(endTime)
    val isFuture = startTime.isAfter(now)

    val recordRed = Color(0xFFC62828)
    val recordDarkRed = Color(0xFF421C1C)
    val seriesReserveOrange = Color(0xFFE65100)

    var isReady by remember { mutableStateOf(false) }
    var isClickEnabled by remember { mutableStateOf(false) }
    var showEpgReserveDialog by remember { mutableStateOf(false) }

    val epgReserveButtonRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(safeProgram) {
        isClickEnabled = false
        yield()
        awaitNextFrame()
        initialFocusRequester.safeRequestFocus("ProgramDetail")
        isReady = true
        delay(400)
        isClickEnabled = true
    }

    BackHandler(enabled = true) {
        if (showEpgReserveDialog) {
            showEpgReserveDialog = false
            coroutineScope.launch {
                awaitNextFrame()
                epgReserveButtonRequester.safeRequestFocus("ProgramDetail")
            }
        } else {
            onBackClick()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .focusGroup()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(colors.surface, colors.background)
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(48.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(0.3f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.Start
            ) {
                if (mode == ProgramDetailMode.EPG && !isReadOnly) {
                    Text(
                        text = recordFailure?.let { "${it.message} [${it.code}]" } ?: " ",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().height(80.dp),
                    )
                }
                if (!isReadOnly) {
                    if (mode == ProgramDetailMode.RESERVE) {
                        Button(
                            onClick = { if (isClickEnabled) onEditReserveClick(safeProgram) },
                            colors = ButtonDefaults.colors(
                                containerColor = colors.textPrimary.copy(alpha = 0.1f),
                                contentColor = colors.textPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(initialFocusRequester)
                        ) {
                            Text(
                                stringResource(R.string.epg_modify_reservation),
                                fontFamily = SystemFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Button(
                            onClick = { if (isClickEnabled) onDeleteReserveClick(safeProgram) },
                            colors = ButtonDefaults.colors(
                                containerColor = recordRed,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                stringResource(R.string.epg_delete_reservation),
                                fontFamily = SystemFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        if (isBroadcasting) {
                            Button(
                                onClick = { if (isClickEnabled) onPlayClick(safeProgram) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(initialFocusRequester),
                                colors = ButtonDefaults.colors(
                                    containerColor = colors.textPrimary,
                                    contentColor = if (colors.isDark) Color.Black else Color.White
                                )
                            ) {
                                Text(
                                    stringResource(R.string.epg_watch),
                                    fontFamily = SystemFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            if (isReserved) {
                                Button(
                                    onClick = { if (isClickEnabled) onEditReserveClick(safeProgram) },
                                    colors = ButtonDefaults.colors(
                                        containerColor = colors.textPrimary.copy(alpha = 0.1f),
                                        contentColor = colors.textPrimary
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        stringResource(R.string.epg_modify_reservation),
                                        fontFamily = SystemFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Button(
                                    onClick = { if (isClickEnabled) onDeleteReserveClick(safeProgram) },
                                    colors = ButtonDefaults.colors(
                                        containerColor = recordRed,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        stringResource(R.string.epg_delete_reservation),
                                        fontFamily = SystemFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                Button(
                                    onClick = { if (isClickEnabled && !isRecordSubmitting) onRecordClick(safeProgram) },
                                    modifier = Modifier.fillMaxWidth()
                                        .semantics { if (isRecordSubmitting) disabled() },
                                    colors = ButtonDefaults.colors(
                                        containerColor = recordRed,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Text(
                                        stringResource(if (isRecordSubmitting) R.string.epg_processing else R.string.epg_record),
                                        fontFamily = SystemFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Button(
                                    onClick = { if (isClickEnabled) showEpgReserveDialog = true },
                                    colors = ButtonDefaults.colors(
                                        containerColor = seriesReserveOrange,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(epgReserveButtonRequester)
                                ) {
                                    Text(
                                        stringResource(R.string.epg_reserve_epg),
                                        fontFamily = SystemFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Button(
                                    onClick = { if (isClickEnabled) onRecordDetailClick(safeProgram) },
                                    colors = ButtonDefaults.colors(
                                        containerColor = recordDarkRed,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(stringResource(R.string.epg_record_details), fontFamily = SystemFontFamily) }
                            }

                        } else if (isFuture) {
                            if (isReserved) {
                                Button(
                                    onClick = { if (isClickEnabled) onEditReserveClick(safeProgram) },
                                    colors = ButtonDefaults.colors(
                                        containerColor = colors.textPrimary.copy(alpha = 0.1f),
                                        contentColor = colors.textPrimary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(initialFocusRequester)
                                ) {
                                    Text(
                                        stringResource(R.string.epg_modify_reservation),
                                        fontFamily = SystemFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Button(
                                    onClick = { if (isClickEnabled) onDeleteReserveClick(safeProgram) },
                                    colors = ButtonDefaults.colors(
                                        containerColor = recordRed,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        stringResource(R.string.epg_delete_reservation),
                                        fontFamily = SystemFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                Button(
                                    onClick = { if (isClickEnabled && !isRecordSubmitting) onRecordClick(safeProgram) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(initialFocusRequester)
                                        .semantics { if (isRecordSubmitting) disabled() },
                                    colors = ButtonDefaults.colors(
                                        containerColor = recordRed,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Text(
                                        stringResource(if (isRecordSubmitting) R.string.epg_processing else R.string.epg_reserve_recording),
                                        fontFamily = SystemFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Button(
                                    onClick = { if (isClickEnabled) showEpgReserveDialog = true },
                                    colors = ButtonDefaults.colors(
                                        containerColor = seriesReserveOrange,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(epgReserveButtonRequester)
                                ) {
                                    Text(
                                        stringResource(R.string.epg_reserve_epg),
                                        fontFamily = SystemFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Button(
                                    onClick = { if (isClickEnabled) onRecordDetailClick(safeProgram) },
                                    colors = ButtonDefaults.colors(
                                        containerColor = recordDarkRed,
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text(stringResource(R.string.epg_reservation_details), fontFamily = SystemFontFamily) }
                            }
                        } else {
                            Button(
                                onClick = {},
                                enabled = false,
                                colors = ButtonDefaults.colors(
                                    containerColor = colors.textSecondary.copy(0.3f),
                                    contentColor = colors.textSecondary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(initialFocusRequester)
                            ) {
                                Text(
                                    stringResource(R.string.epg_program_ended),
                                    fontFamily = SystemFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { if (isClickEnabled) onBackClick() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isReadOnly || (isPast && mode == ProgramDetailMode.EPG)) Modifier.focusRequester(
                                initialFocusRequester
                            ) else Modifier
                        ),
                    colors = ButtonDefaults.colors(
                        containerColor = Color.Transparent,
                        contentColor = colors.textPrimary,
                        focusedContainerColor = colors.textPrimary,
                        focusedContentColor = if (colors.isDark) Color.Black else Color.White
                    ),
                    border = ButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.5f))),
                        focusedBorder = Border(BorderStroke(2.dp, colors.accent))
                    )
                ) { Text(stringResource(R.string.epg_back), fontFamily = SystemFontFamily) }
            }

            Spacer(modifier = Modifier.width(56.dp))

            val scrollState = rememberScrollState()

            Column(
                modifier = Modifier
                    .weight(0.7f)
                    .fillMaxHeight()
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.DirectionDown -> {
                                    coroutineScope.launch { scrollState.animateScrollTo(scrollState.value + 300) }; true
                                }

                                Key.DirectionUp -> {
                                    coroutineScope.launch { scrollState.animateScrollTo(scrollState.value - 300) }; true
                                }

                                else -> false
                            }
                        } else false
                    }
                    .focusable()
                    .verticalScroll(scrollState)
            ) {
                safeProgram.gguideImageUrl?.let { imageUrl ->
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(180.dp),
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                }
                // ★ 修正: timeFormat に応じた日付・時刻のフォーマット
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = ProgramTimeFormatter.formatRange(startTime.toDeviceTime(), endTime.toDeviceTime(), timeFormat, "yyyy/MM/dd(E)", " ～ "),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.textSecondary,
                        fontFamily = SystemFontFamily
                    )
                    if (toruCount != null) {
                        ToruCountBadge(toruCount = toruCount)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = safeProgram.title,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.Bold,
                        lineHeight = 46.sp
                    ),
                    color = colors.textPrimary, fontFamily = SystemFontFamily
                )
                Spacer(modifier = Modifier.height(32.dp))
                Text(
                    stringResource(R.string.epg_program_overview),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    fontFamily = SystemFontFamily,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = safeProgram.description ?: stringResource(R.string.epg_no_description),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textSecondary,
                    fontFamily = SystemFontFamily,
                    lineHeight = 28.sp
                )

                if (isReady) {
                    ProgramDetailedInfo(safeProgram)
                }
                Spacer(modifier = Modifier.height(60.dp))
            }
        }

        if (showEpgReserveDialog) {
            EpgReserveDialog(
                initialKeyword = TitleNormalizer.extractDisplayTitle(safeProgram.title),
                initialStartTime = startTime,
                initialEndTime = endTime,
                timeFormat = timeFormat,
                onConfirm = { keyword, daysOfWeek, sH, sM, eH, eM, exc, tOnly, bType, fuzzy, dup, pri, relay, exact ->
                    showEpgReserveDialog = false
                    onEpgReserveClick(
                        safeProgram,
                        keyword,
                        daysOfWeek,
                        sH,
                        sM,
                        eH,
                        eM,
                        exc,
                        tOnly,
                        bType,
                        fuzzy,
                        dup,
                        pri,
                        relay,
                        exact
                    )
                },
                onDismiss = {
                    showEpgReserveDialog = false
                    coroutineScope.launch {
                        awaitNextFrame()
                        epgReserveButtonRequester.safeRequestFocus("ProgramDetail")
                    }
                }
            )
        }
    }
}

@Composable
fun ToruCountBadge(
    toruCount: ToruCount,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val (bgColor, fgColor) = when (toruCount.level()) {
        ToruCountLevel.FESTIVAL -> Color(0xFFD32F2F).copy(alpha = 0.24f) to Color(0xFFFF8A80)
        ToruCountLevel.SO_MANY -> Color(0xFFE65100).copy(alpha = 0.24f) to Color(0xFFFFAB40)
        ToruCountLevel.MANY -> Color(0xFFF9A825).copy(alpha = 0.22f) to Color(0xFFFFD54F)
        ToruCountLevel.NORMAL -> colors.surface2 to colors.textSecondary
    }
    Box(
        modifier = modifier
            .background(bgColor, androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = stringResource(R.string.toru_count_label, toruCount.count),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            maxLines = 1,
        )
    }
}

@Composable
fun ProgramDetailedInfo(program: EpgProgram) {
    val colors = KomorebiTheme.colors
    Column {
        if (program.channel_id.startsWith("tif:")) {
            Text(
                text = stringResource(R.string.epg_scrambled_status, stringResource(when (program.is_scrambled) {
                    true -> R.string.epg_yes
                    false -> R.string.epg_no
                    null -> R.string.epg_no_information
                })),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
            )
        }
        program.detail?.forEach { (label, content) ->
            if (content.isNotBlank()) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    fontFamily = SystemFontFamily,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    fontFamily = SystemFontFamily,
                    lineHeight = 24.sp
                )
            }
        }
    }
}
