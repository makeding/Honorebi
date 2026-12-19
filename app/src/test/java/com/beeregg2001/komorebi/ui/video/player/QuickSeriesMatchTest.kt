package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickSeriesMatchTest {
    @Test
    fun sameSeriesIdMatchesEvenWhenNormalizedTitlesDiffer() {
        val current = program(
            id = 1,
            seriesId = 42,
            seriesName = null,
            title = "作品タイトル 第1話[新]",
            startTime = "2026-01-01T00:00:00+09:00",
        )
        val sameSeriesDifferentTitle = program(
            id = 2,
            seriesId = 42,
            seriesName = null,
            title = "別表記・総集編スペシャル[終]",
            startTime = "2026-01-08T00:00:00+09:00",
        )
        val differentSeriesSameTitle = program(
            id = 3,
            seriesId = 99,
            seriesName = null,
            title = "作品タイトル 第2話",
            startTime = "2026-01-15T00:00:00+09:00",
        )

        val result = buildRecordedSeriesQuickPrograms(
            currentProgram = current,
            recentRecordings = listOf(sameSeriesDifferentTitle, differentSeriesSameTitle),
        )

        assertEquals(listOf(2, 1), result.map { it.id })
    }

    @Test
    fun fallsBackToTitleMatchingWhenSeriesIdMissing() {
        val current = program(
            id = 1,
            seriesId = 42,
            seriesName = null,
            title = "テストアニメ 第1話",
            startTime = "2026-01-01T00:00:00+09:00",
        )
        val localWithoutSeriesId = program(
            id = 2,
            seriesId = null,
            seriesName = null,
            title = "テストアニメ 第2話",
            startTime = "2026-01-08T00:00:00+09:00",
        )
        val unrelated = program(
            id = 3,
            seriesId = null,
            seriesName = null,
            title = "別の番組 第1話",
            startTime = "2026-01-15T00:00:00+09:00",
        )

        val result = buildRecordedSeriesQuickPrograms(
            currentProgram = current,
            recentRecordings = listOf(localWithoutSeriesId, unrelated),
        )

        assertEquals(listOf(2, 1), result.map { it.id })
    }

    private fun program(
        id: Int,
        seriesId: Int?,
        seriesName: String?,
        title: String,
        startTime: String,
    ) = RecordedProgram(
        id = id,
        seriesId = seriesId,
        seriesName = seriesName,
        title = title,
        description = "",
        startTime = startTime,
        endTime = "2026-01-01T00:30:00+09:00",
        duration = 1800.0,
        isPartiallyRecorded = false,
        channel = null,
        recordedVideo = RecordedVideo(
            id = id,
            status = "Recorded",
            filePath = "/test_$id.ts",
            duration = 1800.0,
            containerFormat = "MPEG-TS",
            videoCodec = "H.264",
            audioCodec = "AAC",
        ),
    )
}
