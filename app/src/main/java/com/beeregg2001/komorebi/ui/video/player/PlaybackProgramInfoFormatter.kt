package com.beeregg2001.komorebi.ui.video.player

import android.content.Context
import com.beeregg2001.komorebi.R

import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.ui.player.formatPlayerDurationSeconds
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formats static metadata already present on [RecordedProgram] for the player information panel.
 *
 * The overlay retains the formatted rows to avoid repeating date parsing during composition.
 */
internal data class PlaybackProgramInfoRow(
    val label: String,
    val value: String
)

/** Row API used by the detailed program-information panel. */
internal object PlaybackProgramInfoFormatter {
    fun format(context: Context, program: RecordedProgram, timeFormat: String): List<PlaybackProgramInfoRow> =
        formatPlaybackProgramMetaRows(context, program, timeFormat, ZoneId.systemDefault())
}

private fun formatPlaybackProgramMetaRows(
    context: Context,
    program: RecordedProgram,
    timeFormat: String,
    zoneId: ZoneId
): List<PlaybackProgramInfoRow> = buildList {
    formatChannel(program)?.let { add(PlaybackProgramInfoRow(context.getString(R.string.video_info_channel), it)) }
    formatBroadcastTime(program.startTime, program.endTime, timeFormat, zoneId, includeEndDateOnCrossDate = false)
        ?.let { add(PlaybackProgramInfoRow(context.getString(R.string.video_info_broadcast_time), it)) }
    val actualStart = program.recordedVideo.recordingStartTime.orEmpty()
    val actualEnd = program.recordedVideo.recordingEndTime.orEmpty()
    val startKnown = parseDateTime(actualStart, zoneId) != null
    val endKnown = parseDateTime(actualEnd, zoneId) != null
    val actual = when {
        startKnown && endKnown -> formatBroadcastTime(actualStart, actualEnd, timeFormat.takeUnless { it == "28H" } ?: "24H", zoneId, includeEndDateOnCrossDate = true)!!
        startKnown -> context.getString(R.string.video_info_end_missing, formatBroadcastTime(actualStart, "", timeFormat.takeUnless { it == "28H" } ?: "24H", zoneId, includeEndDateOnCrossDate = true))
        endKnown -> context.getString(R.string.video_info_start_missing, formatBroadcastTime(actualEnd, "", timeFormat.takeUnless { it == "28H" } ?: "24H", zoneId, includeEndDateOnCrossDate = true))
        else -> context.getString(R.string.video_info_not_recorded)
    }
    add(PlaybackProgramInfoRow(context.getString(R.string.video_info_actual_time), actual))
    formatDuration(program.recordedVideo.duration.takeIf { it > 0.0 } ?: program.duration)
        ?.let { add(PlaybackProgramInfoRow(context.getString(R.string.video_info_length), it)) }
    formatStatus(context, program)?.let { add(PlaybackProgramInfoRow(context.getString(R.string.video_info_status), it)) }
}

private fun formatChannel(program: RecordedProgram): String? {
    val channel = program.channel ?: return null
    return listOf(channel.name, channel.displayChannelId)
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()
        .joinToString(" ・ ")
        .ifEmpty { null }
}

private val broadcastStart12HourFormat = DateTimeFormatter.ofPattern("yyyy/MM/dd(E) a h:mm", Locale.JAPANESE)
private val broadcastStart24HourFormat = DateTimeFormatter.ofPattern("yyyy/MM/dd(E) HH:mm", Locale.JAPANESE)
private val broadcastEndTime12HourFormat = DateTimeFormatter.ofPattern("a h:mm", Locale.JAPANESE)
private val broadcastEndTime24HourFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.JAPANESE)

internal fun formatBroadcastTime(
    startTime: String,
    endTime: String,
    timeFormat: String,
    zoneId: ZoneId = ZoneId.systemDefault(),
    includeEndDateOnCrossDate: Boolean = false,
): String? {
    if (timeFormat == "28H") {
        return ProgramTimeFormatter.formatRange(startTime, endTime, timeFormat, "yyyy/MM/dd(E)", zoneId, includeEndDateOnCrossDate = includeEndDateOnCrossDate)
    }
    val is12Hour = timeFormat == "12H"
    val startFormatter = if (is12Hour) broadcastStart12HourFormat else broadcastStart24HourFormat
    val start = parseDateTime(startTime, zoneId) ?: return null
    val formattedStart = startFormatter.format(start)
    val end = parseDateTime(endTime, zoneId) ?: return formattedStart
    val crossesDate = java.time.LocalDate.from(start) != java.time.LocalDate.from(end)
    val endFormatter = when {
        includeEndDateOnCrossDate && crossesDate -> startFormatter
        is12Hour -> broadcastEndTime12HourFormat
        else -> broadcastEndTime24HourFormat
    }
    return "$formattedStart - ${endFormatter.format(end)}"
}

private fun parseDateTime(value: String, zoneId: ZoneId): java.time.temporal.TemporalAccessor? =
    runCatching { ZonedDateTime.parse(value).withZoneSameInstant(zoneId) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(value).atZoneSameInstant(zoneId) }.getOrNull()
        ?: runCatching { LocalDateTime.parse(value) }.getOrNull()
        ?: runCatching { Instant.parse(value).atZone(zoneId) }.getOrNull()

private fun formatDuration(seconds: Double): String? {
    if (!seconds.isFinite() || seconds <= 0.0) return null
    // 録画コントロールバーと同じ mm:ss / h:mm:ss 表記に統一 (分は0埋め)
    return formatPlayerDurationSeconds(seconds.toLong())
}

private fun formatStatus(context: Context, program: RecordedProgram): String? = buildList {
    if (program.isRecording || program.recordedVideo.status.equals("Recording", ignoreCase = true)) {
        add(context.getString(R.string.video_info_recording))
    }
    if (program.isPartiallyRecorded) add(context.getString(R.string.video_info_partial))
}.joinToString(" ・ ").ifEmpty { null }
