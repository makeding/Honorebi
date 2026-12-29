package moe.huggy.honorebi.media

import android.media.AudioDeviceInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/** Scoped to one external display session. Device ids are only valid while connected. */
internal class PlaybackAudioOutput {
    var preferred by mutableStateOf<AudioDeviceInfo?>(null)
}

internal val LocalPlaybackAudioOutput = staticCompositionLocalOf<PlaybackAudioOutput?> { null }

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun ApplyPlaybackAudioOutput(player: Player?) {
    val output = LocalPlaybackAudioOutput.current ?: return
    if (player !is ExoPlayer) return
    val device = output.preferred
    LaunchedEffect(player, device) {
        player.setPreferredAudioDevice(device)
    }
}
