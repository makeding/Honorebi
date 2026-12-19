@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.home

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
import androidx.compose.material.icons.filled.PlayCircle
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
import com.beeregg2001.komorebi.common.AppStrings
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.isReady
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

private const val TAG = "VideoTabContent"

internal enum class VideoBannerFocus { RECORDINGS, ON_AIR, SMB, JELLYFIN }
private enum class PlayerReturnRestoreResult { WAITING, RESTORED, FAILED }

@RequiresApi(Build.VERSION_CODES.O)
private fun buildRecordedHeroPreview(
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
        isCompleted -> "視聴済み"
        progress != null -> "続きから ${formatDurationBadge(playbackPos)}"
        else -> null
    }

    return VideoHeroPreview(
        title = maskSpoilerTitle(
            program.title,
            enabled = spoilerBlurEnabled,
            isWatched = playbackPos > 5.0,
        ),
        metaLine = metaLine,
        description = program.description.ifBlank {
            if (isNetworkAvailable) "" else "キャッシュ済みの番組情報"
        },
        progress = progress,
        resumeLabel = resumeLabel,
        isRecording = isCurrentlyRecording,
    )
}

@RequiresApi(Build.VERSION_CODES.O)
private fun buildHistoryHeroPreview(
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
        title = maskSpoilerTitle(
            historyItem.program.title,
            enabled = spoilerBlurEnabled,
            isWatched = historyItem.playback_position > 5.0,
        ),
        metaLine = metaLine,
        description = matchedProgram?.description?.takeIf { it.isNotBlank() }
            ?: historyItem.program.description,
        progress = progress ?: 0.01f,
        resumeLabel = if (isCompleted) "視聴済み" else "続きから $watchedText",
    )
}

