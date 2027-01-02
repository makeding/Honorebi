package moe.huggy.honorebi.ui.mobile

import android.os.StatFs
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import org.json.JSONObject
import java.io.File
import java.util.Locale

internal data class OfflineSeriesDownloadRequest(
    val seriesId: Int,
    val title: String,
    val programCount: Int,
)

/** The root supplies the download action only when the backend supports offline saving. */
internal val LocalOfflineDownload = staticCompositionLocalOf<((RecordedProgram) -> Unit)?> { null }
internal val LocalOfflineSeriesDownload = staticCompositionLocalOf<((seriesId: Int, seriesTitle: String, programCount: Int) -> Unit)?> { null }
internal val LocalOfflineMeteredSetting = staticCompositionLocalOf<Pair<Boolean, (Boolean) -> Unit>?> { null }
internal val LocalOfflineItems = staticCompositionLocalOf<List<OfflineDownload>> { emptyList() }
internal val LocalOfflinePlaybackItems = staticCompositionLocalOf<List<OfflineDownload>> { emptyList() }
internal val LocalPlayOffline = staticCompositionLocalOf<((OfflineDownload) -> Unit)?> { null }

internal fun offlineStatus(items: List<OfflineDownload>, videoId: Int): OfflineDownloadState? =
    items.firstOrNull { it.videoId == videoId && it.state in OfflineDownloadManager.pendingStates }?.state
        ?: items.firstOrNull { it.videoId == videoId && it.state == OfflineDownloadState.COMPLETED }?.state

internal data class OfflineProgramMeta(
    val durationSec: Double = 0.0,
    val startTime: String = "",
    val channelId: String = "",
    val channelName: String = "",
    val channelNumber: String = "",
    val channelType: String = "",
    val seriesId: Int? = null,
    val seriesName: String? = null,
    val episodeNumber: String? = null,
) {
    val durationMs: Long get() = (durationSec * 1000.0).toLong().coerceAtLeast(0L)
    val durationMinutes: Int get() = (durationSec / 60.0).toInt().coerceAtLeast(0)
    val isIptv: Boolean get() = channelType.equals("IPTV", ignoreCase = true)
    val seriesKey: String?
        get() = when {
            seriesId != null -> "id:$seriesId"
            !seriesName.isNullOrBlank() -> "name:$seriesName"
            else -> null
        }
}

internal data class OfflineDownloadEntry(
    val item: OfflineDownload,
    val meta: OfflineProgramMeta,
)

internal data class OfflineSeriesGroup(
    val key: String,
    val title: String,
    val entries: List<OfflineDownloadEntry>,
) {
    val completedCount: Int get() = entries.count { it.item.state == OfflineDownloadState.COMPLETED }
    val activeCount: Int get() = entries.count { it.item.state in OfflineDownloadManager.activeStates }
    val totalBytes: Long get() = entries.sumOf { it.item.bytes }
    val representative: OfflineDownloadEntry get() = entries.first()
}

internal data class OfflineGroupedResult(
    val seriesGroups: List<OfflineSeriesGroup>,
    val standalone: List<OfflineDownloadEntry>,
)

internal fun parseOfflineProgramMeta(programJson: String): OfflineProgramMeta {
    if (programJson.isBlank()) return OfflineProgramMeta()
    return runCatching {
        val obj = JSONObject(programJson)
        val video = obj.optJSONObject("recorded_video")
        val durationSec = video?.optDouble("duration", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 }
            ?: obj.optDouble("duration", 0.0).takeIf { !it.isNaN() && it > 0.0 }
            ?: 0.0
        val channel = obj.optJSONObject("channel")
        val seriesId = if (obj.has("series_id") && !obj.isNull("series_id")) obj.optInt("series_id") else null
        val seriesName = obj.optString("series_name", "").ifBlank {
            obj.optString("series_title", "").ifBlank { obj.optString("seriesName", "") }
        }.ifBlank { null }
        val episodeNumber = obj.optString("episode_number", "").ifBlank { null }
        OfflineProgramMeta(
            durationSec = durationSec,
            startTime = obj.optString("start_time", ""),
            channelId = channel?.optString("id", "").orEmpty(),
            channelName = channel?.optString("name", "").orEmpty(),
            channelNumber = channel?.optString("channel_number", "").orEmpty(),
            channelType = channel?.optString("type", "").orEmpty(),
            seriesId = seriesId,
            seriesName = seriesName,
            episodeNumber = episodeNumber,
        )
    }.getOrDefault(OfflineProgramMeta())
}

