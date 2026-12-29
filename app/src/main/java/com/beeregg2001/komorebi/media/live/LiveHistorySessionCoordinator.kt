package com.beeregg2001.komorebi.media.live

import com.beeregg2001.komorebi.data.model.LiveHistoryPlaybackProgress
import com.beeregg2001.komorebi.data.model.StreamSource

/**
 * Coordinates live watch-history observations, periodic checkpointing, and final saves
 * for a single playback slot (main only).
 *
 * Uses [LiveHistoryTracker] so paused/stalled players never invent wall-clock progress,
 * and lazily creates a saver only after the first valid observation for a KonomiTV stream.
 */
internal class LiveHistorySessionCoordinator(
    private val createSaver: () -> ((LiveHistoryPlaybackProgress) -> Unit)?,
    private val checkpointIntervalMs: Long = DEFAULT_CHECKPOINT_INTERVAL_MS,
) {
    private val tracker = LiveHistoryTracker()
    private var saver: ((LiveHistoryPlaybackProgress) -> Unit)? = null
    private var lastCheckpointAtMs = 0L

    fun observe(
        channelId: String?,
        source: StreamSource,
        isPlaying: Boolean,
        mediaPositionMs: Long,
        bufferedPositionMs: Long,
        nowElapsedMs: Long,
        nowEpochMs: Long,
    ): Boolean {
        if (!isPlaying) return false
        if (channelId == null) return false
        if (source != StreamSource.KONOMITV) return false
        if (!tracker.hasObservation()) {
            saver = createSaver()
        }
        val advanced = tracker.observe(
            channelId = channelId,
            mediaPositionMs = mediaPositionMs,
            bufferedPositionMs = bufferedPositionMs,
            nowEpochMs = nowEpochMs,
        )
        if (advanced && nowElapsedMs - lastCheckpointAtMs >= checkpointIntervalMs) {
            save(source, final = false)
            lastCheckpointAtMs = nowElapsedMs
        }
        return advanced
    }

    /** Uses only the last media-derived observation; final saves never use exit wall-clock. */
    fun save(source: StreamSource, final: Boolean) {
        if (source != StreamSource.KONOMITV) return
        val progress = if (final) tracker.clear() else tracker.latest()
        progress?.let { saver?.invoke(it) }
        if (final) {
            saver = null
            lastCheckpointAtMs = 0L
        }
    }

    companion object {
        const val DEFAULT_CHECKPOINT_INTERVAL_MS = 10_000L
    }
}
