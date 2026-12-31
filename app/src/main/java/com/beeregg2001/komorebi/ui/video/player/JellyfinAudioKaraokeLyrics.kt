@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.beeregg2001.komorebi.ui.video.player

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinRubySpan
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.player.formatPlayerDurationMillis
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.tvCardMarquee
import com.beeregg2001.komorebi.ui.theme.tnum
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.ceil

internal const val LYRICS_AUTO_SCROLL_PAUSE_MS = 4_000L
internal const val INTERLUDE_GAP_THRESHOLD_MS = 25_000L
internal const val LYRICS_DISPLAY_LEAD_MS = 500L
internal const val LYRICS_MAX_INFERRED_DURATION_MS = 4_000L
internal const val INTERLUDE_DOT_TARGET_DURATION_MS = 3_000L
internal const val INTERLUDE_PRE_LINE_DURATION_MULTIPLIER = 1.3
internal const val KARAOKE_SEEK_FALLBACK_STEP_MS = 5_000L
internal const val LYRIC_OFFSET_STEP_MS = 250L
internal const val PLAIN_LYRIC_OFFSET_STEP_MS = 5_000L
internal const val LYRIC_OFFSET_LIMIT_MS = 10_000L
internal const val PLAIN_LYRICS_EDGE_PADDING_MS = 10_000L
private const val INTERLUDE_DOT_GLYPH = "●"
private val LyricsLineTimeSlotWidth = 96.dp
private val LyricsMinimumRowHeight = 84.dp

enum class LyricsPresentationMode {
    SYNCED,
    PLAIN,
    EMPTY,
}

private enum class KaraokeDrawer {
    NONE,
    QUICK_ACTIONS,
    LYRIC_OFFSET,
}

data class KaraokeTimedLine(
    val sourceIndex: Int,
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val ruby: List<JellyfinRubySpan> = emptyList(),
)

