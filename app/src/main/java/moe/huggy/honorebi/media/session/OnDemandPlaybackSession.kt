@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.huggy.honorebi.media.session

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.source.MediaSource
import com.beeregg2001.komorebi.media.runtime.PlayerBufferProfile
import com.beeregg2001.komorebi.media.runtime.PlayerProfile
import com.beeregg2001.komorebi.media.runtime.PlayerRuntime

/** One source generation. The root ends it before removal; a Surface never owns it. */
internal class OnDemandPlaybackSession(
    context: Context,
    profile: PlayerProfile,
    mediaSourceFactory: MediaSource.Factory,
) {
    val runtime = PlayerRuntime(context, profile, mediaSourceFactory)
    var isClosed = false
        private set

    fun bind(
        controller: PlaybackSessionController,
        afterRelease: () -> Unit = {},
        beforeRelease: () -> Unit,
    ): () -> Unit = controller.bind {
        isClosed = true
        try {
            beforeRelease()
        } finally {
            runtime.release()
            afterRelease()
        }
    }

    companion object {
        fun jellyfin(
            context: Context,
            source: MediaSource.Factory,
            music: Boolean,
            subtitleRenderer: (() -> Renderer)? = null,
        ): OnDemandPlaybackSession {
            val profile = PlayerProfile(
                buffer = PlayerBufferProfile(
                    minBufferMs = 15_000,
                    maxBufferMs = 50_000,
                    bufferForPlaybackMs = if (music) 1_000 else 1_500,
                    bufferForPlaybackAfterRebufferMs = if (music) 2_000 else 3_000,
                ),
                subtitleRenderer = subtitleRenderer,
            )
            val session = OnDemandPlaybackSession(context, profile, source)
            if (music) {
                session.runtime.player.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .setUsage(C.USAGE_MEDIA)
                        .build(),
                    true,
                )
            }
            return session
        }
    }
}
