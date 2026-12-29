@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.huggy.honorebi.media.session

import com.beeregg2001.komorebi.media.session.*
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

private const val TAG = "VideoPlayerManager"

const val STANDBY_AUTO_RESUME_THRESHOLD_MS = 60_000L

fun shouldAutoResumeAfterStandby(standbyDurationMs: Long): Boolean =
    standbyDurationMs in 0L..STANDBY_AUTO_RESUME_THRESHOLD_MS

/** Recovery and standby belong to a recorded/SMB runtime, not to its current view. */
internal class RecordedPlaybackLifecycle(
    private val session: OnDemandPlaybackSession,
    scope: CoroutineScope,
    private val powerManager: PowerManager?,
    private val started: () -> Boolean,
    private val keepPlaying: () -> Boolean,
    private val isCurrent: () -> Boolean,
    private val acceptsCaptions: () -> Boolean,
    private val onRecovery: suspend (ExoPlayer, PlaybackException) -> PlayerErrorRecovery,
    private val onExpired: suspend (ExoPlayer) -> Boolean,
    private val onBuffering: (Boolean) -> Unit,
    private val onStop: (ExoPlayer) -> Unit,
    private val onPausedAfterStandby: () -> Unit,
) : Player.Listener, LifecycleEventObserver {
    private val playerRuntime = session.runtime
    val exoPlayer = playerRuntime.player
    private val recoveryLifecycleGate = PlayerRecoveryLifecycleGate(initiallyForeground = started())
    private val runtimeJob = SupervisorJob(scope.coroutineContext[Job])
    private val runtimeScope = CoroutineScope(scope.coroutineContext + runtimeJob)
    private val standbyStartedElapsedMsRef = AtomicLong(-1L)
    private val wasPlayingBeforeStandbyRef = AtomicBoolean(false)
    private val pendingPausedFrameRefreshRef = AtomicBoolean(false)
    private val standbyFrameRenderedSignalRef = AtomicReference<kotlinx.coroutines.CompletableDeferred<Unit>?>(null)
    private val isPlaybackRecoveryRunning = AtomicBoolean(false)

    init {
        playerRuntime.addListener(this)
    }

    fun bind(controller: PlaybackSessionController): () -> Unit = session.bind(controller) {
        recoveryLifecycleGate.retire()
        pendingPausedFrameRefreshRef.set(false)
        standbyFrameRenderedSignalRef.getAndSet(null)?.cancel()
        runtimeJob.cancel()
        onStop(exoPlayer)
    }

    override fun onPlayerError(error: PlaybackException) {
        if (!isCurrent()) return
        Log.e(TAG, "ExoPlayer Source Error: ${error.message}", error)
        if (!isPlaybackRecoveryRunning.compareAndSet(false, true)) {
            return
        }
        val recoveryGeneration = recoveryLifecycleGate.beginRecovery()
        runtimeScope.launch {
            try {
                if (session.isClosed || !isCurrent() || !acceptsCaptions()) return@launch
                when (onRecovery(exoPlayer, error)) {
                    PlayerErrorRecovery.Handled -> return@launch
                    PlayerErrorRecovery.Reprepare -> Unit
                    PlayerErrorRecovery.UseDefault -> {
                        if (
                            error.hasHttpResponseCode(422) &&
                            onExpired(exoPlayer)
                        ) {
                            return@launch
                        }
                    }
                }
                if (session.isClosed || !isCurrent() || !acceptsCaptions()) return@launch
                onBuffering(true)
                delay(3000L)
                if (session.isClosed) return@launch
                when (recoveryLifecycleGate.finishDelay(
                    token = recoveryGeneration,
                    stillCurrent = !session.isClosed && isCurrent() && acceptsCaptions(),
                )) {
                    PlayerRecoveryResumeDecision.ResumeNow ->
                        playerRuntime.reprepare(playWhenReady = true)
                    PlayerRecoveryResumeDecision.ResumeOnStart,
                    PlayerRecoveryResumeDecision.Drop -> Unit
                }
            } finally {
                isPlaybackRecoveryRunning.set(false)
            }
        }
    }

    override fun onRenderedFirstFrame() {
        standbyFrameRenderedSignalRef.get()?.complete(Unit)
    }

    private fun pauseForStandby(reason: String) {
        pendingPausedFrameRefreshRef.set(false)
        if (!standbyStartedElapsedMsRef.compareAndSet(-1L, SystemClock.elapsedRealtime())) return
        wasPlayingBeforeStandbyRef.set(exoPlayer.playWhenReady)
        Log.i(
            TAG,
            "Pausing ExoPlayer for standby: reason=$reason, playWhenReady=${exoPlayer.playWhenReady}, " +
                "wasPlaying=${wasPlayingBeforeStandbyRef.get()}",
        )
        onStop(exoPlayer)
        recoveryLifecycleGate.onStop()
        playerRuntime.pause()
    }

    private fun handleStandbyWake(reason: String) {
        if (powerManager?.isInteractive == false ||
            !started()
        ) {
            return
        }
        val startedAt = standbyStartedElapsedMsRef.getAndSet(-1L)
        if (startedAt < 0L) return
        val wasPlaying = wasPlayingBeforeStandbyRef.getAndSet(false)
        val durationMs = (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L)
        if (wasPlaying && shouldAutoResumeAfterStandby(durationMs)) {
            Log.i(TAG, "Auto-resuming ExoPlayer after short standby (${durationMs}ms, reason=$reason)")
            pendingPausedFrameRefreshRef.set(false)
            exoPlayer.play()
        } else {
            Log.i(
                TAG,
                "Keeping ExoPlayer paused after standby (${durationMs}ms, wasPlaying=$wasPlaying, reason=$reason)",
            )
            if (wasPlaying) {
                onPausedAfterStandby()
                pendingPausedFrameRefreshRef.set(true)
                runtimeScope.launch {
                    delay(350L)
                    if (!session.isClosed &&
                        pendingPausedFrameRefreshRef.compareAndSet(true, false) &&
                        !exoPlayer.playWhenReady &&
                        exoPlayer.playbackState != Player.STATE_IDLE &&
                        powerManager?.isInteractive != false &&
                        started()
                    ) {
                        Log.i(TAG, "Refreshing paused frame after standby wake (muted 1-frame render)")
                        val signal = kotlinx.coroutines.CompletableDeferred<Unit>()
                        standbyFrameRenderedSignalRef.set(signal)
                        val prevVolume = exoPlayer.volume
                        try {
                            exoPlayer.volume = 0f
                            exoPlayer.seekTo(exoPlayer.currentPosition)
                            exoPlayer.play()
                            val rendered = kotlinx.coroutines.withTimeoutOrNull(2000L) { signal.await() } != null
                            if (rendered) delay(150L)
                            Log.i(TAG, "Muted 1-frame render finished: rendered=$rendered")
                        } finally {
                            standbyFrameRenderedSignalRef.compareAndSet(signal, null)
                            if (!session.isClosed) {
                                exoPlayer.pause()
                                exoPlayer.volume = prevVolume
                            }
                        }
                    }
                }
            }
        }
    }

    fun onInteractiveChanged(interactive: Boolean) {
        if (session.isClosed) return
        if (interactive) handleStandbyWake("screen_on") else pauseForStandby("screen_off standby")
    }

    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        if (session.isClosed) return
        when (event) {
            Lifecycle.Event.ON_START -> {
                if (isCurrent() && recoveryLifecycleGate.onStart()) {
                    playerRuntime.reprepare(playWhenReady = true)
                }
                handleStandbyWake("ON_START")
            }
            Lifecycle.Event.ON_RESUME -> {
                handleStandbyWake("ON_RESUME")
            }
            Lifecycle.Event.ON_PAUSE -> {
                if (powerManager?.isInteractive == false) {
                    pauseForStandby("ON_PAUSE standby")
                }
            }
            Lifecycle.Event.ON_STOP -> {
                if (powerManager?.isInteractive == false) {
                    pauseForStandby("ON_STOP standby")
                } else {
                    onStop(exoPlayer)
                    if (!keepPlaying()) {
                        recoveryLifecycleGate.onStop()
                        playerRuntime.pause()
                    }
                }
            }
            else -> Unit
        }
    }
}