data class KaraokeInterlude(
    val previousLineIndex: Int,
    val nextLineIndex: Int,
    val startMs: Long,
    val endMs: Long,
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(1L)

    fun progressAt(positionMs: Long): Float =
        ((positionMs - startMs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

    fun contains(positionMs: Long): Boolean = positionMs in startMs until endMs
}

data class KaraokeDisplayState(
    val lineIndex: Int? = null,
    val interlude: KaraokeInterlude? = null,
)

sealed interface KaraokeTimelineEntry {
    val key: String

    data class Line(val lineIndex: Int, val line: KaraokeTimedLine) : KaraokeTimelineEntry {
        override val key: String = "line:$lineIndex:${line.startMs}:${line.endMs}"
    }

    data class Interlude(val interlude: KaraokeInterlude) : KaraokeTimelineEntry {
        override val key: String = "interlude:${interlude.previousLineIndex}:${interlude.nextLineIndex}"
    }
}

class KaraokeTimeline(val lines: List<KaraokeTimedLine>) {

    val interludes: List<KaraokeInterlude> = (0 until lines.lastIndex).mapNotNull { index ->
        interludeAfter(index)
    }

    val entries: List<KaraokeTimelineEntry> = buildList {
        val interludesByPrev = interludes.associateBy(KaraokeInterlude::previousLineIndex)
        lines.forEachIndexed { index, line ->
            add(KaraokeTimelineEntry.Line(index, line))
            interludesByPrev[index]?.let { add(KaraokeTimelineEntry.Interlude(it)) }
        }
    }

    fun lineIndexAt(positionMs: Long): Int {
        val safePos = positionMs.coerceAtLeast(0L)
        val nextIndex = firstLineStartingAfter(safePos)
        val candidate = nextIndex - 1
        if (candidate >= 0 && safePos < lines[candidate].endMs) return candidate
        return if (nextIndex < lines.size) nextIndex else lines.lastIndex
    }

    /**
     * Switches to the upcoming line up to 500ms ahead and exposes gaps >25s as interludes
     * without generating any intro pill before the first lyric line.
     */
    fun displayStateAt(positionMs: Long): KaraokeDisplayState {
        val safePos = positionMs.coerceAtLeast(0L)
        val nextIndex = firstLineStartingAfter(safePos)
        val activeIndex = (nextIndex - 1).takeIf { index ->
            index >= 0 && safePos < lines[index].endMs
        } ?: -1

        if (activeIndex >= 0) {
            val nextLine = lines.getOrNull(activeIndex + 1)
            if (nextLine != null && nextLine.startMs - safePos <= LYRICS_DISPLAY_LEAD_MS) {
                return KaraokeDisplayState(lineIndex = activeIndex + 1)
            }
            return KaraokeDisplayState(lineIndex = activeIndex)
        }

        if (nextIndex >= lines.size) {
            return KaraokeDisplayState(lineIndex = lines.lastIndex)
        }

        interludeAfter(nextIndex - 1)?.takeIf { it.contains(safePos) }?.let {
            return KaraokeDisplayState(interlude = it)
        }

        val visualIndex = if (safePos < lines[nextIndex].startMs - LYRICS_DISPLAY_LEAD_MS) {
            (nextIndex - 1).takeIf { it >= 0 } ?: nextIndex
        } else {
            nextIndex
        }
        return KaraokeDisplayState(lineIndex = visualIndex)
    }

    fun previousLineStart(positionMs: Long): Long? {
        val state = displayStateAt(positionMs)
        val targetIndex = state.interlude?.previousLineIndex
            ?: state.lineIndex?.minus(1)
            ?: (lineIndexAt(positionMs) - 1)
        return lines.getOrNull(targetIndex)?.startMs
    }

    fun nextLineStart(positionMs: Long): Long? {
        val state = displayStateAt(positionMs)
        val targetIndex = state.interlude?.nextLineIndex
            ?: state.lineIndex?.plus(1)
            ?: (lineIndexAt(positionMs) + 1)
        return lines.getOrNull(targetIndex)?.startMs
    }

    private fun firstLineStartingAfter(positionMs: Long): Int {
        var low = 0
        var high = lines.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (lines[middle].startMs <= positionMs) low = middle + 1 else high = middle
        }
        return low
    }

    private fun interludeAfter(previousLineIndex: Int): KaraokeInterlude? {
        val previousLine = lines.getOrNull(previousLineIndex) ?: return null
        val nextLineIndex = previousLineIndex + 1
        val nextLine = lines.getOrNull(nextLineIndex) ?: return null
        if (nextLine.startMs - previousLine.startMs <= INTERLUDE_GAP_THRESHOLD_MS) return null
        val endMs = nextLine.startMs - LYRICS_DISPLAY_LEAD_MS
        if (endMs <= previousLine.endMs) return null
        return KaraokeInterlude(
            previousLineIndex = previousLineIndex,
            nextLineIndex = nextLineIndex,
            startMs = previousLine.endMs,
            endMs = endMs,
        )
    }
}

data class KaraokeLyricSweepState(
    val activeIndex: Int,
    val sweepProgress: Float,
    val showIntroCountdown: Boolean,
    val showInterludeCountdown: Boolean,
    val countdownFraction: Float,
)

fun resolveLyricsPresentationMode(lyrics: List<JellyfinLyricLine>): LyricsPresentationMode {
    if (lyrics.isEmpty()) return LyricsPresentationMode.EMPTY
    if (lyrics.any { it.startTicks != null }) return LyricsPresentationMode.SYNCED
    return if (lyrics.any { it.text.isNotBlank() }) LyricsPresentationMode.PLAIN else LyricsPresentationMode.EMPTY
}

fun findActiveLyricLineIndex(
    lyrics: List<JellyfinLyricLine>,
    positionMs: Long,
): Int {
    if (lyrics.isEmpty()) return -1
    var active = -1
    for (i in lyrics.indices) {
        val startMs = lyrics[i].startMs ?: continue
        if (startMs <= positionMs) {
            active = i
        } else {
            break
        }
    }
    return active
}

fun buildKaraokeTimeline(
    lyrics: List<JellyfinLyricLine>,
    trackDurationMs: Long = 0L,
): KaraokeTimeline? {
    if (lyrics.isEmpty()) return null
    val rawIndexed = lyrics.mapIndexedNotNull { index, line ->
        val startMs = line.startMs ?: return@mapIndexedNotNull null
        Triple(index, line, startMs)
    }
    if (rawIndexed.isEmpty()) return null

    val nonBlankIndices = rawIndexed.indices.filter { rawIndexed[it].second.text.isNotBlank() }
    if (nonBlankIndices.isEmpty()) return null

    val built = ArrayList<KaraokeTimedLine>(nonBlankIndices.size)
    var previousEnd = 0L
    for (pos in nonBlankIndices.indices) {
        val rawIdx = nonBlankIndices[pos]
        val (sourceIndex, line, startMs) = rawIndexed[rawIdx]
        if (startMs < previousEnd) continue

        val nextNonBlankStart = nonBlankIndices.getOrNull(pos + 1)?.let { rawIndexed[it].third }
        val immediateNextRaw = rawIndexed.getOrNull(rawIdx + 1)
        val blankSpacerEnd = immediateNextRaw
            ?.takeIf { it.second.text.isBlank() && it.third > startMs }
            ?.third
            ?.let { spacerStart -> nextNonBlankStart?.coerceAtMost(spacerStart) ?: spacerStart }

        val defaultUpperBound = listOfNotNull(
            nextNonBlankStart?.takeIf { it > startMs },
            trackDurationMs.takeIf { it > startMs },
        ).minOrNull()

        val longGap = nextNonBlankStart != null && nextNonBlankStart - startMs > INTERLUDE_GAP_THRESHOLD_MS
        val isFirstLineLongGap = pos == 0 && longGap && blankSpacerEnd == null
        val nearbyDurations = if (longGap && blankSpacerEnd == null && !isFirstLineLongGap) {
            val first = (pos - 2).coerceAtLeast(0)
            val last = (pos + 2).coerceAtMost(nonBlankIndices.lastIndex - 1)
            (first..last).mapNotNull { neighbor ->
                if (neighbor == pos) return@mapNotNull null
                val index = nonBlankIndices[neighbor]
                val neighborStart = rawIndexed[index].third
                val nextStart = rawIndexed[nonBlankIndices[neighbor + 1]].third
                val blankStart = rawIndexed.getOrNull(index + 1)
                    ?.takeIf { it.second.text.isBlank() && it.third > neighborStart }
                    ?.third
                val duration = (blankStart ?: nextStart) - neighborStart
                duration.takeIf { it in 1..INTERLUDE_GAP_THRESHOLD_MS }
            }
        } else emptyList()
        val inferredEnd = blankSpacerEnd ?: when {
            isFirstLineLongGap -> startMs + 1L
            nearbyDurations.isNotEmpty() -> {
                val weightedMs = (nearbyDurations.average() * INTERLUDE_PRE_LINE_DURATION_MULTIPLIER)
                    .toLong()
                    .coerceAtMost(INTERLUDE_GAP_THRESHOLD_MS)
                minOf(requireNotNull(nextNonBlankStart), startMs + weightedMs)
            }
            defaultUpperBound != null -> minOf(defaultUpperBound, startMs + LYRICS_MAX_INFERRED_DURATION_MS)
            else -> startMs + LYRICS_MAX_INFERRED_DURATION_MS
        }
        val safeEnd = inferredEnd.coerceAtLeast(startMs + 1L)
        built += KaraokeTimedLine(
            sourceIndex = sourceIndex,
            text = line.text,
            startMs = startMs,
            endMs = safeEnd,
            ruby = line.ruby,
        )
        previousEnd = safeEnd
    }

    return built.takeIf { it.isNotEmpty() }?.let(::KaraokeTimeline)
}

fun adjustLyricPositionMs(
    playerPositionMs: Long,
    offsetDelayMs: Long,
    durationMs: Long? = null,
): Long {
    val maxBound = durationMs?.takeIf { it >= 0L } ?: Long.MAX_VALUE
    val shifted = when {
        offsetDelayMs > 0L && playerPositionMs < Long.MIN_VALUE + offsetDelayMs -> Long.MIN_VALUE
        offsetDelayMs < 0L && playerPositionMs > Long.MAX_VALUE + offsetDelayMs -> Long.MAX_VALUE
        else -> playerPositionMs - offsetDelayMs
    }
    return shifted.coerceIn(0L, maxBound)
}

fun adjustLyricOffsetDelayMs(currentOffsetMs: Long, deltaMs: Long): Long =
    (currentOffsetMs + deltaMs).coerceIn(-LYRIC_OFFSET_LIMIT_MS, LYRIC_OFFSET_LIMIT_MS)

internal fun interludeDotCount(durationMs: Long, maxDots: Int): Int {
    val target = ceil(durationMs.coerceAtLeast(1L).toDouble() / INTERLUDE_DOT_TARGET_DURATION_MS).toInt()
    return target.coerceIn(1, maxDots.coerceAtLeast(1))
}

internal fun interludeCompletedDotCount(progress: Float, dotCount: Int): Int {
    val count = dotCount.coerceAtLeast(0)
    return (progress.coerceIn(0f, 1f) * count).toInt().coerceIn(0, count)
}

fun computeKaraokeLyricSweepState(
    lyrics: List<JellyfinLyricLine>,
    positionMs: Long,
    trackDurationMs: Long,
): KaraokeLyricSweepState {
    val timeline = buildKaraokeTimeline(lyrics, trackDurationMs)
        ?: return KaraokeLyricSweepState(
            activeIndex = -1,
            sweepProgress = 0f,
            showIntroCountdown = false,
            showInterludeCountdown = false,
            countdownFraction = 0f,
        )
    val safePos = positionMs.coerceAtLeast(0L)
    val state = timeline.displayStateAt(safePos)
    val interlude = state.interlude
    val resolvedLineIndex = state.lineIndex?.let { timeline.lines.getOrNull(it)?.sourceIndex }
        ?: interlude?.let { timeline.lines.getOrNull(it.previousLineIndex)?.sourceIndex }
        ?: -1

    return KaraokeLyricSweepState(
        activeIndex = resolvedLineIndex,
        sweepProgress = if (resolvedLineIndex >= 0 && interlude == null) 1f else 0f,
        showIntroCountdown = false,
        showInterludeCountdown = interlude != null,
        countdownFraction = interlude?.progressAt(safePos) ?: 0f,
    )
}

/**
 * Maps playback position to scroll progress [0f..1f] for unsynced plain lyrics, reserving an
 * intro/outro edge padding (up to 10s, or 1/6 of short tracks) so scrolling stays aligned with vocals.
 */
fun computePlainLyricsScrollFraction(
    positionMs: Long,
    durationMs: Long,
    edgePaddingMs: Long = PLAIN_LYRICS_EDGE_PADDING_MS,
): Float {
    if (durationMs <= 0L) return 0f
    val clampedPad = minOf(edgePaddingMs.coerceAtLeast(0L), durationMs / 6L)
    val effectiveSpan = (durationMs - clampedPad * 2L).coerceAtLeast(1L)
    return ((positionMs - clampedPad).toFloat() / effectiveSpan.toFloat()).coerceIn(0f, 1f)
}

/**
 * Side-panel lyrics viewer used inside Standard Split Mode (`!isKaraokeMode`).
 */
@Composable
fun SplitModeLyricsPanel(
    lyrics: List<JellyfinLyricLine>,
    isLoading: Boolean,
    positionMsProvider: () -> Long,
    isMiniPlayerMode: Boolean,
    onSeekToMs: (Long) -> Unit,
    firstItemFocusRequester: FocusRequester,
    bottomFocusTarget: FocusRequester,
    leftFocusTarget: FocusRequester,
    lyricOffsetMs: Long = 0L,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val mode = remember(lyrics) { resolveLyricsPresentationMode(lyrics) }
    val displayLyrics = remember(lyrics) { lyrics.filter { it.text.isNotBlank() } }

    when {
        isLoading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = colors.accent,
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                )
            }
        }

        mode == LyricsPresentationMode.EMPTY || displayLyrics.isEmpty() -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Lyrics,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(44.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.video_control_b32dda861371),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.72f),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.video_control_6af949bf55ef),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.46f),
                    )
                }
            }
        }

        mode == LyricsPresentationMode.PLAIN -> {
            val scrollState = rememberScrollState()
            val scope = rememberCoroutineScope()
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .focusRequester(firstItemFocusRequester)
                    .focusProperties {
                        canFocus = !isMiniPlayerMode
                        left = leftFocusTarget
                        right = bottomFocusTarget
                        down = bottomFocusTarget
                    }
                    .focusable(!isMiniPlayerMode)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.DirectionDown -> {
                                    if (scrollState.value < scrollState.maxValue) {
                                        scope.launch { scrollState.animateScrollTo(scrollState.value + 140) }
                                        true
                                    } else false
                                }
                                Key.DirectionUp -> {
                                    if (scrollState.value > 0) {
                                        scope.launch { scrollState.animateScrollTo((scrollState.value - 140).coerceAtLeast(0)) }
                                        true
                                    } else {
                                        false
                                    }
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    }
                    .verticalScroll(scrollState)
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                displayLyrics.forEach { line ->
                    RubyLyricText(
                        text = line.text,
                        spans = line.ruby,
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 18.sp,
                        lineHeight = 28.sp,
                        color = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        else -> {
            val currentPosMs = positionMsProvider()
            val listState = rememberLazyListState()
            var lastBrowseMs by remember(displayLyrics) { mutableLongStateOf(0L) }
            var focusedLineIndex by remember(displayLyrics) { mutableIntStateOf(-1) }
            val activeIndex = remember(displayLyrics, lyricOffsetMs, currentPosMs) {
                val adjusted = adjustLyricPositionMs(currentPosMs, lyricOffsetMs)
                findActiveLyricLineIndex(displayLyrics, adjusted)
            }

            LaunchedEffect(displayLyrics, activeIndex, lastBrowseMs) {
                if (activeIndex < 0) return@LaunchedEffect
                val now = System.currentTimeMillis()
                val elapsed = now - lastBrowseMs
                if (elapsed < LYRICS_AUTO_SCROLL_PAUSE_MS) {
                    delay(LYRICS_AUTO_SCROLL_PAUSE_MS - elapsed)
                }
                if (System.currentTimeMillis() - lastBrowseMs >= LYRICS_AUTO_SCROLL_PAUSE_MS) {
                    val target = (activeIndex - 2).coerceAtLeast(0)
                    if (abs(listState.firstVisibleItemIndex - target) > 8) {
                        listState.scrollToItem(target)
                    } else {
                        listState.animateScrollToItem(target)
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                itemsIndexed(
                    items = displayLyrics,
                    key = { idx, line -> "${idx}_${line.startTicks}_${line.text.hashCode()}" },
                ) { index, line ->
                    val isActive = index == activeIndex
                    val isPast = activeIndex >= 0 && index < activeIndex
                    val startMs = line.startMs
                    val isFocused = focusedLineIndex == index

                    Surface(
                        onClick = {
                            if (startMs != null) {
                                lastBrowseMs = 0L
                                onSeekToMs((startMs + lyricOffsetMs).coerceAtLeast(0L))
                            }
                        },
                        enabled = !isMiniPlayerMode && startMs != null,
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isActive) Color.White.copy(alpha = 0.08f) else Color.Transparent,
                            focusedContainerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White,
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = Border.None,
                            focusedBorder = Border(
                                BorderStroke(TvCardFocusBorderWidth, colors.accent),
                                shape = RoundedCornerShape(10.dp),
                            ),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstItemFocusRequester) else Modifier)
                            .focusProperties {
                                canFocus = !isMiniPlayerMode
                                left = leftFocusTarget
                                right = bottomFocusTarget
                                if (index == displayLyrics.lastIndex) down = bottomFocusTarget
                            }
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    focusedLineIndex = index
                                    lastBrowseMs = System.currentTimeMillis()
                                } else if (focusedLineIndex == index) {
                                    focusedLineIndex = -1
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RubyLyricText(
                                text = line.text,
                                spans = line.ruby,
                                style = MaterialTheme.typography.bodyLarge,
                                fontSize = if (isActive) 20.sp else 17.sp,
                                lineHeight = if (isActive) 28.sp else 24.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                color = when {
                                    isActive -> Color.White
                                    isFocused -> Color.White
                                    isPast -> Color.White.copy(alpha = 0.44f)
                                    else -> Color.White.copy(alpha = 0.72f)
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (startMs != null) {
                                Text(
                                    text = formatPlayerDurationMillis(startMs),
                                    style = MaterialTheme.typography.labelMedium.tnum,
                                    color = when {
                                        isActive -> Color.White.copy(alpha = 0.72f)
                                        isFocused -> Color.White.copy(alpha = 0.9f)
                                        else -> Color.White.copy(alpha = 0.42f)
                                    },
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.width(52.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full-screen lyrics presentation surface modeled after KaraFin's TV UX:
 * passive centered line-by-line lyrics, >25s interlude dots, Up/Down line seek (or 5s fallback),
 * Center Play/Pause, Right 4-way quick action drawer, Left lyric timing offset drawer.
 */
@Composable
fun JellyfinAudioKaraokeStage(
    track: JellyfinVodItem,
    artworkUrl: String,
    artistLogoUrl: String?,
    serverConfig: JellyfinServerConfig,
    lyrics: List<JellyfinLyricLine>,
    isLyricsLoading: Boolean,
    isPlaying: Boolean,
    isPaused: Boolean,
    positionMsProvider: () -> Long,
    durationMs: Long,
    isMiniPlayerMode: Boolean,
    isScreenOff: Boolean = false,
    hasError: Boolean = false,
    canGoPrevious: Boolean = true,
    canGoNext: Boolean = true,
    canShuffleQueue: Boolean,
    manualNextTrack: JellyfinVodItem?,
    automaticNextTrack: JellyfinVodItem?,
    lyricOffsetMs: Long = 0L,
    onLyricOffsetChange: (Long) -> Unit = {},
    onDrawerOpenChange: (Boolean) -> Unit = {},
    onExitKaraoke: () -> Unit,
    onShowQueue: () -> Unit,
    repeatMode: JellyfinAudioRepeatMode,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onCycleRepeat: () -> Unit,
    onShuffleQueueAndPlay: () -> Unit,
    variantAvailable: Boolean,
    isInstrumental: Boolean,
    onToggleVariant: () -> Unit,
    onScreenOff: () -> Unit,
    onPlayPauseToggle: () -> Unit,
    onPreviousTrack: () -> Unit,
    onNextTrack: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onSeekRelativeMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val soundSettingsIntent = remember(context) {
        Intent(Settings.ACTION_SOUND_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).takeIf {
            context.packageManager.resolveActivity(it, 0) != null
        }
    }
    val mode = remember(lyrics) { resolveLyricsPresentationMode(lyrics) }
    val timeline = remember(lyrics, durationMs, isLyricsLoading) {
        if (isLyricsLoading || mode != LyricsPresentationMode.SYNCED) null
        else buildKaraokeTimeline(lyrics, durationMs)
    }

    var activeDrawer by remember { mutableStateOf(KaraokeDrawer.NONE) }
    var quickActionsExpanded by remember { mutableStateOf(false) }
    var offsetDraftMs by remember(track.id) { mutableLongStateOf(lyricOffsetMs) }
    var originalOffsetMs by remember(track.id) { mutableLongStateOf(lyricOffsetMs) }
    var suppressedTriggerKey by remember { mutableStateOf<Key?>(null) }
    var suppressBackRelease by remember { mutableStateOf(false) }
    var transientBadgeText by remember { mutableStateOf<String?>(null) }
    var transientBadgeSeq by remember { mutableIntStateOf(0) }

    val lyricsStageRequester = remember { FocusRequester() }
    val quickDrawerRequester = remember { FocusRequester() }
    val offsetDrawerRequester = remember { FocusRequester() }

    val isDrawerOpen = activeDrawer != KaraokeDrawer.NONE
    LaunchedEffect(isDrawerOpen) {
        onDrawerOpenChange(isDrawerOpen)
    }

    LaunchedEffect(isScreenOff, isMiniPlayerMode) {
        if (isScreenOff || isMiniPlayerMode) {
            activeDrawer = KaraokeDrawer.NONE
            suppressedTriggerKey = null
            onDrawerOpenChange(false)
        }
    }

    LaunchedEffect(transientBadgeSeq) {
        if (transientBadgeSeq > 0) {
            delay(1_400L)
            transientBadgeText = null
        }
    }

    fun showTransientFeedback(label: String) {
        transientBadgeText = label
        transientBadgeSeq++
    }

    fun openDrawer(target: KaraokeDrawer) {
        if (target == KaraokeDrawer.LYRIC_OFFSET) {
            originalOffsetMs = lyricOffsetMs
            offsetDraftMs = lyricOffsetMs
        }
        suppressBackRelease = false
        onDrawerOpenChange(target != KaraokeDrawer.NONE)
        activeDrawer = target
    }

    fun closeDrawer(restoreOriginalOffset: Boolean = false) {
        if (restoreOriginalOffset && activeDrawer == KaraokeDrawer.LYRIC_OFFSET) {
            offsetDraftMs = originalOffsetMs
            onLyricOffsetChange(originalOffsetMs)
        }
        suppressedTriggerKey = null
        quickActionsExpanded = false
        onDrawerOpenChange(false)
        activeDrawer = KaraokeDrawer.NONE
    }

    // Close open overlay drawer before allowing system Back to exit Karaoke mode.
    BackHandler(enabled = !isMiniPlayerMode && !isScreenOff && !hasError && isDrawerOpen) {
        if (quickActionsExpanded) quickActionsExpanded = false else closeDrawer(restoreOriginalOffset = true)
    }

    // Restore passive stage focus on entry, drawer dismissal, and after Screen-Off wake.
    LaunchedEffect(isMiniPlayerMode, isScreenOff, hasError, activeDrawer) {
        if (!isMiniPlayerMode && !isScreenOff && !hasError && activeDrawer == KaraokeDrawer.NONE) {
            withFrameNanos { }
            lyricsStageRequester.safeRequestFocusWithRetry(
                tag = "KaraokeStageFocus",
                isCurrent = {
                    !isMiniPlayerMode && !isScreenOff && !hasError && activeDrawer == KaraokeDrawer.NONE
                },
            )
        }
    }

    val effectiveOffsetMs = if (activeDrawer == KaraokeDrawer.LYRIC_OFFSET) offsetDraftMs else lyricOffsetMs
    val currentPos by remember(durationMs) { derivedStateOf { positionMsProvider() } }
    val showPreview = activeDrawer == KaraokeDrawer.QUICK_ACTIONS ||
        (durationMs > 0L && currentPos >= (durationMs - 15_000L).coerceAtLeast(0L))
    val previewTrack = if (repeatMode == JellyfinAudioRepeatMode.ONE && showPreview) {
        automaticNextTrack
    } else if (activeDrawer == KaraokeDrawer.QUICK_ACTIONS) {
        manualNextTrack
    } else if (durationMs > 0L && currentPos >= (durationMs - 15_000L).coerceAtLeast(0L)) {
        automaticNextTrack
    } else {
        null
    }
    val adjustedPosMs by remember(effectiveOffsetMs, durationMs) {
        derivedStateOf {
            adjustLyricPositionMs(
                playerPositionMs = positionMsProvider(),
                offsetDelayMs = effectiveOffsetMs,
                durationMs = durationMs.takeIf { it > 0L },
            )
        }
    }

    val smallArtRequest = remember(artworkUrl, serverConfig) {
        if (artworkUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(artworkUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .size(160, 160)
                .crossfade(true)
                .build()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (suppressedTriggerKey != null && event.key == suppressedTriggerKey && event.type == KeyEventType.KeyUp) {
                    suppressedTriggerKey = null
                    return@onPreviewKeyEvent true
                }
                if (suppressBackRelease && isBackOrEscapeKey(event)) {
                    if (event.type == KeyEventType.KeyUp) {
                        suppressBackRelease = false
                        return@onPreviewKeyEvent true
                    }
                    suppressBackRelease = false
                }
                if (isDrawerOpen && isBackOrEscapeKey(event)) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        suppressBackRelease = true
                        if (quickActionsExpanded) quickActionsExpanded = false else closeDrawer(restoreOriginalOffset = true)
                    } else if (event.type == KeyEventType.KeyUp) {
                        suppressBackRelease = false
                    }
                    return@onPreviewKeyEvent true
                }
                false
            },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            KaraFinLyricsHeader(
                track = track,
                smallArtRequest = smallArtRequest,
                positionMs = currentPos,
                durationMs = durationMs,
                isPlaying = isPlaying,
                isPaused = isPaused,
                lyricOffsetMs = effectiveOffsetMs,
                accentColor = colors.accent,
                showNextTrackPreview = showPreview,
                previewTrack = previewTrack,
                canShuffleQueue = canShuffleQueue,
                isRepeatingTrack = repeatMode == JellyfinAudioRepeatMode.ONE,
            )

            val stageModifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .focusRequester(lyricsStageRequester)
                .focusProperties { canFocus = !isMiniPlayerMode && !isDrawerOpen }
                .focusable(!isMiniPlayerMode && !isDrawerOpen)
                .onPreviewKeyEvent { event ->
                    if (isMiniPlayerMode || isDrawerOpen) return@onPreviewKeyEvent false
                    if (isBackOrEscapeKey(event)) {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            onExitKaraoke()
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

                    when (event.key) {
                        Key.DirectionCenter, Key.Enter -> {
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                onPlayPauseToggle()
                                showTransientFeedback(context.getString(if (isPlaying) R.string.video_pause else R.string.video_play))
                            }
                            true
                        }

                        Key.DirectionUp -> {
                            val activeTimeline = timeline
                            if (activeTimeline != null) {
                                val target = activeTimeline.previousLineStart(adjustedPosMs)
                                if (target != null) {
                                    onSeekToMs((target + effectiveOffsetMs).coerceIn(0L, durationMs.coerceAtLeast(target)))
                                }
                            } else {
                                onSeekRelativeMs(-KARAOKE_SEEK_FALLBACK_STEP_MS)
                                showTransientFeedback(context.getString(R.string.video_seek_back_five))
                            }
                            true
                        }

                        Key.DirectionDown -> {
                            val activeTimeline = timeline
                            if (activeTimeline != null) {
                                val target = activeTimeline.nextLineStart(adjustedPosMs)
                                if (target != null) {
                                    onSeekToMs((target + effectiveOffsetMs).coerceIn(0L, durationMs.coerceAtLeast(target)))
                                }
                            } else {
                                onSeekRelativeMs(KARAOKE_SEEK_FALLBACK_STEP_MS)
                                showTransientFeedback(context.getString(R.string.video_seek_forward_five))
                            }
                            true
                        }

                        Key.DirectionRight -> {
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                suppressedTriggerKey = Key.DirectionRight
                                openDrawer(KaraokeDrawer.QUICK_ACTIONS)
                            }
                            true
                        }

                        Key.DirectionLeft -> {
                            if (event.nativeKeyEvent.repeatCount == 0) {
                                suppressedTriggerKey = Key.DirectionLeft
                                openDrawer(KaraokeDrawer.LYRIC_OFFSET)
                            }
                            true
                        }

                        else -> false
                    }
                }
                .padding(horizontal = 36.dp)

            KaraokeLyricsViewport(
                lyrics, isLyricsLoading, mode, timeline, adjustedPosMs, durationMs,
                artistLogoUrl, serverConfig, stageModifier,
            )

            Spacer(Modifier.height(12.dp))
        }

        // Transient seek / play-pause badge
        AnimatedVisibility(
            visible = transientBadgeText != null && !isDrawerOpen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 44.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp),
            ) {
                Text(
                    text = transientBadgeText.orEmpty(),
                    style = MaterialTheme.typography.labelLarge.tnum,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }

        // Subtle right-biased scrim behind open drawer so underlying timestamps fade cleanly
        if (isDrawerOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.22f),
                            0.45f to Color.Black.copy(alpha = 0.62f),
                            1f to Color.Black.copy(alpha = 0.84f),
                        ),
                    ),
            )
        }

        // KaraFin Right Quick Action 4-Way Cross Drawer
        if (activeDrawer == KaraokeDrawer.QUICK_ACTIONS) {
            KaraokeQuickActionDrawer(
                canGoNext = canGoNext,
                canShuffleQueue = canShuffleQueue,
                repeatMode = repeatMode,
                variantAvailable = variantAvailable,
                isInstrumental = isInstrumental,
                expanded = quickActionsExpanded,
                isFavorite = isFavorite,
                soundSettingsAvailable = soundSettingsIntent != null,
                accentColor = colors.accent,
                suppressedKeyProvider = { suppressedTriggerKey },
                onClearSuppressedKey = { suppressedTriggerKey = null },
                focusRequester = quickDrawerRequester,
                onCycleRepeat = onCycleRepeat,
                onToggleVariant = { closeDrawer(); onToggleVariant() },
                onToggleFavorite = onToggleFavorite,
                onExpand = { quickActionsExpanded = true },
                onCollapse = { quickActionsExpanded = false },
                onSoundSettings = {
                    closeDrawer()
                    context.startActivity(requireNotNull(soundSettingsIntent))
                },
                onNextTrack = { closeDrawer(); onNextTrack() },
                onShuffleQueueAndPlay = { closeDrawer(); onShuffleQueueAndPlay() },
                onShowQueue = { closeDrawer(); onShowQueue() },
                onScreenOff = {
                    closeDrawer()
                    onScreenOff()
                },
                onDismiss = { closeDrawer() },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 36.dp),
            )
        } else if (activeDrawer == KaraokeDrawer.LYRIC_OFFSET) {
            KaraokeLyricOffsetDrawer(
                offsetMs = offsetDraftMs,
                stepMs = if (mode == LyricsPresentationMode.PLAIN) PLAIN_LYRIC_OFFSET_STEP_MS else LYRIC_OFFSET_STEP_MS,
                canGoPrevious = canGoPrevious,
                accentColor = colors.accent,
                suppressedKeyProvider = { suppressedTriggerKey },
                onClearSuppressedKey = { suppressedTriggerKey = null },
                focusRequester = offsetDrawerRequester,
                onAdjust = { deltaMs ->
                    offsetDraftMs = adjustLyricOffsetDelayMs(offsetDraftMs, deltaMs)
                    onLyricOffsetChange(offsetDraftMs)
                },
                onPreviousTrack = {
                    closeDrawer(restoreOriginalOffset = false)
                    onPreviousTrack()
                },
                onShowQueue = {
                    closeDrawer(restoreOriginalOffset = false)
                    onShowQueue()
                },
                onApplyAndClose = {
                    onLyricOffsetChange(offsetDraftMs)
                    closeDrawer(restoreOriginalOffset = false)
                },
                onCancelAndClose = {
                    closeDrawer(restoreOriginalOffset = true)
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 36.dp),
            )
        }
    }
}

@Composable
fun ArtistLyricsLogo(artistLogoUrl: String?, serverConfig: JellyfinServerConfig, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val request = remember(artistLogoUrl, serverConfig) {
        artistLogoUrl?.let {
            ImageRequest.Builder(context).data(it)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .size(240, 96).build()
        }
    }
    Box(modifier = modifier.width(100.dp).height(32.dp), contentAlignment = Alignment.CenterEnd) {
        if (request != null) {
            AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.width(100.dp).height(32.dp))
        }
    }
}

@Composable
private fun KaraFinLyricsHeader(
    track: JellyfinVodItem,
    smallArtRequest: ImageRequest?,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    isPaused: Boolean,
    lyricOffsetMs: Long,
    accentColor: Color,
    showNextTrackPreview: Boolean,
    previewTrack: JellyfinVodItem?,
    canShuffleQueue: Boolean,
    isRepeatingTrack: Boolean,
) {
    val timeFormatter = remember {
        SimpleDateFormat("HH:mm", Locale.JAPAN).apply {
            timeZone = TimeZone.getDefault()
        }
    }
    val wallClock by produceState(
        initialValue = timeFormatter.format(Date(System.currentTimeMillis())),
        timeFormatter,
    ) {
        while (true) {
            val now = System.currentTimeMillis()
            timeFormatter.timeZone = TimeZone.getDefault()
            value = timeFormatter.format(Date(now))
            delay(60_000L - Math.floorMod(now, 60_000L))
        }
    }
    val progress = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 112.dp),
    ) {
        // Top full-width 4dp track progress bar (exact KaraFin header)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(4.dp)
                .background(Color.White.copy(alpha = 0.24f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .background(accentColor),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 36.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center,
            ) {
                if (smallArtRequest != null) {
                    AsyncImage(
                        model = smallArtRequest,
                        contentDescription = track.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(32.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = track.name,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.tvCardMarquee(true),
                )
                val subtitle = listOfNotNull(
                    track.displayArtist.takeIf { it.isNotBlank() },
                    track.albumName?.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                Text(
                    text = subtitle.ifBlank { " " },
                    fontSize = 16.sp,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (showNextTrackPreview) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (previewTrack != null) {
                        Text(text = stringResource(if (isRepeatingTrack) R.string.video_repeat_one else R.string.video_next_track), style = MaterialTheme.typography.labelSmall, color = accentColor)
                        Text(text = previewTrack.name, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(text = previewTrack.displayArtist, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Text(text = stringResource(if (canShuffleQueue) R.string.video_shuffle else R.string.video_queue), style = MaterialTheme.typography.titleSmall, color = Color.White)
                    }
                }
            } else Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (isPaused) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Pause,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(R.string.video_control_dcb721fdf7fb),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Text(
                        text = wallClock,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.88f),
                        style = MaterialTheme.typography.titleMedium.tnum,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (lyricOffsetMs != 0L) {
                        Text(
                            text = stringResource(R.string.video_lyrics_offset, stringResource(R.string.video_seconds_decimal, formatLyricOffsetSeconds(lyricOffsetMs))),
                            style = MaterialTheme.typography.labelMedium.tnum,
                            color = accentColor,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    val etaLabel = if (isPlaying && durationMs > 0L) {
                        val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
                        "ETA ${timeFormatter.format(Date(System.currentTimeMillis() + remainingMs))}"
                    } else {
                        "---"
                    }
                    Text(
                        text = etaLabel,
                        fontSize = 12.sp,
                        style = MaterialTheme.typography.labelSmall.tnum,
                        color = Color.White.copy(alpha = if (isPlaying && durationMs > 0L) 0.44f else 0.34f),
                    )
                }
            }
        }
    }
}

/**
 * Passive centered 3-band lyrics viewport modeled on KaraFin's `CenteredLyricsViewport`.
 * Pins the active line (or active >25s interlude dot row) cleanly at vertical center without
 * any focus border, box outline, or character sweep.
 */
@Composable
internal fun KaraokeLyricsViewport(
    lyrics: List<JellyfinLyricLine>,
    isLyricsLoading: Boolean,
    mode: LyricsPresentationMode,
    timeline: KaraokeTimeline?,
    adjustedPosMs: Long,
    durationMs: Long,
    artistLogoUrl: String?,
    serverConfig: JellyfinServerConfig,
    modifier: Modifier,
    onLineSeek: ((Long) -> Unit)? = null,
) {
    val colors = KomorebiTheme.colors
    Box(modifier = modifier) {
        when {
            isLyricsLoading -> {
                CircularProgressIndicator(
                    color = colors.accent,
                    modifier = Modifier.align(Alignment.Center).size(24.dp),
                    strokeWidth = 2.dp,
                )
            }

            timeline != null -> {
                KaraFinCenteredLyricsViewport(
                    timeline = timeline,
                    adjustedPositionMsProvider = { adjustedPosMs },
                    accentColor = colors.accent,
                    onLineSeek = onLineSeek,
                    artistLogoUrl = artistLogoUrl,
                    serverConfig = serverConfig,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            mode == LyricsPresentationMode.PLAIN -> {
                val plainLines = remember(lyrics) { lyrics.filter { it.text.isNotEmpty() } }
                val plainListState = rememberLazyListState()
                val targetPlainIndex = remember(adjustedPosMs, durationMs, plainLines.size) {
                    if (durationMs <= 0L || plainLines.isEmpty()) {
                        0
                    } else {
                        val fraction = computePlainLyricsScrollFraction(adjustedPosMs, durationMs)
                        ((plainLines.size - 1) * fraction).toInt().coerceIn(0, plainLines.lastIndex)
                    }
                }
                LaunchedEffect(targetPlainIndex) {
                    if (plainLines.isNotEmpty()) {
                        plainListState.scrollToItem(targetPlainIndex)
                    }
                }
                LazyColumn(
                    state = plainListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(
                        items = plainLines,
                        key = { index, _ -> "plain:$index" },
                    ) { _, line ->
                        RubyLyricText(
                            text = line.text,
                            spans = line.ruby,
                            fontSize = if (onLineSeek == null) 28.sp else 21.sp,
                            lineHeight = if (onLineSeek == null) 38.sp else 31.sp,
                            fontWeight = FontWeight.Normal,
                            color = Color.White.copy(alpha = 0.88f),
                        )
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Lyrics,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.35f),
                        modifier = Modifier.size(52.dp),
                    )
                    Text(
                        text = stringResource(R.string.video_control_b32dda861371),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.82f),
                    )
                }
            }
        }
    }
}

@Composable
private fun KaraFinCenteredLyricsViewport(
    onLineSeek: ((Long) -> Unit)?,
    timeline: KaraokeTimeline,
    adjustedPositionMsProvider: () -> Long,
    accentColor: Color,
    artistLogoUrl: String?,
    serverConfig: JellyfinServerConfig,
    modifier: Modifier = Modifier,
) {
    val touch = onLineSeek != null
    val timeWidth = if (touch) 54.dp else LyricsLineTimeSlotWidth
    val rowHeight = if (touch) 54.dp else LyricsMinimumRowHeight
    val entries = timeline.entries
    val currentPosMs = adjustedPositionMsProvider()
    val displayState = remember(timeline, currentPosMs) { timeline.displayStateAt(currentPosMs) }

    val focusedEntryIndex = remember(entries, displayState) {
        entries.indexOfFirst { entry ->
            when (entry) {
                is KaraokeTimelineEntry.Line -> displayState.lineIndex == entry.lineIndex
                is KaraokeTimelineEntry.Interlude -> displayState.interlude == entry.interlude
            }
        }.coerceAtLeast(0)
    }

    val entryIndexByKey = remember(entries) {
        entries.mapIndexed { index, entry -> entry.key to index }.toMap()
    }
    val previousListState = remember(timeline, focusedEntryIndex) { LazyListState() }
    val nextListState = remember(timeline, focusedEntryIndex) { LazyListState() }
    val previousEntries = remember(entries, focusedEntryIndex) {
        entries.take(focusedEntryIndex).asReversed()
    }
    val nextEntries = remember(entries, focusedEntryIndex) {
        entries.drop(focusedEntryIndex + 1)
    }
    val uppermostKey = previousListState.layoutInfo.visibleItemsInfo
        .maxByOrNull { it.index }?.key ?: entries[focusedEntryIndex].key

    val rowContent: @Composable (KaraokeTimelineEntry) -> Unit = { entry ->
        when (entry) {
            is KaraokeTimelineEntry.Line -> {
                val isActive = entry.lineIndex == displayState.lineIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = rowHeight)
                        .then(if (onLineSeek != null) Modifier.clickable { onLineSeek(entry.line.startMs) } else Modifier)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RubyLyricText(
                        text = entry.line.text,
                        spans = entry.line.ruby,
                        fontSize = if (touch) { if (isActive) 23.sp else 18.sp } else if (isActive) 34.sp else 26.sp,
                        lineHeight = if (touch) { if (isActive) 32.sp else 26.sp } else if (isActive) 44.sp else 36.sp,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                        color = if (isActive) Color.White else Color.White.copy(alpha = 0.48f),
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = if (touch) 8.dp else 24.dp),
                    )
                    if (artistLogoUrl != null && entry.key == uppermostKey) {
                        ArtistLyricsLogo(artistLogoUrl, serverConfig, Modifier.width(timeWidth))
                    } else {
                        Text(
                            text = formatPlayerDurationMillis(entry.line.startMs),
                            style = MaterialTheme.typography.titleMedium.tnum,
                            fontSize = if (touch) 12.sp else 18.sp,
                            color = Color.White.copy(alpha = if (isActive) 0.72f else 0.40f),
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(timeWidth),
                        )
                    }
                }
            }

            is KaraokeTimelineEntry.Interlude -> {
                val isCurrentInterlude = displayState.interlude == entry.interlude
                val progress = if (isCurrentInterlude) {
                    entry.interlude.progressAt(currentPosMs)
                } else {
                    0f
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = rowHeight)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KaraFinInterludeDots(
                        durationMs = entry.interlude.durationMs,
                        progress = progress,
                        isActive = isCurrentInterlude,
                        accentColor = accentColor,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = if (touch) 8.dp else 24.dp),
                    )
                    if (artistLogoUrl != null && entry.key == uppermostKey) {
                        ArtistLyricsLogo(artistLogoUrl, serverConfig, Modifier.width(timeWidth))
                    } else {
                        Spacer(Modifier.width(timeWidth))
                    }
                }
            }
        }
    }

    SubcomposeLayout(modifier = modifier.fillMaxSize()) { constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val center = subcompose("center:${entries[focusedEntryIndex].key}") {
            rowContent(entries[focusedEntryIndex])
        }.single().measure(loose)

        val centerY = ((constraints.maxHeight - center.height) / 2).coerceAtLeast(0)
        val lowerY = (centerY + center.height).coerceAtMost(constraints.maxHeight)

        val upper = subcompose("previous") {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = previousListState,
                reverseLayout = true,
            ) {
                itemsIndexed(previousEntries, key = { _, entry -> entry.key }) { _, entry ->
                    rowContent(entry)
                }
            }
        }.single().measure(
            Constraints.fixed(constraints.maxWidth, centerY),
        )

        val lower = subcompose("next") {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = nextListState,
            ) {
                itemsIndexed(nextEntries, key = { _, entry -> entry.key }) { _, entry ->
                    rowContent(entry)
                }
            }
        }.single().measure(
            Constraints.fixed(
                constraints.maxWidth,
                (constraints.maxHeight - lowerY).coerceAtLeast(0),
            ),
        )

        layout(constraints.maxWidth, constraints.maxHeight) {
            upper.placeRelative(0, 0)
            center.placeRelative(0, centerY)
            lower.placeRelative(0, lowerY)
        }
    }
}

