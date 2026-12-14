package com.beeregg2001.komorebi.ui.video.smb.subtitle

import com.beeregg2001.komorebi.ui.video.smb.SmbItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class SmbSubtitleParserTest {
    @Test
    fun parsesSrtAndAppliesShiftAndAlignment() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            {\an8}<i>Top line</i>

            2
            00:00:04.000 --> 00:00:06.000
            Line A
            Line B
        """.trimIndent()

        val cues = SmbSubtitleParser.parseSrt(srt)
        assertEquals(2, cues.size)
        assertEquals(1000L, cues[0].startMs)
        assertEquals(3500L, cues[0].endMs)
        assertEquals("Top line", cues[0].text)
        assertEquals(SmbSubtitleVerticalAlign.TOP, cues[0].verticalAlign)

        assertEquals("Line A\nLine B", cues[1].text)
        assertEquals(SmbSubtitleVerticalAlign.BOTTOM, cues[1].verticalAlign)

        // At 1500ms with 0ms shift -> first cue active
        assertEquals(listOf("Top line"), SmbSubtitleParser.activeCuesAt(cues, 1500L, 0L).map { it.text })
        // Delay by +1000ms: at 1500ms effective time is 500ms -> nothing active yet
        assertTrue(SmbSubtitleParser.activeCuesAt(cues, 1500L, 1000L).isEmpty())
        // Advance by -2500ms: at 1500ms effective time is 4000ms -> second cue active
        assertEquals(listOf("Line A\nLine B"), SmbSubtitleParser.activeCuesAt(cues, 1500L, -2500L).map { it.text })
    }

    @Test
    fun parsesAssStylesTagsAndSkipsDrawings() {
        val ass = """
            [Script Info]
            Title: Test

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, Alignment
            Style: Default,Noto Sans,48,2
            Style: TopNote,Noto Sans,36,8

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:02.50,0:00:05.00,Default,,0,0,0,,{\pos(640,900)}Hello\NWorld, with comma
            Dialogue: 0,0:00:03.00,0:00:04.00,TopNote,,0,0,0,,Top caption
            Dialogue: 0,0:00:03.00,0:00:04.00,Default,,0,0,0,,{\p1}m 0 0 l 100 100{\p0}
        """.trimIndent()

        val cues = SmbSubtitleParser.parseAss(ass)
        assertEquals(2, cues.size)
        assertEquals(2500L, cues[0].startMs)
        assertEquals(5000L, cues[0].endMs)
        assertEquals("Hello\nWorld, with comma", cues[0].text)
        assertEquals(SmbSubtitleVerticalAlign.BOTTOM, cues[0].verticalAlign)

        assertEquals("Top caption", cues[1].text)
        assertEquals(SmbSubtitleVerticalAlign.TOP, cues[1].verticalAlign)
    }

    @Test
    fun decodesShiftJisAndFormatsShiftStrings() {
        val sjisBytes = "日本語テスト".toByteArray(Charset.forName("MS932"))
        assertEquals("日本語テスト", SmbSubtitleParser.decodeBytes(sjisBytes))

        assertEquals("0.0s", formatSubtitleShift(0L))
        assertEquals("+0.3s", formatSubtitleShift(300L))
        assertEquals("-1.2s", formatSubtitleShift(-1200L))
    }

    @Test
    fun fuzzyMatchesCurrentEpisodeOnlyAndRejectsOtherEpisodes() {
        val entries = listOf(
            SmbItem("BEATLESS - S01E01.ass", "smb://nas/BEATLESS - S01E01.ass", false, 0L, 0L),
            SmbItem("BEATLESS - S01E02.ass", "smb://nas/BEATLESS - S01E02.ass", false, 0L, 0L),
            SmbItem("BEATLESS - S01E03.ass", "smb://nas/BEATLESS - S01E03.ass", false, 0L, 0L),
            SmbItem("BEATLESS - S01E01.sc.srt", "smb://nas/BEATLESS - S01E01.sc.srt", false, 0L, 0L),
        )
        val matched = SmbSubtitleMatcher.filterAndRank("BEATLESS - S01E01.mkv", entries)
        assertEquals(
            listOf("BEATLESS - S01E01.ass", "BEATLESS - S01E01.sc.srt"),
            matched.map { it.name },
        )

        val fansubEntries = listOf(
            SmbItem("BEATLESS - 01 [CHS].ass", "smb://nas/BEATLESS - 01 [CHS].ass", false, 0L, 0L),
            SmbItem("BEATLESS - 02 [CHS].ass", "smb://nas/BEATLESS - 02 [CHS].ass", false, 0L, 0L),
        )
        val fansubMatched = SmbSubtitleMatcher.filterAndRank("[SweetSub][BEATLESS][01][1080p][HEVC].mkv", fansubEntries)
        assertEquals(listOf("BEATLESS - 01 [CHS].ass"), fansubMatched.map { it.name })
    }
}
