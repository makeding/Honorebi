package com.beeregg2001.komorebi.ui.video.smb.subtitle

import java.util.Locale
import com.beeregg2001.komorebi.R

enum class SmbSubtitleSourceType(val badge: Int) {
    EMBEDDED(R.string.video_subtitle_embedded),
    EXTERNAL_ASS(R.string.video_subtitle_external_ass),
    EXTERNAL_SRT(R.string.video_subtitle_external_srt),
    EXTERNAL_VTT(R.string.video_subtitle_external_vtt),
}

enum class SmbSubtitleVerticalAlign {
    TOP,
    MIDDLE,
    BOTTOM,
}

enum class SmbSubtitleHorizontalAlign {
    LEFT,
    CENTER,
    RIGHT,
}

enum class SmbSubtitleStyle(val key: String, val label: Int, val fontScale: Float = 1f) {
    PLAIN("PLAIN", R.string.video_subtitle_style_plain),
    OUTLINE("OUTLINE", R.string.video_subtitle_style_outline),
    ARIB("ARIB", R.string.video_subtitle_style_arib, fontScale = 1.35f),
    SYSTEM("SYSTEM", R.string.video_subtitle_style_system),
    BOX("BOX", R.string.video_subtitle_style_box);

    fun next(): SmbSubtitleStyle = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromKey(key: String?): SmbSubtitleStyle =
            entries.firstOrNull { it.key == key } ?: OUTLINE
    }
}

enum class SmbSubtitleSize(val key: String, val label: Int, val fontSizeSp: Int, val lineHeightSp: Int) {
    SMALL("SMALL", R.string.video_subtitle_size_small, 22, 30),
    MEDIUM("MEDIUM", R.string.video_subtitle_size_medium, 26, 34),
    LARGE("LARGE", R.string.video_subtitle_size_large, 32, 42),
    XLARGE("XLARGE", R.string.video_subtitle_size_xlarge, 40, 52);

    fun next(): SmbSubtitleSize = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromKey(key: String?): SmbSubtitleSize =
            entries.firstOrNull { it.key == key } ?: MEDIUM
    }
}

data class SmbSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val verticalAlign: SmbSubtitleVerticalAlign = SmbSubtitleVerticalAlign.BOTTOM,
    val horizontalAlign: SmbSubtitleHorizontalAlign = SmbSubtitleHorizontalAlign.CENTER,
    val primaryColorArgb: Int? = null,
    val outlineColorArgb: Int? = null,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikeOut: Boolean = false,
    val isVertical: Boolean = false,
    val rotationZDeg: Float = 0f,
    val fontScale: Float = 1f,
    val posXFraction: Float? = null,
    val posYFraction: Float? = null,
)

data class SmbSubtitleTrack(
    val id: String,
    val label: String,
    val sourceType: SmbSubtitleSourceType,
    val path: String? = null,
    val embeddedGroupIndex: Int = -1,
    val embeddedTrackIndex: Int = -1,
    val cues: List<SmbSubtitleCue> = emptyList(),
    val assData: ByteArray? = null,
)

fun formatSubtitleShift(shiftMs: Long): String {
    if (shiftMs == 0L) return "0.0s"
    val sign = if (shiftMs > 0L) "+" else "-"
    val seconds = kotlin.math.abs(shiftMs) / 1000.0
    return String.format(Locale.US, "%s%.1fs", sign, seconds)
}
