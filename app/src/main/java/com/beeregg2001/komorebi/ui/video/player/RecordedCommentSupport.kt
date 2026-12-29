package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.data.model.ArchivedComment
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.Program
import com.beeregg2001.komorebi.data.model.RecordedProgram
import java.time.OffsetDateTime
import org.json.JSONObject

internal const val PLAYBACK_END_FALLBACK_WINDOW_MS = 10_000L
internal const val PLAYBACK_END_FALLBACK_GRACE_MS = 750L
internal const val CHASE_PLAYBACK_TARGET_LIVE_OFFSET_MS = 30_000L
internal const val CHASE_PLAYBACK_MIN_LIVE_OFFSET_MS = 20_000L
internal const val CHASE_PLAYBACK_MAX_LIVE_OFFSET_MS = 60_000L
internal const val CHASE_PLAYBACK_PLAYLIST_REFRESH_INTERVAL_MS = 45_000L
internal const val CHASE_PLAYBACK_REFRESH_BUFFER_THRESHOLD_MS = 6_000L
internal const val QUICK_MENU_REFRESH_DEBOUNCE_MS = 2_500L
internal const val ACTIVE_PLAYBACK_STATE_POLL_MS = 250L
internal const val IDLE_PLAYBACK_STATE_POLL_MS = 1_000L
internal const val WATCH_HISTORY_CHECKPOINT_INTERVAL_MS = 15_000L
internal const val RAW_MMTS_SEEK_DEBOUNCE_MS = 300L
internal const val RAW_MMTS_SEEK_MIN_SETTLE_MS = 150L
internal const val RAW_MMTS_SEEK_SETTLE_TIMEOUT_MS = 15_000L

internal fun RecordedProgram.toDataBroadcastingChannel(): Channel {
    val recordedChannel = channel
    return Channel(
        id = recordedChannel?.id ?: "recorded-$id",
        displayChannelId = recordedChannel?.displayChannelId.orEmpty(),
        name = recordedChannel?.name ?: title,
        channelNumber = recordedChannel?.channelNumber.orEmpty(),
        networkId = recordedChannel?.networkId?.toLong() ?: 0L,
        serviceId = recordedChannel?.serviceId?.toLong() ?: 0L,
        transportStreamId = 0L,
        type = recordedChannel?.type ?: "BS4K",
        isWatchable = true,
        isDisplay = true,
        programPresent = Program(
            id = id.toString(), title = title, description = description, detail = detail,
            startTime = startTime, endTime = endTime,
            duration = recordedVideo.duration.toInt().coerceAtLeast(0), genres = null,
            videoResolution = null
        ),
        programFollowing = null,
        remocon_Id = 0
    )
}

internal fun ArchivedComment.stableCommentKey(): String =
    "$time:$author:$type:$size:$color:$text"

internal fun appendUniqueArchivedComments(
    target: MutableList<ArchivedComment>,
    knownKeys: MutableSet<String>,
    candidates: List<ArchivedComment>
) {
    if (candidates.isEmpty()) return
    val newComments = candidates
        .asSequence()
        .filter { knownKeys.add(it.stableCommentKey()) }
        .sortedBy { it.time }
        .toList()
    if (newComments.isEmpty()) return

    if (target.isEmpty() || target.last().time <= newComments.first().time) {
        target.addAll(newComments)
    } else {
        val mergedComments = (target + newComments).sortedBy { it.time }
        target.clear()
        target.addAll(mergedComments)
    }
}

internal fun RecordedProgram.recordingStartUnixOrNull(): Long? =
    runCatching { OffsetDateTime.parse(recordedVideo.recordingStartTime).toEpochSecond() }.getOrNull()

private val chaseCommandCommentRegex = Regex("^/[a-z][a-z0-9_-]*(?:\\s|$).*")

internal fun parseChaseWsArchivedComment(jsonText: String, recordingStartUnix: Long): ArchivedComment? =
    runCatching {
        val chat = JSONObject(jsonText).optJSONObject("chat") ?: return null
        val content = chat.optString("content", "")
        if (content.isBlank() || chat.optString("deleted") == "1") return null
        if (
            content.startsWith("/") &&
            content.matches(chaseCommandCommentRegex) &&
            chat.optString("premium") == "3"
        ) {
            return null
        }
        var color = "#FFEAEA"
        var position = "right"
        var size = "medium"
        chat.optString("mail", "")
            .replace("184", "")
            .split(" ")
            .forEach { command ->
                getCommentColor(command)?.let { color = it }
                getCommentPosition(command)?.let { position = it }
                getCommentSize(command)?.let { size = it }
            }
        val chatDate = chat.optString("date").toDoubleOrNull() ?: return null
        val chatDateUsec = chat.optString("date_usec", "0").toDoubleOrNull() ?: return null
        val commentTime = (chatDate - recordingStartUnix) + (chatDateUsec / 1_000_000.0)
        if (commentTime < -5.0) return null
        ArchivedComment(
            time = commentTime.coerceAtLeast(0.0),
            text = content,
            color = color,
            author = chat.optString("user_id", "").removePrefix("nicolive:"),
            type = position,
            size = size
        )
    }.getOrNull()

private fun getCommentColor(command: String): String? = when {
    command.matches(Regex("^#[0-9A-Fa-f]{6}$")) -> command
    else -> when (command) {
    "white" -> "#FFEAEA"
    "red" -> "#F02840"
    "pink" -> "#FD7E80"
    "orange" -> "#FDA708"
    "yellow" -> "#FFE133"
    "green" -> "#64DD17"
    "cyan" -> "#00D4F5"
    "blue" -> "#4763FF"
    "purple" -> "#D500F9"
    "black" -> "#1E1310"
    "niconicowhite", "white2" -> "#CCCC99"
    "truered", "red2" -> "#CC0033"
    "pink2" -> "#FF33CC"
    "passionorange", "orange2" -> "#FF6600"
    "madyellow", "yellow2" -> "#999900"
    "elementalgreen", "green2" -> "#00CC66"
    "cyan2" -> "#00CCCC"
    "marineblue", "blue2" -> "#3399FF"
    "nobleviolet", "purple2" -> "#6633CC"
    "black2" -> "#666666"
    else -> null
    }
}

private fun getCommentPosition(command: String): String? = when (command) {
    "ue" -> "top"
    "naka" -> "right"
    "shita" -> "bottom"
    else -> null
}

private fun getCommentSize(command: String): String? = when (command) {
    "big" -> "big"
    "medium" -> "medium"
    "small" -> "small"
    else -> null
}
