package com.beeregg2001.komorebi.data.model

data class ChapterInfo(
    val startTimeMs: Long,
    val endTimeMs: Long,
    val isCm: Boolean,
    val isMarkerOnly: Boolean = false, // trueなら「区間」ではなく「点（マーカー）」として扱う
    val label: String = ""             // UIに表示するチャプター名（例: "Aパート", "oxA" など）
)
