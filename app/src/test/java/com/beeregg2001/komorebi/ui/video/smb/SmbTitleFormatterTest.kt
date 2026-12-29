package com.beeregg2001.komorebi.ui.video.smb

import com.beeregg2001.komorebi.data.smb.SmbTitleFormatter
import com.beeregg2001.komorebi.data.smb.SmbTitleMode
import org.junit.Assert.assertEquals
import org.junit.Test

class SmbTitleFormatterTest {
    @Test
    fun formatsFriendlyTitlesAndPreservesRawMode() {
        assertEquals("BaBuKa 第1話", SmbTitleFormatter.formatTitle("01.mkv", path = "smb://nas/media/BaBuKa/01.mkv"))
        assertEquals("作品+名 第2話", SmbTitleFormatter.formatTitle("02.mp4", path = "smb://nas/media/%E4%BD%9C%E5%93%81+%E5%90%8D/02.mp4"))
        assertEquals("01.mkv", SmbTitleFormatter.formatTitle("01.mkv", SmbTitleMode.RAW, "smb://nas/media/BaBuKa/01.mkv"))
        assertEquals(
            "BEATLESS 第1期 第1話",
            SmbTitleFormatter.formatTitle("BEATLESS - S01E01.mkv", SmbTitleMode.FRIENDLY),
        )
        assertEquals(
            "High School DxD New 第2期 第12話",
            SmbTitleFormatter.formatTitle("High School DxD New - S02E12.mp4", SmbTitleMode.FRIENDLY),
        )
        assertEquals(
            "A Good Librarian Like a Good Shepherd OVA1",
            SmbTitleFormatter.formatTitle("A Good Librarian Like a Good Shepherd - OVA1.mp4", SmbTitleMode.FRIENDLY),
        )
        assertEquals(
            "Seitokai Yakuindomo 2 第3話",
            SmbTitleFormatter.formatTitle("Seitokai Yakuindomo 2 - 03 [Ma10p_1080p][x265_2flac].mkv", SmbTitleMode.FRIENDLY),
        )
        assertEquals(
            "BEATLESS - S01E01.mkv",
            SmbTitleFormatter.formatTitle("BEATLESS - S01E01.mkv", SmbTitleMode.RAW),
        )
    }
}
