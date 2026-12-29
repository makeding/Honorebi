@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.home.components
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
// ★ 変更: TvLazy系のインポートを削除し、標準のLazy系のインポートに変更
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.foundation.lazy.LazyListState
import com.beeregg2001.komorebi.ui.home.HomeFocusRequest
import com.beeregg2001.komorebi.ui.home.bottomBoundaryDown
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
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
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.ui.components.ProvidePlatformBringIntoViewSpec
import com.beeregg2001.komorebi.ui.home.FocusMemory
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleListRow
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusListRow
import com.beeregg2001.komorebi.ui.theme.TvContentPaddingEnd
import com.beeregg2001.komorebi.ui.theme.TvContentPaddingStart
import com.beeregg2001.komorebi.viewmodel.HomeViewModel
import kotlinx.coroutines.delay

/** Creates a [LazyListState] pre-scrolled to the pending restored item if one targets [sectionId]. */
@Composable
internal fun rememberRestoredRowState(
    ids: List<String>,
    memory: FocusMemory,
    sectionId: String,
): LazyListState {
    val request = memory.request
    val initialIndex = if (request?.section == sectionId && ids.isNotEmpty()) {
        ids.indexOf(request.itemId).takeIf { it >= 0 } ?: 0
    } else {
        0
    }
    return rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
}

/** Scroll only for an explicit command, then let its attached card request focus. */
@Composable
internal fun restoredRowRequest(
    ids: List<String>,
    rowState: LazyListState,
    memory: FocusMemory,
    sectionId: String,
): HomeFocusRequest? {
    var ready by remember { mutableStateOf<HomeFocusRequest?>(null) }
    val request = memory.request
    LaunchedEffect(request?.id, memory.preparedId, ids) {
        ready = null
        if (request?.section != sectionId || memory.preparedId != request.id || ids.isEmpty()) {
            return@LaunchedEffect
        }
        val index = ids.indexOf(request.itemId).takeIf { it >= 0 } ?: 0
        if (rowState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
            rowState.scrollToItem(index)
            withFrameNanos { }
        }
        if (memory.request?.id == request.id) ready = request.copy(itemId = ids[index])
    }
    return ready?.takeIf { it.id == request?.id }
}

@Composable
fun SectionHeader(title: String, icon: ImageVector, modifier: Modifier = Modifier) {
    val colors = KomorebiTheme.colors
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, modifier = Modifier.size(18.dp), tint = colors.textSecondary)
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary
        )
    }
}

