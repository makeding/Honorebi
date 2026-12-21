@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.components

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.*
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.CaptureItem
import com.beeregg2001.komorebi.data.model.CaptureProgramAlbumItem
import com.beeregg2001.komorebi.data.model.CaptureProgramItem
import com.beeregg2001.komorebi.data.util.toDeviceTime
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidthCard
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusGrid
import java.time.OffsetDateTime

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun RecordCapturesContent(
    captures: List<CaptureItem>,
    capturePrograms: Map<Int, CaptureProgramItem>,
    captureAlbums: List<CaptureProgramAlbumItem>,
    selectedProgramId: Int?,
    timeFormat: String,
    gridState: LazyGridState,
    firstItemFocusRequester: FocusRequester,
    resolveImageUrl: suspend (captureId: Int, fileHash: String) -> String,
    onSelectProgram: (Int?) -> Unit,
    onOpenNavPane: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    var viewerIndex by remember { mutableStateOf<Int?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        // タイムライン / 番組別フィルター行
        if (captureAlbums.isNotEmpty() || selectedProgramId != null) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                item(key = "all") {
                    val isSelected = selectedProgramId == null
                    Surface(
                        onClick = { onSelectProgram(null) },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) colors.accent.copy(alpha = 0.24f) else colors.surface1,
                            focusedContainerColor = colors.surface2,
                            contentColor = if (isSelected) colors.accent else colors.textPrimary,
                            focusedContentColor = colors.textPrimary,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                BorderStroke(1.dp, if (isSelected) colors.accent else colors.borderSubtle),
                                shape = RoundedCornerShape(20.dp),
                            ),
                            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = RoundedCornerShape(20.dp)),
                        ),
                    ) {
                        Text(
                            text = stringResource(R.string.video_ui_cad6ea1f2ad7),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
                items(captureAlbums, key = { it.id }) { album ->
                    val isSelected = selectedProgramId == album.id
                    Surface(
                        onClick = { onSelectProgram(if (isSelected) null else album.id) },
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) colors.accent.copy(alpha = 0.24f) else colors.surface1,
                            focusedContainerColor = colors.surface2,
                            contentColor = if (isSelected) colors.accent else colors.textPrimary,
                            focusedContentColor = colors.textPrimary,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border(
                                BorderStroke(1.dp, if (isSelected) colors.accent else colors.borderSubtle),
                                shape = RoundedCornerShape(20.dp),
                            ),
                            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = RoundedCornerShape(20.dp)),
                        ),
                    ) {
                        Text(
                            text = "${album.title} (${album.captureCount})",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .widthIn(max = 260.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        if (captures.isEmpty()) {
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
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(44.dp),
                    )
                    Text(
                        text = stringResource(R.string.video_ui_cbdcb392d292),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textSecondary,
                    )
                    Text(
                        text = stringResource(R.string.video_ui_518293b0d6dd),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textMuted,
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 232.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 32.dp, top = 8.dp, bottom = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(captures, key = { _, c -> c.id }) { index, capture ->
                    var imageUrl by remember(capture.id, capture.fileHash) { mutableStateOf("") }
                    LaunchedEffect(capture.id, capture.fileHash) {
                        imageUrl = resolveImageUrl(capture.id, capture.fileHash)
                    }
                    val program = capture.captureProgramId?.let { capturePrograms[it] }
                    val capturedLabel = remember(capture.capturedAt, timeFormat) {
                        runCatching {
                            ProgramTimeFormatter.formatDateTime(
                                OffsetDateTime.parse(capture.capturedAt).toDeviceTime(),
                                timeFormat,
                                "M/d(E)",
                            )
                        }.getOrDefault(capture.capturedAt.take(16))
                    }

                    Surface(
                        onClick = { viewerIndex = index },
                        modifier = Modifier
                            .then(if (index == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft && index % 4 == 0) {
                                    onOpenNavPane()
                                    true
                                } else false
                            },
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
                                if (imageUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(imageUrl).build(),
                                        contentDescription = program?.title ?: "Capture ${capture.id}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = program?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.video_no_program_info),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = capturedLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    viewerIndex?.let { currentIdx ->
        val safeIdx = currentIdx.coerceIn(0, (captures.size - 1).coerceAtLeast(0))
        val currentCapture = captures.getOrNull(safeIdx)
        if (currentCapture != null) {
            CaptureLightboxDialog(
                capture = currentCapture,
                program = currentCapture.captureProgramId?.let { capturePrograms[it] },
                index = safeIdx,
                total = captures.size,
                resolveImageUrl = resolveImageUrl,
                onPrev = { if (safeIdx > 0) viewerIndex = safeIdx - 1 },
                onNext = { if (safeIdx < captures.lastIndex) viewerIndex = safeIdx + 1 },
                onDismiss = { viewerIndex = null },
            )
        }
    }
}

@Composable
private fun CaptureLightboxDialog(
    capture: CaptureItem,
    program: CaptureProgramItem?,
    index: Int,
    total: Int,
    resolveImageUrl: suspend (Int, String) -> String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    var imageUrl by remember(capture.id, capture.fileHash) { mutableStateOf("") }

    LaunchedEffect(capture.id, capture.fileHash) {
        imageUrl = resolveImageUrl(capture.id, capture.fileHash)
    }
    LaunchedEffect(Unit) {
        focusRequester.safeRequestFocusWithRetry("CaptureLightbox")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .focusRequester(focusRequester)
                .focusable()
                .onKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown) {
                        when (ev.key) {
                            Key.DirectionLeft -> { onPrev(); true }
                            Key.DirectionRight -> { onNext(); true }
                            Key.Back, Key.Escape, Key.Enter, Key.DirectionCenter -> { onDismiss(); true }
                            else -> false
                        }
                    } else false
                },
        ) {
            if (imageUrl.isNotBlank()) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(imageUrl).build(),
                    contentDescription = program?.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 32.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.video_capture_position, program?.title ?: stringResource(R.string.video_category_captures), index + 1, total),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                )
                if (!capture.captionText.isNullOrBlank()) {
                    Text(
                        text = capture.captionText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(R.string.video_ui_d561f349ad50),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                )
            }
        }
    }
}
