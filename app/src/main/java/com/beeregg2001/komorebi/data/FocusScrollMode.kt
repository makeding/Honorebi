package com.beeregg2001.komorebi.data

enum class FocusScrollMode(val label: String) {
    SAFE_MARGIN("スマート（画面内は維持）"),
    HYBRID_PIVOT("ハイブリッド（先頭固定＋下段追従）"),
    SYSTEM_DEFAULT("標準（常に30%位置へ追従）");

    companion object {
        fun fromPreference(value: String?): FocusScrollMode =
            entries.firstOrNull { it.name == value } ?: SAFE_MARGIN
    }
}
