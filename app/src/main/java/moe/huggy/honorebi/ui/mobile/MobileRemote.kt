package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.ui.text.font.FontWeight
import moe.huggy.honorebi.ui.display.LocalOpenExternalDisplay
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.viewmodel.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.beeregg2001.komorebi.common.userFacingFailure
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import moe.huggy.honorebi.data.remote.TvReceiver
import moe.huggy.honorebi.viewmodel.TvControlViewModel

@Composable
internal fun MobileRemote(
    sending: PlaybackOpenRequest.Castable? = null,
    stations: List<Channel>,
    openLocal: (PlaybackOpenRequest) -> Unit,
    vm: TvControlViewModel = hiltViewModel(),
) {
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf<List<TvReceiver>?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var accepted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(owner, refresh) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                try {
                    devices = vm.receivers()
                    error = null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    error = userFacingFailure(e, "REMOTE").message
                    return@repeatOnLifecycle
                }
                delay(5000)
            }
        }
    }
    fun submit(command: suspend () -> String) {
        if (busy) return
        busy = true
        accepted = false
        scope.launch {
            try {
                accepted = command().isNotBlank()
                refresh++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                error = userFacingFailure(e, "REMOTE").message
            } finally {
                busy = false
            }
        }
    }
    val openDisplay = LocalOpenExternalDisplay.current
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (openDisplay != null) {
            Surface(
                onClick = openDisplay,
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        Icons.Outlined.Tv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        stringResource(R.string.output_start),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
        error?.let { MobileError(it) { refresh++ } }
        val list = devices
        if (busy || (list == null && error == null)) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (list == null) return@Column
        if (list.isEmpty()) {
            Text(stringResource(R.string.mobile_tv_none))
            TextButton(onClick = { refresh++ }) { Text(stringResource(R.string.home_retry)) }
            return@Column
        }
        val device = list.firstOrNull { it.id == selected } ?: list.singleOrNull()?.takeIf { selected == null }
        ChoiceStrip(list.map { it.name }, list.indexOf(device)) { selected = list[it].id; accepted = false }
        if (device == null) return@Column
        Text(device.title, style = MaterialTheme.typography.titleLarge)
        Text(device.subtitle)
        if (accepted) Text(stringResource(R.string.mobile_accepted), color = MaterialTheme.colorScheme.primary)
        if (sending != null) {
            val command = if (sending is PlaybackOpenRequest.Live) "OpenLive" else "OpenRecording"
            Button(enabled = !busy && command in device.commands, onClick = { submit { vm.open(device, sending) } }) {
                Text(stringResource(R.string.mobile_send))
            }
        }
        if (device.seekable && device.duration > 0 && "SeekTo" in device.commands) {
            var progress by remember(device.id, device.title) { mutableStateOf<Float?>(null) }
            Slider(value = progress ?: (device.position / device.duration).toFloat().coerceIn(0f, 1f),
                onValueChange = { progress = it },
                onValueChangeFinished = {
                    progress?.let { fraction -> submit { vm.seek(device, fraction * device.duration) } }
                    progress = null
                })
        }
        val commands = listOf(
            "PreviousTrack" to R.string.mobile_prev_track,
            (if (device.playing) "Pause" to R.string.video_pause else "Play" to R.string.video_play),
            "NextTrack" to R.string.mobile_next_track, "Stop" to R.string.mobile_stop,
            "ToggleSubtitle" to R.string.player_subtitles, "ToggleComment" to R.string.player_comments,
            "CycleAudioTrack" to R.string.mobile_audio,
        )
        commands.filter { it.first in device.commands }.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { (action, label) ->
                    TextButton(modifier = Modifier.weight(1f), enabled = !busy, onClick = { submit { vm.control(device, action) } }) {
                        Text(stringResource(label))
                    }
                }
            }
        }
        if (device.volume) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.mobile_volume))
            listOf("VolumeDown" to "−", "VolumeMute" to stringResource(R.string.mobile_mute), "VolumeUp" to "+").forEach { (action, title) ->
                if (action in device.commands) TextButton(onClick = { submit { vm.control(device, action) } }) { Text(title) }
            }
        }
        device.programme?.let { target ->
            Button(onClick = { openLocal(target) }) { Text(stringResource(R.string.mobile_local_play)) }
            if (target is PlaybackOpenRequest.Live) {
                val channel = stations.find { it.displayChannelId == target.displayChannelId }
                channel?.programPresent?.let { Text(it.title, style = MaterialTheme.typography.titleMedium); Text(it.description) }
                channel?.programFollowing?.let { Text(stringResource(R.string.home_ui_14) + " · " + it.title) }
            }
        }
    }
}
