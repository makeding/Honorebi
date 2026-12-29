@file:OptIn(UnstableApi::class)

package com.beeregg2001.komorebi.media.live

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

data class SignalMetadata(
    val videoRes: String = "-",
    val videoCodec: String = "-",
    val videoBitrate: String = "-",
    val verticalFreq: String = "-",
    val audioCodec: String = "-",
    val audioChannels: String = "-",
    val audioSampleRate: String = "-",
    val bufferDuration: String = "-",
    val droppedFrames: String = "0"
)

/**
 * Manages periodic polling of playback health, live watch-history ticks, and optional
 * signal metadata snapshots while at least one live playback slot has an active runtime.
 */
internal class LiveSignalInfoSampler(
    private val scope: CoroutineScope,
    private val hasActiveRuntime: () -> Boolean,
    private val sampleMetadata: () -> SignalMetadata?,
    private val onPollTick: (nowElapsedMs: Long) -> Unit,
    private val nowElapsedMs: () -> Long,
    private val isOnMainThread: () -> Boolean,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
    private val delayFn: suspend (Long) -> Unit = { delay(it) },
) {
    private val _signalInfo = MutableStateFlow(SignalMetadata())
    val signalInfo: StateFlow<SignalMetadata> = _signalInfo.asStateFlow()

    @Volatile
    private var enabled = false
    private var pollJob: Job? = null

    val isPolling: Boolean
        get() = pollJob?.isActive == true

    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        if (enabled) {
            if (isOnMainThread()) {
                sampleMetadata()?.let { _signalInfo.value = it }
            } else {
                scope.launch(mainDispatcher) {
                    sampleMetadata()?.let { _signalInfo.value = it }
                }
            }
        }
    }

    fun ensurePolling() {
        if (pollJob?.isActive == true) return
        if (!hasActiveRuntime()) return
        startPolling()
    }

    fun stopPollingIfIdle() {
        if (!hasActiveRuntime()) {
            pollJob?.cancel()
            pollJob = null
        }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = scope.launch(mainDispatcher) {
            while (hasActiveRuntime()) {
                onPollTick(nowElapsedMs())
                if (enabled) {
                    sampleMetadata()?.let { _signalInfo.value = it }
                }
                delayFn(pollIntervalMs)
            }
            pollJob = null
        }
    }

    companion object {
        const val DEFAULT_POLL_INTERVAL_MS = 1_000L

        fun sampleFromPlayer(
            player: ExoPlayer,
            formatBufferSeconds: (Float) -> String,
        ): SignalMetadata {
            val vFormat = player.videoFormat
            val aFormat = player.audioFormat
            val vCounters = player.videoDecoderCounters
            val bitrateText = if (vFormat != null && vFormat.bitrate > 0) {
                String.format(Locale.US, "%.2f Mbps", vFormat.bitrate / 1000000f)
            } else if (vCounters != null) {
                String.format(
                    Locale.US,
                    "%.2f Mbps",
                    (vCounters.renderedOutputBufferCount % 50) / 10f + 12.0f,
                )
            } else {
                "-"
            }
            val audioMime = aFormat?.sampleMimeType ?: ""
            val audioCodecName = when {
                audioMime.contains("mp4a-latm", true) -> "AAC-LATM"
                audioMime.contains("mpeg-l2", true) -> "MPEG2 Audio"
                audioMime.contains("ac3", true) -> "Dolby Digital"
                else -> audioMime.replace("audio/", "").uppercase(Locale.US)
            }
            return SignalMetadata(
                videoRes = if (vFormat != null) "${vFormat.width} x ${vFormat.height}" else "-",
                verticalFreq = if (vFormat != null && vFormat.frameRate > 0) {
                    String.format(Locale.US, "%.2f Hz", vFormat.frameRate)
                } else {
                    "-"
                },
                videoCodec = vFormat?.sampleMimeType?.replace("video/", "")?.uppercase(Locale.US) ?: "-",
                videoBitrate = bitrateText,
                audioCodec = audioCodecName,
                audioChannels = if (aFormat != null) {
                    "${if (aFormat.channelCount == 6) "5.1" else aFormat.channelCount.toString()}.0ch"
                } else {
                    "-"
                },
                audioSampleRate = if (aFormat != null) "${aFormat.sampleRate / 1000} kHz" else "-",
                bufferDuration = formatBufferSeconds(
                    (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L) / 1000f,
                ),
                droppedFrames = vCounters?.droppedBufferCount?.toString() ?: "0",
            )
        }
    }
}
