package com.beeregg2001.komorebi.ui.video.smb.subtitle

import java.util.Locale

enum class SmbSubtitleSourceType(val badge: String) {
    EMBEDDED("内蔵"),
    EXTERNAL_ASS("外掛 ASS"),
    EXTERNAL_SRT("外掛 SRT"),
}

enum class SmbSubtitleVerticalAlign {
    TOP,
    MIDDLE,
    BOTTOM,
}

data class SmbSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val verticalAlign: SmbSubtitleVerticalAlign = SmbSubtitleVerticalAlign.BOTTOM,
)

data class SmbSubtitleTrack(
    val id: String,
    val label: String,
    val sourceType: SmbSubtitleSourceType,
    val path: String? = null,
    val embeddedGroupIndex: Int = -1,
    val embeddedTrackIndex: Int = -1,
    val cues: List<SmbSubtitleCue> = emptyList(),
)

fun formatSubtitleShift(shiftMs: Long): String {
    if (shiftMs == 0L) return "0.0s"
    val sign = if (shiftMs > 0L) "+" else "-"
    val seconds = kotlin.math.abs(shiftMs) / 1000.0
    return String.format(Locale.US, "%s%.1fs", sign, seconds)
}