/**
 * KaraFin-style discrete KTV interlude dot progress (`● ● ● ...`, 1 dot per 3s, capped by column width).
 */
@Composable
private fun KaraFinInterludeDots(
    durationMs: Long,
    progress: Float,
    isActive: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val style = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold)
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = modifier.height(64.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val availableWidthPx = constraints.maxWidth.coerceAtLeast(1)
        val dotAdvancePx = remember(textMeasurer, density) {
            textMeasurer.measure("$INTERLUDE_DOT_GLYPH ", style = style).size.width.coerceAtLeast(1)
        }
        val count = interludeDotCount(durationMs, availableWidthPx / dotAdvancePx)
        val dots = remember(count) { List(count) { INTERLUDE_DOT_GLYPH }.joinToString(" ") }
        val dotsWidth = remember(dots, textMeasurer, density) {
            with(density) { textMeasurer.measure(dots, style = style).size.width.toDp() }
        }
        val completedDots = if (isActive) interludeCompletedDotCount(progress, count) else 0
        val coloredDots = remember(count, completedDots, isActive, accentColor) {
            buildAnnotatedString {
                repeat(count) { index ->
                    if (index > 0) append(' ')
                    val dotColor = when {
                        !isActive -> Color.White.copy(alpha = 0.22f)
                        index < completedDots -> accentColor
                        else -> Color.White.copy(alpha = 0.56f)
                    }
                    withStyle(SpanStyle(color = dotColor)) {
                        append(INTERLUDE_DOT_GLYPH)
                    }
                }
            }
        }
        Box(
            modifier = Modifier.width(dotsWidth).fillMaxHeight(),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(text = coloredDots, style = style)
        }
    }
}

