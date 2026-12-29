package com.beeregg2001.komorebi.media.session

internal fun shouldPausePlaybackForLifecycle(
    interactive: Boolean,
    started: Boolean,
    keepPlaying: Boolean,
    pauseOnStandby: Boolean,
): Boolean = if (!interactive) pauseOnStandby else !started && !keepPlaying
