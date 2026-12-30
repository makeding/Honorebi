package moe.huggy.honorebi.ui.mobile

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.RecordedProgram
import moe.huggy.honorebi.data.offline.OfflineDownload
import moe.huggy.honorebi.data.offline.OfflineDownloadState

/** The root supplies the download action only when the backend supports offline saving. */
internal val LocalOfflineDownload = staticCompositionLocalOf<((RecordedProgram) -> Unit)?> { null }
internal val LocalOfflineMeteredSetting = staticCompositionLocalOf<Pair<Boolean, (Boolean) -> Unit>?> { null }

@Composable
internal fun MobileOfflineDownloadDialog(
    program: RecordedProgram,
    isMetered: Boolean,
    allowMetered: Boolean,
    onDismiss: () -> Unit,
    onStart: (quality: String, meteredApproved: Boolean) -> Unit,
) {
    var quality by remember(program.id) { mutableStateOf("720p") }
    var hevc by remember(program.id) { mutableStateOf(true) }
    var fps24 by remember(program.id) { mutableStateOf(true) }
    var confirmMetered by remember(program.id) { mutableStateOf(false) }
    fun start(approved: Boolean) {
        val value = quality + (if (hevc && quality != "copy") "-hevc" else "") +
            (if (fps24 && quality != "copy" && quality != "1080p-60fps") "-24fps" else "")
        onStart(value, approved)
    }
    if (confirmMetered) {
        AlertDialog(onDismissRequest = { confirmMetered = false },
            title = { Text(stringResource(R.string.mobile_offline_metered_title)) },
            text = { Text(stringResource(R.string.mobile_offline_metered_message)) },
            confirmButton = { TextButton(onClick = { start(true) }) { Text(stringResource(R.string.mobile_offline_continue)) } },
            dismissButton = { TextButton(onClick = { confirmMetered = false }) { Text(stringResource(android.R.string.cancel)) } })
    } else {
        AlertDialog(onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.mobile_offline_download)) },
            text = {
                Column {
                    Text(program.title)
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { expanded = true }) { Text(quality) }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            listOf("copy", "1080p-60fps", "1080p", "810p", "720p", "540p", "480p", "360p", "240p").forEach { choice ->
                                DropdownMenuItem(text = { Text(choice) }, onClick = { quality = choice; expanded = false })
                            }
                        }
                    }
                    val kbps = when (quality) {
                        "1080p-60fps", "1080p" -> if (hevc) 3000 else 9500
                        "810p" -> if (hevc) 2500 else 5500
                        "720p" -> if (hevc) 2000 else 4500
                        "540p" -> if (hevc) 1400 else 3000
                        "480p" -> if (hevc) 1050 else 2000
                        "360p" -> if (hevc) 750 else 1100
                        "240p" -> if (hevc) 450 else 550
                        else -> 0
                    }
                    if (kbps > 0 && program.recordedVideo.duration > 0) {
                        val mb = ((kbps * (if (hevc) 0.75 else 0.85) + 192) * program.recordedVideo.duration / 8 / 1024).toInt()
                        Text(stringResource(R.string.mobile_offline_estimated, mb))
                    }
                    Row { Checkbox(hevc, { hevc = it }, enabled = quality != "copy"); Text("HEVC") }
                    Row { Checkbox(fps24, { fps24 = it }, enabled = quality != "copy" && quality != "1080p-60fps"); Text("24fps") }
                }
            },
            confirmButton = { TextButton(onClick = { if (isMetered && !allowMetered) confirmMetered = true else start(false) }) { Text(stringResource(R.string.mobile_offline_download)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } })
    }
}

@Composable
internal fun MobileOfflineList(
    downloads: List<OfflineDownload>,
    onPlay: (OfflineDownload) -> Unit,
    onDelete: (OfflineDownload) -> Unit,
    onCancel: (OfflineDownload) -> Unit,
    onContinue: (OfflineDownload) -> Unit,
    allowMetered: Boolean,
    onAllowMetered: (Boolean) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(R.string.mobile_offline_allow_metered), modifier = Modifier.weight(1f))
                Switch(checked = allowMetered, onCheckedChange = onAllowMetered)
            }
        }
        if (downloads.isEmpty()) item { Text(stringResource(R.string.mobile_offline_empty)) }
        items(downloads, key = { it.id }) { item ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall)
                    val stateLabel = stringResource(when (item.state) {
                        OfflineDownloadState.WAITING -> R.string.mobile_offline_waiting
                        OfflineDownloadState.DOWNLOADING -> R.string.mobile_offline_downloading
                        OfflineDownloadState.FINALIZING -> R.string.mobile_offline_finalizing
                        OfflineDownloadState.COMPLETED -> R.string.mobile_offline_completed
                        OfflineDownloadState.FAILED -> R.string.mobile_offline_failed
                        OfflineDownloadState.CANCELLED -> R.string.mobile_offline_cancelled
                        OfflineDownloadState.PAUSED_METERED -> R.string.mobile_offline_paused
                    })
                    Text("${item.quality} · ${item.bytes / 1024 / 1024} MB · $stateLabel", style = MaterialTheme.typography.bodySmall)
                    if (item.error.isNotBlank()) Text(item.error, color = MaterialTheme.colorScheme.error)
                    if (item.state == OfflineDownloadState.FAILED) Text(stringResource(R.string.mobile_offline_retry_hint), style = MaterialTheme.typography.bodySmall)
                    Row {
                        if (item.state == OfflineDownloadState.COMPLETED) {
                            TextButton(onClick = { onPlay(item) }) { Text(stringResource(R.string.mobile_offline_play)) }
                        }
                        if (item.state == OfflineDownloadState.PAUSED_METERED || item.state == OfflineDownloadState.FAILED) {
                            TextButton(onClick = { onContinue(item) }) { Text(stringResource(R.string.mobile_offline_continue)) }
                        }
                        if (item.state in listOf(OfflineDownloadState.WAITING, OfflineDownloadState.DOWNLOADING, OfflineDownloadState.FINALIZING, OfflineDownloadState.PAUSED_METERED)) {
                            TextButton(onClick = { onCancel(item) }) { Text(stringResource(android.R.string.cancel)) }
                        } else {
                            TextButton(onClick = { onDelete(item) }) { Text(stringResource(R.string.appstrings_button_delete)) }
                        }
                    }
                }
            }
        }
    }
}
