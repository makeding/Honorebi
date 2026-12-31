package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import moe.huggy.honorebi.data.offline.OfflineDownload
import moe.huggy.honorebi.data.offline.OfflineDownloadManager
import moe.huggy.honorebi.data.offline.OfflineDownloadState
import moe.huggy.honorebi.data.offline.OfflineGenerationStore
import java.util.Locale

/** The root supplies the download action only when the backend supports offline saving. */
internal val LocalOfflineDownload = staticCompositionLocalOf<((RecordedProgram) -> Unit)?> { null }
internal val LocalOfflineMeteredSetting = staticCompositionLocalOf<Pair<Boolean, (Boolean) -> Unit>?> { null }
internal val LocalOfflineItems = staticCompositionLocalOf<List<OfflineDownload>> { emptyList() }
internal val LocalOfflinePlaybackItems = staticCompositionLocalOf<List<OfflineDownload>> { emptyList() }
internal val LocalPlayOffline = staticCompositionLocalOf<((OfflineDownload) -> Unit)?> { null }

internal fun offlineStatus(items: List<OfflineDownload>, videoId: Int): OfflineDownloadState? =
    items.firstOrNull { it.videoId == videoId && it.state in OfflineDownloadManager.pendingStates }?.state
        ?: items.firstOrNull { it.videoId == videoId && it.state == OfflineDownloadState.COMPLETED }?.state

private val OFFLINE_QUALITY_CHOICES = listOf(
    "copy" to "copy",
    "1080p-60fps" to "1080p (60fps)",
    "1080p" to "1080p",
    "810p" to "810p",
    "720p" to "720p",
    "540p" to "540p",
    "480p" to "480p",
    "360p" to "360p",
    "240p" to "240p",
)

private fun formatOfflineQualityLabel(raw: String, original: String): String {
    if (raw == "copy") return original
    return raw.replace("-hevc", " · HEVC").replace("-24fps", " · 24fps").replace("-60fps", " (60fps)")
}

private fun formatOfflineBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else if (mb >= 10.0) {
        String.format(Locale.US, "%.0f MB", mb)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}

