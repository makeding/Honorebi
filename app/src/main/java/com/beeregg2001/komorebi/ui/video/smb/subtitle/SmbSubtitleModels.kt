package com.beeregg2001.komorebi.ui.video.smb.subtitle

import java.util.Locale

enum class SmbSubtitleSourceType(val badge: String) {
    EMBEDDED("内蔵"),
    EXTERNAL_ASS("外掛 ASS"),
    EXTERNAL_SRT("外掛 SRT"),
    EXTERNAL_VTT("外掛 VTT"),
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

enum class SmbSubtitleStyle(val key: String, val label: String) {
    PLAIN("PLAIN", "シンプル（縁なし）"),
    OUTLINE("OUTLINE", "枠線あり"),
    ARIB("ARIB", "ARIB 風（半透明）"),
    SYSTEM("SYSTEM", "システム設定に従う"),
    BOX("BOX", "背景ボックス");

    fun next(): SmbSubtitleStyle = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromKey(key: String?): SmbSubtitleStyle =
            entries.firstOrNull { it.key == key } ?: OUTLINE
    }
}

enum class SmbSubtitleSize(val key: String, val label: String, val fontSizeSp: Int, val lineHeightSp: Int) {
    SMALL("SMALL", "小", 22, 30),
    MEDIUM("MEDIUM", "標準", 26, 34),
    LARGE("LARGE", "大", 32, 42),
    XLARGE("XLARGE", "特大", 40, 52);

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
