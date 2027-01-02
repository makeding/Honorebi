package moe.huggy.honorebi.ui.mobile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.userFacingFailure
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import moe.huggy.honorebi.data.honolink.HonoLinkRoute
import moe.huggy.honorebi.data.honolink.LinkState
import moe.huggy.honorebi.data.remote.TvInputSource
import moe.huggy.honorebi.data.remote.TvReceiver
import moe.huggy.honorebi.ui.display.LocalOpenExternalDisplay
import moe.huggy.honorebi.ui.setting.LocalHonoLinkState
import moe.huggy.honorebi.viewmodel.TvControlViewModel
import kotlin.math.roundToInt

private val PLAYBACK_SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)

private data class SleepTimerPreset(val mode: String, val minutes: Int?, val label: String)

private val SLEEP_TIMER_PRESETS = listOf(
    SleepTimerPreset("Off", null, "オフ"),
    SleepTimerPreset("EndOfProgram", null, "番組終了時"),
    SleepTimerPreset("Minutes", 15, "15分"),
    SleepTimerPreset("Minutes", 30, "30分"),
    SleepTimerPreset("Minutes", 60, "60分"),
    SleepTimerPreset("Minutes", 90, "90分"),
    SleepTimerPreset("Minutes", 120, "120分"),
)

private val CM_SKIP_MODES = listOf(
    "Off" to "オフ",
    "Manual" to "手動",
    "Auto" to "自動",
)

private data class DataColorKey(val key: String, val label: String, val color: Color)

