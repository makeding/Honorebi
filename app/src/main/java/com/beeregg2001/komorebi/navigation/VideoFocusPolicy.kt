package com.beeregg2001.komorebi.navigation

/**
 * Keeps the Video tab's restore decision independent from Compose attachment.
 * The caller scrolls the owning row before requesting the keyed card.
 */
internal enum class VideoBannerFocus { RECORDINGS, ON_AIR, SMB, JELLYFIN }

internal enum class VideoFocusRow { RECENT, HISTORY, JELLYFIN }

internal data class VideoCardFocus(
    val row: VideoFocusRow,
    val programId: String,
)

internal object VideoFocusPolicy {
    /**
     * Playback returns follow the program that was actually playing when Back
     * was pressed.  A card's old row is intentionally ignored here: a program
     * which appears in both rows returns to Recent first, then Continue
     * Watching.  That makes A -> B playback restore B, rather than A's origin.
     */
    fun playerReturnTarget(
        playedProgramId: String?,
        recentProgramIds: List<String>,
        historyProgramIds: List<String>,
        jellyfinItemIds: List<String> = emptyList(),
    ): VideoCardFocus? {
        if (playedProgramId != null && playedProgramId in recentProgramIds) {
            return VideoCardFocus(VideoFocusRow.RECENT, playedProgramId)
        }
        if (playedProgramId != null && playedProgramId in historyProgramIds) {
            return VideoCardFocus(VideoFocusRow.HISTORY, playedProgramId)
        }
        if (playedProgramId != null && playedProgramId in jellyfinItemIds) {
            return VideoCardFocus(VideoFocusRow.JELLYFIN, playedProgramId)
        }
        return historyProgramIds.firstOrNull()?.let { VideoCardFocus(VideoFocusRow.HISTORY, it) }
            ?: recentProgramIds.firstOrNull()?.let { VideoCardFocus(VideoFocusRow.RECENT, it) }
            ?: jellyfinItemIds.firstOrNull()?.let { VideoCardFocus(VideoFocusRow.JELLYFIN, it) }
    }

    fun shouldWaitForPlayerReturn(
        playedProgramId: String?,
        recentProgramIds: List<String>,
        historyProgramIds: List<String>,
        recentLoading: Boolean,
        historyReady: Boolean,
        jellyfinItemIds: List<String> = emptyList(),
    ): Boolean {
        if (playedProgramId != null && playedProgramId in recentProgramIds) return false
        if (playedProgramId != null && playedProgramId in jellyfinItemIds) return false
        // Recent has priority even when History already contains the program.
        if (recentLoading) return true
        if (playedProgramId != null && playedProgramId in historyProgramIds) return false
        return !historyReady
    }

    fun restoreTarget(
        requestedProgramId: String?,
        priorTarget: VideoCardFocus?,
        recentProgramIds: List<String>,
        historyProgramIds: List<String>,
        jellyfinItemIds: List<String> = emptyList(),
    ): VideoCardFocus? {
        if (requestedProgramId == null) return priorTarget?.takeIf {
            contains(it, recentProgramIds, historyProgramIds, jellyfinItemIds)
        }

        priorTarget?.takeIf {
            it.programId == requestedProgramId && contains(it, recentProgramIds, historyProgramIds, jellyfinItemIds)
        }?.let { return it }

        if (requestedProgramId in recentProgramIds) {
            return VideoCardFocus(VideoFocusRow.RECENT, requestedProgramId)
        }
        if (requestedProgramId in historyProgramIds) {
            return VideoCardFocus(VideoFocusRow.HISTORY, requestedProgramId)
        }
        if (requestedProgramId in jellyfinItemIds) {
            return VideoCardFocus(VideoFocusRow.JELLYFIN, requestedProgramId)
        }
        return null
    }

    fun rowItemIndex(
        target: VideoCardFocus,
        recentProgramIds: List<String>,
        historyProgramIds: List<String>,
        jellyfinItemIds: List<String> = emptyList(),
    ): Int = when (target.row) {
        VideoFocusRow.RECENT -> recentProgramIds.indexOf(target.programId)
        VideoFocusRow.HISTORY -> historyProgramIds.indexOf(target.programId)
        VideoFocusRow.JELLYFIN -> jellyfinItemIds.indexOf(target.programId)
    }

    fun columnItemIndex(
        target: VideoCardFocus,
        hasRecent: Boolean,
        hasHistory: Boolean = true,
    ): Int = when (target.row) {
        VideoFocusRow.RECENT -> 1
        VideoFocusRow.HISTORY -> if (hasRecent) 2 else 1
        VideoFocusRow.JELLYFIN -> 1 + (if (hasRecent) 1 else 0) + (if (hasHistory) 1 else 0)
    }

    private fun contains(
        target: VideoCardFocus,
        recentProgramIds: List<String>,
        historyProgramIds: List<String>,
        jellyfinItemIds: List<String>,
    ) = when (target.row) {
        VideoFocusRow.RECENT -> target.programId in recentProgramIds
        VideoFocusRow.HISTORY -> target.programId in historyProgramIds
        VideoFocusRow.JELLYFIN -> target.programId in jellyfinItemIds
    }
}
