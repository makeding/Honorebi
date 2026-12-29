package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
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
import androidx.compose.ui.graphics.Color
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks

@Composable
internal fun MobileMediaTools(
    player: Player,
    speed: Float,
    changeSpeed: (Float) -> Unit,
    subtitles: List<String>,
    onSubtitle: (Int) -> Unit,
    chapters: List<ChapterInfo> = emptyList(),
    next: (() -> Unit)? = null,
) {
    var show by remember { mutableStateOf(false) }
    IconButton(onClick = { show = true }) { Icon(Icons.Outlined.Tune, stringResource(R.string.player_settings), tint = Color.White) }
    if (!show) return
    var tracks by remember(player) { mutableStateOf(player.currentTracks) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(value: Tracks) { tracks = value }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    MobileDialog(stringResource(R.string.player_settings), { show = false }) {
        Text(stringResource(R.string.mobile_speed))
        val speeds = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        ChoiceStrip(speeds.map { it.toString() + "×" }, speeds.indexOf(speed)) { changeSpeed(speeds[it]) }
        val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        if (audio.isNotEmpty()) {
            Text(stringResource(R.string.mobile_audio))
            audio.forEachIndexed { index, group ->
                val format = group.mediaTrackGroup.getFormat(0)
                TextButton(onClick = {
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
                }) {
                    if (group.isSelected) Icon(Icons.Outlined.Check, null)
                    Text(format.label ?: format.language ?: (index + 1).toString())
                }
            }
        }
        if (subtitles.isNotEmpty()) {
            Text(stringResource(R.string.player_subtitles))
            subtitles.forEachIndexed { index, title ->
                TextButton(onClick = { onSubtitle(index); show = false }) { Text(title) }
            }
        }
        if (chapters.isNotEmpty()) {
            Text(stringResource(R.string.mobile_chapters))
            chapters.forEach { chapter ->
                TextButton(onClick = { player.seekTo(chapter.startTimeMs); show = false }) {
                    Text(android.text.format.DateUtils.formatElapsedTime(chapter.startTimeMs / 1000) + " " + chapter.label)
                }
            }
        }
        if (next != null) TextButton(onClick = { show = false; next() }) { Text(stringResource(R.string.home_ui_14)) }
    }
}