internal fun buildJellyfinHeroPreview(item: JellyfinVodItem): VideoHeroPreview {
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
            "第${item.indexNumber}話"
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
        item.played -> "視聴済み"
        item.playbackPositionMs > 5_000L ->
            "続きから ${formatDurationBadge(item.playbackPositionMs / 1000.0)}"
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
    openedSeriesTitle: String?,
    onOpenedSeriesTitleChange: (String?) -> Unit,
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
    onSmbSelected: (com.beeregg2001.komorebi.ui.video.smb.SmbItem, Long) -> Unit = { _, _ -> },
    onShowOnAir: () -> Unit = {},
    topBarFocusRequester: FocusRequester? = null,
    onScrolledChanged: (Boolean) -> Unit = {},
    onNextTab: (() -> Unit)? = null,
) {
    val colors = KomorebiTheme.colors
    val coroutineScope = rememberCoroutineScope()

    val recentRecordings by recordViewModel.recentRecordings.collectAsState()
    val recentRecordingsLoading by recordViewModel.isRecentRecordingsLoading.collectAsState()
    val watchHistoryReady by homeViewModel.isWatchHistoryReady.collectAsState()
    val groupedSeries by recordViewModel.groupedSeries.collectAsState()
    val availableGenres by recordViewModel.availableGenres.collectAsState()
    val selectedGenre by recordViewModel.selectedSeriesGenre.collectAsState()

    val programDetail by recordViewModel.programDetail.collectAsState()
    val backendType by settingViewModel.backendType.collectAsState()
    val jellyfinSettings by settingViewModel.jellyfinSettings.collectAsState()
    val showJellyfinBanner = jellyfinSettings.isReady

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
    val isJellyfinReady by homeViewModel.isJellyfinReady.collectAsState()
    val jellyfinResumeItems by homeViewModel.jellyfinResumeItems.collectAsState()
    val jellyfinLatestItems by homeViewModel.jellyfinLatestItems.collectAsState()
    val jellyfinItems = remember(isJellyfinReady, jellyfinResumeItems, jellyfinLatestItems) {
        if (!isJellyfinReady) emptyList()
        else (jellyfinResumeItems + jellyfinLatestItems).distinctBy { it.id }.take(20)
    }
    val jellyfinItemIds = remember(jellyfinItems) { jellyfinItems.map { it.id } }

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
    val jellyfinRequester = remember { FocusRequester() }
    val cardFocusRequesters = remember { mutableStateMapOf<VideoCardFocus, FocusRequester>() }

    LaunchedEffect(recordViewModel) {
        // Recent recordings are not part of App startup readiness.  Load them on
        // first entry to the surface that actually renders them.
        recordViewModel.fetchRecentRecordings(forceRefresh = false)
    }

    val showToast = LocalShowToast.current
    val spoilerBlurEnabled = LocalSpoilerBlurEnabled.current
    var actionMenuHistory by remember { mutableStateOf<KonomiHistoryProgram?>(null) }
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
    val recentFocus = rememberVideoRowFocus(recentProgramIds, recentRowState)
    val historyFocus = rememberVideoRowFocus(historyProgramIds, historyRowState)
    val jellyfinFocus = rememberVideoRowFocus(jellyfinItemIds, jellyfinRowState)
    val genreFocus = rememberVideoRowFocus(genreList.map { it ?: "All" }, genreRowState)
    val seriesFocus = rememberVideoRowFocus(seriesPreviewItems.map { it.displayTitle }, seriesRowState)

    val railHeroPreview = remember {
        VideoHeroPreview(title = "ビデオ")
    }

    var focusedHeroPreview by remember { mutableStateOf<VideoHeroPreview?>(null) }

    // N〇K除外モードの ON/OFF 切替では一覧が作り直されるため、注視していた N〇K 録画が
    // 消えてもバナー概要に残らないよう、ヒーローを初期状態へ戻して再レンダリングする。
    val isNhkExcluded = settingViewModel.nhkExclusionState.collectAsState().value.isActive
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
                VideoBannerFocus.JELLYFIN -> if (showJellyfinBanner) jellyfinRequester else smbRequester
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
                jellyfinFocus.requestEntryFocus() ||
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
                    VideoBannerFocus.JELLYFIN -> if (showJellyfinBanner) jellyfinRequester else smbRequester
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
        recentItems.isEmpty() && historyItems.isEmpty() && jellyfinItems.isEmpty() && groupedSeries.isEmpty()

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
                com.beeregg2001.komorebi.ui.video.smb.SmbItem(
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
    val hasGachaCandidate = remember(recentSeriesMap) {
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
                                title = "録画リスト",
                                metaLine = unwatchedBacklog?.label.orEmpty(),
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
                                title = "放送中",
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
                                    showJellyfinBanner -> jellyfinRequester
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
                                title = "ファイル",
                            )
                        },
                    )

                    if (showJellyfinBanner) {
                        JellyfinLibraryBannerButton(
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(jellyfinRequester)
                                .then(downToFirstRowModifier)
                                .then(upToTopBarModifier)
                                .focusProperties {
                                    left = smbRequester
                                    right = if (hasGachaCandidate) gachaRequester else FocusRequester.Cancel
                                    up = upTarget
                                }
                                .bottomBoundaryDown(allContentRowsEmpty, onNextTab),
                            onClick = {
                                lastFocusedCard = null
                                homeViewModel.lastVideoCardFocus = null
                                lastFocusedBanner = VideoBannerFocus.JELLYFIN
                                homeViewModel.lastVideoBannerFocus = VideoBannerFocus.JELLYFIN
                                onOpenJellyfinEntry(JellyfinLibraryEntry.Root(JellyfinLibraryMode.VIDEO))
                            },
                            onFocus = {
                                focusedProgramId = null
                                lastFocusedCard = null
                                homeViewModel.lastVideoCardFocus = null
                                lastFocusedBanner = VideoBannerFocus.JELLYFIN
                                homeViewModel.lastVideoBannerFocus = VideoBannerFocus.JELLYFIN
                                focusedHeroPreview = VideoHeroPreview(
                                    title = "Jellyfin",
                                    metaLine = "映画・ドラマ・アニメ・音楽ライブラリ",
                                )
                            },
                        )
                    }

                    if (hasGachaCandidate) {
                        val colors = KomorebiTheme.colors
                        Surface(
                            onClick = {
                                val picked = com.beeregg2001.komorebi.common
                                    .pickRandomRecentSeasonSeriesProgram(recentSeriesMap)
                                if (picked != null) {
                                    onProgramClick(picked.second)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .focusRequester(gachaRequester)
                                .onFocusChanged {
                                    if (it.isFocused) {
                                        focusedProgramId = null
                                        lastFocusedCard = null
                                        homeViewModel.lastVideoCardFocus = null
                                        focusedHeroPreview = VideoHeroPreview(
                                            title = "今夜何見る？ガチャ",
                                            metaLine = "今期・前期シリーズからランダム抽選",
                                        )
                                    }
                                }
                                .then(downToFirstRowModifier)
                                .then(upToTopBarModifier)
                                .focusProperties {
                                    left = if (showJellyfinBanner) jellyfinRequester else smbRequester
                                    right = FocusRequester.Cancel
                                    up = upTarget
                                }
                                .bottomBoundaryDown(allContentRowsEmpty, onNextTab),
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = colors.surface.copy(alpha = 0.72f),
                                contentColor = colors.textPrimary,
                                focusedContainerColor = colors.textPrimary,
                                focusedContentColor = if (colors.isDark) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White,
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(BorderStroke(1.dp, colors.borderSubtle)),
                                focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent)),
                            ),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "今夜何見る？",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            if (recentItems.isNotEmpty()) {
                item {
                    Column {
                        SectionHeader(
                            title = "最近の録画",
                            icon = Icons.Default.PlayCircle,
                            modifier = Modifier.padding(
                                start = TvContentPaddingStart,
                                end = TvContentPaddingEnd,
                            ),
                        )
                        ProvidePlatformBringIntoViewSpec {
                            LazyRow(
                                state = recentRowState,
                                modifier = recentFocus.groupModifier(),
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
                                    onFocus = {
                                        lastFocusedCard = focusTarget
                                        focusedProgramId = program.id
                                        if (isNetworkAvailable) {
                                            recordViewModel.fetchProgramDetail(program.id)
                                        }
                                        focusedHeroPreview = buildRecordedHeroPreview(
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
                                            isBottom = historyItems.isEmpty() && jellyfinItems.isEmpty() && groupedSeries.isEmpty(),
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
                            title = "続きから見る",
                            icon = Icons.Default.PlayCircle,
                            modifier = Modifier.padding(
                                start = TvContentPaddingStart,
                                end = TvContentPaddingEnd,
                            ),
                        )
                        ProvidePlatformBringIntoViewSpec {
                            LazyRow(
                                state = historyRowState,
                                modifier = historyFocus.groupModifier(),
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
                                            isBottom = jellyfinItems.isEmpty() && groupedSeries.isEmpty(),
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

            if (jellyfinItems.isNotEmpty()) {
                item {
                    Column {
                        SectionHeader(
                            title = "Jellyfin",
                            icon = ImageVector.vectorResource(com.beeregg2001.komorebi.R.drawable.ic_jellyfin_logo),
                            modifier = Modifier.padding(
                                start = TvContentPaddingStart,
                                end = TvContentPaddingEnd,
                            ),
                        )
                        ProvidePlatformBringIntoViewSpec {
                            LazyRow(
                                state = jellyfinRowState,
                                modifier = jellyfinFocus.groupModifier(),
                                contentPadding = PaddingValues(
                                    start = TvContentPaddingStart,
                                    end = TvContentPaddingEnd,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                itemsIndexed(
                                    jellyfinItems,
                                    key = { _, it -> "jf_${it.id}" },
                                ) { index, item ->
                                    val focusTarget = remember(item.id) {
                                        VideoCardFocus(VideoFocusRow.JELLYFIN, item.id)
                                    }
                                    val focusRequester = remember(focusTarget) {
                                        cardFocusRequesters.getOrPut(focusTarget) { FocusRequester() }
                                    }
                                    val itemModifier = Modifier
                                        .then(jellyfinFocus.itemModifier(item.id))
                                        .then(
                                            if (recentItems.isEmpty() && historyItems.isEmpty()) {
                                                upToBannerIfDetachedModifier
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .focusProperties {
                                            if (index == 0) left = tabFocusRequester
                                            if (index == jellyfinItems.lastIndex) right = FocusRequester.Cancel
                                        }
                                        .bottomBoundaryDown(
                                            isBottom = groupedSeries.isEmpty(),
                                            onNextTab = onNextTab,
                                        )
                                    val onItemFocus = {
                                        lastFocusedCard = focusTarget
                                        focusedProgramId = null
                                        focusedHeroPreview = buildJellyfinHeroPreview(item)
                                    }
                                    if (item.isAudio) {
                                        JellyfinContinueAudioCard(
                                            item = item,
                                            imageUrl = homeViewModel.getJellyfinImageUrl(
                                                itemId = item.effectiveArtworkItemId,
                                                maxWidth = 480,
                                                maxHeight = 480,
                                            ),
                                            focusRequester = focusRequester,
                                            allowNetworkImages = isNetworkAvailable,
                                            onClick = {
                                                homeViewModel.lastVideoCardFocus = focusTarget
                                                onPlayAudioQueue(listOf(item), 0, false, "VIDEO_TAB")
                                            },
                                            onFocus = onItemFocus,
                                            modifier = itemModifier,
                                        )
                                    } else {
                                        val isSquareMusic = item.isMusicAlbum || item.isMusicArtist || item.isPlaylist
                                        JellyfinVodRowCard(
                                            item = item,
                                            imageUrl = homeViewModel.getJellyfinImageUrl(
                                                itemId = item.effectiveArtworkItemId,
                                                maxWidth = 480,
                                                maxHeight = if (isSquareMusic) 480 else 270,
                                            ),
                                            focusRequester = focusRequester,
                                            allowNetworkImages = isNetworkAvailable,
                                            onClick = {
                                                homeViewModel.lastVideoCardFocus = focusTarget
                                                when {
                                                    item.isSeries || item.isMusicAlbum || item.isMusicArtist || item.isPlaylist -> {
                                                        JellyfinLibraryEntry.forItem(item)?.let(onOpenJellyfinEntry)
                                                    }
                                                    else -> onJellyfinSelected(item)
                                                }
                                            },
                                            onFocus = onItemFocus,
                                            modifier = itemModifier,
                                        )
                                    }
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
                            title = "ジャンル別シリーズ",
                            icon = Icons.Default.VideoLibrary,
                            modifier = Modifier.padding(
                                start = TvContentPaddingStart,
                                end = TvContentPaddingEnd,
                            ),
                        )
                        ProvidePlatformBringIntoViewSpec {
                            LazyRow(
                                state = genreRowState,
                                modifier = genreFocus.groupModifier().graphicsLayer { clip = false },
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
                                            if (recentItems.isEmpty() && historyItems.isEmpty() && jellyfinItems.isEmpty()) {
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
                                            text = genre ?: "すべて",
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
                                modifier = seriesFocus.groupModifier(),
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
                                            metaLine = "${series.programCount} エピソード",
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

    actionMenuHistory?.let { target ->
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
                showToast(AppStrings.TOAST_WATCH_HISTORY_DELETED)
                pendingHistoryRestoreTick++
            },
            onClearAll = {
                actionMenuHistory = null
                showClearAllHistoryDialog = true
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
                    showToast("ローカルの視聴履歴を削除しました")
                }
            },
            onClearLocalAndCloud = {
                showClearAllHistoryDialog = false
                homeViewModel.clearAllWatchHistory(includeCloud = true) { result ->
                    showToast(
                        if (result.isSuccess) "ローカルおよびクラウドの視聴履歴を削除しました"
                        else "ローカル履歴は削除しましたが、クラウド履歴の削除に失敗しました"
                    )
                }
            },
            onDismiss = { showClearAllHistoryDialog = false },
        )
    }
}