@Composable
fun NavigationLinkButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    isBottomRow: Boolean = false,
    onNextTab: (() -> Unit)? = null,
) {
    val colors = KomorebiTheme.colors
    val shape = RoundedCornerShape(TvCardRadiusListRow)
    Box(
        modifier = Modifier
            .padding(start = TvContentPaddingStart, top = 8.dp, bottom = 8.dp)
            .graphicsLayer { clip = false }
    ) {
        Button(
            onClick = onClick,
            shape = ButtonDefaults.shape(shape),
            scale = ButtonDefaults.scale(focusedScale = TvCardFocusScaleListRow),
            colors = ButtonDefaults.colors(
                containerColor = colors.surface1,
                contentColor = colors.textSecondary,
                focusedContainerColor = colors.surface2,
                focusedContentColor = colors.textPrimary
            ),
            border = ButtonDefaults.border(
                border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape),
                focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape)
            ),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            modifier = Modifier
                .height(40.dp)
                .focusProperties {
                    left = leftEdgeFocusRequester
                    right = FocusRequester.Cancel
                }
                .bottomBoundaryDown(isBottomRow, onNextTab)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(text = label, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Default.ChevronRight, null, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
fun HomeQuickAppsStrip(
    apps: List<LauncherApp>,
    onAppClick: (LauncherApp) -> Unit,
    onOpenAllApps: () -> Unit,
    firstItemRequester: FocusRequester? = null,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    modifier: Modifier = Modifier,
    isLastSection: Boolean = false,
    onNextTab: (() -> Unit)? = null,
) {
    val colors = KomorebiTheme.colors
    val visibleApps = remember(apps) { apps.take(5) }
    val tileShape = RoundedCornerShape(TvCardRadiusListRow)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = TvContentPaddingStart, end = TvContentPaddingEnd),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visibleApps.forEachIndexed { index, app ->
            HomeQuickAppTile(
                app = app,
                shape = tileShape,
                onClick = { onAppClick(app) },
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .then(
                        if (index == 0 && firstItemRequester != null) {
                            Modifier.focusRequester(firstItemRequester)
                        } else {
                            Modifier
                        }
                    )
                    .focusProperties {
                        if (index == 0) left = leftEdgeFocusRequester
                    }
                    .bottomBoundaryDown(isLastSection, onNextTab),
            )
        }

        // 6th tile: "すべて" (+) -> Apps tab
        var allFocused by remember { mutableStateOf(false) }
        Surface(
            onClick = onOpenAllApps,
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .then(
                    if (visibleApps.isEmpty() && firstItemRequester != null) {
                        Modifier.focusRequester(firstItemRequester)
                    } else {
                        Modifier
                    }
                )
                .focusProperties {
                    if (visibleApps.isEmpty()) left = leftEdgeFocusRequester
                    right = FocusRequester.Cancel
                }
                .bottomBoundaryDown(isLastSection, onNextTab)
                .onFocusChanged { allFocused = it.isFocused },
            shape = ClickableSurfaceDefaults.shape(tileShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = colors.surface1,
                focusedContainerColor = colors.surface2,
                contentColor = colors.textSecondary,
                focusedContentColor = colors.textPrimary,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = tileShape),
                focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = tileShape),
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = null,
                    tint = if (allFocused) colors.accent else colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.home_ui_23),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (allFocused) colors.textPrimary else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HomeQuickAppTile(
    app: LauncherApp,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val iconModel = remember(app.icon, app.artworkCacheVersion) {
        app.icon?.let { uri ->
            ImageRequest.Builder(context)
                .data(uri)
                .memoryCacheKey("launcher-quick-icon:${app.stableId}:${app.artworkCacheVersion}:$uri")
                .diskCacheKey("launcher-quick-icon:${app.stableId}:${app.artworkCacheVersion}:$uri")
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .crossfade(false)
                .build()
        }
    }

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(colors.textPrimary.copy(alpha = 0.06f)),
                contentAlignment = Alignment.Center,
            ) {
                if (iconModel != null) {
                    AsyncImage(
                        model = iconModel,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Apps,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = app.label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun LastWatchedSection(
    channels: List<Channel>,
    groupedChannels: Map<String, List<Channel>>,
    getLogoUrl: suspend (String) -> String,
    shouldCropLogo: Boolean,
    modifier: Modifier = Modifier,
    contentFirstItemRequester: FocusRequester? = null,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    onChannelClick: (Channel) -> Unit,
    onChannelLongClick: ((Channel) -> Unit)? = null,
    onUpdateHeroInfo: (HomeHeroInfo) -> Unit = {},
    homeViewModel: HomeViewModel,
    sectionId: String,
    focusMemory: FocusMemory,
    isLastSection: Boolean = false,
    onNextTab: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val channelIds = remember(channels) { channels.map { it.id } }
    val liveChannelsById = remember(groupedChannels) {
        groupedChannels.values.flatten().associateBy { it.id }
    }
    val rowState = rememberRestoredRowState(channelIds, focusMemory, sectionId)

    val restoreRequest = restoredRowRequest(channelIds, rowState, focusMemory, sectionId)

    Column {
        SectionHeader(
            stringResource(R.string.home_section_1),
            Icons.Default.History,
            Modifier.padding(start = TvContentPaddingStart, end = TvContentPaddingEnd)
        )
        ProvidePlatformBringIntoViewSpec {
            LazyRow(
                state = rowState,
                modifier = modifier,
                contentPadding = PaddingValues(
                    start = TvContentPaddingStart,
                    end = TvContentPaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            itemsIndexed(
                channels,
                key = { _, it -> "ch_${it.id}" },
                contentType = { _, _ -> "last_watched_channel" },
            ) { index, channel ->
                val liveChannel = liveChannelsById[channel.id]

                val specificRequester = remember { FocusRequester() }
                LaunchedEffect(restoreRequest?.id) {
                    if (restoreRequest?.section == sectionId &&
                        restoreRequest.itemId == channel.id
                    ) {
                        if (specificRequester.safeRequestFocusWithRetry("HomeRestore_LastWatched")) {
                            focusMemory.consume(restoreRequest.id)
                        }
                    }
                }

                LastWatchedChannelCard(
                    channel = channel,
                    liveChannel = liveChannel,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    onClick = { onChannelClick(channel) },
                    onLongClick = onChannelLongClick?.let { cb -> { cb(liveChannel ?: channel) } },
                    onFocus = {
                        onUpdateHeroInfo(
                            HomeHeroInfo(
                                title = liveChannel?.programPresent?.title ?: channel.name,
                                subtitle = channel.name,
                                description = liveChannel?.programPresent?.description ?: "",
                                channelId = channel.id,
                                isThumbnail = false,
                                tag = context.getString(R.string.home_detail_13)
                            )
                        )
                    },
                    modifier = Modifier
                        .focusRequester(specificRequester)
                        .then(
                            if (index == 0 && contentFirstItemRequester != null) Modifier.focusRequester(
                                contentFirstItemRequester
                            ) else Modifier
                        )
                        .focusProperties {
                            if (index == 0) left = leftEdgeFocusRequester
                            if (index == channels.size - 1) right = FocusRequester.Cancel
                        }
                        .bottomBoundaryDown(isLastSection, onNextTab)
                        .onFocusChanged {
                            if (it.isFocused || it.hasFocus) {
                                homeViewModel.lastClickedSection = sectionId
                                homeViewModel.lastClickedItemId = channel.id
                            }
                        }
                )
            }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun HotChannelSection(
    hotChannels: List<UiChannelState>,
    getLogoUrl: suspend (String) -> String,
    shouldCropLogo: Boolean,
    modifier: Modifier = Modifier,
    contentFirstItemRequester: FocusRequester? = null,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    onChannelClick: (Channel) -> Unit,
    onChannelLongClick: ((UiChannelState) -> Unit)? = null,
    onUpdateHeroInfo: (HomeHeroInfo) -> Unit = {},
    homeViewModel: HomeViewModel,
    sectionId: String,
    focusMemory: FocusMemory,
    isLastSection: Boolean = false,
    onNextTab: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val hotChannelIds = hotChannels.map { it.channel.id }
    val rowState = rememberRestoredRowState(hotChannelIds, focusMemory, sectionId)

    val restoreRequest = restoredRowRequest(hotChannelIds, rowState, focusMemory, sectionId)

    Column(modifier = Modifier.animateContentSize()) {
        SectionHeader(
            stringResource(R.string.home_section_2),
            Icons.Default.TrendingUp,
            Modifier.padding(start = TvContentPaddingStart, end = TvContentPaddingEnd)
        )
        ProvidePlatformBringIntoViewSpec {
            LazyRow(
                state = rowState,
                modifier = modifier,
                contentPadding = PaddingValues(
                    start = TvContentPaddingStart,
                    end = TvContentPaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            itemsIndexed(hotChannels, key = { _, it -> "hot_${it.channel.id}" }) { index, uiState ->
                val specificRequester = remember { FocusRequester() }
                LaunchedEffect(restoreRequest?.id) {
                    if (restoreRequest?.section == sectionId &&
                        restoreRequest.itemId == uiState.channel.id
                    ) {
                        if (specificRequester.safeRequestFocusWithRetry("HomeRestore_Hot")) {
                            focusMemory.consume(restoreRequest.id)
                        }
                    }
                }

                HotChannelCard(
                    uiState = uiState,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    onClick = { onChannelClick(uiState.channel) },
                    onLongClick = onChannelLongClick?.let { cb -> { cb(uiState) } },
                    onFocus = {
                        onUpdateHeroInfo(
                            HomeHeroInfo(
                                title = uiState.programTitle,
                                subtitle = uiState.name,
                                description = uiState.channel.programPresent?.description ?: "",
                                channelId = uiState.channel.id,
                                isThumbnail = false,
                                tag = context.getString(R.string.home_detail_14)
                            )
                        )
                    },
                    modifier = Modifier
                        .focusRequester(specificRequester)
                        .then(
                            if (index == 0 && contentFirstItemRequester != null) Modifier.focusRequester(
                                contentFirstItemRequester
                            ) else Modifier
                        )
                        .focusProperties {
                            if (index == 0) left = leftEdgeFocusRequester
                            if (index == hotChannels.size - 1) right = FocusRequester.Cancel
                        }
                        .bottomBoundaryDown(isLastSection, onNextTab)
                        .onFocusChanged {
                            if (it.isFocused || it.hasFocus) {
                                homeViewModel.lastClickedSection = sectionId
                                homeViewModel.lastClickedItemId = uiState.channel.id
                            }
                        }
                )
            }
            }
        }
    }
}

private fun parseContinueWatchingEpochMs(raw: String?): Long {
    if (raw.isNullOrBlank()) return 0L
    return runCatching { java.time.Instant.parse(raw).toEpochMilli() }
        .getOrElse {
            runCatching { java.time.OffsetDateTime.parse(raw).toInstant().toEpochMilli() }
                .getOrDefault(0L)
        }
}

sealed interface ContinueWatchingEntry {
    val stableId: String
    val sortEpochMs: Long

    data class History(
        val item: KonomiHistoryProgram,
        override val sortEpochMs: Long = parseContinueWatchingEpochMs(item.last_watched_at),
    ) : ContinueWatchingEntry {
        override val stableId: String get() = item.program.id.toString()
    }

    data class Jellyfin(
        val item: JellyfinVodItem,
        override val sortEpochMs: Long = parseContinueWatchingEpochMs(item.lastPlayedDate),
    ) : ContinueWatchingEntry {
        override val stableId: String get() = "jf:${item.id}"
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun WatchHistorySection(
    entries: List<ContinueWatchingEntry>,
    recentRecordings: List<RecordedProgram>,
    konomiIp: String, konomiPort: String,
    backendType: String = "KONOMITV",
    getLogoUrl: suspend (String) -> String = { "" },
    shouldCropLogo: Boolean = false,
    modifier: Modifier = Modifier,
    contentFirstItemRequester: FocusRequester? = null,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    onHistoryClick: (KonomiHistoryProgram) -> Unit,
    onHistoryLongClick: (KonomiHistoryProgram) -> Unit = {},
    onJellyfinClick: (JellyfinVodItem) -> Unit = {},
    getJellyfinImageUrl: (JellyfinVodItem) -> String = { "" },
    onUpdateHeroInfo: (HomeHeroInfo) -> Unit = {},
    homeViewModel: HomeViewModel,
    sectionId: String,
    focusMemory: FocusMemory,
    isLastSection: Boolean = false,
    timeFormat: String = "24H",
    onNextTab: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val entryIds = remember(entries) { entries.map { it.stableId } }
    val recentById = remember(recentRecordings) { recentRecordings.associateBy { it.id.toString() } }
    val rowState = rememberRestoredRowState(entryIds, focusMemory, sectionId)

    val restoreRequest = restoredRowRequest(entryIds, rowState, focusMemory, sectionId)
    val firstEntryId = entryIds.firstOrNull()
    var lastFirstEntryId by remember { mutableStateOf(firstEntryId) }
    var rowHasFocus by remember { mutableStateOf(false) }

    // Keep the viewport anchored at index 0 when a newer item is prepended during initial
    // async merge (LazyRow otherwise preserves scroll on the previously-first item's key).
    LaunchedEffect(firstEntryId) {
        val prev = lastFirstEntryId
        lastFirstEntryId = firstEntryId
        if (prev != null && firstEntryId != null && prev != firstEntryId &&
            restoreRequest == null && !rowHasFocus && rowState.firstVisibleItemIndex <= 1
        ) {
            rowState.scrollToItem(0)
        }
    }

    Column(modifier = Modifier.animateContentSize()) {
        SectionHeader(
            stringResource(R.string.home_section_3),
            Icons.Default.PlayCircle,
            Modifier.padding(start = TvContentPaddingStart, end = TvContentPaddingEnd, bottom = 4.dp)
        )
        ProvidePlatformBringIntoViewSpec {
            LazyRow(
                state = rowState,
                modifier = modifier.onFocusChanged { rowHasFocus = it.hasFocus },
                contentPadding = PaddingValues(
                    start = TvContentPaddingStart,
                    end = TvContentPaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                itemsIndexed(
                    entries,
                    key = { _, it -> "cw_${it.stableId}" },
                    contentType = { _, entry ->
                        when (entry) {
                            is ContinueWatchingEntry.History -> "cw_history"
                            is ContinueWatchingEntry.Jellyfin -> "cw_jellyfin"
                        }
                    },
                ) { index, entry ->
                    val specificRequester = remember { FocusRequester() }
                    LaunchedEffect(restoreRequest?.id) {
                        if (restoreRequest?.section == sectionId &&
                            restoreRequest.itemId == entry.stableId
                        ) {
                            if (specificRequester.safeRequestFocusWithRetry("HomeRestore_History")) {
                                focusMemory.consume(restoreRequest.id)
                            }
                        }
                    }

                    val itemModifier = Modifier
                        .focusRequester(specificRequester)
                        .then(
                            if (index == 0 && contentFirstItemRequester != null) Modifier.focusRequester(
                                contentFirstItemRequester
                            ) else Modifier
                        )
                        .focusProperties {
                            if (index == 0) left = leftEdgeFocusRequester
                            if (index == entries.size - 1) right = FocusRequester.Cancel
                        }
                        .bottomBoundaryDown(isLastSection, onNextTab)
                        .onFocusChanged {
                            if (it.isFocused || it.hasFocus) {
                                homeViewModel.lastClickedSection = sectionId
                                homeViewModel.lastClickedItemId = entry.stableId
                            }
                        }

                    when (entry) {
                        is ContinueWatchingEntry.History -> {
                            val history = entry.item
                            val matchedProgram = recentById[history.program.id.toString()]
                            WatchHistoryCard(
                                history = history,
                                matchedProgram = matchedProgram,
                                konomiIp = konomiIp,
                                konomiPort = konomiPort,
                                backendType = backendType,
                                getLogoUrl = getLogoUrl,
                                shouldCropLogo = shouldCropLogo,
                                timeFormat = timeFormat,
                                onClick = { onHistoryClick(history) },
                                onLongClick = { onHistoryLongClick(history) },
                                onFocus = { progressVal, thumbnailUrl ->
                                    onUpdateHeroInfo(
                                        HomeHeroInfo(
                                            title = history.program.title,
                                            subtitle = "",
                                            description = history.program.description,
                                            imageUrl = thumbnailUrl,
                                            isThumbnail = true,
                                            tag = context.getString(R.string.home_extra_kanji_12),
                                            progress = progressVal
                                        )
                                    )
                                },
                                modifier = itemModifier
                            )
                        }
                        is ContinueWatchingEntry.Jellyfin -> {
                            val item = entry.item
                            JellyfinVodRowCard(
                                item = item,
                                imageUrl = getJellyfinImageUrl(item),
                                onClick = { onJellyfinClick(item) },
                                showWatchedBadge = false,
                                cardWidth = 220.dp,
                                thumbHeight = 124.dp,
                                modifier = itemModifier
                            )
                        }
                    }
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun RecentRecordingsSection(
    recentRecordings: List<RecordedProgram>,
    watchHistory: List<KonomiHistoryProgram>,
    konomiIp: String,
    konomiPort: String,
    backendType: String,
    getLogoUrl: suspend (String) -> String = { "" },
    shouldCropLogo: Boolean = false,
    modifier: Modifier = Modifier,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    onRecordedClick: (RecordedProgram) -> Unit,
    onRecordedLongClick: ((RecordedProgram) -> Unit)? = null,
    homeViewModel: HomeViewModel,
    sectionId: String,
    focusMemory: FocusMemory,
    isLastSection: Boolean = false,
    timeFormat: String = "24H",
    onNextTab: (() -> Unit)? = null,
) {
    val displayItems = remember(recentRecordings) { recentRecordings.take(20) }
    val itemIds = remember(displayItems) { displayItems.map { it.id.toString() } }
    val historyByProgramId = remember(watchHistory) {
        watchHistory.associateBy { it.program.id.toString() }
    }
    val rowState = rememberRestoredRowState(itemIds, focusMemory, sectionId)
    val restoreRequest = restoredRowRequest(itemIds, rowState, focusMemory, sectionId)

    Column(modifier = Modifier.animateContentSize()) {
        SectionHeader(
            stringResource(R.string.home_section_4),
            Icons.Default.VideoLibrary,
            Modifier.padding(start = TvContentPaddingStart, end = TvContentPaddingEnd, bottom = 4.dp)
        )
        ProvidePlatformBringIntoViewSpec {
            LazyRow(
                state = rowState,
                modifier = modifier,
                contentPadding = PaddingValues(
                    start = TvContentPaddingStart,
                    end = TvContentPaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            itemsIndexed(
                displayItems,
                key = { _, it -> "home_rec_${it.id}" }
            ) { index, program ->
                val specificRequester = remember { FocusRequester() }
                LaunchedEffect(restoreRequest?.id) {
                    if (restoreRequest?.section == sectionId &&
                        restoreRequest.itemId == program.id.toString()
                    ) {
                        if (specificRequester.safeRequestFocusWithRetry("HomeRestore_RecentRecording")) {
                            focusMemory.consume(restoreRequest.id)
                        }
                    }
                }
                val isCurrentlyRecording =
                    program.isRecording || program.recordedVideo.status == "Recording"
                VideoRecentRecordCard(
                    program = program,
                    history = historyByProgramId[program.id.toString()],
                    konomiIp = konomiIp,
                    konomiPort = konomiPort,
                    backendType = backendType,
                    onClick = { onRecordedClick(program) },
                    onLongClick = onRecordedLongClick?.let { cb -> { cb(program) } },
                    onFocus = {},
                    isCurrentlyRecording = isCurrentlyRecording,
                    focusRequester = specificRequester,
                    timeFormat = timeFormat,
                    getLogoUrl = getLogoUrl,
                    shouldCropLogo = shouldCropLogo,
                    modifier = Modifier
                        .focusProperties {
                            if (index == 0) left = leftEdgeFocusRequester
                            if (index == displayItems.lastIndex) right = FocusRequester.Cancel
                        }
                        .bottomBoundaryDown(isLastSection, onNextTab)
                        .onFocusChanged {
                            if (it.isFocused || it.hasFocus) {
                                homeViewModel.lastClickedSection = sectionId
                                homeViewModel.lastClickedItemId = program.id.toString()
                            }
                        }
                )
            }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun UpcomingReserveSection(
    upcomingReserves: List<ReserveItem>,
    getLogoUrl: suspend (String) -> String,
    shouldCropLogo: Boolean,
    modifier: Modifier = Modifier,
    contentFirstItemRequester: FocusRequester? = null,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    onReserveClick: (ReserveItem) -> Unit,
    onReserveLongClick: ((ReserveItem) -> Unit)? = null,
    onNavigateToTab: (String) -> Unit,
    onUpdateHeroInfo: (HomeHeroInfo) -> Unit = {},
    homeViewModel: HomeViewModel,
    sectionId: String,
    timeFormat: String,
    focusMemory: FocusMemory,
    isLastSection: Boolean = false,
    onNextTab: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val reserveIds = upcomingReserves.map { it.id.toString() }
    val rowState = rememberRestoredRowState(reserveIds, focusMemory, sectionId)

    val restoreRequest = restoredRowRequest(reserveIds, rowState, focusMemory, sectionId)

    Column(modifier = Modifier.animateContentSize()) {
        SectionHeader(
            stringResource(R.string.home_section_5),
            Icons.Default.RadioButtonChecked,
            Modifier.padding(start = TvContentPaddingStart, end = TvContentPaddingEnd)
        )
        ProvidePlatformBringIntoViewSpec {
            LazyRow(
                state = rowState,
                modifier = modifier,
                contentPadding = PaddingValues(
                    start = TvContentPaddingStart,
                    end = TvContentPaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            itemsIndexed(upcomingReserves, key = { _, it -> "res_${it.id}" }) { index, reserve ->
                val specificRequester = remember { FocusRequester() }
                LaunchedEffect(restoreRequest?.id) {
                    if (restoreRequest?.section == sectionId &&
                        restoreRequest.itemId == reserve.id.toString()
                    ) {
                        if (specificRequester.safeRequestFocusWithRetry("HomeRestore_Reserve")) {
                            focusMemory.consume(restoreRequest.id)
                        }
                    }
                }

                UpcomingReserveCard(
                    reserve = reserve,
                    onClick = { onReserveClick(reserve) },
                    onLongClick = onReserveLongClick?.let { cb -> { cb(reserve) } },
                    onFocus = { startFormat ->
                        onUpdateHeroInfo(
                            HomeHeroInfo(
                                title = reserve.program.title,
                                subtitle = "$startFormat - ${reserve.channel.name}",
                                description = reserve.program.description ?: "",
                                channelId = reserve.channel.id,
                                isThumbnail = false,
                                tag = context.getString(R.string.home_extra_kanji_13)
                            )
                        )
                    },
                    modifier = Modifier
                        .focusRequester(specificRequester)
                        .then(
                            if (index == 0 && contentFirstItemRequester != null) Modifier.focusRequester(
                                contentFirstItemRequester
                            ) else Modifier
                        )
                        .focusProperties {
                            if (index == 0) left = leftEdgeFocusRequester
                            if (index == upcomingReserves.size - 1) right = FocusRequester.Cancel
                        }
                        .onFocusChanged {
                            if (it.isFocused || it.hasFocus) {
                                homeViewModel.lastClickedSection = sectionId
                                homeViewModel.lastClickedItemId = reserve.id.toString()
                            }
                        },
                    timeFormat = timeFormat
                )
            }
            }
        }
        NavigationLinkButton(
            label = stringResource(R.string.home_detail_15),
            icon = Icons.Default.List,
            onClick = { onNavigateToTab("録画予約") },
            leftEdgeFocusRequester = leftEdgeFocusRequester,
            isBottomRow = isLastSection,
            onNextTab = onNextTab,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun GenrePickupSection(
    genrePickup: List<Pair<EpgProgram, String>>,
    pickupGenreName: String,
    pickupTimeSlot: String,
    getLogoUrl: suspend (String) -> String,
    shouldCropLogo: Boolean,
    modifier: Modifier = Modifier,
    contentFirstItemRequester: FocusRequester? = null,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    onProgramClick: (EpgProgram) -> Unit,
    onProgramLongClick: ((Pair<EpgProgram, String>) -> Unit)? = null,
    onNavigateToTab: (String) -> Unit,
    onUpdateHeroInfo: (HomeHeroInfo) -> Unit = {},
    homeViewModel: HomeViewModel,
    sectionId: String,
    timeFormat: String,
    focusMemory: FocusMemory,
    isLastSection: Boolean = false,
    onNextTab: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val pickupIds = genrePickup.map { it.first.id }
    val rowState = rememberRestoredRowState(pickupIds, focusMemory, sectionId)

    val restoreRequest = restoredRowRequest(pickupIds, rowState, focusMemory, sectionId)

    Column(modifier = Modifier.animateContentSize()) {
        val timePrefix = when (pickupTimeSlot) {
            "朝" -> stringResource(R.string.home_pickup_morning); "昼" -> stringResource(R.string.home_pickup_day); else -> stringResource(R.string.home_pickup_evening)
        }
        SectionHeader(
            stringResource(R.string.home_pickup_title, timePrefix, pickupGenreName),
            Icons.Default.Star,
            Modifier.padding(start = TvContentPaddingStart, end = TvContentPaddingEnd)
        )
        ProvidePlatformBringIntoViewSpec {
            LazyRow(
                state = rowState,
                modifier = modifier,
                contentPadding = PaddingValues(
                    start = TvContentPaddingStart,
                    end = TvContentPaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            itemsIndexed(
                genrePickup,
                key = { _, it -> "pick_${it.first.id}" }) { index, (program, channelName) ->
                val specificRequester = remember { FocusRequester() }
                LaunchedEffect(restoreRequest?.id) {
                    if (restoreRequest?.section == sectionId &&
                        restoreRequest.itemId == program.id
                    ) {
                        if (specificRequester.safeRequestFocusWithRetry("HomeRestore_Pickup")) {
                            focusMemory.consume(restoreRequest.id)
                        }
                    }
                }

                GenrePickupCard(
                    program = program,
                    channelName = channelName,
                    timeSlot = pickupTimeSlot,
                    onClick = { onProgramClick(program) },
                    onLongClick = onProgramLongClick?.let { cb -> { cb(program to channelName) } },
                    onFocus = { startFormat ->
                        onUpdateHeroInfo(
                            HomeHeroInfo(
                                title = program.title,
                                subtitle = "$startFormat - $channelName",
                                description = program.description,
                                channelId = program.channel_id,
                                isThumbnail = false,
                                tag = context.getString(R.string.home_detail_16)
                            )
                        )
                    },
                    modifier = Modifier
                        .focusRequester(specificRequester)
                        .then(
                            if (index == 0 && contentFirstItemRequester != null) Modifier.focusRequester(
                                contentFirstItemRequester
                            ) else Modifier
                        )
                        .focusProperties {
                            if (index == 0) left = leftEdgeFocusRequester
                            if (index == genrePickup.size - 1) right = FocusRequester.Cancel
                        }
                        .onFocusChanged {
                            if (it.isFocused || it.hasFocus) {
                                homeViewModel.lastClickedSection = sectionId
                                homeViewModel.lastClickedItemId = program.id
                            }
                        },
                    timeFormat = timeFormat
                )
            }
            }
        }
        NavigationLinkButton(
            label = stringResource(R.string.home_detail_17),
            icon = Icons.Default.CalendarToday,
            onClick = { onNavigateToTab("番組表") },
            leftEdgeFocusRequester = leftEdgeFocusRequester,
            isBottomRow = isLastSection,
            onNextTab = onNextTab,
        )
    }
}

@Composable
fun LauncherAppSection(
    apps: List<LauncherApp>,
    modifier: Modifier = Modifier,
    contentFirstItemRequester: FocusRequester? = null,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    onAppClick: (LauncherApp) -> Unit,
    onAppManage: (LauncherApp) -> Unit,
    onUpdateHeroInfo: (HomeHeroInfo) -> Unit = {},
    homeViewModel: HomeViewModel,
    sectionId: String,
    focusMemory: FocusMemory
) {
    val context = LocalContext.current
    val appIds = apps.map { it.stableId }
    val rowState = rememberRestoredRowState(appIds, focusMemory, sectionId)

    val restoreRequest = restoredRowRequest(appIds, rowState, focusMemory, sectionId)

    Column(modifier = Modifier.animateContentSize()) {
        SectionHeader(
            stringResource(R.string.home_section_6),
            Icons.Default.Apps,
            Modifier.padding(start = TvContentPaddingStart, end = TvContentPaddingEnd)
        )
        ProvidePlatformBringIntoViewSpec {
            LazyRow(
                state = rowState,
                modifier = modifier,
                contentPadding = PaddingValues(
                    start = TvContentPaddingStart,
                    end = TvContentPaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
            itemsIndexed(apps, key = { _, it -> "app_${it.stableId}" }) { index, app ->
                val specificRequester = remember { FocusRequester() }
                LaunchedEffect(restoreRequest?.id) {
                    if (restoreRequest?.section == sectionId &&
                        restoreRequest.itemId == app.stableId
                    ) {
                        if (specificRequester.safeRequestFocusWithRetry("HomeRestore_App")) {
                            focusMemory.consume(restoreRequest.id)
                        }
                    }
                }

                LauncherAppCard(
                    app = app,
                    onClick = { onAppClick(app) },
                    onManage = { onAppManage(app) },
                    onFocus = {
                        onUpdateHeroInfo(
                            HomeHeroInfo(
                                title = app.label,
                                subtitle = context.getString(R.string.home_detail_18),
                                description = app.packageName,
                                tag = "App"
                            )
                        )
                    },
                    modifier = Modifier
                        .focusRequester(specificRequester)
                        .then(
                            if (index == 0 && contentFirstItemRequester != null) Modifier.focusRequester(
                                contentFirstItemRequester
                            ) else Modifier
                        )
                        .focusProperties {
                            if (index == 0) left = leftEdgeFocusRequester
                            if (index == apps.size - 1) right = FocusRequester.Cancel
                        }
                        .onFocusChanged {
                            if (it.isFocused || it.hasFocus) {
                                homeViewModel.lastClickedSection = sectionId
                                homeViewModel.lastClickedItemId = app.stableId
                            }
                        }
                )
            }
            }
        }
    }
}

@Composable
fun LauncherAppManagementDialog(
    app: LauncherApp,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onHide: () -> Unit,
    onShowAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val colors = KomorebiTheme.colors
    val buttonShape = RoundedCornerShape(TvCardRadiusListRow)

    LaunchedEffect(app.stableId) {
        delay(80)
        focusRequester.safeRequestFocusWithRetry("LauncherAppManagement")
    }

    val maxDialogWidth = minOf(680, LocalConfiguration.current.screenWidthDp - 64).coerceAtLeast(320).dp

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 320.dp, max = maxDialogWidth).padding(horizontal = 16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = colors.overlay,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            Text(
                text = app.label,
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary
            )
        },
        text = {
            Text(
                text = app.packageName,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary
            )
        },
        confirmButton = {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onMoveLeft,
                    enabled = canMoveLeft,
                    modifier = Modifier.focusRequester(focusRequester),
                    shape = ButtonDefaults.shape(buttonShape),
                    colors = ButtonDefaults.colors(
                        containerColor = colors.surface1,
                        focusedContainerColor = colors.surface2,
                        contentColor = colors.textPrimary,
                        focusedContentColor = colors.textPrimary
                    ),
                    border = ButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = buttonShape),
                        focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = buttonShape)
                    )
                ) { Text(stringResource(R.string.home_ui_24), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                Button(
                    onClick = onMoveRight,
                    enabled = canMoveRight,
                    shape = ButtonDefaults.shape(buttonShape),
                    colors = ButtonDefaults.colors(
                        containerColor = colors.surface1,
                        focusedContainerColor = colors.surface2,
                        contentColor = colors.textPrimary,
                        focusedContentColor = colors.textPrimary
                    ),
                    border = ButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = buttonShape),
                        focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = buttonShape)
                    )
                ) { Text(stringResource(R.string.home_ui_25), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                Button(
                    onClick = onHide,
                    shape = ButtonDefaults.shape(buttonShape),
                    colors = ButtonDefaults.colors(
                        containerColor = colors.surface1,
                        focusedContainerColor = colors.danger.copy(alpha = 0.22f),
                        contentColor = colors.danger,
                        focusedContentColor = colors.textPrimary
                    ),
                    border = ButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, colors.danger.copy(alpha = 0.35f)), shape = buttonShape),
                        focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.danger), shape = buttonShape)
                    )
                ) { Text(stringResource(R.string.home_ui_26), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
            }
        },
        dismissButton = {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onShowAll,
                    shape = ButtonDefaults.shape(buttonShape),
                    colors = ButtonDefaults.colors(
                        containerColor = colors.surface1,
                        focusedContainerColor = colors.surface2,
                        contentColor = colors.textSecondary,
                        focusedContentColor = colors.textPrimary
                    ),
                    border = ButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = buttonShape),
                        focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = buttonShape)
                    )
                ) { Text(stringResource(R.string.home_ui_27), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                Button(
                    onClick = onDismiss,
                    shape = ButtonDefaults.shape(buttonShape),
                    colors = ButtonDefaults.colors(
                        containerColor = colors.surface1,
                        focusedContainerColor = colors.surface2,
                        contentColor = colors.textSecondary,
                        focusedContentColor = colors.textPrimary
                    ),
                    border = ButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = buttonShape),
                        focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = buttonShape)
                    )
                ) { Text(stringResource(R.string.home_ui_4)) }
            }
        }
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun JellyfinHomeSection(
    items: List<JellyfinVodItem>,
    getImageUrl: (JellyfinVodItem) -> String,
    modifier: Modifier = Modifier,
    contentFirstItemRequester: FocusRequester? = null,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    onItemClick: (JellyfinVodItem) -> Unit,
    onItemLongClick: ((JellyfinVodItem) -> Unit)? = null,
    homeViewModel: HomeViewModel,
    sectionId: String,
    focusMemory: FocusMemory,
    isLastSection: Boolean = false,
    onNextTab: (() -> Unit)? = null,
) {
    val itemIds = items.map { it.id }
    val rowState = rememberRestoredRowState(itemIds, focusMemory, sectionId)
    val restoreRequest = restoredRowRequest(itemIds, rowState, focusMemory, sectionId)

    Column(modifier = Modifier.animateContentSize()) {
        SectionHeader(
            title = "Jellyfin",
            icon = ImageVector.vectorResource(com.beeregg2001.komorebi.R.drawable.ic_jellyfin_logo),
            modifier = Modifier.padding(start = TvContentPaddingStart, end = TvContentPaddingEnd),
        )
        ProvidePlatformBringIntoViewSpec {
            LazyRow(
                state = rowState,
                modifier = modifier,
                contentPadding = PaddingValues(
                    start = TvContentPaddingStart,
                    end = TvContentPaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(items, key = { _, it -> "jf_${it.id}" }) { index, item ->
                    val specificRequester = remember { FocusRequester() }
                    LaunchedEffect(restoreRequest?.id) {
                        if (restoreRequest?.section == sectionId &&
                            restoreRequest.itemId == item.id
                        ) {
                            if (specificRequester.safeRequestFocusWithRetry("HomeRestore_Jellyfin")) {
                                focusMemory.consume(restoreRequest.id)
                            }
                        }
                    }

                    val itemModifier = Modifier
                        .focusRequester(specificRequester)
                        .then(
                            if (index == 0 && contentFirstItemRequester != null) {
                                Modifier.focusRequester(contentFirstItemRequester)
                            } else {
                                Modifier
                            }
                        )
                        .focusProperties {
                            if (index == 0) left = leftEdgeFocusRequester
                            if (index == items.lastIndex) right = FocusRequester.Cancel
                        }
                        .bottomBoundaryDown(isLastSection, onNextTab)
                        .onFocusChanged {
                            if (it.isFocused || it.hasFocus) {
                                homeViewModel.lastClickedSection = sectionId
                                homeViewModel.lastClickedItemId = item.id
                            }
                        }

                    if (item.isAudio) {
                        JellyfinContinueAudioCard(
                            item = item,
                            imageUrl = getImageUrl(item),
                            onClick = { onItemClick(item) },
                            onLongClick = onItemLongClick?.let { cb -> { cb(item) } },
                            modifier = itemModifier,
                        )
                    } else {
                        JellyfinVodRowCard(
                            item = item,
                            imageUrl = getImageUrl(item),
                            onClick = { onItemClick(item) },
                            showWatchedBadge = true,
                            onLongClick = onItemLongClick?.let { cb -> { cb(item) } },
                            cardWidth = 220.dp,
                            thumbHeight = 124.dp,
                            modifier = itemModifier,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun JellyfinRecentAudioSection(
    items: List<JellyfinVodItem>,
    getImageUrl: (JellyfinVodItem) -> String,
    modifier: Modifier = Modifier,
    contentFirstItemRequester: FocusRequester? = null,
    leftEdgeFocusRequester: FocusRequester = FocusRequester.Cancel,
    onItemClick: (item: JellyfinVodItem, index: Int) -> Unit,
    onItemLongClick: ((JellyfinVodItem) -> Unit)? = null,
    homeViewModel: HomeViewModel,
    sectionId: String,
    focusMemory: FocusMemory,
    isLastSection: Boolean = false,
    onNextTab: (() -> Unit)? = null,
) {
    val itemIds = items.map { it.id }
    val rowState = rememberRestoredRowState(itemIds, focusMemory, sectionId)
    val restoreRequest = restoredRowRequest(itemIds, rowState, focusMemory, sectionId)

    Column(modifier = Modifier.animateContentSize()) {
        SectionHeader(
            title = stringResource(R.string.home_detail_19),
            icon = Icons.Default.MusicNote,
            modifier = Modifier.padding(start = TvContentPaddingStart, end = TvContentPaddingEnd),
        )
        ProvidePlatformBringIntoViewSpec {
            LazyRow(
                state = rowState,
                modifier = modifier,
                contentPadding = PaddingValues(
                    start = TvContentPaddingStart,
                    end = TvContentPaddingEnd,
                    top = 12.dp,
                    bottom = 12.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                itemsIndexed(items, key = { _, it -> "jfa_${it.id}" }) { index, item ->
                    val specificRequester = remember { FocusRequester() }
                    LaunchedEffect(restoreRequest?.id) {
                        if (restoreRequest?.section == sectionId &&
                            restoreRequest.itemId == item.id
                        ) {
                            if (specificRequester.safeRequestFocusWithRetry("HomeRestore_JellyfinAudio")) {
                                focusMemory.consume(restoreRequest.id)
                            }
                        }
                    }

                    JellyfinContinueAudioCard(
                        item = item,
                        imageUrl = getImageUrl(item),
                        onClick = { onItemClick(item, index) },
                        onLongClick = onItemLongClick?.let { cb -> { cb(item) } },
                        modifier = Modifier
                            .focusRequester(specificRequester)
                            .then(
                                if (index == 0 && contentFirstItemRequester != null) {
                                    Modifier.focusRequester(contentFirstItemRequester)
                                } else {
                                    Modifier
                                }
                            )
                            .focusProperties {
                                if (index == 0) left = leftEdgeFocusRequester
                                if (index == items.lastIndex) right = FocusRequester.Cancel
                            }
                            .bottomBoundaryDown(isLastSection, onNextTab)
                            .onFocusChanged {
                                if (it.isFocused || it.hasFocus) {
                                    homeViewModel.lastClickedSection = sectionId
                                    homeViewModel.lastClickedItemId = item.id
                                }
                            },
                    )
                }
            }
        }
    }
}
