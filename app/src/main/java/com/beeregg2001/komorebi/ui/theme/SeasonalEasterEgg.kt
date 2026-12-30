package com.beeregg2001.komorebi.ui.theme

import java.time.LocalDate
import java.time.Month

enum class SeasonalEvent {
    NONE,
    CHRISTMAS,
    NEW_YEAR,
    SETSUBUN,
}

/**
 * 季節限定のイースターエッグ判定ヘルパー。
 */
object SeasonalEasterEgg {
    /**
     * 現在有効な季節イベントを返す。
     */
    fun currentEvent(date: LocalDate = LocalDate.now()): SeasonalEvent = when {
        isChristmasSeason(date) -> SeasonalEvent.CHRISTMAS
        isNewYearSeason(date) -> SeasonalEvent.NEW_YEAR
        isSetsubunSeason(date) -> SeasonalEvent.SETSUBUN
        else -> SeasonalEvent.NONE
    }

    /**
     * クリスマス期間 (12月24日〜26日) かどうかを返す。
     */
    fun isChristmasSeason(date: LocalDate = LocalDate.now()): Boolean {
        return date.month == Month.DECEMBER && date.dayOfMonth in 24..26
    }

    /**
     * お正月期間 (大晦日 12月31日〜松の内 1月7日) かどうかを返す。
     */
    fun isNewYearSeason(date: LocalDate = LocalDate.now()): Boolean {
        return (date.month == Month.DECEMBER && date.dayOfMonth == 31) ||
            (date.month == Month.JANUARY && date.dayOfMonth in 1..7)
    }

    /**
     * 節分期間 (2月2日〜4日) かどうかを返す。
     */
    fun isSetsubunSeason(date: LocalDate = LocalDate.now()): Boolean {
        return date.month == Month.FEBRUARY && date.dayOfMonth in 2..4
    }
}
