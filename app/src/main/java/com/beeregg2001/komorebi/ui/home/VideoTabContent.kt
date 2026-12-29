@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.home

import com.beeregg2001.komorebi.ui.focus.rememberVerticalRows

import com.beeregg2001.komorebi.navigation.VideoBannerFocus
import com.beeregg2001.komorebi.navigation.VideoCardFocus
import com.beeregg2001.komorebi.navigation.VideoFocusPolicy
import com.beeregg2001.komorebi.navigation.VideoFocusRow
import com.beeregg2001.komorebi.ui.components.CardActionDialog
import com.beeregg2001.komorebi.ui.components.CardActionItem
import com.beeregg2001.komorebi.ui.components.CardActionRole
import com.beeregg2001.komorebi.ui.video.jellyfin.JellyfinItemActionDialog
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.*
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.*
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.LocalRandomGachaEnabled
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.mapper.KonomiDataMapper
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.util.toDeviceTime
import com.beeregg2001.komorebi.ui.components.LocalShowToast
import com.beeregg2001.komorebi.ui.components.ProvidePlatformBringIntoViewSpec
import com.beeregg2001.komorebi.ui.components.ProvideVerticalFocusScrollSpec
import com.beeregg2001.komorebi.ui.home.components.*
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleListRow
import com.beeregg2001.komorebi.ui.theme.TvContentPaddingEnd
import com.beeregg2001.komorebi.ui.theme.TvContentPaddingStart
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryEntry
import com.beeregg2001.komorebi.viewmodel.JellyfinLibraryMode
import com.beeregg2001.komorebi.viewmodel.RecordViewModel
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val TAG = "VideoTabContent"

private enum class PlayerReturnRestoreResult { WAITING, RESTORED, FAILED }

