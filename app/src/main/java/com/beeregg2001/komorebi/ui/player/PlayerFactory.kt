@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.beeregg2001.komorebi.ui.player

import com.beeregg2001.komorebi.media.playback.HdrToneMapping
import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.exoplayer.DefaultLivePlaybackSpeedControl
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.MediaSource
import com.beeregg2001.komorebi.ui.subtitle.AssTrackController

/** Construction differences are data; every playback slot uses the same factory. */
data class PlayerBufferProfile(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val targetBufferBytes: Int? = null,
)

data class PlayerProfile(
    val buffer: PlayerBufferProfile,
    val extensionRendererMode: Int = DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON,
    val enableHdrToSdrToneMapping: Boolean = false,
    /** null keeps Media3's default sink; explicit output modes retain broadcast downmix. */
    val audioOutputMode: String? = null,
    val releaseTimeoutMs: Long? = null,
    val detachSurfaceTimeoutMs: Long? = null,
    val handleAudioFocus: Boolean = true,
    val configureAudioAttributes: Boolean = true,
    /** Original MPEG-TS must catch up after damaged video falls behind the audio clock. */
    val recoverLateVideoFrames: Boolean = false,
    /** Only raw TS needs the gain already applied by HonomiTV's transcoder. */
    val boostOriginalTsAudio: Boolean = false,
    val assController: AssTrackController? = null,
)

internal object PlayerFactory {
    fun create(context: Context, profile: PlayerProfile, mediaSourceFactory: MediaSource.Factory?): ExoPlayer {
        val toneMapping = profile.enableHdrToSdrToneMapping
        val renderers = if (profile.audioOutputMode == null && !profile.boostOriginalTsAudio) {
            LibaribtlvToneMappingRenderersFactory(context, if (toneMapping) HdrToneMapping.colorLut else null,
                profile.recoverLateVideoFrames, profile.assController)
        } else {
            object : LibaribtlvToneMappingRenderersFactory(context, if (toneMapping) HdrToneMapping.colorLut else null,
                profile.recoverLateVideoFrames, profile.assController) {
                override fun buildAudioSink(ctx: Context, enableFloat: Boolean, enableParams: Boolean): DefaultAudioSink {
                    val processors = if (profile.audioOutputMode == null || profile.audioOutputMode == "PASSTHROUGH") emptyArray<AudioProcessor>() else {
                        arrayOf<AudioProcessor>(ChannelMixingAudioProcessor().apply {
                            putChannelMixingMatrix(ChannelMixingMatrix(2, 2, floatArrayOf(1f, 0f, 0f, 1f)))
                            putChannelMixingMatrix(ChannelMixingMatrix(6, 2, floatArrayOf(
                                1f, 0f, 0.707f, 0f, 0.707f, 0f,
                                0f, 1f, 0.707f, 0f, 0f, 0.707f,
                            )))
                        })
                    }
                    val gain = if (profile.boostOriginalTsAudio) arrayOf<AudioProcessor>(originalTsAudioGainProcessor())
                        else emptyArray()
                    return DefaultAudioSink.Builder(ctx).setAudioProcessors(gain + processors).build()
                }
            }
        }
        renderers.setExtensionRendererMode(profile.extensionRendererMode).setEnableDecoderFallback(true)
        // Temporary Sony Android 12 comparison APK; not a permanent device compatibility rule.
        renderers.forceDisableMediaCodecAsynchronousQueueing()
        val buffer = profile.buffer
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(buffer.minBufferMs, buffer.maxBufferMs, buffer.bufferForPlaybackMs, buffer.bufferForPlaybackAfterRebufferMs)
            .setPrioritizeTimeOverSizeThresholds(true)
            .apply { buffer.targetBufferBytes?.let { setTargetBufferBytes(it) } }
            .build()
        return ExoPlayer.Builder(context, renderers)
            .setLoadControl(loadControl)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setLivePlaybackSpeedControl(DefaultLivePlaybackSpeedControl.Builder()
                .setFallbackMinPlaybackSpeed(1f).setFallbackMaxPlaybackSpeed(1f).build())
            .apply {
                mediaSourceFactory?.let { setMediaSourceFactory(it) }
                profile.releaseTimeoutMs?.let { setReleaseTimeoutMs(it) }
                profile.detachSurfaceTimeoutMs?.let { setDetachSurfaceTimeoutMs(it) }
            }
            .build().apply {
                if (toneMapping) setVideoEffects(emptyList())
                setVideoChangeFrameRateStrategy(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
                if (profile.configureAudioAttributes) {
                    setAudioAttributes(AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                        .setUsage(C.USAGE_MEDIA).build(), profile.handleAudioFocus)
                }
            }
    }
}
