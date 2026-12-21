package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.data.model.Program
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveProgramTransitionTest {
    private val tokyo = ZoneId.of("Asia/Tokyo")
    private val currentProgram = Program(
        id = "p1",
        title = "ニュース7",
        description = "",
        detail = null,
        startTime = "2026-12-20T19:00:00+09:00",
        endTime = "2026-12-20T19:30:00+09:00",
        duration = 1800,
        genres = null,
    )
    private val nextProgram = Program(
        id = "p2",
        title = "ダーウィンが来た！",
        description = "",
        detail = null,
        startTime = "2026-12-20T19:30:00+09:00",
        endTime = "2026-12-20T20:00:00+09:00",
        duration = 1800,
        genres = null,
    )

    @Test
    fun hiddenOutsideTransitionWindow() {
        val mid = Instant.parse("2026-12-20T10:15:00Z") // 19:15 JST
        assertNull(resolveProgramTransitionNotice(currentProgram, nextProgram, mid, "24H", tokyo, "次", "放送中"))

        val elevenSecondsBeforeEnd = Instant.parse("2026-12-20T10:29:49Z")
        assertNull(resolveProgramTransitionNotice(currentProgram, nextProgram, elevenSecondsBeforeEnd, "24H", tokyo, "次", "放送中"))

        val elevenSecondsAfterStart = Instant.parse("2026-12-20T10:30:11Z")
        assertNull(resolveProgramTransitionNotice(nextProgram, null, elevenSecondsAfterStart, "24H", tokyo, "次", "放送中"))
    }

    @Test
    fun showsNextProgramDuringLastTenSeconds() {
        val tenSecondsBeforeEnd = Instant.parse("2026-12-20T10:29:50Z")
        val notice = resolveProgramTransitionNotice(currentProgram, nextProgram, tenSecondsBeforeEnd, "24H", tokyo, "次", "放送中")
        assertNotNull(notice)
        assertEquals("次", notice!!.label)
        assertEquals("ダーウィンが来た！", notice.title)
        assertEquals("19:30", notice.startTimeText)
        assertTrue(notice.isNextProgram)
    }

    @Test
    fun showsCurrentProgramDuringFirstTenSecondsAfterSwitch() {
        val fiveSecondsAfterStart = Instant.parse("2026-12-20T10:30:05Z")
        val notice = resolveProgramTransitionNotice(nextProgram, null, fiveSecondsAfterStart, "24H", tokyo, "次", "放送中")
        assertNotNull(notice)
        assertEquals("放送中", notice!!.label)
        assertEquals("ダーウィンが来た！", notice.title)
        assertEquals("19:30", notice.startTimeText)
        assertFalse(notice.isNextProgram)
    }

    @Test
    fun fallsBackToFollowingWhenEpgPresentHasNotSwitchedYet() {
        val threeSecondsAfterEnd = Instant.parse("2026-12-20T10:30:03Z")
        val notice = resolveProgramTransitionNotice(currentProgram, nextProgram, threeSecondsAfterEnd, "24H", tokyo, "次", "放送中")
        assertNotNull(notice)
        assertEquals("放送中", notice!!.label)
        assertEquals("ダーウィンが来た！", notice.title)
        assertEquals("19:30", notice.startTimeText)
        assertFalse(notice.isNextProgram)
    }

    @Test
    fun returnsNullWithoutEpgOrTitles() {
        val nearEnd = Instant.parse("2026-12-20T10:29:55Z")
        assertNull(resolveProgramTransitionNotice(null, nextProgram, nearEnd, "24H", tokyo, "次", "放送中"))
        assertNull(resolveProgramTransitionNotice(currentProgram, null, nearEnd, "24H", tokyo, "次", "放送中"))
        assertNull(resolveProgramTransitionNotice(currentProgram, nextProgram.copy(title = "  "), nearEnd, "24H", tokyo, "次", "放送中"))
    }
}
