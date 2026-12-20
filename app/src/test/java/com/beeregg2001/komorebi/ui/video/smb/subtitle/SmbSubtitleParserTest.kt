package com.beeregg2001.komorebi.ui.video.smb.subtitle

import com.beeregg2001.komorebi.ui.video.smb.SmbItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

    @Test
    fun parsesAssVerticalStylesRotationFormattingAndPosition() {
        val ass = """
            [Script Info]
            PlayResX: 1920
            PlayResY: 1080

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, OutlineColour, Bold, Italic, Underline, StrikeOut, Angle, Alignment
            Style: Default,Noto Sans CJK JP,60,&H00FFFFFF,&H00000000,0,0,0,0,0,2
            Style: Vertical,@Source Han Sans JP,72,&H00FFFFFF,&H00000000,-1,0,0,0,0,6

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:04.00,Vertical,,0,0,0,,{\frz-90\pos(1728,540)}縦書きテスト
            Dialogue: 0,0:00:02.00,0:00:05.00,Default,,0,0,0,,{\an7\b1\i1\u1\s1\c&H0000FF&\frz15\fs90}斜め注釈
            Dialogue: 0,0:00:03.00,0:00:06.00,Default,,0,0,0,,{\fn@MS Gothic\frz270}看板
        """.trimIndent()

        val cues = SmbSubtitleParser.parseAss(ass)
        assertEquals(3, cues.size)

        val vertical = cues[0]
        assertTrue(vertical.isVertical)
        assertEquals(0f, vertical.rotationZDeg, 0.01f)
        assertTrue(vertical.isBold)
        assertEquals(SmbSubtitleVerticalAlign.MIDDLE, vertical.verticalAlign)
        assertEquals(SmbSubtitleHorizontalAlign.RIGHT, vertical.horizontalAlign)
        assertEquals(1.2f, vertical.fontScale, 0.01f)
        assertNotNull(vertical.posXFraction)
        assertEquals(0.9f, vertical.posXFraction!!, 0.01f)
        assertEquals(0.5f, vertical.posYFraction!!, 0.01f)

        val styled = cues[1]
        assertFalse(styled.isVertical)
        assertEquals(SmbSubtitleVerticalAlign.TOP, styled.verticalAlign)
        assertEquals(SmbSubtitleHorizontalAlign.LEFT, styled.horizontalAlign)
        assertTrue(styled.isBold)
        assertTrue(styled.isItalic)
        assertTrue(styled.isUnderline)
        assertTrue(styled.isStrikeOut)
        assertEquals(0xFFFF0000.toInt(), styled.primaryColorArgb)
        assertEquals(15f, styled.rotationZDeg, 0.01f)
        assertEquals(1.5f, styled.fontScale, 0.01f)

        val inlineVertical = cues[2]
        assertTrue(inlineVertical.isVertical)
        assertEquals(0f, inlineVertical.rotationZDeg, 0.01f)
        assertEquals("看板", inlineVertical.text)
    }

    @Test
    fun parsesVttAndSrtInlineFormattingAndLegacySsaAlignment() {
        val vtt = """
            WEBVTT

            NOTE comment block

            00:01.000 --> 00:03.500 align:start
            <b>Hello</b> <font color="#FFCC00">World</font>

            01:02:03.250 --> 01:02:05.000 align:end
            <i>Right line</i>
        """.trimIndent()

        assertTrue(SmbSubtitleParser.isSupportedSubtitleFile("episode01.vtt"))
        val vttCues = SmbSubtitleParser.parseVtt(vtt)
        assertEquals(2, vttCues.size)
        assertEquals(1000L, vttCues[0].startMs)
        assertEquals("Hello World", vttCues[0].text)
        assertEquals(SmbSubtitleHorizontalAlign.LEFT, vttCues[0].horizontalAlign)
        assertTrue(vttCues[0].isBold)
        assertEquals(0xFFFFCC00.toInt(), vttCues[0].primaryColorArgb)
        assertEquals(SmbSubtitleHorizontalAlign.RIGHT, vttCues[1].horizontalAlign)
        assertTrue(vttCues[1].isItalic)

        val ssa = """
            [V4 Styles]
            Format: Name, Fontname, Fontsize, Alignment
            Style: TopRight,Arial,36,7

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:00.00,0:00:02.00,TopRight,,0,0,0,,Legacy note
        """.trimIndent()
        val ssaCues = SmbSubtitleParser.parseAss(ssa)
        assertEquals(1, ssaCues.size)
        assertEquals(SmbSubtitleVerticalAlign.TOP, ssaCues[0].verticalAlign)
        assertEquals(SmbSubtitleHorizontalAlign.RIGHT, ssaCues[0].horizontalAlign)
    }
}