private val DATA_COLOR_KEYS = listOf(
    DataColorKey("blue", "青", Color(0xFF1E88E5)),
    DataColorKey("red", "赤", Color(0xFFE53935)),
    DataColorKey("green", "緑", Color(0xFF43A047)),
    DataColorKey("yellow", "黄", Color(0xFFFDD835)),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MobileRemote(
    sending: PlaybackOpenRequest.Castable? = null,
    stations: List<Channel>,
    openLocal: (PlaybackOpenRequest) -> Unit,
    connectedDeviceId: String? = null,
    onConnectDevice: ((TvReceiver) -> Unit)? = null,
    onDisconnectDevice: (() -> Unit)? = null,
    vm: TvControlViewModel = hiltViewModel(),
) {
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val linkState = LocalHonoLinkState.current
    var devices by remember { mutableStateOf<List<TvReceiver>?>(null) }
    var selected by rememberSaveable { mutableStateOf(connectedDeviceId) }
    LaunchedEffect(connectedDeviceId) {
        if (connectedDeviceId != null) selected = connectedDeviceId
    }
    var refresh by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var accepted by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var sourcesExpanded by rememberSaveable { mutableStateOf(false) }
    var dataBroadcastExpanded by rememberSaveable { mutableStateOf(false) }
    var cmSkipExpanded by rememberSaveable { mutableStateOf(false) }

    fun triggerRefresh() {
        HonoLinkRoute.retryPermission()
        error = null
        refresh++
    }

    RegisterMobileRefresh(enabled = !busy && devices != null, onClick = ::triggerRefresh)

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

    LaunchedEffect(accepted) {
        if (accepted) {
            delay(2500)
            accepted = false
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (openDisplay != null) {
            Surface(
                onClick = openDisplay,
                shape = RoundedCornerShape(12.dp),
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

        val list = devices
        if (list == null) {
            if (error != null && linkState !is LinkState.Connecting) {
                MobileError(error!!, ::triggerRefresh)
            } else {
                MobileRemoteSkeleton()
            }
            return@Column
        }

        error?.let { MobileError(it, ::triggerRefresh) }

        if (list.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        Icons.Outlined.TvOff,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.mobile_tv_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = ::triggerRefresh) {
                        Text(stringResource(R.string.home_retry))
                    }
                }
            }
            return@Column
        }

        val device = list.firstOrNull { it.id == selected } ?: list.first()

        // Device list (mirrors HonomiTV Web RemoteDeviceDialog)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            list.forEach { item ->
                val isSelected = item.id == device.id
                val isCastActive = connectedDeviceId == item.id
                Surface(
                    onClick = {
                        selected = item.id
                        accepted = false
                        if (sending == null && onConnectDevice != null && !isCastActive) {
                            onConnectDevice(item)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isCastActive || isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    border = if (isCastActive || isSelected) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (isCastActive) 0.85f else 0.45f))
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            if (isCastActive) Icons.Filled.CastConnected else Icons.Outlined.Tv,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = if (isCastActive || isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isCastActive || isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(if (isCastActive) R.string.mobile_cast_connected else R.string.mobile_network_online),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isCastActive || isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        if (onConnectDevice != null && onDisconnectDevice != null) {
                            if (isCastActive) {
                                OutlinedButton(
                                    onClick = onDisconnectDevice,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(32.dp),
                                ) {
                                    Text(stringResource(R.string.mobile_cast_disconnect), style = MaterialTheme.typography.labelSmall)
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = {
                                        selected = item.id
                                        onConnectDevice(item)
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(32.dp),
                                ) {
                                    Text(stringResource(R.string.mobile_cast_connect), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        } else if (isSelected) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        // Now playing / idle status card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp, 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when {
                                device.contentType == "Input" -> Icons.Outlined.Input
                                device.contentType == "JellyfinAudio" -> Icons.Outlined.MusicNote
                                device.isMediaActive -> Icons.Outlined.LiveTv
                                else -> Icons.Outlined.Tv
                            },
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = if (device.isMediaActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = when {
                                    device.contentType == "Input" -> device.title.ifBlank { "外部入力" }
                                    !device.isMediaActive -> stringResource(R.string.mobile_offline_waiting)
                                    device.playing -> stringResource(R.string.video_playing)
                                    else -> stringResource(R.string.video_pause)
                                },
                                style = if (!device.isMediaActive) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
                                color = if (device.isMediaActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (accepted) {
                                Text(
                                    text = "· " + stringResource(R.string.mobile_accepted),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (device.isMediaActive && device.title.isNotEmpty()) {
                            Text(
                                text = device.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (device.subtitle.isNotEmpty()) {
                            Text(
                                text = device.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (sending != null) {
                    val command = if (sending is PlaybackOpenRequest.Live) "OpenLive" else "OpenRecording"
                    Button(
                        enabled = !busy && command in device.commands,
                        onClick = { submit { vm.open(device, sending) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Cast, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.mobile_send))
                    }
                }

                device.programme?.let { target ->
                    if (target is PlaybackOpenRequest.Live) {
                        val channel = stations.find { it.displayChannelId == target.displayChannelId }
                        channel?.programPresent?.let { present ->
                            if (present.description.isNotBlank()) {
                                Text(
                                    text = present.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        channel?.programFollowing?.let { next ->
                            Text(
                                text = stringResource(R.string.home_ui_14) + " · " + next.title,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = { openLocal(target) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Smartphone, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.mobile_local_play))
                    }
                }
            }
        }

        // Playback controls card (only when TV is playing media)
        if (device.isMediaActive) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (device.seekable && device.duration > 0 && "SeekTo" in device.commands) {
                        var scrubFraction by remember(device.id, device.title) { mutableStateOf<Float?>(null) }
                        val currentFraction = (device.position / device.duration).toFloat().coerceIn(0f, 1f)
                        val displayFraction = scrubFraction ?: currentFraction
                        val displaySeconds = displayFraction * device.duration
                        Column(Modifier.fillMaxWidth()) {
                            Slider(
                                value = displayFraction,
                                onValueChange = { scrubFraction = it },
                                onValueChangeFinished = {
                                    scrubFraction?.let { fraction -> submit { vm.seek(device, fraction * device.duration) } }
                                    scrubFraction = null
                                },
                                enabled = !busy,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = formatRemoteTime(displaySeconds),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = if (device.isChasePlayback) "録画中" else formatRemoteTime(device.duration),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (device.isTrackSkipMode && "PreviousTrack" in device.commands) {
                            IconButton(
                                enabled = !busy && device.hasPrevious,
                                onClick = { submit { vm.control(device, "PreviousTrack") } },
                            ) {
                                Icon(Icons.Outlined.SkipPrevious, stringResource(R.string.mobile_prev_track))
                            }
                        } else if (!device.isTrackSkipMode && "SkipChapter" in device.commands && device.hasChapters && device.seekable) {
                            IconButton(
                                enabled = !busy,
                                onClick = { submit { vm.skipChapter(device, "Previous") } },
                            ) {
                                Icon(Icons.Outlined.SkipPrevious, stringResource(R.string.mobile_prev_track))
                            }
                        }
                        if ("SeekRelative" in device.commands && device.seekable) {
                            IconButton(
                                enabled = !busy,
                                onClick = { submit { vm.seekRelative(device, -10.0) } },
                            ) {
                                Icon(Icons.Outlined.Replay10, "-10s")
                            }
                        }
                        val playPauseAction = if (device.playing) "Pause" else "Play"
                        if (playPauseAction in device.commands) {
                            FilledIconButton(
                                enabled = !busy,
                                onClick = { submit { vm.control(device, playPauseAction) } },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    if (device.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    stringResource(if (device.playing) R.string.video_pause else R.string.video_play),
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        if ("SeekRelative" in device.commands && device.seekable) {
                            IconButton(
                                enabled = !busy,
                                onClick = { submit { vm.seekRelative(device, 10.0) } },
                            ) {
                                Icon(Icons.Outlined.Forward10, "+10s")
                            }
                        }
                        if (device.isTrackSkipMode && "NextTrack" in device.commands) {
                            IconButton(
                                enabled = !busy && device.hasNext,
                                onClick = { submit { vm.control(device, "NextTrack") } },
                            ) {
                                Icon(Icons.Outlined.SkipNext, stringResource(R.string.mobile_next_track))
                            }
                        } else if (!device.isTrackSkipMode && "SkipChapter" in device.commands && device.hasChapters && device.seekable) {
                            IconButton(
                                enabled = !busy,
                                onClick = { submit { vm.skipChapter(device, "Next") } },
                            ) {
                                Icon(Icons.Outlined.SkipNext, stringResource(R.string.mobile_next_track))
                            }
                        }
                        if ("Stop" in device.commands) {
                            FilledTonalIconButton(
                                enabled = !busy,
                                onClick = { submit { vm.control(device, "Stop") } },
                            ) {
                                Icon(Icons.Filled.Stop, stringResource(R.string.mobile_stop))
                            }
                        }
                    }

                    // Playback options (Video / Audio)
                    val canSetSleepTimer = "SetSleepTimer" in device.commands
                    val isSleepTimerActive = device.sleepTimerMode != "Off"
                    val sleepTimerLabel = when {
                        device.sleepTimerMode == "EndOfProgram" -> "番組終了"
                        device.sleepTimerMode == "Minutes" && device.sleepTimerRemainingSeconds != null -> {
                            val mins = ((device.sleepTimerRemainingSeconds + 59) / 60).coerceAtLeast(1)
                            "残り${mins}分"
                        }
                        else -> "スリープ"
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (device.isVideoActive) {
                            if ("CycleAudioTrack" in device.commands) {
                                FilterChip(
                                    selected = false,
                                    enabled = !busy,
                                    onClick = { submit { vm.control(device, "CycleAudioTrack") } },
                                    leadingIcon = { Icon(Icons.Outlined.Audiotrack, null, Modifier.size(16.dp)) },
                                    label = { Text(device.audioMode ?: stringResource(R.string.mobile_audio), maxLines = 1) },
                                )
                            }
                            if ("ToggleSubtitle" in device.commands) {
                                FilterChip(
                                    selected = device.isSubtitleEnabled,
                                    enabled = !busy,
                                    onClick = { submit { vm.control(device, "ToggleSubtitle") } },
                                    leadingIcon = { Icon(Icons.Outlined.Subtitles, null, Modifier.size(16.dp)) },
                                    label = { Text(stringResource(R.string.player_subtitles), maxLines = 1) },
                                )
                            }
                            if (device.subtitleLanguages.size >= 2 && device.isSubtitleEnabled && "CycleSubtitleLanguage" in device.commands) {
                                val langLabel = device.subtitleLanguages
                                    .firstOrNull { it.id == device.subtitleLanguageId }?.displayName
                                    ?: device.subtitleLanguages.first().displayName
                                FilterChip(
                                    selected = false,
                                    enabled = !busy,
                                    onClick = { submit { vm.control(device, "CycleSubtitleLanguage") } },
                                    label = { Text(langLabel, maxLines = 1) },
                                )
                            }
                            if (device.canChangeSpeed && "SetPlaybackSpeed" in device.commands) {
                                var speedMenuOpen by remember { mutableStateOf(false) }
                                Box {
                                    FilterChip(
                                        selected = device.playbackRate != 1.0f,
                                        enabled = !busy,
                                        onClick = { speedMenuOpen = true },
                                        leadingIcon = { Icon(Icons.Outlined.Speed, null, Modifier.size(16.dp)) },
                                        label = { Text("${formatSpeed(device.playbackRate)}x", maxLines = 1) },
                                    )
                                    DropdownMenu(expanded = speedMenuOpen, onDismissRequest = { speedMenuOpen = false }) {
                                        PLAYBACK_SPEED_OPTIONS.forEach { speed ->
                                            DropdownMenuItem(
                                                text = { Text("${formatSpeed(speed)}x") },
                                                trailingIcon = if (device.playbackRate == speed) {
                                                    { Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) }
                                                } else null,
                                                onClick = {
                                                    speedMenuOpen = false
                                                    submit { vm.setPlaybackSpeed(device, speed) }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                            if ("ToggleLCrop" in device.commands) {
                                FilterChip(
                                    selected = device.isLCropEnabled,
                                    enabled = !busy,
                                    onClick = { submit { vm.control(device, "ToggleLCrop") } },
                                    leadingIcon = { Icon(Icons.Outlined.Crop, null, Modifier.size(16.dp)) },
                                    label = { Text(stringResource(R.string.player_crop), maxLines = 1) },
                                )
                            }
                            if ("ToggleComment" in device.commands) {
                                FilterChip(
                                    selected = device.isCommentEnabled,
                                    enabled = !busy,
                                    onClick = { submit { vm.control(device, "ToggleComment") } },
                                    leadingIcon = { Icon(Icons.Outlined.ChatBubbleOutline, null, Modifier.size(16.dp)) },
                                    label = { Text(stringResource(R.string.player_comments), maxLines = 1) },
                                )
                            }
                            if ("TakeCapture" in device.commands) {
                                FilterChip(
                                    selected = false,
                                    enabled = !busy,
                                    onClick = { submit { vm.control(device, "TakeCapture") } },
                                    leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(16.dp)) },
                                    label = { Text(stringResource(R.string.player_capture), maxLines = 1) },
                                )
                            }
                        } else if (device.contentType == "JellyfinAudio" && "ToggleKaraoke" in device.commands) {
                            FilterChip(
                                selected = device.isKaraokeEnabled,
                                enabled = !busy,
                                onClick = { submit { vm.control(device, "ToggleKaraoke") } },
                                leadingIcon = { Icon(Icons.Outlined.Mic, null, Modifier.size(16.dp)) },
                                label = { Text("カラオケ", maxLines = 1) },
                            )
                        }
                        if ("ToggleScreenOff" in device.commands) {
                            FilterChip(
                                selected = device.isScreenOff,
                                enabled = !busy,
                                onClick = { submit { vm.control(device, "ToggleScreenOff") } },
                                leadingIcon = { Icon(Icons.Outlined.Bedtime, null, Modifier.size(16.dp)) },
                                label = { Text(stringResource(R.string.player_screen_off), maxLines = 1) },
                            )
                        }
                        if (canSetSleepTimer) {
                            var sleepMenuOpen by remember { mutableStateOf(false) }
                            Box {
                                FilterChip(
                                    selected = isSleepTimerActive,
                                    enabled = !busy,
                                    onClick = { sleepMenuOpen = true },
                                    leadingIcon = { Icon(Icons.Outlined.Timer, null, Modifier.size(16.dp)) },
                                    label = { Text(sleepTimerLabel, maxLines = 1) },
                                )
                                DropdownMenu(expanded = sleepMenuOpen, onDismissRequest = { sleepMenuOpen = false }) {
                                    SLEEP_TIMER_PRESETS.forEach { preset ->
                                        DropdownMenuItem(
                                            text = { Text(preset.label) },
                                            onClick = {
                                                sleepMenuOpen = false
                                                submit { vm.setSleepTimer(device, preset.mode, preset.minutes) }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Data broadcasting remote (Live TV)
                    if (device.contentType == "Live" && "DataBroadcastKey" in device.commands) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { dataBroadcastExpanded = !dataBroadcastExpanded }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "データ放送",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                            )
                            if (device.isDataBroadcastingActive) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = "表示中",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Icon(
                                if (dataBroadcastExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (device.isDataBroadcastingActive) {
                                Button(
                                    enabled = !busy && device.isDataBroadcastingAvailable,
                                    onClick = { submit { vm.dataBroadcastKey(device, "data") } },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                    modifier = Modifier.height(32.dp),
                                ) { Text("d") }
                            } else {
                                FilledTonalButton(
                                    enabled = !busy && device.isDataBroadcastingAvailable,
                                    onClick = { submit { vm.dataBroadcastKey(device, "data") } },
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                    modifier = Modifier.height(32.dp),
                                ) { Text("d") }
                            }
                        }
                        AnimatedVisibility(visible = dataBroadcastExpanded) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    DATA_COLOR_KEYS.forEach { ck ->
                                        Surface(
                                            onClick = { submit { vm.dataBroadcastKey(device, ck.key) } },
                                            enabled = !busy && device.isDataBroadcastingAvailable,
                                            shape = RoundedCornerShape(8.dp),
                                            color = ck.color.copy(alpha = 0.22f),
                                            border = BorderStroke(1.dp, ck.color.copy(alpha = 0.65f)),
                                            modifier = Modifier.weight(1f).height(34.dp),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = ck.label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        FilledTonalIconButton(
                                            enabled = !busy && device.isDataBroadcastingAvailable,
                                            onClick = { submit { vm.dataBroadcastKey(device, "up") } },
                                            modifier = Modifier.size(40.dp),
                                        ) { Icon(Icons.Outlined.KeyboardArrowUp, "上") }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            FilledTonalIconButton(
                                                enabled = !busy && device.isDataBroadcastingAvailable,
                                                onClick = { submit { vm.dataBroadcastKey(device, "left") } },
                                                modifier = Modifier.size(40.dp),
                                            ) { Icon(Icons.Outlined.KeyboardArrowLeft, "左") }
                                            Button(
                                                enabled = !busy && device.isDataBroadcastingAvailable,
                                                onClick = { submit { vm.dataBroadcastKey(device, "enter") } },
                                                contentPadding = PaddingValues(horizontal = 12.dp),
                                                modifier = Modifier.height(40.dp),
                                            ) { Text("決定") }
                                            FilledTonalIconButton(
                                                enabled = !busy && device.isDataBroadcastingAvailable,
                                                onClick = { submit { vm.dataBroadcastKey(device, "right") } },
                                                modifier = Modifier.size(40.dp),
                                            ) { Icon(Icons.Outlined.KeyboardArrowRight, "右") }
                                        }
                                        FilledTonalIconButton(
                                            enabled = !busy && device.isDataBroadcastingAvailable,
                                            onClick = { submit { vm.dataBroadcastKey(device, "down") } },
                                            modifier = Modifier.size(40.dp),
                                        ) { Icon(Icons.Outlined.KeyboardArrowDown, "下") }
                                    }
                                    OutlinedButton(
                                        enabled = !busy && device.isDataBroadcastingAvailable,
                                        onClick = { submit { vm.dataBroadcastKey(device, "back") } },
                                    ) {
                                        Text("戻る")
                                    }
                                }
                                if (!device.isDataBroadcastingAvailable) {
                                    Text(
                                        text = "この番組ではデータ放送を利用できません。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    // CM Skip section (Recorded)
                    if (device.contentType == "Recorded" && ("SetCMSkipMode" in device.commands || "SkipCM" in device.commands)) {
                        val cmLabel = CM_SKIP_MODES.firstOrNull { it.first == device.cmSkipMode }?.second
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = device.cmSkipMode != null) { cmSkipExpanded = !cmSkipExpanded }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "CM スキップ",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                            )
                            if (cmLabel != null) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                ) {
                                    Text(
                                        text = cmLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Icon(
                                if (cmSkipExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if ("SkipCM" in device.commands) {
                                FilledTonalButton(
                                    enabled = !busy && device.cmSkipMode != null && device.isInCmSection,
                                    onClick = { submit { vm.control(device, "SkipCM") } },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier.height(32.dp),
                                ) { Text("本編へ") }
                            }
                        }
                        AnimatedVisibility(visible = cmSkipExpanded && device.cmSkipMode != null) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    CM_SKIP_MODES.forEach { (mode, label) ->
                                        FilterChip(
                                            selected = device.cmSkipMode == mode,
                                            enabled = !busy && "SetCMSkipMode" in device.commands,
                                            onClick = { submit { vm.setCmSkipMode(device, mode) } },
                                            label = { Text(label) },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                if (!device.hasChapters) {
                                    Text(
                                        text = "この録画には CM 区間の判定結果がありません。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Volume card (matches Web: Direct slider mode vs compact Stepper mode)
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (device.isDirectVolumeMode) {
                    var volumeDraft by remember(device.id) { mutableStateOf<Float?>(null) }
                    val displayedVolume = volumeDraft?.roundToInt() ?: (device.volumeLevel ?: 0)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.mobile_volume),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (device.isMuted) stringResource(R.string.mobile_mute) else "$displayedVolume%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if ("VolumeMute" in device.commands) {
                            IconButton(
                                enabled = !busy && device.volume,
                                onClick = { submit { vm.control(device, "VolumeMute") } },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    if (device.isMuted || displayedVolume == 0) Icons.AutoMirrored.Outlined.VolumeOff
                                    else Icons.AutoMirrored.Outlined.VolumeUp,
                                    contentDescription = stringResource(R.string.mobile_mute),
                                    tint = if (device.isMuted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Slider(
                            value = volumeDraft ?: displayedVolume.toFloat(),
                            onValueChange = { volumeDraft = it },
                            onValueChangeFinished = {
                                volumeDraft?.let { v -> submit { vm.setVolume(device, v.roundToInt()) } }
                                volumeDraft = null
                            },
                            valueRange = 0f..100f,
                            enabled = !busy && device.volume,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.mobile_volume),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        if ("VolumeMute" in device.commands) {
                            Surface(
                                onClick = { submit { vm.control(device, "VolumeMute") } },
                                enabled = !busy && device.volume,
                                shape = RoundedCornerShape(10.dp),
                                color = if (device.isMuted) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            ) {
                                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.AutoMirrored.Outlined.VolumeOff,
                                        contentDescription = stringResource(R.string.mobile_mute),
                                        modifier = Modifier.size(18.dp),
                                        tint = if (device.isMuted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                        if ("VolumeDown" in device.commands || "VolumeUp" in device.commands) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.Transparent,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        enabled = !busy && device.volume && "VolumeDown" in device.commands,
                                        onClick = { submit { vm.control(device, "VolumeDown") } },
                                        modifier = Modifier.size(40.dp, 38.dp),
                                    ) {
                                        Icon(Icons.Outlined.Remove, contentDescription = "-", modifier = Modifier.size(18.dp))
                                    }
                                    Box(
                                        Modifier
                                            .width(1.dp)
                                            .height(20.dp)
                                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    )
                                    IconButton(
                                        enabled = !busy && device.volume && "VolumeUp" in device.commands,
                                        onClick = { submit { vm.control(device, "VolumeUp") } },
                                        modifier = Modifier.size(40.dp, 38.dp),
                                    ) {
                                        Icon(Icons.Outlined.Add, contentDescription = "+", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (!device.volume) {
                    Text(
                        text = "テレビが固定音量として報告しています。テレビまたはオーディオ機器側で音量を操作してください。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        // Input source switcher card (matches Web `入力切替`)
        if ("SelectSource" in device.commands && device.inputSources.isNotEmpty()) {
            val selectedSource = device.inputSources.firstOrNull { it.selected }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { sourcesExpanded = !sourcesExpanded }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Outlined.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "入力切替",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        if (selectedSource != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Text(
                                    text = selectedSource.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Icon(
                            if (sourcesExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AnimatedVisibility(visible = sourcesExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                            val selfSource = device.inputSources.firstOrNull { it.id == "komorebi:self" }
                            val externalSources = device.inputSources.filterNot { it.id == "komorebi:self" }
                            if (selfSource != null) {
                                InputSourceTile(
                                    source = selfSource,
                                    busy = busy,
                                    fullRow = true,
                                    onSelect = { submit { vm.selectSource(device, it) } },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            externalSources.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    pair.forEach { src ->
                                        InputSourceTile(
                                            source = src,
                                            busy = busy,
                                            fullRow = false,
                                            onSelect = { submit { vm.selectSource(device, it) } },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                                pair.filter { it.channels.isNotEmpty() }.forEach { src ->
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        src.channels.forEach { ch ->
                                            AssistChip(
                                                enabled = !busy,
                                                onClick = { submit { vm.selectSource(device, ch.id) } },
                                                label = { Text(ch.label, maxLines = 1) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InputSourceTile(
    source: TvInputSource,
    busy: Boolean,
    fullRow: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val stateLabel = when (source.connectionState) {
        "Connected" -> "接続中"
        "Standby" -> "待機中"
        "Disconnected" -> "未接続"
        else -> ""
    }
    val dotColor = when (source.connectionState) {
        "Connected" -> Color(0xFF4CAF50)
        "Standby" -> Color(0xFFFFB300)
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        onClick = { onSelect(source.id) },
        enabled = source.selectable && !busy,
        shape = RoundedCornerShape(10.dp),
        color = if (source.selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            1.dp,
            if (source.selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        ),
        modifier = modifier,
    ) {
        if (fullRow) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Outlined.Tv,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (source.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = source.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (stateLabel.isNotEmpty()) {
                    Text(
                        text = stateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (source.selected) {
                    Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                } else {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 11.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = source.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (source.selected) {
                        Icon(Icons.Filled.Check, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                    } else {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                    }
                }
                if (stateLabel.isNotEmpty()) {
                    Text(
                        text = stateLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun formatSpeed(speed: Float): String =
    if (speed == speed.toInt().toFloat()) "${speed.toInt()}" else speed.toString()

private fun formatRemoteTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0L)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val secs = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, secs)
    else "%02d:%02d".format(minutes, secs)
}

@Composable
internal fun MobileCastMiniBar(
    device: TvReceiver,
    onOpenRemote: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val statusText = when {
        !device.isMediaActive -> stringResource(R.string.mobile_cast_idle)
        device.playing -> stringResource(R.string.mobile_cast_playing)
        else -> stringResource(R.string.mobile_cast_paused)
    }
    val progress = if (device.seekable && device.duration > 0.0) {
        (device.position / device.duration).toFloat().coerceIn(0f, 1f)
    } else null

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenRemote)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Filled.CastConnected,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = device.title.ifBlank { device.name },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${device.name} · $statusText",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (device.isMediaActive && ("Play" in device.commands || "Pause" in device.commands)) {
                    IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(36.dp)) {
                        Icon(
                            if (device.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(onClick = onDisconnect, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.mobile_cast_disconnect),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MobileExternalDisplayCastBar(
    displayName: String,
    onSwitchToRemote: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onSwitchToRemote)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Outlined.Tv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.mobile_cast_mode),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                FilledTonalButton(
                    onClick = onSwitchToRemote,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text(stringResource(R.string.mobile_remote_mode), style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = onDisconnect, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.mobile_cast_disconnect),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun MobileExternalHandoffResumeBar(
    title: String,
    displayName: String,
    onResume: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onResume)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Outlined.Tv,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = title.ifBlank { displayName },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.mobile_external_handoff_disconnected),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onResume,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp),
                ) {
                    Text(stringResource(R.string.mobile_external_handoff_resume), style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.mobile_external_handoff_dismiss),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
