package moe.huggy.honorebi.ui.mobile

import androidx.compose.runtime.*
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks

@Composable
internal fun rememberMobileAudioTrackOptions(player: Player): Pair<List<MobileSettingsOption>, String?> {
    var tracks by remember(player) { mutableStateOf(player.currentTracks) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(value: Tracks) { tracks = value }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    val options = audioGroups.mapIndexed { index, group ->
        val format = group.mediaTrackGroup.getFormat(0)
        val label = format.label ?: format.language ?: (index + 1).toString()
        MobileSettingsOption(
            id = "audio_$index",
            label = label,
            selected = group.isSelected,
            onSelect = {
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
            },
        )
    }
    val currentLabel = options.firstOrNull { it.selected }?.label ?: options.firstOrNull()?.label
    return options to currentLabel
}
