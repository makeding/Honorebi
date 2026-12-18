@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.player.formatPlayerDurationMillis
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.tvCardMarquee
import com.beeregg2001.komorebi.ui.theme.tnum
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val LYRICS_AUTO_SCROLL_PAUSE_MS = 4_000L
internal const val KARAOKE_HUD_AUTO_HIDE_MS = 4_000L
internal const val INTERLUDE_GAP_THRESHOLD_MS = 5_000L

enum class LyricsPresentationMode {
    SYNCED,
    PLAIN,
    EMPTY,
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

fun computeKaraokeLyricSweepState(
    lyrics: List<JellyfinLyricLine>,
    positionMs: Long,
    trackDurationMs: Long,
): KaraokeLyricSweepState {
    if (lyrics.isEmpty() || lyrics.none { it.startMs != null }) {
        return KaraokeLyricSweepState(
            activeIndex = -1,
            sweepProgress = 0f,
            showIntroCountdown = false,
            showInterludeCountdown = false,
            countdownFraction = 0f,
        )
    }

    val safePos = positionMs.coerceAtLeast(0L)
    val firstTimestampedIndex = lyrics.indexOfFirst { it.startMs != null }
    val firstStartMs = lyrics[firstTimestampedIndex].startMs ?: 0L
    val activeIndex = findActiveLyricLineIndex(lyrics, safePos)

    if (activeIndex < 0) {
        val showIntro = firstStartMs > 0L && safePos < firstStartMs
        val window = firstStartMs.coerceIn(1L, INTERLUDE_GAP_THRESHOLD_MS)
        val remaining = (firstStartMs - safePos).coerceAtLeast(0L)
        val fraction = if (showIntro && remaining <= window) {
            (1f - remaining.toFloat() / window.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        return KaraokeLyricSweepState(
            activeIndex = -1,
            sweepProgress = 0f,
            showIntroCountdown = showIntro,
            showInterludeCountdown = false,
            countdownFraction = fraction,
        )
    }

    val currentLine = lyrics[activeIndex]
    val startMs = currentLine.startMs ?: 0L
    val nextTimestampedStartMs = ((activeIndex + 1) until lyrics.size)
        .firstOrNull { lyrics[it].startMs != null }
        ?.let { lyrics[it].startMs }

    val endMs = when {
        nextTimestampedStartMs != null && nextTimestampedStartMs > startMs -> nextTimestampedStartMs
        trackDurationMs > startMs -> trackDurationMs
        else -> startMs + 4_000L
    }
    val spanMs = (endMs - startMs).coerceAtLeast(1L)
    val sweepProgress = ((safePos - startMs).toFloat() / spanMs.toFloat()).coerceIn(0f, 1f)

    val gapMs = if (nextTimestampedStartMs != null && nextTimestampedStartMs > startMs) {
        nextTimestampedStartMs - startMs
    } else {
        0L
    }
    val remainingToNextMs = if (nextTimestampedStartMs != null) {
        (nextTimestampedStartMs - safePos).coerceAtLeast(0L)
    } else {
        0L
    }
    val showInterlude = gapMs >= INTERLUDE_GAP_THRESHOLD_MS && nextTimestampedStartMs != null && (
        currentLine.text.isBlank() ||
            (remainingToNextMs in 1L..INTERLUDE_GAP_THRESHOLD_MS && (safePos - startMs) >= 3_000L)
        )
    val interludeFraction = if (showInterlude) {
        val window = gapMs.coerceAtMost(INTERLUDE_GAP_THRESHOLD_MS).coerceAtLeast(1L)
        if (remainingToNextMs <= window) {
            (1f - remainingToNextMs.toFloat() / window.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
    } else {
        0f
    }

    return KaraokeLyricSweepState(
        activeIndex = activeIndex,
        sweepProgress = sweepProgress,
        showIntroCountdown = false,
        showInterludeCountdown = showInterlude,
        countdownFraction = interludeFraction,
    )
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
    topFocusTarget: FocusRequester,
    leftFocusTarget: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val mode = remember(lyrics) { resolveLyricsPresentationMode(lyrics) }

    when {
        isLoading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(
                        color = colors.accent,
                        modifier = Modifier.size(32.dp),
                        strokeWidth = 3.dp,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "歌詞を読み込み中...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
            }
        }

        mode == LyricsPresentationMode.EMPTY -> {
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
                        text = "歌詞データがありません",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = 0.72f),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "再生キュータブから他の曲を選択できます",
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
                        up = topFocusTarget
                    }
                    .focusable(!isMiniPlayerMode)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.DirectionDown -> {
                                    scope.launch { scrollState.animateScrollTo(scrollState.value + 140) }
                                    true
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
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                lyrics.forEach { line ->
                    Text(
                        text = line.text,
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 18.sp,
                        lineHeight = 28.sp,
                        color = Color.White.copy(alpha = 0.88f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        else -> {
            val listState = rememberLazyListState()
            var lastBrowseMs by remember { mutableLongStateOf(0L) }
            var focusedLineIndex by remember { mutableIntStateOf(-1) }
            val activeIndex by remember(lyrics) {
                derivedStateOf { findActiveLyricLineIndex(lyrics, positionMsProvider()) }
            }

            LaunchedEffect(activeIndex, lastBrowseMs) {
                if (activeIndex < 0) return@LaunchedEffect
                val now = System.currentTimeMillis()
                val elapsed = now - lastBrowseMs
                if (elapsed < LYRICS_AUTO_SCROLL_PAUSE_MS) {
                    delay(LYRICS_AUTO_SCROLL_PAUSE_MS - elapsed)
                }
                if (System.currentTimeMillis() - lastBrowseMs >= LYRICS_AUTO_SCROLL_PAUSE_MS) {
                    val target = (activeIndex - 2).coerceAtLeast(0)
                    listState.animateScrollToItem(target)
                }
            }

            LazyColumn(
                state = listState,
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(lyrics, key = { idx, line -> "${idx}_${line.startTicks}_${line.text.hashCode()}" }) { index, line ->
                    val isActive = index == activeIndex
                    val isPast = activeIndex >= 0 && index < activeIndex
                    val startMs = line.startMs
                    val displayText = line.text.ifBlank { "♪ ♪ ♪" }
                    val isFocused = focusedLineIndex == index

                    Surface(
                        onClick = {
                            if (startMs != null) {
                                lastBrowseMs = 0L
                                onSeekToMs(startMs)
                            }
                        },
                        enabled = !isMiniPlayerMode && startMs != null,
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isActive) colors.accent.copy(alpha = 0.16f) else Color.Transparent,
                            focusedContainerColor = Color.White.copy(alpha = 0.14f),
                            contentColor = Color.White,
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = if (isActive) {
                                Border(BorderStroke(1.dp, colors.accent.copy(alpha = 0.45f)), shape = RoundedCornerShape(10.dp))
                            } else {
                                Border.None
                            },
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
                                if (index == 0) up = topFocusTarget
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
                            if (startMs != null) {
                                Text(
                                    text = formatPlayerDurationMillis(startMs),
                                    style = MaterialTheme.typography.labelMedium.tnum,
                                    color = when {
                                        isActive -> colors.accent
                                        isFocused -> Color.White.copy(alpha = 0.9f)
                                        else -> Color.White.copy(alpha = 0.42f)
                                    },
                                    modifier = Modifier.width(48.dp),
                                )
                            }
                            Text(
                                text = displayText,
                                style = MaterialTheme.typography.bodyLarge,
                                fontSize = if (isActive) 20.sp else 17.sp,
                                lineHeight = if (isActive) 28.sp else 24.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    isActive -> Color.White
                                    isFocused -> Color.White
                                    isPast -> Color.White.copy(alpha = 0.42f)
                                    else -> Color.White.copy(alpha = 0.78f)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dedicated full-screen Karaoke / Fullscreen Lyrics Mode stage.
 */
@Composable
fun JellyfinAudioKaraokeStage(
    track: JellyfinVodItem,
    artworkUrl: String,
    serverConfig: JellyfinServerConfig,
    lyrics: List<JellyfinLyricLine>,
    isLyricsLoading: Boolean,
    isPlaying: Boolean,
    positionMsProvider: () -> Long,
    durationMs: Long,
    isMiniPlayerMode: Boolean,
    onExitKaraoke: () -> Unit,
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
    val mode = remember(lyrics) { resolveLyricsPresentationMode(lyrics) }
    val hasFocusableLyrics = !isLyricsLoading &&
        (mode == LyricsPresentationMode.SYNCED || mode == LyricsPresentationMode.PLAIN)

    var isHudVisible by remember { mutableStateOf(true) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isTopHudFocused by remember { mutableStateOf(false) }
    var isBottomHudFocused by remember { mutableStateOf(false) }
    var isSeekBarFocused by remember { mutableStateOf(false) }
    var lastBrowseMs by remember { mutableLongStateOf(0L) }
    var focusedLineIndex by remember { mutableIntStateOf(-1) }

    val exitKaraokeRequester = remember { FocusRequester() }
    val screenOffRequester = remember { FocusRequester() }
    val playPauseRequester = remember { FocusRequester() }
    val prevRequester = remember { FocusRequester() }
    val nextRequester = remember { FocusRequester() }
    val seekBarRequester = remember { FocusRequester() }
    val firstLyricRequester = remember { FocusRequester() }
    val stageFallbackRequester = remember { FocusRequester() }

    val wakeHud: () -> Unit = {
        lastInteractionMs = System.currentTimeMillis()
        isHudVisible = true
    }

    LaunchedEffect(isMiniPlayerMode) {
        if (!isMiniPlayerMode) {
            wakeHud()
            playPauseRequester.safeRequestFocusWithRetry(
                tag = "KaraokeInitialFocus",
                isCurrent = { !isMiniPlayerMode },
            )
        }
    }

    LaunchedEffect(
        isHudVisible,
        isPlaying,
        isTopHudFocused,
        isBottomHudFocused,
        isSeekBarFocused,
        lastInteractionMs,
        isMiniPlayerMode,
    ) {
        if (!isMiniPlayerMode && isHudVisible && isPlaying && !isTopHudFocused && !isBottomHudFocused && !isSeekBarFocused) {
            delay(KARAOKE_HUD_AUTO_HIDE_MS)
            if (System.currentTimeMillis() - lastInteractionMs >= KARAOKE_HUD_AUTO_HIDE_MS &&
                isPlaying && !isTopHudFocused && !isBottomHudFocused && !isSeekBarFocused
            ) {
                isHudVisible = false
            }
        }
    }

    // Also auto-hide HUD after 4s idle even if a HUD button currently holds focus while playing and not seeking/browsing,
    // transferring focus cleanly to the lyrics stage so the karaoke lyrics remain unobstructed.
    LaunchedEffect(isHudVisible, isPlaying, lastInteractionMs, lastBrowseMs, isSeekBarFocused, isMiniPlayerMode) {
        if (!isMiniPlayerMode && isHudVisible && isPlaying && !isSeekBarFocused) {
            val reference = maxOf(lastInteractionMs, lastBrowseMs)
            val elapsed = System.currentTimeMillis() - reference
            if (elapsed < KARAOKE_HUD_AUTO_HIDE_MS) {
                delay(KARAOKE_HUD_AUTO_HIDE_MS - elapsed)
            }
            val now = System.currentTimeMillis()
            if (now - maxOf(lastInteractionMs, lastBrowseMs) >= KARAOKE_HUD_AUTO_HIDE_MS &&
                isPlaying && !isSeekBarFocused
            ) {
                if (isTopHudFocused || isBottomHudFocused) {
                    if (hasFocusableLyrics) {
                        firstLyricRequester.safeRequestFocusWithRetry(tag = "KaraokeHideHudToLyrics", maxRetries = 1)
                    } else {
                        stageFallbackRequester.safeRequestFocusWithRetry(tag = "KaraokeHideHudToStage", maxRetries = 1)
                    }
                }
                isHudVisible = false
            }
        }
    }

    val smallArtRequest = remember(artworkUrl, serverConfig) {
        if (artworkUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(artworkUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .size(120, 120)
                .crossfade(true)
                .build()
        }
    }

    val sweepState by remember(lyrics, durationMs) {
        derivedStateOf {
            computeKaraokeLyricSweepState(
                lyrics = lyrics,
                positionMs = positionMsProvider(),
                trackDurationMs = durationMs,
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (isMiniPlayerMode) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) {
                    val isBackOrEscape = event.key == Key.Back ||
                        event.key == Key.Escape ||
                        event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BACK ||
                        event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE
                    if (isBackOrEscape) {
                        if ((event.key == Key.Escape || event.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE) &&
                            event.nativeKeyEvent.repeatCount == 0
                        ) {
                            onExitKaraoke()
                            return@onPreviewKeyEvent true
                        }
                        return@onPreviewKeyEvent false
                    }
                    val wasHudHidden = !isHudVisible
                    wakeHud()
                    if (wasHudHidden && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                        playPauseRequester.safeRequestFocus("KaraokeWakeFocus")
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .focusRequester(stageFallbackRequester)
            .focusable(!isMiniPlayerMode),
    ) {
        // Center full-width Karaoke Lyrics Stage
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 56.dp, vertical = 72.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                isLyricsLoading -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(
                            color = colors.accent,
                            modifier = Modifier.size(40.dp),
                            strokeWidth = 3.dp,
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "歌詞を読み込み中...",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                    }
                }

                mode == LyricsPresentationMode.EMPTY -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Lyrics,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(56.dp),
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "歌詞データがありません",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White.copy(alpha = 0.78f),
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "戻るボタンで標準プレイヤーに戻れます",
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White.copy(alpha = 0.5f),
                        )
                    }
                }

                mode == LyricsPresentationMode.PLAIN -> {
                    val scrollState = rememberScrollState()
                    val scope = rememberCoroutineScope()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(firstLyricRequester)
                            .focusProperties {
                                canFocus = !isMiniPlayerMode
                                up = exitKaraokeRequester
                                down = playPauseRequester
                            }
                            .focusable(!isMiniPlayerMode)
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown) {
                                    when (event.key) {
                                        Key.DirectionDown -> {
                                            lastBrowseMs = System.currentTimeMillis()
                                            scope.launch { scrollState.animateScrollTo(scrollState.value + 160) }
                                            true
                                        }
                                        Key.DirectionUp -> {
                                            lastBrowseMs = System.currentTimeMillis()
                                            if (scrollState.value > 0) {
                                                scope.launch { scrollState.animateScrollTo((scrollState.value - 160).coerceAtLeast(0)) }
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
                            .padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        lyrics.forEach { line ->
                            Text(
                                text = line.text,
                                fontSize = 24.sp,
                                lineHeight = 36.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.9f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(0.84f),
                            )
                        }
                    }
                }

                else -> {
                    val listState = rememberLazyListState()
                    val activeIdx = sweepState.activeIndex

                    LaunchedEffect(activeIdx, lastBrowseMs) {
                        val targetIdx = if (activeIdx >= 0) activeIdx else 0
                        val now = System.currentTimeMillis()
                        val elapsed = now - lastBrowseMs
                        if (elapsed < LYRICS_AUTO_SCROLL_PAUSE_MS) {
                            delay(LYRICS_AUTO_SCROLL_PAUSE_MS - elapsed)
                        }
                        if (System.currentTimeMillis() - lastBrowseMs >= LYRICS_AUTO_SCROLL_PAUSE_MS) {
                            val scrollAnchor = (targetIdx - 1).coerceAtLeast(0)
                            listState.animateScrollToItem(scrollAnchor)
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AnimatedVisibility(
                            visible = sweepState.showIntroCountdown || sweepState.showInterludeCountdown,
                            enter = fadeIn(tween(250)),
                            exit = fadeOut(tween(250)),
                        ) {
                            KaraokeCountdownDots(
                                countdownFraction = sweepState.countdownFraction,
                                accentColor = colors.accent,
                                label = if (sweepState.showIntroCountdown) "イントロ" else "間奏",
                                modifier = Modifier.padding(bottom = 12.dp),
                            )
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            contentPadding = PaddingValues(vertical = 48.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            itemsIndexed(
                                items = lyrics,
                                key = { idx, line -> "${idx}_${line.startTicks}_${line.text.hashCode()}" },
                            ) { index, line ->
                                val isActive = index == activeIdx
                                val isPast = activeIdx >= 0 && index < activeIdx
                                val isUpcomingNear = activeIdx >= 0 && index in (activeIdx + 1)..(activeIdx + 3)
                                val isFocused = focusedLineIndex == index
                                val startMs = line.startMs

                                val targetAlpha = when {
                                    isActive -> 1f
                                    isFocused -> 0.96f
                                    isUpcomingNear -> 0.78f
                                    activeIdx < 0 && index <= 2 -> 0.78f
                                    isPast -> 0.34f
                                    else -> 0.52f
                                }
                                val animatedAlpha by animateFloatAsState(
                                    targetValue = targetAlpha,
                                    animationSpec = tween(durationMillis = 220),
                                    label = "lyricLineAlpha",
                                )

                                Surface(
                                    onClick = {
                                        if (startMs != null) {
                                            lastBrowseMs = 0L
                                            onSeekToMs(startMs)
                                        }
                                    },
                                    enabled = !isMiniPlayerMode && startMs != null,
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = if (isActive) Color.White.copy(alpha = 0.06f) else Color.Transparent,
                                        focusedContainerColor = Color.White.copy(alpha = 0.14f),
                                        contentColor = Color.White,
                                        focusedContentColor = Color.White,
                                    ),
                                    border = ClickableSurfaceDefaults.border(
                                        border = Border.None,
                                        focusedBorder = Border(
                                            BorderStroke(2.dp, colors.accent),
                                            shape = RoundedCornerShape(14.dp),
                                        ),
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth(0.88f)
                                        .then(if (index == 0) Modifier.focusRequester(firstLyricRequester) else Modifier)
                                        .focusProperties {
                                            canFocus = !isMiniPlayerMode
                                            if (index == 0) up = exitKaraokeRequester
                                            if (index == lyrics.lastIndex) down = playPauseRequester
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
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp, vertical = 10.dp)
                                            .alpha(animatedAlpha),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        val lineText = line.text.ifBlank { "♪ ♪ ♪" }
                                        if (isActive) {
                                            KaraokeSweepLyricText(
                                                text = lineText,
                                                sweepProgress = sweepState.sweepProgress,
                                                highlightColor = Color.White,
                                                baseColor = Color.White.copy(alpha = 0.36f),
                                                accentGlowColor = colors.accent,
                                            )
                                        } else {
                                            Text(
                                                text = lineText,
                                                fontSize = when {
                                                    isUpcomingNear || (activeIdx < 0 && index <= 2) -> 22.sp
                                                    else -> 20.sp
                                                },
                                                lineHeight = 32.sp,
                                                fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                                                color = Color.White,
                                                textAlign = TextAlign.Center,
                                            )
                                        }

                                        if (isFocused && startMs != null) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = "${formatPlayerDurationMillis(startMs)} · OKでシーク",
                                                style = MaterialTheme.typography.labelSmall.tnum,
                                                color = colors.accent,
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

        // Top Compact Mini-HUD
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .graphicsLayer { alpha = if (isHudVisible) 1f else 0f }
                .focusProperties { canFocus = !isMiniPlayerMode && isHudVisible }
                .padding(horizontal = 36.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.12f)),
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
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.widthIn(max = 420.dp)) {
                    Text(
                        text = track.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.tvCardMarquee(true),
                    )
                    val sub = listOfNotNull(
                        track.displayArtist.takeIf { it.isNotBlank() },
                        track.albumName?.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (sub.isNotBlank()) {
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.68f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        wakeHud()
                        onExitKaraoke()
                    },
                    enabled = !isMiniPlayerMode,
                    modifier = Modifier
                        .focusRequester(exitKaraokeRequester)
                        .focusProperties {
                            right = screenOffRequester
                            down = if (hasFocusableLyrics) {
                                firstLyricRequester
                            } else {
                                playPauseRequester
                            }
                        }
                        .onFocusChanged { isTopHudFocused = it.isFocused },
                    colors = ButtonDefaults.colors(
                        containerColor = Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("標準へ戻る", style = MaterialTheme.typography.labelLarge)
                }

                Button(
                    onClick = {
                        wakeHud()
                        onScreenOff()
                    },
                    enabled = !isMiniPlayerMode,
                    modifier = Modifier
                        .focusRequester(screenOffRequester)
                        .focusProperties {
                            left = exitKaraokeRequester
                            down = if (hasFocusableLyrics) {
                                firstLyricRequester
                            } else {
                                playPauseRequester
                            }
                        }
                        .onFocusChanged { isTopHudFocused = it.isFocused },
                    colors = ButtonDefaults.colors(
                        containerColor = Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Default.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("画面オフ", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Bottom Subtle Progress & Transport Strip
        val currentPos by remember(durationMs) { derivedStateOf { positionMsProvider() } }
        val progressFraction = if (durationMs > 0L) {
            (currentPos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .graphicsLayer { alpha = if (isHudVisible) 1f else 0f }
                .focusProperties { canFocus = !isMiniPlayerMode && isHudVisible }
                .padding(horizontal = 48.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Thin Interactive Seekbar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = formatPlayerDurationMillis(currentPos),
                    style = MaterialTheme.typography.labelMedium.tnum,
                    color = Color.White.copy(alpha = 0.84f),
                    modifier = Modifier.width(56.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(18.dp)
                        .focusRequester(seekBarRequester)
                        .focusProperties {
                            canFocus = !isMiniPlayerMode && isHudVisible
                            up = if (hasFocusableLyrics) {
                                firstLyricRequester
                            } else {
                                exitKaraokeRequester
                            }
                            down = playPauseRequester
                        }
                        .onFocusChanged { isSeekBarFocused = it.isFocused }
                        .focusable(!isMiniPlayerMode && isHudVisible)
                        .onPreviewKeyEvent { event ->
                            if (!isSeekBarFocused) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    if (event.type == KeyEventType.KeyDown) {
                                        wakeHud()
                                        val step = if (event.nativeKeyEvent.repeatCount >= 4) 30_000L else 10_000L
                                        onSeekRelativeMs(-step)
                                    }
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (event.type == KeyEventType.KeyDown) {
                                        wakeHud()
                                        val step = if (event.nativeKeyEvent.repeatCount >= 4) 30_000L else 10_000L
                                        onSeekRelativeMs(step)
                                    }
                                    true
                                }
                                Key.DirectionCenter, Key.Enter -> {
                                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                                        wakeHud()
                                        onPlayPauseToggle()
                                    }
                                    true
                                }
                                else -> false
                            }
                        },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isSeekBarFocused) 7.dp else 4.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White.copy(alpha = 0.25f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction)
                                .fillMaxHeight()
                                .background(if (isSeekBarFocused) colors.accent else Color.White.copy(alpha = 0.9f)),
                        )
                    }
                }
                Text(
                    text = formatPlayerDurationMillis(durationMs),
                    style = MaterialTheme.typography.labelMedium.tnum,
                    color = Color.White.copy(alpha = 0.84f),
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(56.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AudioTransportIconButton(
                    icon = Icons.Default.SkipPrevious,
                    label = "前の曲",
                    onClick = {
                        wakeHud()
                        onPreviousTrack()
                    },
                    enabled = !isMiniPlayerMode && isHudVisible,
                    buttonSize = 44.dp,
                    iconSize = 22.dp,
                    modifier = Modifier
                        .focusRequester(prevRequester)
                        .focusProperties {
                            up = seekBarRequester
                            right = playPauseRequester
                        }
                        .onFocusChanged { isBottomHudFocused = it.isFocused },
                )
                AudioTransportIconButton(
                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    label = if (isPlaying) "一時停止" else "再生",
                    isPrimary = true,
                    onClick = {
                        wakeHud()
                        onPlayPauseToggle()
                    },
                    enabled = !isMiniPlayerMode && isHudVisible,
                    buttonSize = 52.dp,
                    iconSize = 26.dp,
                    modifier = Modifier
                        .focusRequester(playPauseRequester)
                        .focusProperties {
                            up = seekBarRequester
                            left = prevRequester
                            right = nextRequester
                        }
                        .onFocusChanged { isBottomHudFocused = it.isFocused },
                )
                AudioTransportIconButton(
                    icon = Icons.Default.SkipNext,
                    label = "次の曲",
                    onClick = {
                        wakeHud()
                        onNextTrack()
                    },
                    enabled = !isMiniPlayerMode && isHudVisible,
                    buttonSize = 44.dp,
                    iconSize = 22.dp,
                    modifier = Modifier
                        .focusRequester(nextRequester)
                        .focusProperties {
                            up = seekBarRequester
                            left = playPauseRequester
                        }
                        .onFocusChanged { isBottomHudFocused = it.isFocused },
                )
            }
        }
    }
}

/**
 * Renders centered active karaoke lyric line with smooth horizontal clip sweep per laid-out text line.
 */
@Composable
private fun KaraokeSweepLyricText(
    text: String,
    sweepProgress: Float,
    highlightColor: Color,
    baseColor: Color,
    accentGlowColor: Color,
    modifier: Modifier = Modifier,
) {
    var layoutResult by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val clampedSweep = sweepProgress.coerceIn(0f, 1f)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = text,
                fontSize = 34.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.Bold,
                color = baseColor,
                textAlign = TextAlign.Center,
                onTextLayout = { layoutResult = it },
            )

            Text(
                text = text,
                fontSize = 34.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.Bold,
                color = highlightColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.drawWithContent {
                    val layout = layoutResult
                    if (layout == null || layout.lineCount == 0) {
                        clipRect(right = size.width * clampedSweep) {
                            this@drawWithContent.drawContent()
                        }
                    } else {
                        val lineWidths = FloatArray(layout.lineCount) { i ->
                            (layout.getLineRight(i) - layout.getLineLeft(i)).coerceAtLeast(0f)
                        }
                        val totalWidth = lineWidths.sum()
                        if (totalWidth <= 0f) {
                            clipRect(right = size.width * clampedSweep) {
                                this@drawWithContent.drawContent()
                            }
                        } else {
                            var remaining = totalWidth * clampedSweep
                            for (i in 0 until layout.lineCount) {
                                if (remaining <= 0f) break
                                val lineWidth = lineWidths[i]
                                val left = layout.getLineLeft(i)
                                val top = layout.getLineTop(i)
                                val bottom = layout.getLineBottom(i)
                                val drawWidth = remaining.coerceAtMost(lineWidth)
                                clipRect(
                                    left = left,
                                    top = top,
                                    right = left + drawWidth,
                                    bottom = bottom,
                                ) {
                                    this@drawWithContent.drawContent()
                                }
                                remaining -= lineWidth
                            }
                        }
                    }
                },
            )
        }

        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accentGlowColor.copy(alpha = 0.85f)),
        )
    }
}

/**
 * Intro / interlude pulsing countdown dots (`● ● ●`).
 */
@Composable
private fun KaraokeCountdownDots(
    countdownFraction: Float,
    accentColor: Color,
    label: String,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "karaokeDots")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "karaokeDotPulse",
    )

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.72f),
        )
        for (dot in 0 until 3) {
            val threshold = (dot + 1) / 3f
            val isLit = countdownFraction >= threshold - 0.15f
            val dotAlpha = if (isLit) 1f else pulse * 0.75f
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background((if (isLit) accentColor else Color.White).copy(alpha = dotAlpha)),
            )
        }
    }
}
