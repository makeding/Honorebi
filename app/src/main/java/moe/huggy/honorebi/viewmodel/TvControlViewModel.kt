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
    suspend fun seek(receiver: TvReceiver, seconds: Double) = relay.command(receiver, "SeekTo", seconds = seconds)
    suspend fun open(receiver: TvReceiver, target: PlaybackOpenRequest.Castable) = when (target) {
        is PlaybackOpenRequest.Live -> relay.command(receiver, "OpenLive", "display_channel_id" to target.displayChannelId)
        is PlaybackOpenRequest.Recording -> relay.command(receiver, "OpenRecording", "recorded_program_id" to target.recordedProgramId, target.positionSeconds)
    }
}
