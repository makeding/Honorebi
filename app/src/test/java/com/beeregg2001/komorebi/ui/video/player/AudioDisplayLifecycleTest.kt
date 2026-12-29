package com.beeregg2001.komorebi.ui.video.player

import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioDisplayLifecycleTest {
    @Test
    fun samplesOnlyWhileVisibleAndInteractive() {
        assertTrue(shouldSampleAudioDisplay(Lifecycle.State.RESUMED, true, false))
        assertTrue(shouldSampleAudioDisplay(Lifecycle.State.STARTED, true, false))
        assertFalse(shouldSampleAudioDisplay(Lifecycle.State.CREATED, true, false))
        assertFalse(shouldSampleAudioDisplay(Lifecycle.State.RESUMED, false, false))
        assertFalse(shouldSampleAudioDisplay(Lifecycle.State.RESUMED, true, true))
    }
}
