package com.beeregg2001.komorebi.ui.video.jellyfin

import com.beeregg2001.komorebi.data.api.jellyfin.resolveJellyfinSeriesTarget
import com.beeregg2001.komorebi.ui.components.CardActionDialog
import com.beeregg2001.komorebi.ui.components.CardActionItem
import com.beeregg2001.komorebi.ui.components.CardActionRole
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem

/**
 * Shared long-press / MENU action dialog for Jellyfin item cards across Home, Video tab,
 * and Jellyfin Library screens.
 */
@Composable
fun JellyfinItemActionDialog(
    item: JellyfinVodItem,
    onPlay: () -> Unit,
    onOpenSeries: (JellyfinVodItem) -> Unit,
    onOpenLibrary: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val title = if (item.isEpisode && !item.seriesName.isNullOrBlank()) {
        item.seriesName
    } else {
        item.name
    }
    val subtitle = when {
        item.isAudio -> listOfNotNull(
            item.displayArtist.takeIf { it.isNotBlank() },
            item.albumName?.takeIf { it.isNotBlank() },
            stringResource(R.string.home_music),
        ).joinToString(" · ")
        item.isMusicAlbum -> listOfNotNull(
            item.displayArtist.takeIf { it.isNotBlank() },
            item.productionYear?.toString(),
            stringResource(R.string.home_album),
        ).joinToString(" · ")
        item.isEpisode -> listOfNotNull(
            item.indexNumber?.let { stringResource(R.string.home_episode_number, it) },
            item.name.takeIf { it.isNotBlank() && !item.seriesName.isNullOrBlank() },
        ).joinToString(" · ")
        item.isSeries -> listOfNotNull(
            item.productionYear?.toString(),
            item.unplayedItemCount?.takeIf { it > 0 }?.let { stringResource(R.string.home_unwatched_count, it) },
            stringResource(R.string.home_series),
        ).joinToString(" · ")
        else -> listOfNotNull(item.productionYear?.toString(), "Jellyfin").joinToString(" · ")
    }
    val seriesTarget = resolveJellyfinSeriesTarget(item)
    val actions = buildList {
        if (!item.isSeries && !item.isMusicAlbum && !item.isMusicArtist && !item.isPlaylist) {
            add(
                CardActionItem(
                    id = "play",
                    label = if (item.playbackPositionMs > 5_000L) stringResource(R.string.home_detail_5) else stringResource(R.string.home_detail_6),
                    icon = Icons.Default.PlayArrow,
                    role = CardActionRole.PRIMARY,
                    onClick = onPlay,
                )
            )
        }
        if (seriesTarget != null) {
            add(
                CardActionItem(
                    id = "series",
                    label = stringResource(R.string.home_detail_7),
                    subtitle = seriesTarget.name,
                    icon = Icons.Default.VideoLibrary,
                    role = if (item.isSeries) CardActionRole.PRIMARY else CardActionRole.DEFAULT,
                    onClick = { onOpenSeries(seriesTarget) },
                )
            )
        }
        if (onOpenLibrary != null) {
            add(
                CardActionItem(
                    id = "library",
                    label = stringResource(R.string.home_detail_8),
                    icon = Icons.Default.List,
                    onClick = onOpenLibrary,
                )
            )
        }
    }
    CardActionDialog(
        title = title,
        subtitle = subtitle.ifBlank { null },
        actions = actions,
        onDismiss = onDismiss,
    )
}
