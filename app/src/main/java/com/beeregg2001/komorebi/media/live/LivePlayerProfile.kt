package com.beeregg2001.komorebi.media.live

import androidx.media3.exoplayer.DefaultRenderersFactory
import com.beeregg2001.komorebi.media.playback.HdrToneMapping
import com.beeregg2001.komorebi.media.runtime.PlayerBufferProfile
import com.beeregg2001.komorebi.media.runtime.PlayerProfile

/** Live slots share one profile; main and dual only differ by their source/session. */
fun livePlayerProfile(audioOutputMode: String, hdrRenderMode: String, isUhdChannel: Boolean = false): PlayerProfile =
    PlayerProfile(
        buffer = PlayerBufferProfile(
            minBufferMs = 3_000,
            maxBufferMs = 10_000,
            bufferForPlaybackMs = 1_000,
            bufferForPlaybackAfterRebufferMs = 1_500,
        ),
        extensionRendererMode = DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER,
        enableHdrToSdrToneMapping =
            isUhdChannel && hdrRenderMode == HdrToneMapping.RENDER_MODE_SDR && HdrToneMapping.isSupported,
        audioOutputMode = audioOutputMode,
        handleAudioFocus = false, // One focus owner for the entire live scene, not one per slot.
        releaseTimeoutMs = 10_000,
        detachSurfaceTimeoutMs = 10_000,
    )
