package com.beeregg2001.komorebi.ui.theme

import java.time.LocalDate
import java.time.Month

/**
 * 季節限定のイースターエッグ判定ヘルパー。
 */
object SeasonalEasterEgg {
    /**
     * クリスマス期間 (12月24日〜26日) かどうかを返す。
     */
    fun isChristmasSeason(date: LocalDate = LocalDate.now()): Boolean {
        return date.month == Month.DECEMBER && date.dayOfMonth in 24..26
    }
}