@Composable
internal fun MobileOfflineDownloadDialog(
    program: RecordedProgram,
    isMetered: Boolean,
    allowMetered: Boolean,
    onDismiss: () -> Unit,
    onStart: (quality: String, meteredApproved: Boolean) -> Unit,
) {
    val currentState = offlineStatus(LocalOfflineItems.current, program.id)
    val pending = currentState != null && currentState in OfflineDownloadManager.pendingStates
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
        AlertDialog(
            onDismissRequest = { confirmMetered = false },
            title = { Text(stringResource(R.string.mobile_offline_metered_title)) },
            text = { Text(stringResource(R.string.mobile_offline_metered_message)) },
            confirmButton = {
                Button(onClick = { start(true) }) {
                    Text(stringResource(R.string.mobile_offline_continue))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmMetered = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.mobile_offline_download)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DecoratedProgramText(
                        text = program.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (currentState != null) {
                        val statusLabel = when (currentState) {
                            OfflineDownloadState.WAITING -> R.string.mobile_offline_waiting
                            OfflineDownloadState.DOWNLOADING -> R.string.mobile_offline_downloading
                            OfflineDownloadState.FINALIZING -> R.string.mobile_offline_finalizing
                            OfflineDownloadState.PAUSED_METERED -> R.string.mobile_offline_paused
                            OfflineDownloadState.PAUSED -> R.string.mobile_offline_paused_manual
                            else -> R.string.mobile_offline_completed
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                stringResource(statusLabel),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    var expanded by remember { mutableStateOf(false) }
                    val selectedLabel = if (quality == "copy") stringResource(R.string.mobile_offline_original_copy)
                        else OFFLINE_QUALITY_CHOICES.firstOrNull { it.first == quality }?.second ?: quality
                    Box {
                        Surface(
                            onClick = { expanded = true },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.mobile_offline_quality), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(selectedLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                }
                                Icon(Icons.Outlined.ArrowDropDown, null)
                            }
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            OFFLINE_QUALITY_CHOICES.forEach { (value, label) ->
                                DropdownMenuItem(
                                    text = { Text(if (value == "copy") stringResource(R.string.mobile_offline_original_copy) else label) },
                                    trailingIcon = { if (value == quality) Icon(Icons.Outlined.Check, null) },
                                    onClick = { quality = value; expanded = false },
                                )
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
                        Text(
                            stringResource(R.string.mobile_offline_estimated, mb),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val canHevc = quality != "copy"
                    val canFps24 = quality != "copy" && quality != "1080p-60fps"
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = canHevc) { hevc = !hevc },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.mobile_offline_hevc), style = MaterialTheme.typography.bodyMedium)
                            Text(stringResource(R.string.mobile_offline_hevc_savings), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = hevc && canHevc, onCheckedChange = { hevc = it }, enabled = canHevc)
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = canFps24) { fps24 = !fps24 },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.mobile_offline_24fps), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = fps24 && canFps24, onCheckedChange = { fps24 = it }, enabled = canFps24)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !pending,
                    onClick = { if (isMetered && !allowMetered) confirmMetered = true else start(false) },
                ) {
                    Text(stringResource(R.string.mobile_offline_download))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
internal fun MobileOfflineList(
    downloads: List<OfflineDownload>,
    onPlay: (OfflineDownload) -> Unit,
    onDelete: (OfflineDownload) -> Unit,
    onCancel: (OfflineDownload) -> Unit,
    onPause: (OfflineDownload) -> Unit,
    onContinue: (OfflineDownload) -> Unit,
    allowMetered: Boolean,
    onAllowMetered: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val completed = remember(downloads) { downloads.filter { it.state == OfflineDownloadState.COMPLETED } }
    val totalBytes = remember(completed) { completed.sumOf { it.bytes } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.mobile_offline_allow_metered),
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Switch(checked = allowMetered, onCheckedChange = onAllowMetered)
                    }
                    if (completed.isNotEmpty()) {
                        Text(
                            stringResource(R.string.mobile_offline_saved_total, completed.size, formatOfflineBytes(totalBytes)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (downloads.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Outlined.CloudDownload,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.mobile_offline_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(downloads, key = { it.id }) { item ->
            val isCompleted = item.state == OfflineDownloadState.COMPLETED
            val isActive = item.state in OfflineDownloadManager.activeStates
            val isPending = item.state in OfflineDownloadManager.pendingStates
            val isFailed = item.state == OfflineDownloadState.FAILED
            val isPaused = item.state == OfflineDownloadState.PAUSED_METERED || item.state == OfflineDownloadState.PAUSED
            val totalMs = (org.json.JSONObject(item.programJson).getJSONObject("recorded_video").getDouble("duration") * 1000).toLong()
            val progress = if (totalMs > 0) (item.progressMs.toFloat() / totalMs).coerceIn(0f, 0.99f) else 0f
            val stateLabel = stringResource(
                when (item.state) {
                    OfflineDownloadState.WAITING -> R.string.mobile_offline_waiting
                    OfflineDownloadState.DOWNLOADING -> R.string.mobile_offline_downloading
                    OfflineDownloadState.FINALIZING -> R.string.mobile_offline_finalizing
                    OfflineDownloadState.COMPLETED -> R.string.mobile_offline_completed
                    OfflineDownloadState.FAILED -> R.string.mobile_offline_failed
                    OfflineDownloadState.CANCELLED -> R.string.mobile_offline_cancelled
                    OfflineDownloadState.PAUSED_METERED -> R.string.mobile_offline_paused
                    OfflineDownloadState.PAUSED -> R.string.mobile_offline_paused_manual
                }
            )
            val canOpen = item.state != OfflineDownloadState.CANCELLED
            Surface(
                onClick = { if (canOpen) onPlay(item) },
                enabled = canOpen,
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val thumbnail = OfflineGenerationStore(context).directory(item.generation).resolve("thumbnail.webp")
                        Box(
                            Modifier
                                .size(116.dp, 65.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (thumbnail.isFile) {
                                AsyncImage(thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            } else {
                                Icon(
                                    if (isFailed) Icons.Outlined.ErrorOutline else Icons.Outlined.Movie,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!isCompleted) {
                                val badgeColor = when {
                                    isFailed -> Color(0xFFD32F2F)
                                    isPaused -> Color(0xFFE65100)
                                    else -> Color.Black.copy(alpha = 0.72f)
                                }
                                Surface(
                                    shape = RoundedCornerShape(3.dp),
                                    color = badgeColor,
                                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                                ) {
                                    Text(
                                        stateLabel,
                                        fontSize = 9.sp,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            DecoratedProgramText(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${formatOfflineQualityLabel(item.quality, stringResource(R.string.mobile_offline_original))} · ${formatOfflineBytes(item.bytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.state == OfflineDownloadState.DOWNLOADING && item.progressMs > 0 && totalMs > 0) {
                                Text(stringResource(R.string.mobile_offline_progress, (progress * 100).toInt(), (item.etaSeconds / 60).coerceAtLeast(1)), style = MaterialTheme.typography.labelSmall)
                            }
                            if (item.error.isNotBlank()) {
                                Text(
                                    item.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (item.state == OfflineDownloadState.WAITING || item.state == OfflineDownloadState.DOWNLOADING) {
                                IconButton(onClick = { onPause(item) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.Pause, stringResource(R.string.mobile_offline_pause))
                                }
                            }
                            if (isPaused || isFailed) {
                                IconButton(onClick = { onContinue(item) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.Refresh, stringResource(R.string.mobile_offline_continue), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (isPending) {
                                IconButton(onClick = { onCancel(item) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.Close, stringResource(android.R.string.cancel))
                                }
                            } else {
                                IconButton(onClick = { onDelete(item) }, modifier = Modifier.size(36.dp)) {
                                    Icon(Icons.Outlined.Delete, stringResource(R.string.appstrings_button_delete))
                                }
                            }
                        }
                    }
                    if (isActive) {
                        if (item.progressMs > 0 && totalMs > 0) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp))
                        else LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp))
                    }
                }
            }
        }
    }
}
