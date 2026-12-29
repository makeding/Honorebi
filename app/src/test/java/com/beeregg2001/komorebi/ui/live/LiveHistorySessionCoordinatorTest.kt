package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.media.live.LiveHistorySessionCoordinator

import com.beeregg2001.komorebi.data.model.LiveHistoryPlaybackProgress
import com.beeregg2001.komorebi.data.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveHistorySessionCoordinatorTest {
    @Test
    fun ignoresObservationsWhenNotPlayingOrMissingChannelOrNonKonomiSource() {
        var saverCreated = 0
        val saved = mutableListOf<LiveHistoryPlaybackProgress>()
        val coordinator = LiveHistorySessionCoordinator(
            createSaver = { saverCreated++; saved::add },
            checkpointIntervalMs = 10_000L,
        )

        assertFalse(
            coordinator.observe("gr27", StreamSource.KONOMITV, isPlaying = false, 1_000, 2_000, 10_000, 100_000),
        )
        assertFalse(
            coordinator.observe(null, StreamSource.KONOMITV, isPlaying = true, 1_000, 2_000, 10_000, 100_000),
        )
        assertFalse(
            coordinator.observe("gr27", StreamSource.MIRAKURUN, isPlaying = true, 1_000, 2_000, 10_000, 100_000),
        )
        assertFalse(
            coordinator.observe("gr27", StreamSource.EDCB, isPlaying = true, 1_000, 2_000, 10_000, 100_000),
        )

        assertEquals(0, saverCreated)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun checkpointsOnlyWhenMediaAdvancesAndIntervalElapsed() {
        var saverCreated = 0
        val saved = mutableListOf<LiveHistoryPlaybackProgress>()
        val coordinator = LiveHistorySessionCoordinator(
            createSaver = { saverCreated++; saved::add },
            checkpointIntervalMs = 10_000L,
        )

        // First observation establishes anchor only.
        assertFalse(
            coordinator.observe("gr27", StreamSource.KONOMITV, isPlaying = true, 30_000, 35_000, 1_000, 1_000_000),
        )
        assertEquals(1, saverCreated)
        assertTrue(saved.isEmpty())

        // Media advances before interval elapsed (1_000 -> 5_000 < 10_000) -> no save yet.
        assertTrue(
            coordinator.observe("gr27", StreamSource.KONOMITV, isPlaying = true, 31_000, 36_000, 5_000, 1_001_000),
        )
        assertTrue(saved.isEmpty())

        // Interval reached (10_000 - 0 >= 10_000) with media advance -> checkpoint saved!
        assertTrue(
            coordinator.observe("gr27", StreamSource.KONOMITV, isPlaying = true, 32_000, 37_000, 10_000, 1_006_000),
        )
        assertEquals(1, saved.size)
        assertEquals("gr27", saved[0].channel_id)
        assertEquals(997.0, saved[0].playback_time, 0.0)

        // Only 5s later -> no duplicate checkpoint.
        assertTrue(
            coordinator.observe("gr27", StreamSource.KONOMITV, isPlaying = true, 33_000, 38_000, 15_000, 1_011_000),
        )
        assertEquals(1, saved.size)

        // Stalled at same position even after interval -> no save.
        assertFalse(
            coordinator.observe("gr27", StreamSource.KONOMITV, isPlaying = true, 33_000, 38_000, 25_000, 1_021_000),
        )
        assertEquals(1, saved.size)
    }

    @Test
    fun finalSaveFlushesLastMediaObservationAndResetsForNextSession() {
        var saverCreated = 0
        val saved = mutableListOf<LiveHistoryPlaybackProgress>()
        val coordinator = LiveHistorySessionCoordinator(
            createSaver = { saverCreated++; saved::add },
            checkpointIntervalMs = 10_000L,
        )

        coordinator.observe("gr27", StreamSource.KONOMITV, isPlaying = true, 10_000, 10_000, 1_000, 1_000_000)
        coordinator.observe("gr27", StreamSource.KONOMITV, isPlaying = true, 15_000, 15_000, 6_000, 1_005_000)
        assertTrue(saved.isEmpty())

        coordinator.save(StreamSource.KONOMITV, final = true)
        assertEquals(1, saved.size)
        assertEquals(1_005.0, saved[0].playback_time, 0.0)

        // Second final save without new observation emits nothing.
        coordinator.save(StreamSource.KONOMITV, final = true)
        assertEquals(1, saved.size)

        // Next session creates a fresh saver.
        coordinator.observe("gr28", StreamSource.KONOMITV, isPlaying = true, 20_000, 20_000, 2_000, 2_000_000)
        assertEquals(2, saverCreated)
    }

    @Test
    fun nonKonomiSaveIsNoOp() {
        val saved = mutableListOf<LiveHistoryPlaybackProgress>()
        val coordinator = LiveHistorySessionCoordinator(
            createSaver = { saved::add },
            checkpointIntervalMs = 10_000L,
        )

        coordinator.observe("gr27", StreamSource.KONOMITV, isPlaying = true, 10_000, 10_000, 1_000, 1_000_000)
        coordinator.observe("gr27", StreamSource.KONOMITV, isPlaying = true, 12_000, 12_000, 3_000, 1_002_000)

        coordinator.save(StreamSource.MIRAKURUN, final = true)
        assertTrue(saved.isEmpty())

        coordinator.save(StreamSource.KONOMITV, final = false)
        assertEquals(1, saved.size)
    }
}
