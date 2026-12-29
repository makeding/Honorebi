@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.components

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.huggy.honorebi.ui.input.RemoteDialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.*
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.CaptureItem
import com.beeregg2001.komorebi.data.model.CaptureProgramAlbumItem
import com.beeregg2001.komorebi.data.model.CaptureProgramItem
import com.beeregg2001.komorebi.data.model.CaptureTagItem
import com.beeregg2001.komorebi.data.util.toDeviceTime
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogBackdropScrim
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.setting.DialogTextField
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidthCard
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusGrid
import retrofit2.HttpException
import java.time.OffsetDateTime

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun RecordCapturesContent(
    captures: List<CaptureItem>,
    capturePrograms: Map<Int, CaptureProgramItem>,
    captureAlbums: List<CaptureProgramAlbumItem>,
    captureTags: List<CaptureTagItem> = emptyList(),
    selectedProgramId: Int?,
    favoriteOnly: Boolean = false,
    selectedTagId: Int? = null,
    searchQuery: String = "",
    hasMoreCaptures: Boolean = false,
    isLoadingMore: Boolean = false,
    timeFormat: String,
    gridState: LazyGridState,
    firstItemFocusRequester: FocusRequester,
    resolveImageUrl: suspend (captureId: Int, fileHash: String) -> String,
    onSelectProgram: (Int?) -> Unit,
    onToggleFavoriteFilter: () -> Unit = {},
    onSelectTag: (Int?) -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onResetFilters: () -> Unit = { onSelectProgram(null) },
    onLoadMore: () -> Unit = {},
    onToggleCaptureFavorite: (CaptureItem, (Result<Boolean>) -> Unit) -> Unit = { _, _ -> },
    onToggleCaptureTag: (CaptureItem, Int, (Result<Boolean>) -> Unit) -> Unit = { _, _, _ -> },
    onCreateCaptureTag: (String, Int?, (Result<CaptureTagItem>) -> Unit) -> Unit = { _, _, _ -> },
    onDeleteCapture: (Int, (Result<Unit>) -> Unit) -> Unit = { _, _ -> },
    onOpenNavPane: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    var viewerCaptureId by remember { mutableStateOf<Int?>(null) }
    var isSearchDialogOpen by remember { mutableStateOf(false) }

    val hasAnyFilter = selectedProgramId != null || favoriteOnly || selectedTagId != null || searchQuery.isNotBlank()

    Column(modifier = Modifier.fillMaxSize()) {
        // フィルター行: すべて / お気に入り / 検索 / タグ / 番組別
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            item(key = "all") {
                CaptureFilterChip(
                    label = stringResource(R.string.video_ui_cad6ea1f2ad7),
                    selected = !hasAnyFilter,
                    onClick = onResetFilters,
                )
            }
            item(key = "favorites") {
                CaptureFilterChip(
                    label = stringResource(R.string.capture_filter_favorites),
                    icon = if (favoriteOnly) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    selected = favoriteOnly,
                    onClick = onToggleFavoriteFilter,
                )
            }
            item(key = "search") {
                CaptureFilterChip(
                    label = if (searchQuery.isNotBlank()) "「$searchQuery」" else stringResource(R.string.capture_filter_search),
                    icon = Icons.Default.Search,
                    selected = searchQuery.isNotBlank(),
                    onClick = { isSearchDialogOpen = true },
                )
            }
            items(captureTags, key = { "tag_${it.id}" }) { tag ->
                val isSelected = selectedTagId == tag.id
                CaptureFilterChip(
                    label = "#${tag.name} (${tag.captureCount})",
                    icon = Icons.Default.Label,
                    selected = isSelected,
                    onClick = { onSelectTag(tag.id) },
                )
            }
            items(captureAlbums, key = { "album_${it.id}" }) { album ->
                val isSelected = selectedProgramId == album.id
                CaptureFilterChip(
                    label = "${album.title} (${album.captureCount})",
                    selected = isSelected,
                    onClick = { onSelectProgram(if (isSelected) null else album.id) },
                )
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
                        onClick = { viewerCaptureId = capture.id },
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
                                    val captureRequest = remember(context, imageUrl) {
                                        ImageRequest.Builder(context).data(imageUrl).build()
                                    }
                                    AsyncImage(
                                        model = captureRequest,
                                        contentDescription = program?.title ?: "Capture ${capture.id}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                if (capture.isFavorite == true || !capture.tagIds.isNullOrEmpty()) {
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (!capture.tagIds.isNullOrEmpty()) {
                                            Row(
                                                modifier = Modifier
                                                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Label,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                                Text(
                                                    text = "${capture.tagIds.size}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                        if (capture.isFavorite == true) {
                                            Box(
                                                modifier = Modifier
                                                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                                    .padding(4.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Favorite,
                                                    contentDescription = null,
                                                    tint = Color(0xFFFF5A79),
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                        }
                                    }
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

                if (hasMoreCaptures) {
                    item(key = "load_more", span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            DialogActionButton(
                                role = DialogActionRole.Secondary,
                                enabled = !isLoadingMore,
                                onClick = onLoadMore,
                            ) {
                                Text(text = stringResource(R.string.capture_action_load_more))
                            }
                        }
                    }
                }
            }
        }
    }

    if (isSearchDialogOpen) {
        CaptureSearchDialog(
            initialQuery = searchQuery,
            onSubmit = { query ->
                isSearchDialogOpen = false
                onSearchQueryChange(query)
            },
            onDismiss = { isSearchDialogOpen = false },
        )
    }

    viewerCaptureId?.let { activeId ->
        val currentIdx = captures.indexOfFirst { it.id == activeId }
        if (currentIdx < 0) {
            viewerCaptureId = null
        } else {
            val currentCapture = captures[currentIdx]
            CaptureLightboxDialog(
                capture = currentCapture,
                program = currentCapture.captureProgramId?.let { capturePrograms[it] },
                tags = captureTags,
                index = currentIdx,
                total = captures.size,
                resolveImageUrl = resolveImageUrl,
                onPrev = {
                    if (currentIdx > 0) viewerCaptureId = captures[currentIdx - 1].id
                },
                onNext = {
                    if (currentIdx < captures.lastIndex) viewerCaptureId = captures[currentIdx + 1].id
                },
                onToggleFavorite = onToggleCaptureFavorite,
                onToggleTag = onToggleCaptureTag,
                onCreateTag = onCreateCaptureTag,
                onDelete = { id, cb ->
                    val nextTargetId = when {
                        captures.size <= 1 -> null
                        currentIdx < captures.lastIndex -> captures[currentIdx + 1].id
                        else -> captures[currentIdx - 1].id
                    }
                    onDeleteCapture(id) { res ->
                        if (res.isSuccess) {
                            viewerCaptureId = nextTargetId
                        }
                        cb(res)
                    }
                },
                onDismiss = { viewerCaptureId = null },
            )
        }
    }
}

@Composable
private fun CaptureFilterChip(
    label: String,
    selected: Boolean,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) colors.accent.copy(alpha = 0.24f) else colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = if (selected) colors.accent else colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                BorderStroke(1.dp, if (selected) colors.accent else colors.borderSubtle),
                shape = RoundedCornerShape(20.dp),
            ),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = RoundedCornerShape(20.dp)),
        ),
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 260.dp)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CaptureSearchDialog(
    initialQuery: String,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    var draft by remember(initialQuery) { mutableStateOf(initialQuery) }
    val inputFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        inputFocusRequester.safeRequestFocusWithRetry("CaptureSearchInput")
    }

    RemoteDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DialogBackdropScrim)
                .onKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && (ev.key == Key.Back || ev.key == Key.Escape)) {
                        onDismiss()
                        true
                    } else false
                },
            contentAlignment = Alignment.Center,
        ) {
            ThemedDialogSurface(width = 540.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = stringResource(R.string.capture_search_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                    )
                    DialogTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = stringResource(R.string.capture_search_placeholder),
                        focusRequester = inputFocusRequester,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    ) {
                        if (initialQuery.isNotBlank() || draft.isNotBlank()) {
                            DialogActionButton(
                                role = DialogActionRole.Secondary,
                                onClick = { onSubmit("") },
                            ) {
                                Text(text = stringResource(R.string.capture_search_clear))
                            }
                        }
                        DialogActionButton(
                            role = DialogActionRole.Secondary,
                            onClick = onDismiss,
                        ) {
                            Text(text = stringResource(android.R.string.cancel))
                        }
                        DialogActionButton(
                            role = DialogActionRole.Primary,
                            onClick = { onSubmit(draft) },
                        ) {
                            Text(text = stringResource(R.string.capture_filter_search))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptureLightboxDialog(
    capture: CaptureItem,
    program: CaptureProgramItem?,
    tags: List<CaptureTagItem>,
    index: Int,
    total: Int,
    resolveImageUrl: suspend (Int, String) -> String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleFavorite: (CaptureItem, (Result<Boolean>) -> Unit) -> Unit,
    onToggleTag: (CaptureItem, Int, (Result<Boolean>) -> Unit) -> Unit,
    onCreateTag: (String, Int?, (Result<CaptureTagItem>) -> Unit) -> Unit,
    onDelete: (Int, (Result<Unit>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = KomorebiTheme.colors
    val favoriteButtonFocus = remember { FocusRequester() }
    var imageUrl by remember(capture.id, capture.fileHash) { mutableStateOf("") }
    var isTagDialogOpen by remember { mutableStateOf(false) }
    var isDeleteConfirmOpen by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember(capture.id) { mutableStateOf<String?>(null) }

    val assignedTags = remember(capture.tagIds, tags) {
        val ids = capture.tagIds.orEmpty().toSet()
        tags.filter { it.id in ids }
    }

    LaunchedEffect(capture.id, capture.fileHash) {
        imageUrl = resolveImageUrl(capture.id, capture.fileHash)
    }
    LaunchedEffect(isTagDialogOpen, isDeleteConfirmOpen) {
        if (!isTagDialogOpen && !isDeleteConfirmOpen) {
            favoriteButtonFocus.safeRequestFocusWithRetry("CaptureLightboxActions")
        }
    }

    RemoteDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && !isTagDialogOpen && !isDeleteConfirmOpen) {
                        when (ev.key) {
                            Key.Back, Key.Escape -> { onDismiss(); true }
                            Key.ChannelUp, Key.MediaPrevious -> { onPrev(); true }
                            Key.ChannelDown, Key.MediaNext -> { onNext(); true }
                            else -> false
                        }
                    } else false
                },
        ) {
            if (imageUrl.isNotBlank()) {
                val viewerRequest = remember(context, imageUrl) {
                    ImageRequest.Builder(context).data(imageUrl).build()
                }
                AsyncImage(
                    model = viewerRequest,
                    contentDescription = program?.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 148.dp),
                )
            }
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(horizontal = 32.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(
                            R.string.video_capture_position,
                            program?.title ?: stringResource(R.string.video_category_captures),
                            index + 1,
                            total,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (assignedTags.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            assignedTags.take(4).forEach { tag ->
                                Text(
                                    text = "#${tag.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.accent,
                                    modifier = Modifier
                                        .background(colors.accent.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }
                if (!capture.captionText.isNullOrBlank()) {
                    Text(
                        text = capture.captionText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.danger,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LightboxActionButton(
                        label = stringResource(R.string.capture_action_prev),
                        icon = Icons.Default.ChevronLeft,
                        enabled = index > 0 && !isSubmitting,
                        onClick = onPrev,
                    )
                    LightboxActionButton(
                        label = stringResource(
                            if (capture.isFavorite == true) R.string.capture_action_favorite_remove
                            else R.string.capture_action_favorite_add,
                        ),
                        icon = if (capture.isFavorite == true) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        highlighted = capture.isFavorite == true,
                        enabled = !isSubmitting,
                        modifier = Modifier.focusRequester(favoriteButtonFocus),
                        onClick = {
                            errorMessage = null
                            isSubmitting = true
                            onToggleFavorite(capture) { result ->
                                isSubmitting = false
                                result.onFailure { err ->
                                    errorMessage = mapCaptureError(context, err)
                                }
                            }
                        },
                    )
                    LightboxActionButton(
                        label = stringResource(R.string.capture_action_tags),
                        icon = Icons.Default.Label,
                        highlighted = assignedTags.isNotEmpty(),
                        enabled = !isSubmitting,
                        onClick = {
                            errorMessage = null
                            isTagDialogOpen = true
                        },
                    )
                    LightboxActionButton(
                        label = stringResource(R.string.capture_action_delete),
                        icon = Icons.Default.Delete,
                        isDanger = true,
                        enabled = !isSubmitting,
                        onClick = {
                            errorMessage = null
                            isDeleteConfirmOpen = true
                        },
                    )
                    LightboxActionButton(
                        label = stringResource(R.string.capture_action_next),
                        icon = Icons.Default.ChevronRight,
                        enabled = index < total - 1 && !isSubmitting,
                        onClick = onNext,
                    )
                }
            }

            if (isTagDialogOpen) {
                CaptureTagPickerDialog(
                    capture = capture,
                    tags = tags,
                    onToggleTag = { tagId, cb -> onToggleTag(capture, tagId, cb) },
                    onCreateTag = { name, cb -> onCreateTag(name, capture.id, cb) },
                    onDismiss = { isTagDialogOpen = false },
                )
            }

            if (isDeleteConfirmOpen) {
                CaptureDeleteConfirmDialog(
                    onConfirm = {
                        isDeleteConfirmOpen = false
                        errorMessage = null
                        isSubmitting = true
                        onDelete(capture.id) { result ->
                            isSubmitting = false
                            result.onFailure { err ->
                                errorMessage = mapCaptureError(context, err, isDelete = true)
                            }
                        }
                    },
                    onDismiss = { isDeleteConfirmOpen = false },
                )
            }
        }
    }
}

@Composable
private fun LightboxActionButton(
    label: String,
    icon: ImageVector,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    isDanger: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val container = when {
        isDanger -> colors.danger.copy(alpha = 0.22f)
        highlighted -> colors.accent.copy(alpha = 0.28f)
        else -> colors.surface1.copy(alpha = 0.85f)
    }
    val contentColor = when {
        isDanger -> colors.danger
        highlighted -> colors.accent
        else -> Color.White
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = container,
            focusedContainerColor = if (isDanger) colors.danger else colors.accent,
            contentColor = contentColor,
            focusedContentColor = Color.White,
            disabledContainerColor = colors.surface1.copy(alpha = 0.35f),
            disabledContentColor = Color.White.copy(alpha = 0.35f),
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)), shape = RoundedCornerShape(10.dp)),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, Color.White), shape = RoundedCornerShape(10.dp)),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text = label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun CaptureTagPickerDialog(
    capture: CaptureItem,
    tags: List<CaptureTagItem>,
    onToggleTag: (Int, (Result<Boolean>) -> Unit) -> Unit,
    onCreateTag: (String, (Result<CaptureTagItem>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val colors = KomorebiTheme.colors
    var isCreating by remember { mutableStateOf(false) }
    var newTagName by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }
    val assignedIds = capture.tagIds.orEmpty().toSet()

    LaunchedEffect(isCreating) {
        firstFocus.safeRequestFocusWithRetry("CaptureTagPicker")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.key == Key.Back || ev.key == Key.Escape)) {
                    if (isCreating) isCreating = false else onDismiss()
                    true
                } else false
            },
        contentAlignment = Alignment.Center,
    ) {
        ThemedDialogSurface(width = 520.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = stringResource(R.string.capture_tags_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.danger,
                    )
                }
                if (isCreating) {
                    DialogTextField(
                        value = newTagName,
                        onValueChange = { newTagName = it },
                        placeholder = stringResource(R.string.capture_tags_new_placeholder),
                        focusRequester = firstFocus,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    ) {
                        DialogActionButton(
                            role = DialogActionRole.Secondary,
                            onClick = { isCreating = false },
                        ) {
                            Text(text = stringResource(android.R.string.cancel))
                        }
                        DialogActionButton(
                            role = DialogActionRole.Primary,
                            enabled = newTagName.isNotBlank() && !busy,
                            onClick = {
                                busy = true
                                errorMessage = null
                                onCreateTag(newTagName) { res ->
                                    busy = false
                                    res.onSuccess {
                                        newTagName = ""
                                        isCreating = false
                                    }.onFailure { err ->
                                        errorMessage = mapCaptureError(context, err, isTagCreate = true)
                                    }
                                }
                            },
                        ) {
                            Text(text = stringResource(R.string.capture_tags_new_button))
                        }
                    }
                } else {
                    if (tags.isEmpty()) {
                        Text(
                            text = stringResource(R.string.capture_tags_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(tags, key = { it.id }) { tag ->
                                val isAssigned = tag.id in assignedIds
                                Surface(
                                    onClick = {
                                        if (!busy) {
                                            busy = true
                                            errorMessage = null
                                            onToggleTag(tag.id) { res ->
                                                busy = false
                                                res.onFailure { err ->
                                                    errorMessage = mapCaptureError(context, err)
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .then(if (tags.firstOrNull()?.id == tag.id) Modifier.focusRequester(firstFocus) else Modifier),
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = if (isAssigned) colors.accent.copy(alpha = 0.2f) else colors.surface1,
                                        focusedContainerColor = colors.surface2,
                                        contentColor = colors.textPrimary,
                                        focusedContentColor = colors.textPrimary,
                                    ),
                                    border = ClickableSurfaceDefaults.border(
                                        border = Border(
                                            BorderStroke(1.dp, if (isAssigned) colors.accent else colors.borderSubtle),
                                            shape = RoundedCornerShape(10.dp),
                                        ),
                                        focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = RoundedCornerShape(10.dp)),
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "#${tag.name}",
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        if (isAssigned) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = colors.accent,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    ) {
                        DialogActionButton(
                            role = DialogActionRole.Secondary,
                            modifier = if (tags.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
                            onClick = {
                                errorMessage = null
                                isCreating = true
                            },
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(text = stringResource(R.string.capture_tags_new_button))
                        }
                        DialogActionButton(
                            role = DialogActionRole.Primary,
                            onClick = onDismiss,
                        ) {
                            Text(text = stringResource(android.R.string.ok))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptureDeleteConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val cancelFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        cancelFocus.safeRequestFocusWithRetry("CaptureDeleteCancel")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DialogBackdropScrim)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.key == Key.Back || ev.key == Key.Escape)) {
                    onDismiss()
                    true
                } else false
            },
        contentAlignment = Alignment.Center,
    ) {
        ThemedDialogSurface(width = 480.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = stringResource(R.string.capture_delete_confirm_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )
                Text(
                    text = stringResource(R.string.capture_delete_confirm_message),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    DialogActionButton(
                        role = DialogActionRole.Secondary,
                        modifier = Modifier.focusRequester(cancelFocus),
                        onClick = onDismiss,
                    ) {
                        Text(text = stringResource(android.R.string.cancel))
                    }
                    DialogActionButton(
                        role = DialogActionRole.Destructive,
                        onClick = onConfirm,
                    ) {
                        Text(text = stringResource(R.string.capture_action_delete))
                    }
                }
            }
        }
    }
}

private fun mapCaptureError(
    context: Context,
    error: Throwable,
    isDelete: Boolean = false,
    isTagCreate: Boolean = false,
): String {
    val code = (error as? HttpException)?.code()
    return when {
        code == 401 -> context.getString(R.string.capture_error_login_required)
        code == 403 && isDelete -> context.getString(R.string.capture_error_admin_required)
        code == 403 -> context.getString(R.string.capture_error_login_required)
        code == 422 && isTagCreate -> context.getString(R.string.capture_error_tag_duplicate)
        else -> context.getString(R.string.capture_error_generic)
    }
}