@Composable
private fun KaraokeQuickActionDrawer(
    canGoNext: Boolean,
    canShuffleQueue: Boolean,
    repeatMode: JellyfinAudioRepeatMode,
    variantAvailable: Boolean,
    isInstrumental: Boolean,
    expanded: Boolean,
    isFavorite: Boolean,
    soundSettingsAvailable: Boolean,
    accentColor: Color,
    suppressedKeyProvider: () -> Key?,
    onClearSuppressedKey: () -> Unit,
    focusRequester: FocusRequester,
    onCycleRepeat: () -> Unit,
    onToggleVariant: () -> Unit,
    onToggleFavorite: () -> Unit,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onSoundSettings: () -> Unit,
    onNextTrack: () -> Unit,
    onShuffleQueueAndPlay: () -> Unit,
    onShowQueue: () -> Unit,
    onScreenOff: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var commandCommitted by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        focusRequester.safeRequestFocusWithRetry(tag = "KaraokeQuickDrawerFocus")
    }

    Box(
        modifier = modifier
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                val suppressed = suppressedKeyProvider()
                if (suppressed != null && event.key == suppressed) {
                    if (event.type == KeyEventType.KeyUp) {
                        onClearSuppressedKey()
                        commandCommitted = false
                    }
                    return@onPreviewKeyEvent true
                }
                if (isBackOrEscapeKey(event)) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        onDismiss()
                    }
                    return@onPreviewKeyEvent true
                }
                val isHandledActionKey = event.key == Key.DirectionUp ||
                    event.key == Key.DirectionDown ||
                    event.key == Key.DirectionLeft ||
                    event.key == Key.DirectionRight ||
                    event.key == Key.DirectionCenter ||
                    event.key == Key.Enter
                if (!isHandledActionKey) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) {
                    commandCommitted = false
                    return@onPreviewKeyEvent true
                }
                if (event.type != KeyEventType.KeyDown || commandCommitted) {
                    return@onPreviewKeyEvent event.type == KeyEventType.KeyDown
                }

                when (event.key) {
                    Key.DirectionUp -> {
                        commandCommitted = true
                        if (expanded) onCollapse() else onCycleRepeat()
                        true
                    }
                    Key.DirectionLeft -> {
                        if (expanded) {
                            commandCommitted = true
                            onToggleFavorite()
                        } else if (variantAvailable) {
                            commandCommitted = true
                            onToggleVariant()
                        }
                        true
                    }
                    Key.DirectionRight -> {
                        commandCommitted = true
                        when {
                            expanded && soundSettingsAvailable -> onSoundSettings()
                            expanded -> Unit
                            canGoNext -> onNextTrack()
                            canShuffleQueue -> onShuffleQueueAndPlay()
                            else -> onShowQueue()
                        }
                        true
                    }
                    Key.DirectionDown -> {
                        commandCommitted = true
                        if (expanded) onScreenOff() else onExpand()
                        true
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        commandCommitted = true
                        onDismiss()
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
    ) {
        LyricsDirectionalCrossLayout(
            up = {
                LyricsDirectionalActionCard(
                    label = stringResource(if (expanded) R.string.video_back else when (repeatMode) {
                        JellyfinAudioRepeatMode.OFF -> R.string.video_repeat_off_label
                        JellyfinAudioRepeatMode.ALL -> R.string.video_repeat_all_label
                        JellyfinAudioRepeatMode.ONE -> R.string.video_repeat_one_label
                    }),
                    icon = if (expanded) Icons.Default.ExpandLess else if (repeatMode == JellyfinAudioRepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    accentColor = accentColor,
                )
            },
            left = {
                LyricsDirectionalActionCard(
                    label = stringResource(if (expanded) { if (isFavorite) R.string.video_favorite_remove else R.string.video_favorite_add } else if (isInstrumental) R.string.video_with_vocals else R.string.video_instrumental),
                    icon = if (expanded) { if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder } else if (isInstrumental) Icons.Default.MicOff else Icons.Default.Mic,
                    enabled = expanded || variantAvailable,
                    accentColor = accentColor,
                )
            },
            right = {
                LyricsDirectionalActionCard(
                    label = stringResource(if (expanded) R.string.video_audio_settings else if (canGoNext) R.string.video_next_track else if (canShuffleQueue) R.string.video_shuffle else R.string.video_queue),
                    icon = if (expanded) Icons.Default.VolumeUp else if (canGoNext) Icons.Default.SkipNext else if (canShuffleQueue) Icons.Default.Shuffle else Icons.AutoMirrored.Filled.QueueMusic,
                    enabled = !expanded || soundSettingsAvailable,
                    accentColor = accentColor,
                )
            },
            down = {
                LyricsDirectionalActionCard(
                    label = stringResource(if (expanded) R.string.video_screen_off else R.string.video_more),
                    icon = if (expanded) Icons.Default.PowerSettingsNew else Icons.Default.MoreHoriz,
                    accentColor = accentColor,
                )
            },
            center = {
                LyricsCrossCenterBadge(
                    title = stringResource(if (expanded) R.string.video_more else R.string.video_controls),
                    subtitle = if (expanded) null else stringResource(when (repeatMode) {
                        JellyfinAudioRepeatMode.OFF -> R.string.video_repeat_off
                        JellyfinAudioRepeatMode.ALL -> R.string.video_repeat_all
                        JellyfinAudioRepeatMode.ONE -> R.string.video_repeat_one
                    }),
                )
            },
        )
    }
}

@Composable
private fun KaraokeLyricOffsetDrawer(
    offsetMs: Long,
    stepMs: Long,
    canGoPrevious: Boolean,
    accentColor: Color,
    suppressedKeyProvider: () -> Key?,
    onClearSuppressedKey: () -> Unit,
    focusRequester: FocusRequester,
    onAdjust: (Long) -> Unit,
    onPreviousTrack: () -> Unit,
    onShowQueue: () -> Unit,
    onApplyAndClose: () -> Unit,
    onCancelAndClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var heldKey by remember { mutableStateOf<Key?>(null) }
    var repeatJob by remember { mutableStateOf<Job?>(null) }
    var centerHeld by remember { mutableStateOf(false) }
    val remoteInput = moe.huggy.honorebi.ui.input.LocalRemoteInputHost.current?.dispatcher

    fun releaseAdjustment() {
        repeatJob?.cancel()
        repeatJob = null
        heldKey = null
    }

    fun beginAdjustment(key: Key, deltaMs: Long) {
        if (heldKey != null) return
        heldKey = key
        onAdjust(deltaMs)
        repeatJob = scope.launch {
            delay(400L)
            while (isActive) {
                onAdjust(deltaMs)
                delay(220L)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { releaseAdjustment() }
    }

    LaunchedEffect(Unit) {
        focusRequester.safeRequestFocusWithRetry(tag = "KaraokeOffsetDrawerFocus")
    }

    Box(
        modifier = modifier
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                val suppressed = suppressedKeyProvider()
                if (suppressed != null && event.key == suppressed) {
                    if (event.type == KeyEventType.KeyUp) {
                        onClearSuppressedKey()
                    }
                    return@onPreviewKeyEvent true
                }
                if (isBackOrEscapeKey(event)) {
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                        releaseAdjustment()
                        onCancelAndClose()
                    }
                    return@onPreviewKeyEvent true
                }

                when (event.key) {
                    Key.DirectionUp -> {
                        if (event.type == KeyEventType.KeyDown) {
                            beginAdjustment(Key.DirectionUp, -stepMs)
                        } else if (event.type == KeyEventType.KeyUp && heldKey == Key.DirectionUp) {
                            releaseAdjustment()
                        }
                        true
                    }
                    Key.DirectionDown -> {
                        if (event.type == KeyEventType.KeyDown) {
                            beginAdjustment(Key.DirectionDown, stepMs)
                        } else if (event.type == KeyEventType.KeyUp && heldKey == Key.DirectionDown) {
                            releaseAdjustment()
                        }
                        true
                    }
                    Key.DirectionLeft -> {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 && canGoPrevious) {
                            releaseAdjustment()
                            onPreviousTrack()
                        }
                        true
                    }
                    Key.DirectionRight -> {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            releaseAdjustment()
                            onShowQueue()
                        }
                        true
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        if (event.type == KeyEventType.KeyDown && !centerHeld) {
                            centerHeld = true
                            remoteInput?.onConfirmCancel(event.nativeKeyEvent) { centerHeld = false }
                            releaseAdjustment()
                            onApplyAndClose()
                        } else if (event.type == KeyEventType.KeyUp) {
                            centerHeld = false
                        }
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
    ) {
        LyricsDirectionalCrossLayout(
            up = {
                LyricsDirectionalActionCard(
                    label = stringResource(R.string.video_control_b0d5eb26857a),
                    icon = Icons.Default.ArrowUpward,
                    accentColor = accentColor,
                )
            },
            left = {
                LyricsDirectionalActionCard(
                    label = stringResource(R.string.video_control_a704506e16b7),
                    icon = Icons.Default.SkipPrevious,
                    enabled = canGoPrevious,
                    accentColor = accentColor,
                )
            },
            right = {
                LyricsDirectionalActionCard(
                    label = stringResource(R.string.video_control_b5a1b47f4905),
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    accentColor = accentColor,
                )
            },
            down = {
                LyricsDirectionalActionCard(
                    label = stringResource(R.string.video_control_73bc76f35215),
                    icon = Icons.Default.ArrowDownward,
                    accentColor = accentColor,
                )
            },
            center = {
                LyricsCrossCenterBadge(
                    title = stringResource(R.string.video_control_ba2d97156be6),
                    subtitle = stringResource(R.string.video_seconds_decimal, formatLyricOffsetSeconds(offsetMs)),
                    accentColor = if (offsetMs != 0L) accentColor else Color.White,
                )
            },
        )
    }
}

@Composable
private fun LyricsDirectionalCrossLayout(
    up: @Composable () -> Unit,
    left: @Composable () -> Unit,
    right: @Composable () -> Unit,
    down: @Composable () -> Unit,
    center: @Composable () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        up()
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            left()
            center()
            right()
        }
        down()
    }
}

