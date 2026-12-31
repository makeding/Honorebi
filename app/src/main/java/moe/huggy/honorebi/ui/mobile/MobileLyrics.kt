package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinLyricLine
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.video.player.*

@Composable
internal fun MobileLyrics(
    track: JellyfinVodItem, lyrics: List<JellyfinLyricLine>, loading: Boolean,
    duration: Long, position: Long, offset: Long, artistLogoUrl: String?,
    serverConfig: JellyfinServerConfig, seek: (Long) -> Unit,
) {
    val mode = remember(lyrics) { resolveLyricsPresentationMode(lyrics) }
    val timeline = remember(lyrics, duration, loading) {
        if (loading || mode != LyricsPresentationMode.SYNCED) null else buildKaraokeTimeline(lyrics, duration)
    }
    key(track.id) {
        KaraokeLyricsViewport(
            lyrics, loading, mode, timeline,
            adjustLyricPositionMs(position, offset, duration.takeIf { it > 0L }), duration,
            artistLogoUrl, serverConfig, Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp),
            onLineSeek = { seek((it + offset).coerceIn(0L, duration.takeIf { it > 0L } ?: Long.MAX_VALUE)) },
        )
    }
}

@Composable
internal fun LyricTiming(lyrics: List<JellyfinLyricLine>, offset: Long, update: (Long) -> Unit) {
    val mode = remember(lyrics) { resolveLyricsPresentationMode(lyrics) }
    var open by remember { mutableStateOf(false) }
    val title = stringResource(R.string.video_lyrics_offset, formatLyricOffsetSeconds(offset))
    IconButton(onClick = { open = true }, enabled = mode != LyricsPresentationMode.EMPTY) {
        Icon(Icons.Outlined.Timer, title)
    }
    if (open) {
        val step = if (mode == LyricsPresentationMode.PLAIN) PLAIN_LYRIC_OFFSET_STEP_MS else LYRIC_OFFSET_STEP_MS
        MobileDialog(title, { open = false }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { update(adjustLyricOffsetDelayMs(offset, -step)) }) { Text(formatLyricOffsetSeconds(-step)) }
                TextButton(onClick = { update(0L) }) { Text(stringResource(R.string.player_crop_reset)) }
                OutlinedButton(onClick = { update(adjustLyricOffsetDelayMs(offset, step)) }) { Text(formatLyricOffsetSeconds(step)) }
            }
        }
    }
}
