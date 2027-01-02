package moe.huggy.honorebi.ui.display

import androidx.compose.runtime.staticCompositionLocalOf
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import moe.huggy.honorebi.ui.player.PlayerPresentationState

data class ExternalPlaybackSnapshot(
    val target: PlaybackTarget,
    val positionMs: Long = 0L,
    val title: String = "",
)

internal enum class ExternalDisplayEndReason {
    UNPLUGGED,
    MANUAL,
    FAILED,
}

internal data class PendingPhoneHandoff(
    val snapshot: ExternalPlaybackSnapshot,
    val displayName: String,
    val generation: Long,
)

internal data class ExternalDisplayHandoffController(
    val pendingPhoneHandoff: PendingPhoneHandoff?,
    val consumePhoneHandoff: () -> ExternalPlaybackSnapshot?,
    val dismissPhoneHandoff: () -> Unit,
)

internal val LocalExternalDisplayHandoff =
    staticCompositionLocalOf<ExternalDisplayHandoffController?> { null }

internal fun captureExternalPlaybackSnapshot(
    playback: PlayerPresentationState,
    readPositionMs: () -> Long?,
): ExternalPlaybackSnapshot? {
    val target = playback.session.renderPlaybackTarget
    if (target is PlaybackTarget.None) return null
    if (target is PlaybackTarget.Live && target.channel.id.startsWith("tif:")) return null
    val positionMs = when (target) {
        is PlaybackTarget.Live -> 0L
        else -> (readPositionMs() ?: playback.session.renderInitialPlaybackPositionMs).coerceAtLeast(0L)
    }
    val title = when (target) {
        is PlaybackTarget.Live -> target.channel.programPresent?.title?.takeIf { it.isNotBlank() } ?: target.channel.name
        is PlaybackTarget.Recorded -> target.program.title
        is PlaybackTarget.LocalFile -> target.recording.offlineProgram?.title?.takeIf { it.isNotBlank() } ?: target.recording.name
        is PlaybackTarget.Smb -> target.item.name
        is PlaybackTarget.Jellyfin -> target.item.name
        is PlaybackTarget.JellyfinAudio -> target.currentTrack?.name.orEmpty()
        PlaybackTarget.None -> ""
    }
    return ExternalPlaybackSnapshot(target = target, positionMs = positionMs, title = title)
}

internal fun applyExternalPlaybackSnapshot(
    playback: PlayerPresentationState,
    snapshot: ExternalPlaybackSnapshot,
) {
    when (val target = snapshot.target) {
        PlaybackTarget.None -> Unit
        is PlaybackTarget.Live -> playback.enterLive(target.channel)
        is PlaybackTarget.Recorded -> playback.enterRecorded(target.program, snapshot.positionMs)
        is PlaybackTarget.LocalFile -> playback.enterLocalFile(target.recording, snapshot.positionMs)
        is PlaybackTarget.Smb -> playback.enterSmb(target.item, snapshot.positionMs, target.saveHistory)
        is PlaybackTarget.Jellyfin -> playback.enterJellyfin(target.item, target.episodes, snapshot.positionMs)
        is PlaybackTarget.JellyfinAudio -> playback.enterJellyfinAudio(
            tracks = target.queue,
            startIndex = target.currentIndex,
            repeatMode = target.repeatMode,
            origin = target.origin,
            initialPositionMs = snapshot.positionMs,
            restoredShuffled = target.isShuffled,
            restoredOriginal = target.unshuffledQueue,
        )
    }
}