internal fun groupOfflineDownloadsBySeries(entries: List<OfflineDownloadEntry>): OfflineGroupedResult {
    val grouped = LinkedHashMap<String, MutableList<OfflineDownloadEntry>>()
    val standalone = mutableListOf<OfflineDownloadEntry>()
    for (entry in entries) {
        val key = entry.meta.seriesKey
        if (key != null) {
            grouped.getOrPut(key) { mutableListOf() }.add(entry)
        } else {
            standalone.add(entry)
        }
    }
    val seriesGroups = grouped.map { (key, list) ->
        val sorted = list.sortedWith(compareBy<OfflineDownloadEntry> { it.meta.startTime }.thenBy { it.item.videoId })
        val title = sorted.firstNotNullOfOrNull { it.meta.seriesName?.takeIf(String::isNotBlank) }
            ?: sorted.first().item.title
        OfflineSeriesGroup(key = key, title = title, entries = sorted)
    }
    return OfflineGroupedResult(seriesGroups = seriesGroups, standalone = standalone)
}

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

internal fun formatOfflineBytes(bytes: Long): String {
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

private data class DeviceStorageStats(
    val totalBytes: Long,
    val availableBytes: Long,
) {
    val usedBytes: Long get() = (totalBytes - availableBytes).coerceAtLeast(0L)
}

private fun queryDeviceStorage(dir: File): DeviceStorageStats? = runCatching {
    val stat = StatFs(dir.path)
    DeviceStorageStats(
        totalBytes = stat.totalBytes.coerceAtLeast(0L),
        availableBytes = stat.availableBytes.coerceAtLeast(0L),
    )
}.getOrNull()

@Composable
private fun OfflineQualityOptionsColumn(
    quality: String,
    onQualityChange: (String) -> Unit,
    hevc: Boolean,
    onHevcChange: (Boolean) -> Unit,
    fps24: Boolean,
    onFps24Change: (Boolean) -> Unit,
    durationSec: Double = 0.0,
) {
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
                    onClick = { onQualityChange(value); expanded = false },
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
    if (kbps > 0 && durationSec > 0) {
        val mb = ((kbps * (if (hevc) 0.75 else 0.85) + 192) * durationSec / 8 / 1024).toInt()
        Text(
            stringResource(R.string.mobile_offline_estimated, mb),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    val canHevc = quality != "copy"
    val canFps24 = quality != "copy" && quality != "1080p-60fps"
    Row(
        Modifier.fillMaxWidth().clickable(enabled = canHevc) { onHevcChange(!hevc) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.mobile_offline_hevc), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.mobile_offline_hevc_savings), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = hevc && canHevc, onCheckedChange = onHevcChange, enabled = canHevc)
    }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = canFps24) { onFps24Change(!fps24) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.mobile_offline_24fps), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = fps24 && canFps24, onCheckedChange = onFps24Change, enabled = canFps24)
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
                    OfflineQualityOptionsColumn(
                        quality = quality,
                        onQualityChange = { quality = it },
                        hevc = hevc,
                        onHevcChange = { hevc = it },
                        fps24 = fps24,
                        onFps24Change = { fps24 = it },
                        durationSec = program.recordedVideo.duration,
                    )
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
internal fun MobileOfflineSeriesDownloadDialog(
    seriesTitle: String,
    episodeCount: Int,
    isMetered: Boolean,
    allowMetered: Boolean,
    onDismiss: () -> Unit,
    onStart: (quality: String, meteredApproved: Boolean) -> Unit,
) {
    var quality by remember(seriesTitle) { mutableStateOf("720p") }
    var hevc by remember(seriesTitle) { mutableStateOf(true) }
    var fps24 by remember(seriesTitle) { mutableStateOf(true) }
    var confirmMetered by remember(seriesTitle) { mutableStateOf(false) }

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
            title = { Text(stringResource(R.string.mobile_offline_download_series)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DecoratedProgramText(
                        text = seriesTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (episodeCount > 0) stringResource(R.string.mobile_offline_series_download_hint_count, episodeCount)
                        else stringResource(R.string.mobile_offline_series_download_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OfflineQualityOptionsColumn(
                        quality = quality,
                        onQualityChange = { quality = it },
                        hevc = hevc,
                        onHevcChange = { hevc = it },
                        fps24 = fps24,
                        onFps24Change = { fps24 = it },
                    )
                }
            },
            confirmButton = {
                Button(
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

private enum class OfflineViewMode { ALL, SERIES }

@Composable
internal fun MobileOfflineList(
    downloads: List<OfflineDownload>,
    logos: Map<String, String> = emptyMap(),
    onPlay: (OfflineDownload) -> Unit,
    onDelete: (OfflineDownload) -> Unit,
    onDeleteMany: (List<OfflineDownload>) -> Unit = { list -> list.forEach(onDelete) },
    onCancel: (OfflineDownload) -> Unit,
    onPause: (OfflineDownload) -> Unit,
    onContinue: (OfflineDownload) -> Unit,
    allowMetered: Boolean,
    onAllowMetered: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val generationStore = remember(context) { OfflineGenerationStore(context) }
    val entries = remember(downloads) {
        downloads.map { OfflineDownloadEntry(it, parseOfflineProgramMeta(it.programJson)) }
    }
    val grouped = remember(entries) { groupOfflineDownloadsBySeries(entries) }
    val completed = remember(downloads) { downloads.filter { it.state == OfflineDownloadState.COMPLETED } }
    val active = remember(downloads) { downloads.filter { it.state in OfflineDownloadManager.activeStates } }
    val failedOrCancelled = remember(downloads) {
        downloads.filter { it.state == OfflineDownloadState.FAILED || it.state == OfflineDownloadState.CANCELLED }
    }
    val totalOfflineBytes = remember(downloads) { downloads.sumOf { it.bytes } }
    val completedBytes = remember(completed) { completed.sumOf { it.bytes } }
    val storageStats = remember(downloads.size, totalOfflineBytes) { queryDeviceStorage(context.filesDir) }

    var viewMode by rememberSaveable { mutableStateOf(OfflineViewMode.ALL) }
    var selectedSeriesKey by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDeleteTargets by remember { mutableStateOf<Pair<String, List<OfflineDownload>>?>(null) }

    val selectedSeries = remember(selectedSeriesKey, grouped) {
        selectedSeriesKey?.let { key -> grouped.seriesGroups.firstOrNull { it.key == key } }
    }
    LaunchedEffect(selectedSeriesKey, selectedSeries) {
        if (selectedSeriesKey != null && selectedSeries == null) {
            selectedSeriesKey = null
        }
    }
    BackHandler(enabled = selectedSeries != null) {
        selectedSeriesKey = null
    }

    confirmDeleteTargets?.let { (message, targets) ->
        AlertDialog(
            onDismissRequest = { confirmDeleteTargets = null },
            title = { Text(stringResource(R.string.mobile_offline_storage_delete_title)) },
            text = { Text(message) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteMany(targets)
                        confirmDeleteTargets = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.appstrings_button_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteTargets = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (selectedSeries != null) {
            item(key = "series-header") {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        IconButton(onClick = { selectedSeriesKey = null }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.components_close))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            DecoratedProgramText(
                                text = selectedSeries.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(
                                    R.string.mobile_offline_series_summary,
                                    selectedSeries.completedCount,
                                    selectedSeries.entries.size,
                                    formatOfflineBytes(selectedSeries.totalBytes),
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val deleteSeriesMsg = stringResource(
                            R.string.mobile_offline_delete_series_confirm,
                            selectedSeries.title,
                            selectedSeries.entries.size,
                            formatOfflineBytes(selectedSeries.totalBytes),
                        )
                        IconButton(
                            onClick = { confirmDeleteTargets = deleteSeriesMsg to selectedSeries.entries.map { it.item } },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(Icons.Outlined.Delete, stringResource(R.string.appstrings_button_delete))
                        }
                    }
                }
            }
            items(selectedSeries.entries, key = { it.item.id }) { entry ->
                OfflineDownloadCard(
                    entry = entry,
                    generationStore = generationStore,
                    logos = logos,
                    onPlay = onPlay,
                    onDelete = onDelete,
                    onCancel = onCancel,
                    onPause = onPause,
                    onContinue = onContinue,
                )
            }
            return@LazyColumn
        }

        // Storage management & metered network card
        item(key = "storage-card") {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Storage,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            stringResource(R.string.mobile_offline_storage_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            formatOfflineBytes(totalOfflineBytes),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (storageStats != null && storageStats.totalBytes > 0L) {
                        val offlineRatio = (totalOfflineBytes.toFloat() / storageStats.totalBytes.toFloat()).coerceIn(0f, 1f)
                        val otherUsedRatio = ((storageStats.usedBytes - totalOfflineBytes).coerceAtLeast(0L).toFloat() / storageStats.totalBytes.toFloat()).coerceIn(0f, 1f - offlineRatio)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            if (offlineRatio > 0f) {
                                Box(
                                    Modifier
                                        .fillMaxHeight()
                                        .weight(offlineRatio.coerceAtLeast(0.015f))
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                            if (otherUsedRatio > 0f) {
                                Box(
                                    Modifier
                                        .fillMaxHeight()
                                        .weight(otherUsedRatio)
                                        .background(MaterialTheme.colorScheme.outlineVariant),
                                )
                            }
                            val freeWeight = (1f - offlineRatio - otherUsedRatio).coerceAtLeast(0f)
                            if (freeWeight > 0f) {
                                Spacer(Modifier.weight(freeWeight))
                            }
                        }
                    }
                    val statusSummary = buildList {
                        add(stringResource(R.string.mobile_offline_saved_total, completed.size, formatOfflineBytes(completedBytes)))
                        if (active.isNotEmpty()) {
                            add(stringResource(R.string.mobile_offline_active_count, active.size))
                        }
                    }.joinToString(" · ")
                    Text(
                        statusSummary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (storageStats != null && storageStats.totalBytes > 0L) {
                        Text(
                            stringResource(
                                R.string.mobile_offline_storage_free,
                                formatOfflineBytes(storageStats.availableBytes),
                                formatOfflineBytes(storageStats.totalBytes),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (completed.isNotEmpty() || failedOrCancelled.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (completed.isNotEmpty()) {
                                val clearSavedMsg = stringResource(
                                    R.string.mobile_offline_delete_all_saved_confirm,
                                    completed.size,
                                    formatOfflineBytes(completedBytes),
                                )
                                OutlinedButton(
                                    onClick = { confirmDeleteTargets = clearSavedMsg to completed },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(32.dp),
                                ) {
                                    Icon(Icons.Outlined.DeleteSweep, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        stringResource(R.string.mobile_offline_delete_all_saved),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            if (failedOrCancelled.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { onDeleteMany(failedOrCancelled) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(32.dp),
                                ) {
                                    Icon(Icons.Outlined.ClearAll, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        stringResource(R.string.mobile_offline_clear_failed),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.mobile_offline_allow_metered),
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Switch(checked = allowMetered, onCheckedChange = onAllowMetered)
                    }
                }
            }
        }

        if (downloads.isNotEmpty()) {
            item(key = "view-mode-strip") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = viewMode == OfflineViewMode.ALL,
                        onClick = { viewMode = OfflineViewMode.ALL },
                        label = { Text(stringResource(R.string.mobile_offline_tab_all, downloads.size)) },
                    )
                    FilterChip(
                        selected = viewMode == OfflineViewMode.SERIES,
                        onClick = { viewMode = OfflineViewMode.SERIES },
                        label = { Text(stringResource(R.string.mobile_offline_tab_series, grouped.seriesGroups.size)) },
                    )
                }
            }
        }

        if (downloads.isEmpty()) {
            item(key = "empty") {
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
        } else if (viewMode == OfflineViewMode.SERIES) {
            items(grouped.seriesGroups, key = { "series:${it.key}" }) { group ->
                val rep = group.representative
                val deleteSeriesMsg = stringResource(
                    R.string.mobile_offline_delete_series_confirm,
                    group.title,
                    group.entries.size,
                    formatOfflineBytes(group.totalBytes),
                )
                OfflineSeriesCard(
                    group = group,
                    generationStore = generationStore,
                    logos = logos,
                    onOpen = { selectedSeriesKey = group.key },
                    onDelete = { confirmDeleteTargets = deleteSeriesMsg to group.entries.map { it.item } },
                )
            }
            if (grouped.standalone.isNotEmpty()) {
                if (grouped.seriesGroups.isNotEmpty()) {
                    item(key = "standalone-header") {
                        Text(
                            stringResource(R.string.mobile_offline_standalone_section, grouped.standalone.size),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                items(grouped.standalone, key = { it.item.id }) { entry ->
                    OfflineDownloadCard(
                        entry = entry,
                        generationStore = generationStore,
                        logos = logos,
                        onPlay = onPlay,
                        onDelete = onDelete,
                        onCancel = onCancel,
                        onPause = onPause,
                        onContinue = onContinue,
                    )
                }
            }
        } else {
            items(entries, key = { it.item.id }) { entry ->
                OfflineDownloadCard(
                    entry = entry,
                    generationStore = generationStore,
                    logos = logos,
                    onPlay = onPlay,
                    onDelete = onDelete,
                    onCancel = onCancel,
                    onPause = onPause,
                    onContinue = onContinue,
                )
            }
        }
    }
}

@Composable
private fun OfflineThumbnailChannelLogo(
    generationDir: File,
    meta: OfflineProgramMeta,
    logos: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    val localLogo = generationDir.resolve("channel_logo.png")
    val remoteLogo = if (meta.channelId.isNotBlank()) logos[meta.channelId].orEmpty() else ""
    val hasLogo = localLogo.isFile || remoteLogo.isNotBlank() || meta.channelNumber.isNotBlank()
    if (!hasLogo) return
    val bgColor = if (meta.isIptv) Color(0xFF707070) else Color.Black.copy(alpha = 0.65f)
    Box(
        modifier = modifier
            .size(30.dp, 17.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        when {
            localLogo.isFile -> AsyncImage(
                model = localLogo,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = if (meta.isIptv) ContentScale.Fit else ContentScale.Crop,
            )
            remoteLogo.isNotBlank() -> ChannelLogoBox(
                logoUrl = remoteLogo,
                isIptv = meta.isIptv,
                fallbackText = meta.channelNumber,
                width = 30.dp,
                height = 17.dp,
                cornerRadius = 3.dp,
            )
            else -> Text(
                meta.channelNumber,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun OfflineSeriesCard(
    group: OfflineSeriesGroup,
    generationStore: OfflineGenerationStore,
    logos: Map<String, String>,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val rep = group.representative
    val repDir = generationStore.directory(rep.item.generation)
    val thumbnail = repDir.resolve("thumbnail.webp")
    val isActive = group.activeCount > 0
    Surface(
        onClick = onOpen,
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
                Box(
                    Modifier
                        .size(124.dp, 70.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (thumbnail.isFile) {
                        AsyncImage(thumbnail, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    } else {
                        Icon(
                            Icons.Outlined.VideoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isActive) {
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = Color.Black.copy(alpha = 0.72f),
                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                        ) {
                            Text(
                                stringResource(R.string.mobile_offline_downloading),
                                fontSize = 9.sp,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                    OfflineThumbnailChannelLogo(
                        generationDir = repDir,
                        meta = rep.meta,
                        logos = logos,
                        modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        Text(
                            stringResource(R.string.mobile_offline_series_count_badge, group.entries.size),
                            fontSize = 9.5.sp,
                            color = Color.White,
                        )
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    DecoratedProgramText(
                        text = group.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(
                            R.string.mobile_offline_series_summary,
                            group.completedCount,
                            group.entries.size,
                            formatOfflineBytes(group.totalBytes),
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (rep.meta.channelName.isNotBlank()) {
                        Text(
                            rep.meta.channelName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Outlined.Delete, stringResource(R.string.appstrings_button_delete))
                }
            }
            if (isActive) {
                val ratio = group.entries.map { entry ->
                    when {
                        entry.item.state == OfflineDownloadState.COMPLETED -> 1f
                        entry.meta.durationMs > 0L -> (entry.item.progressMs.toFloat() / entry.meta.durationMs).coerceIn(0f, 0.99f)
                        else -> 0f
                    }
                }.average().toFloat().coerceIn(0f, 1f)
                LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth().height(4.dp))
            }
        }
    }
}

@Composable
private fun OfflineDownloadCard(
    entry: OfflineDownloadEntry,
    generationStore: OfflineGenerationStore,
    logos: Map<String, String>,
    onPlay: (OfflineDownload) -> Unit,
    onDelete: (OfflineDownload) -> Unit,
    onCancel: (OfflineDownload) -> Unit,
    onPause: (OfflineDownload) -> Unit,
    onContinue: (OfflineDownload) -> Unit,
) {
    val item = entry.item
    val meta = entry.meta
    val isCompleted = item.state == OfflineDownloadState.COMPLETED
    val isActive = item.state in OfflineDownloadManager.activeStates
    val isPending = item.state in OfflineDownloadManager.pendingStates
    val isFailed = item.state == OfflineDownloadState.FAILED
    val isPaused = item.state == OfflineDownloadState.PAUSED_METERED || item.state == OfflineDownloadState.PAUSED
    val totalMs = meta.durationMs
    val progress = if (totalMs > 0L) (item.progressMs.toFloat() / totalMs).coerceIn(0f, 0.99f) else 0f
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
    val genDir = generationStore.directory(item.generation)
    val thumbnail = genDir.resolve("thumbnail.webp")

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
                Box(
                    Modifier
                        .size(124.dp, 70.dp)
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
                    OfflineThumbnailChannelLogo(
                        generationDir = genDir,
                        meta = meta,
                        logos = logos,
                        modifier = Modifier.align(Alignment.BottomStart).padding(4.dp),
                    )
                    if (meta.durationMinutes > 0) {
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text(
                                stringResource(R.string.mobile_offline_duration_minutes, meta.durationMinutes),
                                fontSize = 9.5.sp,
                                color = Color.White,
                            )
                        }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    DecoratedProgramText(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val broadcastInfo = listOfNotNull(
                        mobileTime(meta.startTime).takeIf { it.isNotBlank() },
                        meta.channelName.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    if (broadcastInfo.isNotEmpty()) {
                        Text(
                            broadcastInfo,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        "${formatOfflineQualityLabel(item.quality, stringResource(R.string.mobile_offline_original))} · ${formatOfflineBytes(item.bytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.state == OfflineDownloadState.DOWNLOADING && item.progressMs > 0 && totalMs > 0) {
                        Text(
                            stringResource(R.string.mobile_offline_progress, (progress * 100).toInt(), (item.etaSeconds / 60).coerceAtLeast(1)),
                            style = MaterialTheme.typography.labelSmall,
                        )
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
                if (item.progressMs > 0 && totalMs > 0) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(4.dp))
                else LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp))
            }
        }
    }
}