@Composable
private fun LyricsDirectionalActionCard(
    label: String,
    icon: ImageVector,
    accentColor: Color,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(16.dp)
    val contentColor = if (enabled) Color.White else Color.White.copy(alpha = 0.38f)
    Box(
        modifier = Modifier
            .width(64.dp)
            .height(52.dp)
            .background(Color(0xFF121622).copy(alpha = if (enabled) 0.88f else 0.56f), shape)
            .border(1.dp, Color.White.copy(alpha = if (enabled) 0.20f else 0.10f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) accentColor else contentColor,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun LyricsCrossCenterBadge(
    title: String,
    subtitle: String? = null,
    accentColor: Color = Color.White,
) {
    Column(
        modifier = Modifier
            .widthIn(min = 120.dp)
            .padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = accentColor,
            style = MaterialTheme.typography.titleSmall.tnum,
            textAlign = TextAlign.Center,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

internal fun isBackOrEscapeKey(event: androidx.compose.ui.input.key.KeyEvent): Boolean =
    event.key == Key.Back ||
        event.key == Key.Escape ||
        event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BACK ||
        event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE

internal fun formatLyricOffsetSeconds(offsetMs: Long): String {
    if (offsetMs == 0L) return "±0.00"
    val sign = if (offsetMs > 0L) "+" else "-"
    val absHundredths = abs(offsetMs) / 10L
    val whole = absHundredths / 100L
    val frac = absHundredths % 100L
    return "%s%d.%02d".format(sign, whole, frac)
}
