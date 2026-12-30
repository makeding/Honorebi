package moe.huggy.honorebi.viewmodel

import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import com.beeregg2001.komorebi.viewmodel.ProgramOpenLookup
import com.beeregg2001.komorebi.viewmodel.RecordViewModel
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.repository.NHKExclusionRepository
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import moe.huggy.honorebi.media.local.LocalRecording
import moe.huggy.honorebi.media.local.resolveLocalRecording
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

private const val REMOTE_PLAYBACK_TAG = "MainRootRemotePlayback"

internal fun resolveLiveOpenFailureCode(isLoading: Boolean, channelError: String?): String = when {
    isLoading -> "CHANNEL_LOAD_TIMEOUT"
    !channelError.isNullOrBlank() -> "CHANNEL_LOAD_FAILED"
    else -> "CHANNEL_NOT_FOUND"
}

internal sealed interface PlaybackOpenResult {
    sealed interface Ready : PlaybackOpenResult
    data class Live(val channel: Channel) : Ready
    data class Recording(val program: RecordedProgram, val positionMs: Long) : Ready
    data class LocalFile(val recording: LocalRecording) : Ready
    data class Failed(val code: String) : PlaybackOpenResult
    data object Excluded : PlaybackOpenResult
}

internal suspend fun PlaybackOpenRequest.LocalFile.resolveFile(context: android.content.Context): PlaybackOpenResult =
    resolveLocalRecording(context, uri, mimeType)?.let { PlaybackOpenResult.LocalFile(it) }
        ?: PlaybackOpenResult.Failed("LOCAL_FILE_UNAVAILABLE")

/** Resolves an external request without navigating or taking ownership of the playback session. */
@RequiresApi(Build.VERSION_CODES.O)
internal class PlaybackOpenResolver(
    private val channels: ChannelViewModel,
    private val recordings: RecordViewModel,
    private val exclusions: NHKExclusionRepository,
) {
    suspend fun resolve(request: PlaybackOpenRequest.Castable): PlaybackOpenResult {
        val loaded = withTimeoutOrNull(10_000) { exclusions.state.first { it.isLoaded } }
        if (loaded == null) {
            Log.w(REMOTE_PLAYBACK_TAG, "Timed out waiting for NHK exclusion state before opening $request")
            return PlaybackOpenResult.Failed("EXCLUSION_LOAD_TIMEOUT")
        }
        return when (request) {
            is PlaybackOpenRequest.Live -> resolveLive(request.displayChannelId)
            is PlaybackOpenRequest.Recording -> resolveRecording(request)
        }
    }

    private suspend fun resolveLive(id: String): PlaybackOpenResult {
        val channel = channels.findChannelForOpen(id) ?: refreshAndFind(id)
        if (channel == null) {
            val error = channels.channelError.value
            val code = resolveLiveOpenFailureCode(channels.isLoading.value, error)
            Log.w(REMOTE_PLAYBACK_TAG, "Failed to resolve live channel '$id' (code=$code, channelError=$error)")
            return PlaybackOpenResult.Failed(code)
        }
        return if (exclusions.isExcluded(channel)) PlaybackOpenResult.Excluded else PlaybackOpenResult.Live(channel)
    }

    private suspend fun refreshAndFind(id: String): Channel? {
        channels.refreshChannelsForOpen()
        return withTimeoutOrNull(10_000) {
            var retriedAfterError = false
            while (true) {
                channels.findChannelForOpen(id)?.let { return@withTimeoutOrNull it }
                if (channels.isLoading.value) {
                    delay(100)
                    continue
                }
                channels.findChannelForOpen(id)?.let { return@withTimeoutOrNull it }
                if (channels.channelError.value == null || retriedAfterError) break
                retriedAfterError = true
                delay(500)
                channels.refreshChannelsForOpen()
            }
            null
        }
    }

    private suspend fun resolveRecording(request: PlaybackOpenRequest.Recording): PlaybackOpenResult {
        val id = request.recordedProgramId
        return when (val lookup = recordings.lookupProgramForOpen(id)) {
            is ProgramOpenLookup.Found -> {
                val program = lookup.program
                val seconds = request.positionSeconds ?: recordings.resumePositionSeconds(program)
                if (exclusions.isExcluded(program)) PlaybackOpenResult.Excluded
                else PlaybackOpenResult.Recording(program, (seconds * 1_000).toLong().coerceAtLeast(0L))
            }
            ProgramOpenLookup.Excluded -> PlaybackOpenResult.Excluded
            ProgramOpenLookup.NotFound -> {
                Log.w(REMOTE_PLAYBACK_TAG, "Recorded program $id was not found on server")
                PlaybackOpenResult.Failed("RECORDING_NOT_FOUND")
            }
            is ProgramOpenLookup.Failure -> {
                Log.w(REMOTE_PLAYBACK_TAG, "Failed to resolve recorded program $id (code=${lookup.failure.code})")
                PlaybackOpenResult.Failed(lookup.failure.code)
            }
        }
    }
}
