package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.data.model.ChapterInfo
import com.beeregg2001.komorebi.data.model.CmSkipMode
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class RecordedEndTimeTest {
    private val context: android.content.Context get() = org.robolectric.RuntimeEnvironment.getApplication()
    private val now = ZonedDateTime.parse("2026-09-13T23:30:00+09:00[Asia/Tokyo]")

    @Test fun endTimeUsesRemainingDurationAndSpeedAndMarksMidnight() {
        assertEquals("翌日 00:30 終了予定", recordedEndTimeLabel(context, now, "24H", 0, 3_600_000, 1f))
        assertEquals("翌日 午前 12:00 終了予定", recordedEndTimeLabel(context, now, "12H", 0, 3_600_000, 2f))
        assertEquals("23:50 終了予定", recordedEndTimeLabel(context, now, "24H", 2_400_000, 3_600_000, 1f))
        assertEquals("9/15 23:30 終了予定", recordedEndTimeLabel(context, now, "24H", 0, 172_800_000, 1f))
    }

    @Test fun stationaryPositionStillEstimatesFromCurrentTime() {
        assertEquals("翌日 00:31 終了予定", recordedEndTimeLabel(context, now.plusMinutes(1), "24H", 0, 3_600_000, 1f))
        assertEquals("翌日 00:30 終了予定", recordedEndTimeLabel(context, now.plusMinutes(1), "24H", 60_000, 3_600_000, 1f))
    }

    @Test fun invalidAndFinishedMediaHaveHonestLabels() {
        assertEquals("終了時刻未定", recordedEndTimeLabel(context, now, "24H", 0, 0, 1f))
        for (speed in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            assertEquals("終了時刻未定", recordedEndTimeLabel(context, now, "24H", 0, 1000, speed))
        }
        assertEquals("再生終了", recordedEndTimeLabel(context, now, "24H", 1000, 1000, 1f))
    }

    @Test fun autoCmSkipExcludesRemainingCmSectionsWhileOffAndManualKeepFullDuration() {
        val chapters = listOf(
            ChapterInfo(startTimeMs = 0L, endTimeMs = 600_000L, isCm = false),
            ChapterInfo(startTimeMs = 600_000L, endTimeMs = 900_000L, isCm = true),
            ChapterInfo(startTimeMs = 900_000L, endTimeMs = 2_400_000L, isCm = false),
            ChapterInfo(startTimeMs = 2_400_000L, endTimeMs = 2_700_000L, isCm = true),
            ChapterInfo(startTimeMs = 2_700_000L, endTimeMs = 3_600_000L, isCm = false),
        )
        assertEquals(
            "翌日 00:30 終了予定",
            recordedEndTimeLabel(context, now, "24H", 0L, 3_600_000L, 1f, CmSkipMode.OFF, chapters),
        )
        assertEquals(
            "翌日 00:30 終了予定",
            recordedEndTimeLabel(context, now, "24H", 0L, 3_600_000L, 1f, CmSkipMode.MANUAL, chapters),
        )
        assertEquals(
            "翌日 00:20 終了予定",
            recordedEndTimeLabel(context, now, "24H", 0L, 3_600_000L, 1f, CmSkipMode.AUTO, chapters),
        )
        assertEquals(
            "23:55 終了予定",
            recordedEndTimeLabel(context, now, "24H", 0L, 3_600_000L, 2f, CmSkipMode.AUTO, chapters),
        )
        // Inside the first CM section: only the remaining tail of this CM and the second CM are skipped.
        assertEquals(
            "翌日 00:10 終了予定",
            recordedEndTimeLabel(context, now, "24H", 720_000L, 3_600_000L, 1f, CmSkipMode.AUTO, chapters),
        )
    }

    @Test fun autoCmSkipIgnoresMarkersMergesOverlapsAndClampsBounds() {
        val chapters = listOf(
            ChapterInfo(startTimeMs = 0L, endTimeMs = 600_000L, isCm = true, isMarkerOnly = true),
            ChapterInfo(startTimeMs = 300_000L, endTimeMs = 720_000L, isCm = true),
            ChapterInfo(startTimeMs = 600_000L, endTimeMs = 900_000L, isCm = true),
            ChapterInfo(startTimeMs = 3_300_000L, endTimeMs = 4_200_000L, isCm = true),
        )
        // CM intervals in [0, 3_600_000] merge to [300_000, 900_000] (10m) + [3_300_000, 3_600_000] (5m) = 15m.
        assertEquals(2_700_000L, remainingRecordedPlayMs(0L, 3_600_000L, CmSkipMode.AUTO, chapters))
        assertEquals(
            "翌日 00:15 終了予定",
            recordedEndTimeLabel(context, now, "24H", 0L, 3_600_000L, 1f, CmSkipMode.AUTO, chapters),
        )
        // Already inside trailing CM extending to duration end: 0ms playable remaining, not marked finished.
        assertEquals(
            "23:30 終了予定",
            recordedEndTimeLabel(context, now, "24H", 3_400_000L, 3_600_000L, 1f, CmSkipMode.AUTO, chapters),
        )
    }
}