@RequiresApi(Build.VERSION_CODES.O)
private fun buildRecordedHeroPreview(
    context: Context,
    program: RecordedProgram,
    history: KonomiHistoryProgram?,
    timeFormat: String,
    isNetworkAvailable: Boolean,
    spoilerBlurEnabled: Boolean = false,
): VideoHeroPreview {
    val startFormat = try {
        ProgramTimeFormatter.formatDateTime(
            OffsetDateTime.parse(program.startTime).toDeviceTime(),
            timeFormat,
            "yyyy/M/d(E)",
        )
    } catch (e: Exception) {
        program.startTime
    }
    val duration = if (program.duration > 0) program.duration else program.recordedVideo.duration
    val durationText = formatDurationBadge(duration)
    val playbackPos = history?.playback_position ?: program.playbackPosition
    val progress = if (duration > 0 && playbackPos > 5.0) {
        (playbackPos / duration).toFloat().coerceIn(0f, 1f)
    } else null
    val isCurrentlyRecording = program.isRecording || program.recordedVideo.status == "Recording"
    val metaLine = listOfNotNull(
        program.channel?.name?.takeIf { it.isNotBlank() },
        startFormat.takeIf { it.isNotBlank() },
        durationText.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    val isCompleted = com.beeregg2001.komorebi.data.watchnext.WatchProgressPolicy.isCompleted(
        playbackPos,
        duration.takeIf { it > 0 },
    )
    val resumeLabel = when {
        isCompleted -> context.getString(R.string.home_watched)
        progress != null -> context.getString(R.string.home_resume_at, formatDurationBadge(playbackPos))
        else -> null
    }

    return VideoHeroPreview(
        title = maskSpoilerTitle(context, 
            program.title,
            enabled = spoilerBlurEnabled,
            isWatched = playbackPos > 5.0,
        ),
        metaLine = metaLine,
        description = program.description.ifBlank {
            if (isNetworkAvailable) "" else context.getString(R.string.home_cached_program)
        },
        progress = progress,
        resumeLabel = resumeLabel,
        isRecording = isCurrentlyRecording,
    )
}

@RequiresApi(Build.VERSION_CODES.O)
private fun buildHistoryHeroPreview(
    context: Context,
    historyItem: KonomiHistoryProgram,
    matchedProgram: RecordedProgram?,
    timeFormat: String,
    spoilerBlurEnabled: Boolean = false,
): VideoHeroPreview {
    val startTime = matchedProgram?.startTime ?: historyItem.program.start_time
    val startFormat = runCatching {
        ProgramTimeFormatter.formatDateTime(
            OffsetDateTime.parse(startTime).toDeviceTime(),
            timeFormat,
            "yyyy/M/d(E)",
        )
    }.getOrDefault("")
    val duration = matchedProgram?.duration ?: 0.0
    val durationText = formatDurationBadge(duration)
    val progress = if (duration > 0) {
        (historyItem.playback_position / duration).toFloat().coerceIn(0f, 1f)
    } else null
    val metaLine = listOfNotNull(
        matchedProgram?.channel?.name?.takeIf { it.isNotBlank() },
        startFormat.takeIf { it.isNotBlank() },
        durationText.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    val isCompleted = com.beeregg2001.komorebi.data.watchnext.WatchProgressPolicy.isCompleted(
        historyItem.playback_position,
        duration.takeIf { it > 0 },
    )
    val watchedText = formatDurationBadge(historyItem.playback_position.coerceAtLeast(0.0))
        .ifBlank { "00:00" }

    return VideoHeroPreview(
        title = maskSpoilerTitle(context, 
            historyItem.program.title,
            enabled = spoilerBlurEnabled,
            isWatched = historyItem.playback_position > 5.0,
        ),
        metaLine = metaLine,
        description = matchedProgram?.description?.takeIf { it.isNotBlank() }
            ?: historyItem.program.description,
        progress = progress ?: 0.01f,
        resumeLabel = if (isCompleted) context.getString(R.string.home_watched) else context.getString(R.string.home_resume_at, watchedText),
    )
}

internal fun buildJellyfinHeroPreview(context: Context, item: JellyfinVodItem): VideoHeroPreview {
    if (item.isAudio || item.isMusicAlbum || item.isMusicArtist || item.isPlaylist) {
        val durationText = if (item.durationMs > 0L) {
            formatDurationBadge(item.durationMs / 1000.0)
        } else ""
        val metaLine = listOfNotNull(
            item.displayArtist.takeIf { it.isNotBlank() },
            item.albumName?.takeIf { it.isNotBlank() && item.isAudio },
            item.productionYear?.toString(),
            item.audioCodec?.takeIf { it.isNotBlank() }?.uppercase(),
            durationText.takeIf { it.isNotBlank() },
            "Jellyfin",
        ).joinToString(" · ")
        return VideoHeroPreview(
            title = item.name,
            metaLine = metaLine,
            description = item.overview.ifBlank { item.albumName.orEmpty() },
            progress = item.progressFraction?.takeIf { it > 0f },
            resumeLabel = null,
        )
    }
    val title = if (item.isEpisode && !item.seriesName.isNullOrBlank()) {
        "${item.seriesName} ${item.name}".trim()
    } else {
        item.name
    }
    val episodeLabel = when {
        item.isEpisode && item.parentIndexNumber != null && item.indexNumber != null ->
            "S${item.parentIndexNumber}E${item.indexNumber}"
        item.isEpisode && item.indexNumber != null ->
            context.getString(R.string.home_episode_number, item.indexNumber)
        else -> null
    }
    val durationText = if (item.durationMs > 0L) {
        formatDurationBadge(item.durationMs / 1000.0)
    } else ""
    val metaLine = listOfNotNull(
        episodeLabel,
        item.productionYear?.toString(),
        durationText.takeIf { it.isNotBlank() },
        "Jellyfin",
    ).joinToString(" · ")
    val resumeLabel = when {
        item.played -> context.getString(R.string.home_watched)
        item.playbackPositionMs > 5_000L ->
            context.getString(R.string.home_resume_at, formatDurationBadge(item.playbackPositionMs / 1000.0))
        else -> null
    }
    return VideoHeroPreview(
        title = title,
        metaLine = metaLine,
        description = item.overview,
        progress = item.progressFraction?.takeIf { it > 0f },
        resumeLabel = resumeLabel,
    )
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun VideoTabContent(
    konomiIp: String,
    konomiPort: String,
    tabFocusRequester: FocusRequester,
    contentFirstItemRequester: FocusRequester,
    getLogoUrl: suspend (String) -> String = { "" },
    shouldCropLogo: Boolean = false,
    onProgramClick: (RecordedProgram) -> Unit,
    onShowAllRecordings: () -> Unit,
    onShowSeriesList: () -> Unit,
    recordViewModel: RecordViewModel = hiltViewModel(),
    homeViewModel: com.beeregg2001.komorebi.viewmodel.HomeViewModel = hiltViewModel(),
    settingViewModel: SettingsViewModel = hiltViewModel(),
    watchHistory: List<KonomiHistoryProgram> = emptyList(),
    isTopNavFocused: Boolean = false,
    isReturningFromPlayer: Boolean = false,
    lastPlayedProgramId: String? = null,
    onReturnFocusConsumed: () -> Unit = {},
    timeFormat: String = "24H",
    isNetworkAvailable: Boolean = true,
    aiFocusReturnTick: Int = 0,
    onAiReturnConsumed: () -> Unit = {},
    overlayReturnFocusTick: Int = 0,
    onOverlayReturnConsumed: () -> Unit = {},
    onContentReady: () -> Unit = {},
    contentTopRequestId: Long = 0L,
    onShowSmbLibrary: () -> Unit = {},
    onOpenJellyfinEntry: (JellyfinLibraryEntry) -> Unit = {},
    onJellyfinSelected: (JellyfinVodItem) -> Unit = {},
    onPlayAudioQueue: (tracks: List<JellyfinVodItem>, startIndex: Int, shuffle: Boolean, origin: String) -> Unit = { _, _, _, _ -> },
    onSmbSelected: (com.beeregg2001.komorebi.data.smb.SmbItem, Long) -> Unit = { _, _ -> },
    onShowOnAir: () -> Unit = {},
    topBarFocusRequester: FocusRequester? = null,
    onScrolledChanged: (Boolean) -> Unit = {},
    onNextTab: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val colors = KomorebiTheme.colors
    val coroutineScope = rememberCoroutineScope()

    val recentRecordings by recordViewModel.recentRecordings.collectAsStateWithLifecycle()
    val recentRecordingsLoading by recordViewModel.isRecentRecordingsLoading.collectAsStateWithLifecycle()
    val watchHistoryReady by homeViewModel.isWatchHistoryReady.collectAsStateWithLifecycle()
    val groupedSeries by recordViewModel.groupedSeries.collectAsStateWithLifecycle()
    val availableGenres by recordViewModel.availableGenres.collectAsStateWithLifecycle()
    val selectedGenre by recordViewModel.selectedSeriesGenre.collectAsStateWithLifecycle()

    val programDetail by recordViewModel.programDetail.collectAsStateWithLifecycle()
    val backendType by settingViewModel.backendType.collectAsStateWithLifecycle()

    val playbackReturnProgramId = lastPlayedProgramId
    val recentItems = remember(recentRecordings, playbackReturnProgramId) {
        recentRecordings.take(20).let { preview ->
            recentRecordings.find { it.id.toString() == playbackReturnProgramId }
                ?.takeUnless { candidate -> candidate in preview }
                ?.let { preview + it }
                ?: preview
        }
    }
    val historyItems = remember(watchHistory, playbackReturnProgramId) {
        watchHistory.take(20).let { preview ->
            watchHistory.find { it.program.id.toString() == playbackReturnProgramId }
                ?.takeUnless { candidate -> candidate in preview }
                ?.let { preview + it }
                ?: preview
        }
    }
    val recentProgramIds = remember(recentItems) { recentItems.map { it.id.toString() } }
    val historyProgramIds = remember(historyItems) { historyItems.map { it.program.id.toString() } }
    val jellyfinItemIds = emptyList<String>()

    var lastFocusedCard by remember { mutableStateOf(homeViewModel.lastVideoCardFocus) }
    var lastFocusedBanner by remember {
        mutableStateOf(homeViewModel.lastVideoBannerFocus ?: VideoBannerFocus.RECORDINGS)
    }
    val initialRestoreTarget = remember(
        isReturningFromPlayer,
        lastPlayedProgramId,
        lastFocusedCard,
        recentProgramIds,
        historyProgramIds,
        jellyfinItemIds,
    ) {
        if (isReturningFromPlayer) {
            VideoFocusPolicy.playerReturnTarget(
                playedProgramId = lastPlayedProgramId,
                recentProgramIds = recentProgramIds,
                historyProgramIds = historyProgramIds,
                jellyfinItemIds = jellyfinItemIds,
            )
        } else {
            VideoFocusPolicy.restoreTarget(
                requestedProgramId = null,
                priorTarget = lastFocusedCard,
                recentProgramIds = recentProgramIds,
                historyProgramIds = historyProgramIds,
                jellyfinItemIds = jellyfinItemIds,
            )
        }
    }
    val initialColumnIndex = remember(initialRestoreTarget, recentItems, historyItems) {
        initialRestoreTarget?.let {
            VideoFocusPolicy.columnItemIndex(
                target = it,
                hasRecent = recentItems.isNotEmpty(),
                hasHistory = historyItems.isNotEmpty(),
            )
        } ?: 0
    }
    val initialRecentRowIndex = remember(initialRestoreTarget, recentProgramIds) {
        if (initialRestoreTarget?.row == VideoFocusRow.RECENT) {
            val idx = VideoFocusPolicy.rowItemIndex(initialRestoreTarget, recentProgramIds, historyProgramIds, jellyfinItemIds)
            if (idx >= 0) maxOf(0, idx - 1) else 0
        } else 0
    }
    val initialHistoryRowIndex = remember(initialRestoreTarget, historyProgramIds) {
        if (initialRestoreTarget?.row == VideoFocusRow.HISTORY) {
            val idx = VideoFocusPolicy.rowItemIndex(initialRestoreTarget, recentProgramIds, historyProgramIds, jellyfinItemIds)
            if (idx >= 0) maxOf(0, idx - 1) else 0
        } else 0
    }
    val initialJellyfinRowIndex = remember(initialRestoreTarget, jellyfinItemIds) {
        if (initialRestoreTarget?.row == VideoFocusRow.JELLYFIN) {
            val idx = VideoFocusPolicy.rowItemIndex(initialRestoreTarget, recentProgramIds, historyProgramIds, jellyfinItemIds)
            if (idx >= 0) maxOf(0, idx - 1) else 0
        } else 0
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialColumnIndex)
    LaunchedEffect(contentTopRequestId) {
        if (contentTopRequestId > 0L &&
            (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
        ) {
            listState.scrollToItem(0)
        }
    }
    val isScrolled by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 24 }
    }
    LaunchedEffect(isScrolled) { onScrolledChanged(isScrolled) }
    val recentRowState = rememberLazyListState(initialFirstVisibleItemIndex = initialRecentRowIndex)
    val historyRowState = rememberLazyListState(initialFirstVisibleItemIndex = initialHistoryRowIndex)
    val jellyfinRowState = rememberLazyListState(initialFirstVisibleItemIndex = initialJellyfinRowIndex)
    val genreRowState = rememberLazyListState()
    val seriesRowState = rememberLazyListState()
    val recordingsRequester = contentFirstItemRequester
    val onAirRequester = remember { FocusRequester() }
    val smbRequester = remember { FocusRequester() }
    val cardFocusRequesters = remember { mutableStateMapOf<VideoCardFocus, FocusRequester>() }

    LaunchedEffect(recordViewModel) {
        // Recent recordings are not part of App startup readiness.  Load them on
        // first entry to the surface that actually renders them.
        recordViewModel.fetchRecentRecordings(forceRefresh = false)
    }

    val showToast = LocalShowToast.current
    val spoilerBlurEnabled = LocalSpoilerBlurEnabled.current
    val randomGachaEnabled = LocalRandomGachaEnabled.current
    val isTifBackend = backendType == "TIF"
    val mylistEntries by recordViewModel.mylistEntries.collectAsStateWithLifecycle()
    val mylistProgramIds = remember(mylistEntries) {
        mylistEntries.filter { it.type == "RecordedProgram" }.map { it.id }.toSet()
    }
    var actionMenuHistory by remember { mutableStateOf<KonomiHistoryProgram?>(null) }
    var actionMenuRecording by remember { mutableStateOf<RecordedProgram?>(null) }
    var reanalyzeChannelPicker by remember {
        mutableStateOf<Pair<RecordedProgram, List<com.beeregg2001.komorebi.data.model.VideoAvailableChannel>>?>(null)
    }
    var actionMenuJellyfin by remember { mutableStateOf<JellyfinVodItem?>(null) }

    fun openSeriesJump(target: SeriesJumpTarget) {
        when (target) {
            is SeriesJumpTarget.BySeriesId -> {
                recordViewModel.openSeriesRecordings(target.seriesId, target.displayTitle)
            }
            is SeriesJumpTarget.ByKeyword -> {
                recordViewModel.searchRecordings(target.query)
            }
        }
        onShowAllRecordings()
    }
    var pendingHistoryRestoreTick by remember { mutableIntStateOf(0) }
    var focusedProgramId by remember { mutableStateOf<Int?>(null) }
    val historyByProgramId = remember(watchHistory) {
        watchHistory.associateBy { it.program.id.toString() }
    }
    val recentByProgramId = remember(recentRecordings) {
        recentRecordings.associateBy { it.id.toString() }
    }
    val genreList = remember(availableGenres) { listOf<String?>(null) + availableGenres }
    val seriesPreviewItems = remember(groupedSeries, selectedGenre) {
        val source =
            if (selectedGenre == null) groupedSeries.values.asSequence().flatten()
            else groupedSeries[selectedGenre].orEmpty().asSequence()
        source.take(20).toList()
    }
    val genreIds = remember(genreList) { genreList.map { it ?: "All" } }
    val seriesIds = remember(seriesPreviewItems) { seriesPreviewItems.map { it.displayTitle } }
    val recentFocus = rememberVideoRowFocus(recentProgramIds, recentRowState)
    val historyFocus = rememberVideoRowFocus(historyProgramIds, historyRowState)
    val genreFocus = rememberVideoRowFocus(genreIds, genreRowState)
    val seriesFocus = rememberVideoRowFocus(seriesIds, seriesRowState)
    val verticalRows = rememberVerticalRows(listState, buildList {
        var item = 1 // The quick entry buttons occupy column item 0.
        if (recentItems.isNotEmpty()) add("recent" to item++)
        if (historyItems.isNotEmpty()) add("history" to item++)
        if (groupedSeries.isNotEmpty()) {
            add("genre" to item)
            if (seriesPreviewItems.isNotEmpty()) add("series" to item)
        }
    })

    val videoTitle = stringResource(R.string.home_extra_6)
    val railHeroPreview = remember(videoTitle) {
        VideoHeroPreview(title = videoTitle)
    }

    var focusedHeroPreview by remember { mutableStateOf<VideoHeroPreview?>(null) }

    // N〇K除外モードの ON/OFF 切替では一覧が作り直されるため、注視していた N〇K 録画が
    // 消えてもバナー概要に残らないよう、ヒーローを初期状態へ戻して再レンダリングする。
    val isNhkExcluded = settingViewModel.nhkExclusionState.collectAsStateWithLifecycle().value.isActive
    var heroExclusionBaseline by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(isNhkExcluded) {
        if (heroExclusionBaseline != null && heroExclusionBaseline != isNhkExcluded) {
            focusedProgramId = null
            focusedHeroPreview = null
        }
        heroExclusionBaseline = isNhkExcluded
    }

    LaunchedEffect(isTopNavFocused, isReturningFromPlayer) {
        if (isTopNavFocused && !isReturningFromPlayer) {
            // The tab bar can regain focus while this lazy list is showing a lower
            // row.  Returning to the first row keeps the next Down on On Air.
            listState.scrollToItem(0)
            focusedHeroPreview = null
            focusedProgramId = null
        }
    }

    LaunchedEffect(programDetail, focusedProgramId) {
        val detail = programDetail
        if (detail != null && detail.id == focusedProgramId) {
            val newDesc = detail.description
            val current = focusedHeroPreview
            if (current != null) {
                focusedHeroPreview = current.copy(description = newDesc)
            }
        }
    }

    suspend fun scrollAndFocusVideoTarget(target: VideoCardFocus, logPrefix: String): Boolean {
        val rowIndex = VideoFocusPolicy.rowItemIndex(target, recentProgramIds, historyProgramIds, jellyfinItemIds)
        if (rowIndex < 0) return false
        val colIndex = VideoFocusPolicy.columnItemIndex(target, recentItems.isNotEmpty(), historyItems.isNotEmpty())
        val rowState = when (target.row) {
            VideoFocusRow.RECENT -> recentRowState
            VideoFocusRow.HISTORY -> historyRowState
            VideoFocusRow.JELLYFIN -> jellyfinRowState
        }
        val requester = cardFocusRequesters.getOrPut(target) { FocusRequester() }
        val colVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == colIndex }
        val rowVisible = rowState.layoutInfo.visibleItemsInfo.any { it.index == rowIndex }
        if (!colVisible || !rowVisible) {
            if (!colVisible) listState.scrollToItem(colIndex)
            if (!rowVisible) rowState.scrollToItem(maxOf(0, rowIndex - 1))
            withFrameNanos { } // Let the row attach the keyed card before asking it for focus.
        }
        return requester.safeRequestFocusWithRetry("${logPrefix}_${target.row}_${target.programId}")
    }

    suspend fun restoreVideoFocus(requestedProgramId: String?, fallbackToLastBanner: Boolean): Boolean {
        val target = VideoFocusPolicy.restoreTarget(
            requestedProgramId = requestedProgramId,
            priorTarget = lastFocusedCard,
            recentProgramIds = recentProgramIds,
            historyProgramIds = historyProgramIds,
            jellyfinItemIds = jellyfinItemIds,
        )
        if (target != null && scrollAndFocusVideoTarget(target, "VideoTabRestore")) {
            return true
        }

        val fallback = if (fallbackToLastBanner) {
            when (lastFocusedBanner) {
                VideoBannerFocus.RECORDINGS -> recordingsRequester
                VideoBannerFocus.ON_AIR -> onAirRequester
                VideoBannerFocus.SMB -> smbRequester
                VideoBannerFocus.JELLYFIN -> smbRequester
            }
        } else {
            onAirRequester
        }
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
            listState.scrollToItem(0)
            withFrameNanos { }
        }
        return fallback.safeRequestFocusWithRetry("VideoTabRestoreFallback")
    }

    suspend fun focusPlayerReturnTarget(target: VideoCardFocus): Boolean =
        scrollAndFocusVideoTarget(target, "VideoTabPlayerReturn")

    suspend fun restorePlayerReturnFocus(playedProgramId: String?): PlayerReturnRestoreResult {
        // The card may arrive from either the recording refresh or the local
        // history write made by player disposal. Do not consume B's return or
        // move focus to a temporary fallback until both are settled.
        if (VideoFocusPolicy.shouldWaitForPlayerReturn(
                playedProgramId = playedProgramId,
                recentProgramIds = recentProgramIds,
                historyProgramIds = historyProgramIds,
                recentLoading = recentRecordingsLoading,
                historyReady = watchHistoryReady,
                jellyfinItemIds = jellyfinItemIds,
            )
        ) return PlayerReturnRestoreResult.WAITING

        val fallbackTarget = VideoFocusPolicy.playerReturnTarget(
            playedProgramId = playedProgramId,
            recentProgramIds = recentProgramIds,
            historyProgramIds = historyProgramIds,
            jellyfinItemIds = jellyfinItemIds,
        )
        if (fallbackTarget != null && focusPlayerReturnTarget(fallbackTarget)) {
            return PlayerReturnRestoreResult.RESTORED
        }

        listState.scrollToItem(0)
        withFrameNanos { }
        return if (recordingsRequester.safeRequestFocusWithRetry("VideoTabPlayerReturnFallback")) {
            PlayerReturnRestoreResult.RESTORED
        } else {
            PlayerReturnRestoreResult.FAILED
        }
    }

    // Player and AI returns are deliberately serialized here: scroll the target row,
    // then request the attached keyed card.  Neither card composition nor a second
    // effect is allowed to race this restore.
    LaunchedEffect(
        aiFocusReturnTick,
        overlayReturnFocusTick,
        isReturningFromPlayer,
        lastPlayedProgramId,
        recentProgramIds,
        historyProgramIds,
        jellyfinItemIds,
        recentRecordingsLoading,
        watchHistoryReady,
    ) {
        when {
            isReturningFromPlayer -> {
                when (restorePlayerReturnFocus(lastPlayedProgramId)) {
                    PlayerReturnRestoreResult.WAITING -> Unit
                    PlayerReturnRestoreResult.RESTORED,
                    PlayerReturnRestoreResult.FAILED -> onReturnFocusConsumed()
                }
            }
            overlayReturnFocusTick > 0 -> {
                if (restoreVideoFocus(requestedProgramId = null, fallbackToLastBanner = true)) {
                    onOverlayReturnConsumed()
                }
            }
            aiFocusReturnTick > 0 -> {
                if (restoreVideoFocus(requestedProgramId = null, fallbackToLastBanner = true)) {
                    onAiReturnConsumed()
                }
            }
        }
    }
    LaunchedEffect(pendingHistoryRestoreTick, historyProgramIds) {
        if (pendingHistoryRestoreTick > 0) {
            restoreVideoFocus(requestedProgramId = null, fallbackToLastBanner = true)
            pendingHistoryRestoreTick = 0
        }
    }

    val upTarget = topBarFocusRequester ?: tabFocusRequester
    val upToTopBarModifier = Modifier.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
            upTarget.safeRequestFocus(TAG)
            true
        } else {
            false
        }
    }
    val downToFirstRowModifier = Modifier.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown) {
            recentFocus.requestEntryFocus() ||
                historyFocus.requestEntryFocus() ||
                genreFocus.requestEntryFocus()
        } else {
            false
        }
    }
    val upToBannerIfDetachedModifier = Modifier.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp) {
            val isBannerDetached = listState.layoutInfo.visibleItemsInfo.none { it.index == 0 }
            if (isBannerDetached) {
                val targetBanner = when (lastFocusedBanner) {
                    VideoBannerFocus.RECORDINGS -> recordingsRequester
                    VideoBannerFocus.ON_AIR -> onAirRequester
                    VideoBannerFocus.SMB -> smbRequester
                    VideoBannerFocus.JELLYFIN -> smbRequester
                }
                coroutineScope.launch {
                    listState.scrollToItem(0)
                    withFrameNanos { }
                    targetBanner.safeRequestFocusWithRetry("VideoTabUpToBanner")
                }
                true
            } else {
                false
            }
        } else {
            false
        }
    }
    val allContentRowsEmpty =
        recentItems.isEmpty() && historyItems.isEmpty() && groupedSeries.isEmpty()

    val heroState = if (isTopNavFocused) {
        railHeroPreview
    } else {
        focusedHeroPreview ?: railHeroPreview
    }
    val gachaRequester = remember { FocusRequester() }
    val watchedHistoryIds = remember(watchHistory) {
        watchHistory.mapNotNull { it.program.id.toIntOrNull() }.toSet()
    }
    val launchHistoryItem: (KonomiHistoryProgram, VideoCardFocus) -> Unit = { historyItem, focusTarget ->
        homeViewModel.lastVideoCardFocus = focusTarget
        if (historyItem.smbPath != null) {
            onSmbSelected(
                com.beeregg2001.komorebi.data.smb.SmbItem(
                    name = historyItem.smbPath.substringAfterLast('/'),
                    path = historyItem.smbPath,
                    isDirectory = false,
                    size = historyItem.smbSizeBytes,
                    lastModified = historyItem.smbLastModifiedMs,
                    thumbnailUrl = historyItem.smbThumbnailPath,
                ),
                (historyItem.playback_position * 1000.0).toLong().coerceAtLeast(0L),
            )
        } else {
            val matched = recentByProgramId[historyItem.program.id.toString()]
            val programToPlay =
                matched?.copy(playbackPosition = historyItem.playback_position)
                    ?: KonomiDataMapper.toDomainModel(historyItem)
            onProgramClick(programToPlay)
        }
    }
    val unwatchedBacklog = remember(recentItems, watchedHistoryIds) {
        com.beeregg2001.komorebi.common.summarizeUnwatchedBacklog(recentItems, watchedHistoryIds)
    }
    val recentSeriesMap = remember(recentItems) {
        recentItems.groupBy { com.beeregg2001.komorebi.util.TitleNormalizer.extractDisplayTitle(it.title) }
    }
    val hasGachaCandidate = remember(recentSeriesMap, randomGachaEnabled) {
        randomGachaEnabled &&
            com.beeregg2001.komorebi.common.pickRandomRecentSeasonSeriesProgram(recentSeriesMap) != null
    }

    Column(modifier = Modifier.fillMaxSize()) {
        VideoCompactHero(
            state = heroState,
            modifier = Modifier.padding(
                start = TvContentPaddingStart,
                end = TvContentPaddingEnd,
                top = 48.dp,
                bottom = 2.dp,
            ),
        )

        ProvideVerticalFocusScrollSpec(
            isAtTop = {
                listState.firstVisibleItemIndex == 0 &&
                    listState.firstVisibleItemScrollOffset == 0
            },
            topSafeInset = 8.dp,
            bottomSafeInset = 64.dp,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(top = 8.dp, bottom = 56.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
            // Item 0: Compact Quick Entry Pills (index 0 keeps VideoFocusPolicy.columnItemIndex intact)
            item {
                Row(
                    modifier = Modifier
                        .padding(
                            start = TvContentPaddingStart,
                            top = 4.dp,
                            end = TvContentPaddingEnd,
                        )
                        .fillMaxWidth()
                        .graphicsLayer { clip = false },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    RecordListBannerButton(
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(recordingsRequester)
                            .onGloballyPositioned { onContentReady() }
                            .then(downToFirstRowModifier)
                            .then(upToTopBarModifier)
                            .focusProperties {
                                left = tabFocusRequester
                                right = onAirRequester
                                up = upTarget
                            }
                            .bottomBoundaryDown(allContentRowsEmpty, onNextTab),
                        onClick = {
                            lastFocusedCard = null
                            homeViewModel.lastVideoCardFocus = null
                            lastFocusedBanner = VideoBannerFocus.RECORDINGS
                            homeViewModel.lastVideoBannerFocus = VideoBannerFocus.RECORDINGS
                            recordViewModel.clearSearch()
                            onShowAllRecordings()
                        },
                        onFocus = {
                            focusedProgramId = null
                            lastFocusedCard = null
                            homeViewModel.lastVideoCardFocus = null
                            lastFocusedBanner = VideoBannerFocus.RECORDINGS
                            homeViewModel.lastVideoBannerFocus = VideoBannerFocus.RECORDINGS
                            focusedHeroPreview = VideoHeroPreview(
                                title = context.getString(R.string.home_extra_7),
                                metaLine = unwatchedBacklog?.label(context).orEmpty(),
                            )
                        },
                    )

                    OnAirBannerButton(
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(onAirRequester)
                            .then(downToFirstRowModifier)
                            .then(upToTopBarModifier)
                            .focusProperties {
                                left = recordingsRequester
                                right = smbRequester
                                up = upTarget
                            }
                            .bottomBoundaryDown(allContentRowsEmpty, onNextTab),
                        onClick = {
                            lastFocusedCard = null
                            homeViewModel.lastVideoCardFocus = null
                            lastFocusedBanner = VideoBannerFocus.ON_AIR
                            homeViewModel.lastVideoBannerFocus = VideoBannerFocus.ON_AIR
                            onShowOnAir()
                        },
                        onFocus = {
                            focusedProgramId = null
                            lastFocusedCard = null
                            homeViewModel.lastVideoCardFocus = null
                            lastFocusedBanner = VideoBannerFocus.ON_AIR
                            homeViewModel.lastVideoBannerFocus = VideoBannerFocus.ON_AIR
                            focusedHeroPreview = VideoHeroPreview(
                                title = context.getString(R.string.home_extra_kanji_5),
                            )
                        },
                    )

                    SmbLibraryBannerButton(
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(smbRequester)
                            .then(downToFirstRowModifier)
                            .then(upToTopBarModifier)
                            .focusProperties {
                                left = onAirRequester
                                right = when {
                                    hasGachaCandidate -> gachaRequester
                                    else -> FocusRequester.Cancel
                                }
                                up = upTarget
                            }
                            .bottomBoundaryDown(allContentRowsEmpty, onNextTab),
                        onClick = {
                            lastFocusedCard = null
                            homeViewModel.lastVideoCardFocus = null
                            lastFocusedBanner = VideoBannerFocus.SMB
                            homeViewModel.lastVideoBannerFocus = VideoBannerFocus.SMB
                            onShowSmbLibrary()
                        },
                        onFocus = {
                            focusedProgramId = null
                            lastFocusedCard = null
                            homeViewModel.lastVideoCardFocus = null
                            lastFocusedBanner = VideoBannerFocus.SMB
                            homeViewModel.lastVideoBannerFocus = VideoBannerFocus.SMB
                            focusedHeroPreview = VideoHeroPreview(
                                title = context.getString(R.string.home_extra_8),
                            )
                        },
                    )

                    if (hasGachaCandidate) {
                        GachaBannerButton(
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(gachaRequester)
                                .then(downToFirstRowModifier)
                                .then(upToTopBarModifier)
                                .focusProperties {
                                    left = smbRequester
                                    right = FocusRequester.Cancel
                                    up = upTarget
                                }
                                .bottomBoundaryDown(allContentRowsEmpty, onNextTab),
                            onClick = {
                                val picked = com.beeregg2001.komorebi.common
                                    .pickRandomRecentSeasonSeriesProgram(recentSeriesMap)
                                if (picked != null) {
                                    onProgramClick(picked.second)
                                }
                            },
                            onFocus = {
                                focusedProgramId = null
                                lastFocusedCard = null
                                homeViewModel.lastVideoCardFocus = null
                                focusedHeroPreview = VideoHeroPreview(
                                    title = context.getString(R.string.home_extra_9),
                                    metaLine = context.getString(R.string.home_random_series),
                                )
                            },
                        )
                    }
                }
            }

            if (recentItems.isNotEmpty()) {
                item {
                    Column {
                        SectionHeader(
                            title = stringResource(R.string.home_extra_10),
                            icon = Icons.Default.PlayCircle,
                            modifier = Modifier.padding(
                                start = TvContentPaddingStart,
                                end = TvContentPaddingEnd,
                            ),
                        )
                        ProvidePlatformBringIntoViewSpec {
                            LazyRow(
                                state = recentRowState,
                                modifier = verticalRows.row("recent", recentFocus::requestEntryFocus)
                                    .then(recentFocus.groupModifier()),
                                contentPadding = PaddingValues(
                                    start = TvContentPaddingStart,
                                    end = TvContentPaddingEnd,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                            itemsIndexed(
                                recentItems,
                                key = { _, it -> "rec_${it.id}" },
                            ) { index, program ->
                                val focusTarget = remember(program.id) {
                                    VideoCardFocus(VideoFocusRow.RECENT, program.id.toString())
                                }
                                val focusRequester = remember(focusTarget) {
                                    cardFocusRequesters.getOrPut(focusTarget) { FocusRequester() }
                                }
                                val isCurrentlyRecording =
                                    program.isRecording || program.recordedVideo.status == "Recording"
                                val matchedHistory = historyByProgramId[program.id.toString()]
                                VideoRecentRecordCard(
                                    program = program,
                                    history = matchedHistory,
                                    konomiIp = konomiIp,
                                    konomiPort = konomiPort,
                                    focusRequester = focusRequester,
                                    timeFormat = timeFormat,
                                    getLogoUrl = getLogoUrl,
                                    shouldCropLogo = shouldCropLogo,
                                    onClick = {
                                        homeViewModel.lastVideoCardFocus = focusTarget
                                        onProgramClick(program)
                                    },
                                    onLongClick = {
                                        lastFocusedCard = focusTarget
                                        homeViewModel.lastVideoCardFocus = focusTarget
                                        actionMenuRecording = program
                                    },
                                    onFocus = {
                                        lastFocusedCard = focusTarget
                                        focusedProgramId = program.id
                                        if (isNetworkAvailable) {
                                            recordViewModel.fetchProgramDetail(program.id)
                                        }
                                        focusedHeroPreview = buildRecordedHeroPreview(
                                            context = context,
                                            program = program,
                                            history = matchedHistory,
                                            timeFormat = timeFormat,
                                            isNetworkAvailable = isNetworkAvailable,
                                            spoilerBlurEnabled = spoilerBlurEnabled,
                                        )
                                    },
                                    isCurrentlyRecording = isCurrentlyRecording,
                                    allowNetworkImages = isNetworkAvailable,
                                    modifier = Modifier
                                        .then(recentFocus.itemModifier(program.id.toString()))
                                        .then(upToBannerIfDetachedModifier)
                                        .focusProperties {
                                            if (index == 0) left = tabFocusRequester
                                            if (index == recentItems.lastIndex) right =
                                                FocusRequester.Cancel
                                        }
                                        .bottomBoundaryDown(
                                            isBottom = historyItems.isEmpty() && groupedSeries.isEmpty(),
                                            onNextTab = onNextTab,
                                        ),
                                    backendType = backendType,
                                )
                            }
                            }
                        }
                    }
                }
            }

            if (historyItems.isNotEmpty()) {
                item {
                    Column {
                        SectionHeader(
                            title = stringResource(R.string.home_extra_11),
                            icon = Icons.Default.PlayCircle,
                            modifier = Modifier.padding(
                                start = TvContentPaddingStart,
                                end = TvContentPaddingEnd,
                            ),
                        )
                        ProvidePlatformBringIntoViewSpec {
                            LazyRow(
                                state = historyRowState,
                                modifier = verticalRows.row("history", historyFocus::requestEntryFocus)
                                    .then(historyFocus.groupModifier()),
                                contentPadding = PaddingValues(
                                    start = TvContentPaddingStart,
                                    end = TvContentPaddingEnd,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                            itemsIndexed(
                                historyItems,
                                key = { _, it -> "hist_${it.program.id}" },
                            ) { index, historyItem ->
                                val historyProgramId = historyItem.program.id.toString()
                                val focusTarget = remember(historyProgramId) {
                                    VideoCardFocus(VideoFocusRow.HISTORY, historyProgramId)
                                }
                                val focusRequester = remember(focusTarget) {
                                    cardFocusRequesters.getOrPut(focusTarget) { FocusRequester() }
                                }
                                val matchedProgram =
                                    recentByProgramId[historyItem.program.id.toString()]
                                VideoWatchHistoryCard(
                                    historyItem = historyItem,
                                    matchedProgram = matchedProgram,
                                    konomiIp = konomiIp,
                                    konomiPort = konomiPort,
                                    focusRequester = focusRequester,
                                    timeFormat = timeFormat,
                                    getLogoUrl = getLogoUrl,
                                    shouldCropLogo = shouldCropLogo,
                                    onClick = { launchHistoryItem(historyItem, focusTarget) },
                                    onLongClick = {
                                        lastFocusedCard = focusTarget
                                        homeViewModel.lastVideoCardFocus = focusTarget
                                        actionMenuHistory = historyItem
                                    },
                                    onFocus = {
                                        lastFocusedCard = focusTarget
                                        val videoId = matchedProgram?.id
                                            ?: historyItem.program.id.toString().toIntOrNull()
                                            ?: 0
                                        if (videoId != 0) {
                                            focusedProgramId = videoId
                                            if (isNetworkAvailable) {
                                                recordViewModel.fetchProgramDetail(videoId)
                                            }
                                        }
                                        focusedHeroPreview = buildHistoryHeroPreview(
                                            context = context,
                                            historyItem = historyItem,
                                            matchedProgram = matchedProgram,
                                            timeFormat = timeFormat,
                                            spoilerBlurEnabled = spoilerBlurEnabled,
                                        )
                                    },
                                    modifier = Modifier
                                        .then(historyFocus.itemModifier(historyProgramId))
                                        .then(
                                            if (recentItems.isEmpty()) upToBannerIfDetachedModifier
                                            else Modifier
                                        )
                                        .focusProperties {
                                            if (index == 0) left = tabFocusRequester
                                            if (index == historyItems.lastIndex) right =
                                                FocusRequester.Cancel
                                        }
                                        .bottomBoundaryDown(
                                            isBottom = groupedSeries.isEmpty(),
                                            onNextTab = onNextTab,
                                        ),
                                    allowNetworkImages = isNetworkAvailable,
                                    backendType = backendType,
                                )
                            }
                            }
                        }
                    }
                }
            }

            if (groupedSeries.isNotEmpty()) {
                item {
                    Column {
                        SectionHeader(
                            title = stringResource(R.string.home_extra_12),
                            icon = Icons.Default.VideoLibrary,
                            modifier = Modifier.padding(
                                start = TvContentPaddingStart,
                                end = TvContentPaddingEnd,
                            ),
                        )
                        ProvidePlatformBringIntoViewSpec {
                            LazyRow(
                                state = genreRowState,
                                modifier = verticalRows.row("genre", genreFocus::requestEntryFocus)
                                    .then(genreFocus.groupModifier()).graphicsLayer { clip = false },
                                contentPadding = PaddingValues(
                                    start = TvContentPaddingStart,
                                    end = TvContentPaddingEnd,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                            itemsIndexed(
                                genreList,
                                key = { _, it -> it ?: "All" },
                            ) { index, genre ->
                                val isSelected = genre == selectedGenre
                                var isFocused by remember { mutableStateOf(false) }
                                val chipShape = RoundedCornerShape(20.dp)
                                Surface(
                                    onClick = { recordViewModel.updateSeriesGenre(genre) },
                                    modifier = Modifier
                                        .then(genreFocus.itemModifier(genre ?: "All"))
                                        .then(
                                            if (recentItems.isEmpty() && historyItems.isEmpty()) {
                                                upToBannerIfDetachedModifier
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .height(40.dp)
                                        .focusProperties {
                                            if (index == 0) left = tabFocusRequester
                                            if (index == genreList.lastIndex) right =
                                                FocusRequester.Cancel
                                        }
                                        .bottomBoundaryDown(
                                            isBottom = seriesPreviewItems.isEmpty(),
                                            onNextTab = onNextTab,
                                        )
                                        .onFocusChanged {
                                            isFocused = it.hasFocus
                                            if (isFocused) focusedProgramId = null
                                        },
                                    scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = if (isSelected) colors.accentSoft else colors.surface1,
                                        focusedContainerColor = colors.surface2,
                                        contentColor = if (isSelected) colors.accent else colors.textSecondary,
                                        focusedContentColor = colors.textPrimary,
                                    ),
                                    shape = ClickableSurfaceDefaults.shape(chipShape),
                                    border = ClickableSurfaceDefaults.border(
                                        border = Border(
                                            BorderStroke(
                                                1.dp,
                                                if (isSelected) colors.accent.copy(alpha = 0.5f) else colors.borderSubtle,
                                            ),
                                            shape = chipShape,
                                        ),
                                        focusedBorder = Border(
                                            BorderStroke(TvCardFocusBorderWidth, colors.accent),
                                            shape = chipShape,
                                        ),
                                    ),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .padding(horizontal = 20.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = genre ?: stringResource(R.string.home_all_genres),
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = FontWeight.Bold,
                                                lineHeight = 16.sp,
                                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                                lineHeightStyle = LineHeightStyle(
                                                    alignment = LineHeightStyle.Alignment.Center,
                                                    trim = LineHeightStyle.Trim.Both,
                                                ),
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        ProvidePlatformBringIntoViewSpec {
                            LazyRow(
                                state = seriesRowState,
                                modifier = verticalRows.row("series", seriesFocus::requestEntryFocus)
                                    .then(seriesFocus.groupModifier()),
                                contentPadding = PaddingValues(
                                    start = TvContentPaddingStart,
                                    end = TvContentPaddingEnd,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                            itemsIndexed(
                                seriesPreviewItems,
                                key = { _, it -> it.displayTitle },
                            ) { index, series ->
                                VideoSeriesCard(
                                    series = series,
                                    konomiIp = konomiIp,
                                    konomiPort = konomiPort,
                                    onClick = {
                                        recordViewModel.searchRecordings(series.searchKeyword)
                                        onShowAllRecordings()
                                    },
                                    onFocus = {
                                        focusedProgramId = null
                                        focusedHeroPreview = VideoHeroPreview(
                                            title = series.displayTitle,
                                            metaLine = context.getString(R.string.home_episode_count, series.programCount),
                                            description = series.description,
                                        )
                                    },
                                    modifier = Modifier
                                        .then(seriesFocus.itemModifier(series.displayTitle))
                                        .focusProperties {
                                            if (index == 0) left = tabFocusRequester
                                            if (index == seriesPreviewItems.lastIndex) right =
                                                FocusRequester.Cancel
                                        }
                                        .bottomBoundaryDown(isBottom = true, onNextTab = onNextTab),
                                    allowNetworkImages = isNetworkAvailable,
                                    backendType = backendType,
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

    var showClearAllHistoryDialog by remember { mutableStateOf(false) }

    actionMenuJellyfin?.let { target ->
        JellyfinItemActionDialog(
            item = target,
            onPlay = {
                actionMenuJellyfin = null
                val focusTarget = VideoCardFocus(VideoFocusRow.JELLYFIN, target.id)
                lastFocusedCard = focusTarget
                homeViewModel.lastVideoCardFocus = focusTarget
                if (target.isAudio) {
                    onPlayAudioQueue(listOf(target), 0, false, "VIDEO_TAB")
                } else {
                    onJellyfinSelected(target)
                }
            },
            onOpenSeries = { seriesTarget ->
                actionMenuJellyfin = null
                onOpenJellyfinEntry(JellyfinLibraryEntry.Series(seriesTarget))
            },
            onOpenLibrary = {
                actionMenuJellyfin = null
                val targetMode = if (target.isAudio || target.isMusicAlbum || target.isMusicArtist || target.isPlaylist) {
                    JellyfinLibraryMode.MUSIC
                } else {
                    JellyfinLibraryMode.VIDEO
                }
                onOpenJellyfinEntry(JellyfinLibraryEntry.Root(targetMode))
            },
            onDismiss = {
                actionMenuJellyfin = null
                cardFocusRequesters[VideoCardFocus(VideoFocusRow.JELLYFIN, target.id)]
                    ?.safeRequestFocus(TAG)
            },
        )
    }

    actionMenuRecording?.let { program ->
        val matchedHistory = historyByProgramId[program.id.toString()]
        val watchedPos = matchedHistory?.playback_position ?: program.playbackPosition
        val spoilerTitle = maskSpoilerTitle(
            context,
            program.title,
            enabled = spoilerBlurEnabled,
            isWatched = watchedPos > 5.0,
        )
        val broadcastDate = remember(program.startTime, timeFormat) {
            runCatching {
                ProgramTimeFormatter.formatDateTime(
                    OffsetDateTime.parse(program.startTime).toDeviceTime(),
                    timeFormat,
                    "M/d(E)",
                )
            }.getOrDefault("")
        }
        val subtitle = listOfNotNull(
            program.channel?.name?.takeIf { it.isNotBlank() },
            broadcastDate.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        val seriesTarget = if (!isTifBackend) {
            resolveSeriesJumpTarget(
                rawTitle = program.title,
                explicitSeriesId = program.seriesId,
                explicitSeriesName = program.seriesName,
                groupedSeries = groupedSeries,
            )
        } else null
        val inMylist = program.id in mylistProgramIds
        val actions = buildList {
            add(
                CardActionItem(
                    id = "play",
                    label = if (watchedPos > 5.0) stringResource(R.string.home_conditional_1) else stringResource(R.string.home_conditional_2),
                    icon = Icons.Default.PlayArrow,
                    role = CardActionRole.PRIMARY,
                    onClick = {
                        actionMenuRecording = null
                        onProgramClick(program)
                    },
                )
            )
            if (seriesTarget != null) {
                add(
                    CardActionItem(
                        id = "series",
                        label = if (seriesTarget is SeriesJumpTarget.BySeriesId) stringResource(R.string.home_conditional_3) else stringResource(R.string.home_conditional_4),
                        subtitle = seriesTarget.displayTitle,
                        icon = Icons.Default.VideoLibrary,
                        onClick = {
                            actionMenuRecording = null
                            openSeriesJump(seriesTarget)
                        },
                    )
                )
            }
            val channelId = program.channel?.id?.takeIf { it.isNotBlank() }
            if (channelId != null && !isTifBackend) {
                add(
                    CardActionItem(
                        id = "channel_recordings",
                        label = stringResource(R.string.home_extra_1),
                        subtitle = program.channel?.name,
                        icon = Icons.Default.LiveTv,
                        onClick = {
                            actionMenuRecording = null
                            recordViewModel.updateChannel(channelId)
                            onShowAllRecordings()
                        },
                    )
                )
            }
            if (backendType == "KONOMITV") {
                add(
                    CardActionItem(
                        id = "mylist",
                        label = if (inMylist) stringResource(R.string.home_conditional_5) else stringResource(R.string.home_conditional_6),
                        icon = if (inMylist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        onClick = {
                            actionMenuRecording = null
                            recordViewModel.toggleMylist(program)
                            showToast(context.getString(if (inMylist) R.string.home_mylist_removed else R.string.home_mylist_added))
                            cardFocusRequesters[VideoCardFocus(VideoFocusRow.RECENT, program.id.toString())]
                                ?.safeRequestFocus(TAG)
                        },
                    )
                )
                if (!program.isRecording && program.recordedVideo.status != "Recording") {
                    add(
                        CardActionItem(
                            id = "reanalyze",
                            label = stringResource(R.string.video_reanalyze_action),
                            subtitle = stringResource(R.string.video_reanalyze_subtitle),
                            icon = Icons.Default.Refresh,
                            onClick = {
                                actionMenuRecording = null
                                recordViewModel.fetchVideoAvailableChannels(program.id) { channelsResult ->
                                    val channels = channelsResult.getOrDefault(emptyList())
                                    if (channels.size > 1) {
                                        reanalyzeChannelPicker = program to channels
                                    } else {
                                        showToast(context.getString(R.string.video_reanalyze_started))
                                        recordViewModel.reanalyzeVideo(program.id, null) { result ->
                                            showToast(
                                                context.getString(
                                                    if (result.isSuccess) R.string.video_reanalyze_completed
                                                    else R.string.video_reanalyze_failed
                                                )
                                            )
                                        }
                                    }
                                }
                            },
                        )
                    )
                }
            }
            if (!isTifBackend) {
                add(
                    CardActionItem(
                        id = "series_list",
                        label = stringResource(R.string.home_extra_2),
                        icon = Icons.Default.List,
                        onClick = {
                            actionMenuRecording = null
                            onShowSeriesList()
                        },
                    )
                )
            }
        }
        CardActionDialog(
            title = spoilerTitle,
            subtitle = subtitle.takeIf { it.isNotBlank() },
            actions = actions,
            onDismiss = {
                actionMenuRecording = null
                cardFocusRequesters[VideoCardFocus(VideoFocusRow.RECENT, program.id.toString())]
                    ?.safeRequestFocus(TAG)
            },
        )
    }

    reanalyzeChannelPicker?.let { (program, channels) ->
        val pickerActions = buildList {
            add(
                CardActionItem(
                    id = "reanalyze_auto",
                    label = stringResource(R.string.video_reanalyze_channel_auto),
                    icon = Icons.Default.Refresh,
                    role = CardActionRole.PRIMARY,
                    onClick = {
                        reanalyzeChannelPicker = null
                        showToast(context.getString(R.string.video_reanalyze_started))
                        recordViewModel.reanalyzeVideo(program.id, null) { result ->
                            showToast(
                                context.getString(
                                    if (result.isSuccess) R.string.video_reanalyze_completed
                                    else R.string.video_reanalyze_failed
                                )
                            )
                        }
                    },
                )
            )
            channels.forEach { ch ->
                val subLabel = buildString {
                    if (ch.channelType.isNotBlank()) append(ch.channelType).append(" · ")
                    append("SID ").append(ch.serviceId)
                    if (ch.isSubchannel) append(" · ").append(context.getString(R.string.video_reanalyze_subchannel))
                }
                add(
                    CardActionItem(
                        id = "reanalyze_sid_${ch.serviceId}",
                        label = ch.channelName.ifBlank { "SID ${ch.serviceId}" },
                        subtitle = subLabel,
                        icon = Icons.Default.LiveTv,
                        onClick = {
                            reanalyzeChannelPicker = null
                            showToast(context.getString(R.string.video_reanalyze_started))
                            recordViewModel.reanalyzeVideo(program.id, ch.serviceId) { result ->
                                showToast(
                                    context.getString(
                                        if (result.isSuccess) R.string.video_reanalyze_completed
                                        else R.string.video_reanalyze_failed
                                    )
                                )
                            }
                        },
                    )
                )
            }
        }
        CardActionDialog(
            title = stringResource(R.string.video_reanalyze_select_channel_title),
            subtitle = program.title,
            actions = pickerActions,
            onDismiss = {
                reanalyzeChannelPicker = null
                cardFocusRequesters[VideoCardFocus(VideoFocusRow.RECENT, program.id.toString())]
                    ?.safeRequestFocus(TAG)
            },
        )
    }

    actionMenuHistory?.let { target ->
        val matchedHistoryProgram = recentByProgramId[target.program.id.toString()]
        val historySeriesTarget = if (target.smbPath == null && !isTifBackend) {
            resolveSeriesJumpTarget(
                rawTitle = matchedHistoryProgram?.title ?: target.program.title,
                explicitSeriesId = matchedHistoryProgram?.seriesId,
                explicitSeriesName = matchedHistoryProgram?.seriesName,
                groupedSeries = groupedSeries,
            )
        } else {
            null
        }
        WatchHistoryActionDialog(
            history = target,
            onPlay = {
                actionMenuHistory = null
                val targetId = target.program.id.toString()
                launchHistoryItem(target, VideoCardFocus(VideoFocusRow.HISTORY, targetId))
            },
            onDelete = {
                val targetId = target.program.id.toString()
                val idx = historyProgramIds.indexOf(targetId)
                val remaining = historyProgramIds.filterNot { it == targetId }
                val neighborId = if (remaining.isNotEmpty() && idx >= 0) {
                    remaining[idx.coerceAtMost(remaining.lastIndex)]
                } else {
                    null
                }
                lastFocusedCard = neighborId?.let { VideoCardFocus(VideoFocusRow.HISTORY, it) }
                homeViewModel.lastVideoCardFocus = lastFocusedCard
                homeViewModel.deleteWatchHistoryItem(target)
                actionMenuHistory = null
                showToast(context.getString(R.string.appstrings_toast_watch_history_deleted))
                pendingHistoryRestoreTick++
            },
            onClearAll = {
                actionMenuHistory = null
                showClearAllHistoryDialog = true
            },
            onOpenSeries = when {
                historySeriesTarget != null -> {
                    {
                        actionMenuHistory = null
                        openSeriesJump(historySeriesTarget)
                    }
                }
                target.smbPath != null -> {
                    {
                        actionMenuHistory = null
                        onShowSmbLibrary()
                    }
                }
                else -> null
            },
            seriesLabel = when {
                historySeriesTarget is SeriesJumpTarget.BySeriesId -> context.getString(R.string.home_series_view)
                historySeriesTarget != null -> context.getString(R.string.home_recordings_search)
                target.smbPath != null -> context.getString(R.string.home_smb_library)
                else -> context.getString(R.string.home_series_view)
            },
            onDismiss = {
                actionMenuHistory = null
                pendingHistoryRestoreTick++
            },
        )
    }

    if (showClearAllHistoryDialog) {
        ClearAllWatchHistoryDialog(
            isHonomiLoggedIn = homeViewModel.isHonomiLoggedIn(),
            onClearLocalOnly = {
                showClearAllHistoryDialog = false
                homeViewModel.clearAllWatchHistory(includeCloud = false) {
                    showToast(context.getString(R.string.home_history_local_deleted))
                }
            },
            onClearLocalAndCloud = {
                showClearAllHistoryDialog = false
                homeViewModel.clearAllWatchHistory(includeCloud = true) { result ->
                    showToast(
                        context.getString(if (result.isSuccess) R.string.home_history_all_deleted else R.string.home_history_cloud_failed)
                    )
                }
            },
            onDismiss = { showClearAllHistoryDialog = false },
        )
    }
}
