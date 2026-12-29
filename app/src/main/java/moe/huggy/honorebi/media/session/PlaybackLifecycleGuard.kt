package moe.huggy.honorebi.media.session

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.Player
import com.beeregg2001.komorebi.media.session.shouldPausePlaybackForLifecycle

/** Recheck late prepare/play callbacks as well as the foreground transition itself. */
internal class PlaybackLifecycleGuard(
    private val player: Player,
    private val lifecycle: Lifecycle,
    private val interactive: () -> Boolean,
    private val keepPlaying: () -> Boolean,
    private val pauseOnStandby: Boolean,
) : Player.Listener, LifecycleEventObserver, AutoCloseable {
    init {
        player.addListener(this)
        lifecycle.addObserver(this)
        if (player.playWhenReady) pauseIfBackground()
    }

    private fun pauseIfBackground(newPlayRequest: Boolean = false) {
        if (shouldPausePlaybackForLifecycle(
                interactive = interactive(),
                started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED),
                keepPlaying = keepPlaying(),
                pauseOnStandby = pauseOnStandby || newPlayRequest,
            )) player.pause()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady) pauseIfBackground(newPlayRequest = true)
    }

    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        if (event == Lifecycle.Event.ON_STOP) pauseIfBackground()
    }

    override fun close() {
        lifecycle.removeObserver(this)
        player.removeListener(this)
    }
}
