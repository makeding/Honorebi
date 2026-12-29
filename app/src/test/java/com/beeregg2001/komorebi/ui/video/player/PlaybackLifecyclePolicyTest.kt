package com.beeregg2001.komorebi.ui.video.player

import com.beeregg2001.komorebi.media.session.shouldPausePlaybackForLifecycle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackLifecyclePolicyTest {
    @Test
    fun standbyOwnerCapturesPlayingStateBeforePausing() {
        assertFalse(shouldPausePlaybackForLifecycle(false, false, false, false))
        assertTrue(shouldPausePlaybackForLifecycle(false, false, false, true))
        assertTrue(shouldPausePlaybackForLifecycle(true, false, false, false))
        assertFalse(shouldPausePlaybackForLifecycle(true, false, true, false))
        assertFalse(shouldPausePlaybackForLifecycle(true, true, false, false))
    }
}
