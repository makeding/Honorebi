package com.beeregg2001.komorebi.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PaidProgramTitleDecorationTest {

    private fun sampleProgram(title: String, isFree: Boolean) = Program(
        id = "prog1",
        title = title,
        description = "",
        detail = null,
        startTime = "2026-12-17T20:00:00+09:00",
        endTime = "2026-12-17T21:00:00+09:00",
        duration = 3600,
        genres = null,
        isFree = isFree,
    )

    @Test
    fun `prefixes free program on paid-program channel`() {
        val prog = sampleProgram("ニュース特番", isFree = true)
        assertEquals("[無料] ニュース特番", decorateLiveProgramTitle(prog.title, prog, hasPaidProgram = true))
    }

    @Test
    fun `does not double prefix already marked free program`() {
        val p1 = sampleProgram("[無料] ニュース特番", isFree = true)
        val p2 = sampleProgram("[無]映画", isFree = true)
        val p3 = sampleProgram("🈚アニメ", isFree = true)
        assertEquals("[無料] ニュース特番", decorateLiveProgramTitle(p1.title, p1, hasPaidProgram = true))
        assertEquals("[無]映画", decorateLiveProgramTitle(p2.title, p2, hasPaidProgram = true))
        assertEquals("🈚アニメ", decorateLiveProgramTitle(p3.title, p3, hasPaidProgram = true))
    }

    @Test
    fun `does not prefix paid program or non-paid channel`() {
        val paidProg = sampleProgram("有料映画", isFree = false)
        val freeProg = sampleProgram("一般番組", isFree = true)
        assertEquals("有料映画", decorateLiveProgramTitle(paidProg.title, paidProg, hasPaidProgram = true))
        assertEquals("一般番組", decorateLiveProgramTitle(freeProg.title, freeProg, hasPaidProgram = false))
    }
}
