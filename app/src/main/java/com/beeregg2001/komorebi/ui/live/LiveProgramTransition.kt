package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.data.model.Program
import com.beeregg2001.komorebi.ui.player.formatPlayerWallClock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

private const val TRANSITION_WINDOW_SECONDS = 10L

data class ProgramTransitionNotice(
    val label: String,
    val title: String,
    val startTimeText: String?,
    val isNextProgram: Boolean,
)

/**
 * Resolves the compact transition badge shown from 10 seconds before the current
 * EPG program ends until 10 seconds after the next program starts.
 */
fun resolveProgramTransitionNotice(
    present: Program?,
    following: Program?,
    now: Instant,
    timeFormatSetting: String = "24H",
    zoneId: ZoneId = ZoneId.systemDefault(),
    nextLabel: String,
    onAirLabel: String,
): ProgramTransitionNotice? {
    val presentTimeline = LiveProgramTimeline.from(present) ?: return null
    val followingTimeline = LiveProgramTimeline.from(following)
    val followingTitle = following?.title?.trim().orEmpty()
    val presentTitle = present?.title?.trim().orEmpty()

    val millisUntilEnd = Duration.between(now, presentTimeline.end).toMillis()
    if (millisUntilEnd in 1..(TRANSITION_WINDOW_SECONDS * 1_000L) && followingTitle.isNotEmpty()) {
        val startText = followingTimeline?.start?.atZone(zoneId)?.let {
            formatPlayerWallClock(it, timeFormatSetting)
        }
        return ProgramTransitionNotice(
            label = nextLabel,
            title = followingTitle,
            startTimeText = startText,
            isNextProgram = true,
        )
    }

    val millisSinceStart = Duration.between(presentTimeline.start, now).toMillis()
    if (millisSinceStart in 0..(TRANSITION_WINDOW_SECONDS * 1_000L) && presentTitle.isNotEmpty()) {
        val startText = presentTimeline.start.atZone(zoneId).let {
            formatPlayerWallClock(it, timeFormatSetting)
        }
        return ProgramTransitionNotice(
            label = onAirLabel,
            title = presentTitle,
            startTimeText = startText,
            isNextProgram = false,
        )
    }

    // Fallback: EPG has just crossed the end boundary, but programPresent has not switched yet.
    val millisSinceEnd = Duration.between(presentTimeline.end, now).toMillis()
    if (millisSinceEnd in 0..(TRANSITION_WINDOW_SECONDS * 1_000L) && followingTitle.isNotEmpty()) {
        val startText = (followingTimeline?.start ?: presentTimeline.end).atZone(zoneId).let {
            formatPlayerWallClock(it, timeFormatSetting)
        }
        return ProgramTransitionNotice(
            label = onAirLabel,
            title = followingTitle,
            startTimeText = startText,
            isNextProgram = false,
        )
    }

    return null
}
