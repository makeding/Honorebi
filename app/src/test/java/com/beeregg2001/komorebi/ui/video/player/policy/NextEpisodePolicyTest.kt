package com.beeregg2001.komorebi.ui.video.player.policy

import com.beeregg2001.komorebi.data.recording.normalizeQuickSeriesKey
import com.beeregg2001.komorebi.data.recording.selectNaturalEpisodePrograms
import com.beeregg2001.komorebi.data.recording.selectPreferredEpisodeRecording
import com.beeregg2001.komorebi.data.model.ArchivedComment
import com.beeregg2001.komorebi.data.model.EpgGenre
import com.beeregg2001.komorebi.data.model.RecordedChannel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextEpisodePolicyTest {
    @Test
    fun landingEligibilityAcceptsAnimeAndRejectsUnrelatedGenres() {
        assertTrue(isNextEpisodeLandingEligible(program(genres = listOf(EpgGenre("アニメ", "")))))
        assertFalse(isNextEpisodeLandingEligible(program(genres = listOf(EpgGenre("ニュース", "")))))
    }

    @Test
    fun seriesKeyRemovesSpacesAndNormalizesCase() {
        assertEquals("test番組", normalizeQuickSeriesKey(" Test　番 組 "))
    }

    @Test
    fun naturalEpisodeNavigationKeepsEntryChannelPreferenceWithoutRepeatingAnEpisode() {
        val mx = channel("NID15-SID23608", "TOKYO MX1")
        val bs11 = channel("NID4-SID211", "BS11イレブン")
        val current = program(id = 50, episodeNumber = "5", channel = mx)
        val selected = selectNaturalEpisodePrograms(
            currentProgram = current,
            candidates = listOf(
                current,
                program(id = 41, episodeNumber = "4", channel = bs11),
                program(id = 31, episodeNumber = "3", channel = bs11),
                program(id = 30, episodeNumber = "3", channel = mx),
                program(id = 20, episodeNumber = "2", channel = mx),
            ),
            preferredChannelId = mx.id,
        )

        assertEquals(listOf(50, 41, 30, 20), selected.map { it.id })
    }

    @Test
    fun fallbackChannelDoesNotReplaceTheOriginalPreference() {
        val mx = channel("NID15-SID23608", "TOKYO MX1")
        val bs11 = channel("NID4-SID211", "BS11イレブン")
        val currentFallback = program(id = 41, episodeNumber = "4", channel = bs11)
        val selected = selectNaturalEpisodePrograms(
            currentProgram = currentFallback,
            candidates = listOf(
                currentFallback,
                program(id = 31, episodeNumber = "3", channel = bs11),
                program(id = 30, episodeNumber = "3", channel = mx),
                program(id = 21, episodeNumber = "2", channel = bs11),
                program(id = 20, episodeNumber = "2", channel = mx),
            ),
            preferredChannelId = mx.id,
        )

        assertEquals(listOf(41, 30, 20), selected.map { it.id })
    }

    @Test
    fun completeRecordingWinsOverPreferredChannelPartialRecording() {
        val mx = channel("NID15-SID23608", "TOKYO MX1")
        val bs11 = channel("NID4-SID211", "BS11イレブン")
        val current = program(id = 50, episodeNumber = "5", channel = mx)

        val selected = selectNaturalEpisodePrograms(
            currentProgram = current,
            candidates = listOf(
                current,
                program(id = 40, episodeNumber = "4", channel = mx, isPartiallyRecorded = true),
                program(id = 41, episodeNumber = "4", channel = bs11),
            ),
            preferredChannelId = mx.id,
        )

        assertEquals(listOf(50, 41), selected.map { it.id })
    }

    @Test
    fun fallsBackToStartTimeWhenOnlyCurrentHasEpisodeNumber() {
        val current = program(id = 10, episodeNumber = "1", startTime = "2026-01-01T00:00:00+09:00")
        val otherNewer = program(id = 20, episodeNumber = null, startTime = "2026-01-08T00:00:00+09:00")
        val otherOlder = program(id = 5, episodeNumber = "SP", startTime = "2025-12-25T00:00:00+09:00")

        val selected = selectNaturalEpisodePrograms(
            currentProgram = current,
            candidates = listOf(current, otherNewer, otherOlder),
            preferredChannelId = null,
        )

        assertEquals(listOf(20, 10, 5), selected.map { it.id })
    }

    @Test
    fun longerPartialRecordingWinsWhenNoCompleteRecordingExists() {
        val short = program(id = 1, isPartiallyRecorded = true, recordedDuration = 600.0)
        val long = program(id = 2, isPartiallyRecorded = true, recordedDuration = 1200.0)

        assertEquals(2, selectPreferredEpisodeRecording(listOf(short, long))?.id)
    }

    @Test
    fun atxThirtyMinuteRecordingUsesFixedTwentySixMinuteTrigger() {
        val channel = RecordedChannel("CS333", serviceId = 333, displayChannelId = "CS333", type = "CS", name = "AT-X", channelNumber = "333")

        assertEquals(
            26 * 60 * 1000L,
            calculateNextEpisodeCountdownStartMs(program(channel = channel), emptyList(), 30 * 60 * 1000L)
        )
    }

    @Test
    fun cPartClusterKeepsCountdownAtTheNormalEndWindow() {
        val cPartComments = listOf(25 * 60.0, 25 * 60.0 + 10, 25 * 60.0 + 20).map { comment(it, "Cパート") }

        assertTrue(hasCPartSignal(cPartComments, 30 * 60 * 1000L))
        assertEquals(
            30 * 60 * 1000L - NEXT_EPISODE_COUNTDOWN_WINDOW_MS,
            calculateNextEpisodeCountdownStartMs(program(), cPartComments, 30 * 60 * 1000L)
        )
    }

    @Test
    fun climaxRequiresEnoughProgramCommentsAndFindsADensePeak() {
        val durationMs = 30 * 60 * 1000L
        val insufficient = List(79) { comment(60.0 + it) }
        assertEquals(null, calculateCommentClimaxCountdownStartMs(insufficient, durationMs))

        val comments = buildList {
            repeat(45) { add(comment(60.0 + it)) }
            listOf(0, 20, 40, 60, 80, 100, 140, 160, 180, 200).forEach { offset ->
                add(comment(25 * 60.0 + offset))
            }
            repeat(25) { add(comment(27 * 60.0 + (it % 9))) }
        }
        assertNotNull(calculateCommentClimaxCountdownStartMs(comments, durationMs))
    }

    private fun program(
        id: Int = 1,
        episodeNumber: String? = null,
        channel: RecordedChannel? = null,
        genres: List<EpgGenre>? = null,
        isPartiallyRecorded: Boolean = false,
        recordedDuration: Double = 30 * 60.0,
        startTime: String = "2026-01-01T00:00:00+09:00",
    ) = RecordedProgram(
        id = id,
        title = "test",
        episodeNumber = episodeNumber,
        description = "",
        startTime = startTime,
        endTime = "2026-01-01T00:30:00+09:00",
        duration = 30 * 60.0,
        isPartiallyRecorded = isPartiallyRecorded,
        channel = channel,
        recordedVideo = RecordedVideo(id, "Recorded", "/test.ts", duration = recordedDuration, containerFormat = "MPEG-TS", videoCodec = "H.264", audioCodec = "AAC"),
        genres = genres
    )

    private fun channel(id: String, name: String) = RecordedChannel(
        id = id,
        displayChannelId = id,
        type = "BS",
        name = name,
        channelNumber = "1",
    )

    private fun comment(time: Double, text: String = "comment") =
        ArchivedComment(time, text, "white", "author", "top", "medium")
}
