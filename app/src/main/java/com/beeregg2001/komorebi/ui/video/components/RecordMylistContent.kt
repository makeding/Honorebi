@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.components

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.*
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.util.toDeviceTime
import com.beeregg2001.komorebi.ui.components.recordedThumbnailCacheKey
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.ui.components.tvConfirmOrMenuAction
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidthCard
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusGrid
import com.beeregg2001.komorebi.ui.video.FocusTicket
import com.beeregg2001.komorebi.ui.video.FocusTicketManager
import java.time.OffsetDateTime

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun RecordMylistContent(
    programs: List<RecordedProgram>,
    konomiIp: String,
    konomiPort: String,
    timeFormat: String,
    gridState: LazyGridState,
    firstItemFocusRequester: FocusRequester,
    backButtonFocusRequester: FocusRequester,
    onOpenNavPane: () -> Unit,
    onProgramClick: (RecordedProgram, Double?) -> Unit,
    onRemoveFromMylist: (RecordedProgram) -> Unit,
    ticketManager: FocusTicketManager,
    onFocusedItemChanged: (RecordedProgram?) -> Unit,
    onOpenSeries: ((Int, String) -> Unit)? = null,
    onSeriesSearch: ((String) -> Unit)? = null,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val spoilerBlur = LocalSpoilerBlurEnabled.current
    var actionTarget by remember { mutableStateOf<RecordedProgram?>(null) }

    if (programs.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(firstItemFocusRequester),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.BookmarkBorder,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = stringResource(R.string.video_ui_a750d6393183),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textSecondary,
                )
                Text(
                    text = stringResource(R.string.video_ui_44b3c99ba074),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                )
            }
        }
        return
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 232.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 32.dp, top = 16.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        itemsIndexed(programs, key = { _, p -> p.id }) { index, program ->
            var isFocused by remember { mutableStateOf(false) }
            val fallbackUrl = program.apiThumbnailUrl
                ?: UrlBuilder.getThumbnailUrl("KONOMITV", konomiIp, konomiPort, program.id.toString())
            val primaryUrl = program.directThumbnailUrl ?: fallbackUrl
            var thumbUrl by remember(program.id, primaryUrl) { mutableStateOf(primaryUrl) }
            val cacheKey = program.recordedThumbnailCacheKey(thumbUrl)
            val dateLabel = remember(program.startTime, timeFormat) {
                runCatching {
                    ProgramTimeFormatter.formatDateTime(
                        OffsetDateTime.parse(program.startTime).toDeviceTime(),
                        timeFormat,
                        "M/d(E)",
                    )
                }.getOrDefault("")
            }

            Surface(
                onClick = { onProgramClick(program, null) },
                modifier = Modifier
                    .then(if (index == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier)
                    .onFocusChanged {
                        isFocused = it.isFocused
                        if (it.isFocused) onFocusedItemChanged(program)
                    }
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && index % 4 == 0) {
                            onOpenNavPane()
                            true
                        } else if (ev.type == KeyEventType.KeyDown && ev.key == Key.Menu) {
                            actionTarget = program
                            true
                        } else false
                    }
                    .tvConfirmOrMenuAction(
                        onClick = { onProgramClick(program, null) },
                        onMenuAction = { actionTarget = program },
                    ),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(TvCardRadiusGrid)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = colors.surface1,
                    focusedContainerColor = colors.surface2,
                    contentColor = colors.textPrimary,
                    focusedContentColor = colors.textPrimary,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = RoundedCornerShape(TvCardRadiusGrid)),
                    focusedBorder = Border(BorderStroke(TvCardFocusBorderWidthCard, colors.accent), shape = RoundedCornerShape(TvCardRadiusGrid)),
                ),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(topStart = TvCardRadiusGrid, topEnd = TvCardRadiusGrid))
                            .background(colors.surface2),
                    ) {
                        val imageRequest = remember(context, program.id, thumbUrl, cacheKey) {
                            ImageRequest.Builder(context)
                                .data(program.recordedThumbnailModel(thumbUrl))
                                .memoryCacheKey(cacheKey)
                                .diskCacheKey(cacheKey)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .build()
                        }
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = program.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                            onError = {
                                if (thumbUrl == primaryUrl && primaryUrl != fallbackUrl) {
                                    thumbUrl = fallbackUrl
                                }
                            },
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .background(colors.overlay.copy(alpha = 0.8f), RoundedCornerShape(6.dp))
                                .padding(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmark,
                                contentDescription = stringResource(R.string.video_ui_62024732bca4),
                                tint = colors.accent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, 
                                program.title,
                                enabled = spoilerBlur,
                                isWatched = program.playbackPosition > 5.0,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isFocused) colors.textPrimary else colors.textPrimary.copy(alpha = 0.92f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = listOfNotNull(
                                program.channel?.name?.takeIf { it.isNotBlank() },
                                dateLabel.takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    actionTarget?.let { target ->
        val maxDialogWidth = minOf(680, LocalConfiguration.current.screenWidthDp - 64).coerceAtLeast(320).dp
        val seriesTarget = com.beeregg2001.komorebi.ui.home.resolveSeriesJumpTarget(
            rawTitle = target.title,
            explicitSeriesId = target.seriesId,
            explicitSeriesName = target.seriesName,
        )
        moe.huggy.honorebi.ui.input.RemoteAlertDialog(
            onDismissRequest = { actionTarget = null },
            modifier = Modifier.widthIn(min = 320.dp, max = maxDialogWidth).padding(horizontal = 16.dp),
            properties = DialogProperties(usePlatformDefaultWidth = false),
            containerColor = colors.overlay,
            title = {
                Text(
                    text = target.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.video_ui_5a48dce904bd),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            },
            confirmButton = {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            actionTarget = null
                            onProgramClick(target, null)
                        },
                    ) {
                        Text(stringResource(R.string.video_text_d25e1490afd4), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    if (seriesTarget != null && (onOpenSeries != null || onSeriesSearch != null)) {
                        Button(
                            onClick = {
                                actionTarget = null
                                when (seriesTarget) {
                                    is com.beeregg2001.komorebi.ui.home.SeriesJumpTarget.BySeriesId -> {
                                        if (onOpenSeries != null) {
                                            onOpenSeries(seriesTarget.seriesId, seriesTarget.displayTitle)
                                        } else {
                                            onSeriesSearch?.invoke(com.beeregg2001.komorebi.util.TitleNormalizer.toSqlSearchQuery(seriesTarget.displayTitle))
                                        }
                                    }
                                    is com.beeregg2001.komorebi.ui.home.SeriesJumpTarget.ByKeyword -> {
                                        onSeriesSearch?.invoke(seriesTarget.query)
                                    }
                                }
                            },
                        ) {
                            Text(
                                text = if (seriesTarget is com.beeregg2001.komorebi.ui.home.SeriesJumpTarget.BySeriesId) {
                                    stringResource(R.string.home_conditional_3)
                                } else {
                                    stringResource(R.string.home_conditional_4)
                                },
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Button(
                        onClick = {
                            actionTarget = null
                            onRemoveFromMylist(target)
                        },
                    ) {
                        Text(stringResource(R.string.video_text_20bb205d62eb), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    Button(onClick = { actionTarget = null }) {
                        Text(stringResource(R.string.video_text_f6c244f98893), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            },
        )
    }
}
