package moe.huggy.honorebi.viewmodel

import androidx.lifecycle.ViewModel
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import moe.huggy.honorebi.data.remote.TvControlRepository
import moe.huggy.honorebi.data.remote.TvReceiver

@HiltViewModel
internal class TvControlViewModel @Inject constructor(private val relay: TvControlRepository) : ViewModel() {
    suspend fun receivers() = relay.receivers()
    suspend fun control(receiver: TvReceiver, action: String) = relay.command(receiver, action)
    suspend fun seek(receiver: TvReceiver, seconds: Double) =
        relay.command(receiver, "SeekTo", mapOf("position_seconds" to seconds))
    suspend fun seekRelative(receiver: TvReceiver, deltaSeconds: Double) =
        relay.command(receiver, "SeekRelative", mapOf("delta_seconds" to deltaSeconds))
    suspend fun skipChapter(receiver: TvReceiver, direction: String) =
        relay.command(receiver, "SkipChapter", mapOf("direction" to direction))
    suspend fun setVolume(receiver: TvReceiver, volume: Int) =
        relay.command(receiver, "SetVolume", mapOf("volume" to volume.coerceIn(0, 100)))
    suspend fun setPlaybackSpeed(receiver: TvReceiver, speed: Float) =
        relay.command(receiver, "SetPlaybackSpeed", mapOf("speed" to speed))
    suspend fun setSleepTimer(receiver: TvReceiver, mode: String, minutes: Int? = null) =
        relay.command(
            receiver,
            "SetSleepTimer",
            buildMap {
                put("mode", mode)
                if (minutes != null) put("minutes", minutes)
            },
        )
    suspend fun setCmSkipMode(receiver: TvReceiver, mode: String) =
        relay.command(receiver, "SetCMSkipMode", mapOf("mode" to mode))
    suspend fun dataBroadcastKey(receiver: TvReceiver, key: String) =
        relay.command(receiver, "DataBroadcastKey", mapOf("key" to key))
    suspend fun selectSource(receiver: TvReceiver, sourceId: String) =
        relay.command(receiver, "SelectSource", mapOf("source_id" to sourceId))
    suspend fun open(receiver: TvReceiver, target: PlaybackOpenRequest.Castable) = when (target) {
        is PlaybackOpenRequest.Live -> relay.command(receiver, "OpenLive", mapOf("display_channel_id" to target.displayChannelId))
        is PlaybackOpenRequest.Recording -> relay.command(
            receiver,
            "OpenRecording",
            buildMap {
                put("recorded_program_id", target.recordedProgramId)
                target.positionSeconds?.let { put("position_seconds", it) }
            },
        )
    }
}
