package com.beeregg2001.komorebi.data.repository.jellyfin

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import org.junit.Assert.assertEquals
import org.junit.Test

class JellyfinVodMergePolicyTest {

    private fun sampleRecorded(
        id: Int,
        title: String,
        filePath: String = "/recordings/$id.ts",
        durationSec: Double = 1440.0,
        seriesName: String? = null,
        episodeNumber: String? = null,
        subtitle: String? = null,
    ): RecordedProgram = RecordedProgram(
        id = id,
        title = title,
        seriesName = seriesName,
        episodeNumber = episodeNumber,
        subtitle = subtitle,
        description = "",
        startTime = "2026-04-01T00:00:00+09:00",
        endTime = "2026-04-01T00:24:00+09:00",
        duration = durationSec,
        isPartiallyRecorded = false,
        recordedVideo = RecordedVideo(
            id = id,
            status = "Recorded",
            filePath = filePath,
            duration = durationSec,
            containerFormat = "MPEG-TS",
            videoCodec = "H.264",
            audioCodec = "AAC",
        ),
    )

    private fun sampleJellyfin(
        id: String,
        name: String,
        type: String = JellyfinVodItem.TYPE_VIDEO,
        durationSec: Double = 1440.0,
        seriesName: String? = null,
        indexNumber: Int? = null,
        path: String? = null,
    ): JellyfinVodItem = JellyfinVodItem(
        id = id,
        name = name,
        type = type,
        runTimeTicks = (durationSec * 10_000_000.0).toLong(),
        seriesName = seriesName,
        indexNumber = indexNumber,
        path = path,
    )

    @Test
    fun filterDuplicateJellyfinItems_suppressesMatchingFilePathAndFilenameStem() {
        val recorded = listOf(
            sampleRecorded(
                id = 1,
                title = "ニュース7",
                filePath = "/mnt/recorded/20260401_1900_NHK_News7.ts",
            ),
            sampleRecorded(
                id = 2,
                title = "ドキュメント",
                filePath = "C:\\Recordings\\20260402_doc_special.ts",
            ),
        )
        val jellyfin = listOf(
            sampleJellyfin(
                id = "jf-path-match",
                name = "NHK News",
                path = "/mnt/recorded/20260401_1900_NHK_News7.ts",
                durationSec = 1800.0,
            ),
            sampleJellyfin(
                id = "jf-stem-match",
                name = "Document Special",
                path = "/media/tv/20260402_doc_special.mp4",
                durationSec = 3600.0,
            ),
            sampleJellyfin(
                id = "jf-name-stem-match",
                name = "20260402_doc_special",
                path = null,
                durationSec = 3600.0,
            ),
            sampleJellyfin(
                id = "jf-keep",
                name = "Other Movie",
                type = JellyfinVodItem.TYPE_MOVIE,
                path = "/media/movies/other_movie.mkv",
                durationSec = 5400.0,
            ),
        )

        val filtered = JellyfinVodMergePolicy.filterDuplicateJellyfinItems(jellyfin, recorded)
        assertEquals(listOf("jf-keep"), filtered.map { it.id })
    }

    @Test
    fun filterDuplicateJellyfinItems_suppressesByNormalizedTitleAndCloseDuration() {
        val recorded = listOf(
            sampleRecorded(
                id = 10,
                title = "TVアニメ『葬送のフリーレン』 第1話「冒険の終わり」[字]",
                seriesName = "葬送のフリーレン",
                episodeNumber = "第1話",
                subtitle = "冒険の終わり",
                durationSec = 1440.0,
            ),
        )
        val jellyfin = listOf(
            sampleJellyfin(
                id = "jf-ep1",
                name = "冒険の終わり",
                type = JellyfinVodItem.TYPE_EPISODE,
                seriesName = "葬送のフリーレン",
                indexNumber = 1,
                durationSec = 1448.0, // within 15s
            ),
            sampleJellyfin(
                id = "jf-ep2",
                name = "別に魔法じゃなくたって…",
                type = JellyfinVodItem.TYPE_EPISODE,
                seriesName = "葬送のフリーレン",
                indexNumber = 2,
                durationSec = 1440.0, // same duration & series, different episode
            ),
        )

        val filtered = JellyfinVodMergePolicy.filterDuplicateJellyfinItems(jellyfin, recorded)
        assertEquals(listOf("jf-ep2"), filtered.map { it.id })
    }

    @Test
    fun filterDuplicateJellyfinItems_doesNotMergeDistinctMoviesOrDifferentDurations() {
        val recorded = listOf(
            sampleRecorded(
                id = 20,
                title = "君の名は。[字]",
                durationSec = 6400.0,
            ),
            sampleRecorded(
                id = 21,
                title = "スペシャル特番",
                durationSec = 3600.0,
            ),
        )
        val jellyfin = listOf(
            sampleJellyfin(
                id = "jf-other-movie",
                name = "天気の子",
                type = JellyfinVodItem.TYPE_MOVIE,
                durationSec = 6405.0,
            ),
            sampleJellyfin(
                id = "jf-different-duration",
                name = "スペシャル特番",
                type = JellyfinVodItem.TYPE_VIDEO,
                durationSec = 3640.0, // 40s difference > 15s
            ),
            sampleJellyfin(
                id = "jf-series-container",
                name = "スペシャル特番",
                type = JellyfinVodItem.TYPE_SERIES,
                durationSec = 0.0,
            ),
        )

        val filtered = JellyfinVodMergePolicy.filterDuplicateJellyfinItems(jellyfin, recorded)
        assertEquals(
            listOf("jf-other-movie", "jf-different-duration", "jf-series-container"),
            filtered.map { it.id },
        )
    }
}
