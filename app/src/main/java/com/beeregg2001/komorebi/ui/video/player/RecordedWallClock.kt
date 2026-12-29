package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.data.model.ChapterInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.ui.player.PlayerWallClock
import com.beeregg2001.komorebi.ui.player.formatPlayerEndTime
import java.time.ZonedDateTime

internal fun remainingRecordedPlayMs(
    positionMs: Long,
    durationMs: Long,
    cmSkipMode: CmSkipMode = CmSkipMode.OFF,
    chapters: List<ChapterInfo> = emptyList(),
): Long {
    val startMs = positionMs.coerceAtLeast(0L)
    val totalRemainingMs = (durationMs - startMs).coerceAtLeast(0L)
    if (cmSkipMode != CmSkipMode.AUTO || totalRemainingMs == 0L || chapters.isEmpty()) {
        return totalRemainingMs
    }
    // Clip CM chapters to [startMs, durationMs] and merge overlaps so CM duration is subtracted once.
    val cmIntervals = chapters.asSequence()
        .filter { it.isCm && !it.isMarkerOnly }
        .mapNotNull { chapter ->
            val clippedStart = maxOf(startMs, chapter.startTimeMs)
            val clippedEnd = minOf(durationMs, chapter.endTimeMs)
            if (clippedEnd > clippedStart) clippedStart to clippedEnd else null
        }
        .sortedBy { it.first }
        .toList()
    if (cmIntervals.isEmpty()) return totalRemainingMs

    var skippedCmMs = 0L
    var currentStart = cmIntervals[0].first
    var currentEnd = cmIntervals[0].second
    for (i in 1 until cmIntervals.size) {
        val (nextStart, nextEnd) = cmIntervals[i]
        if (nextStart <= currentEnd) {
            currentEnd = maxOf(currentEnd, nextEnd)
        } else {
            skippedCmMs += currentEnd - currentStart
            currentStart = nextStart
            currentEnd = nextEnd
        }
    }
    skippedCmMs += currentEnd - currentStart
    return (totalRemainingMs - skippedCmMs).coerceAtLeast(0L)
}

internal fun recordedEndTimeLabel(
    context: android.content.Context,
    now: ZonedDateTime, timeFormat: String, positionMs: Long, durationMs: Long,
    speed: Float,
    cmSkipMode: CmSkipMode = CmSkipMode.OFF,
    chapters: List<ChapterInfo> = emptyList(),
): String {
    if (durationMs > 0 && positionMs >= durationMs) return context.getString(com.beeregg2001.komorebi.R.string.video_playback_ended)
    if (durationMs <= 0 || !speed.isFinite() || speed <= 0f) return context.getString(com.beeregg2001.komorebi.R.string.video_end_time_unknown)
    val remainingMs = remainingRecordedPlayMs(positionMs, durationMs, cmSkipMode, chapters).toDouble() / speed
    if (remainingMs > Long.MAX_VALUE / 1_000_000.0) return context.getString(com.beeregg2001.komorebi.R.string.video_end_time_unknown)
    val end = now.plusNanos((remainingMs * 1_000_000).toLong())
    return formatPlayerEndTime(context, now, end, timeFormat)
}

@Composable
internal fun RecordedWallClock(
    timeFormat: String,
    modifier: Modifier = Modifier,
    now: () -> ZonedDateTime = { ZonedDateTime.now() },
    positionMs: () -> Long = { 0L },
    durationMs: Long = 0L,
    speed: Float = 1f,
    cmSkipMode: CmSkipMode = CmSkipMode.OFF,
    chapters: List<ChapterInfo> = emptyList(),
    showCurrentTime: Boolean = true,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val endTime = remember(timeFormat, positionMs, durationMs, speed, cmSkipMode, chapters) {
        { current: ZonedDateTime ->
            recordedEndTimeLabel(context, current, timeFormat, positionMs(), durationMs, speed, cmSkipMode, chapters)
        }
    }
    PlayerWallClock(
        timeFormat, modifier.testTag("recorded-wall-clock"), now,
        showCurrentTime = showCurrentTime,
        secondaryText = endTime, secondaryModifier = Modifier.testTag("recorded-end-time"),
    )
}
