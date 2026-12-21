package com.beeregg2001.komorebi.ui.home.components
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.home.resolveJellyfinSeriesTarget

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
                HomeActionItem(
                    id = "play",
                    label = if (item.playbackPositionMs > 5_000L) stringResource(R.string.home_detail_5) else stringResource(R.string.home_detail_6),
                    icon = Icons.Default.PlayArrow,
                    role = HomeActionRole.PRIMARY,
                    onClick = onPlay,
                )
            )
        }
        if (seriesTarget != null) {
            add(
                HomeActionItem(
                    id = "series",
                    label = stringResource(R.string.home_detail_7),
                    subtitle = seriesTarget.name,
                    icon = Icons.Default.VideoLibrary,
                    role = if (item.isSeries) HomeActionRole.PRIMARY else HomeActionRole.DEFAULT,
                    onClick = { onOpenSeries(seriesTarget) },
                )
            )
        }
        if (onOpenLibrary != null) {
            add(
                HomeActionItem(
                    id = "library",
                    label = stringResource(R.string.home_detail_8),
                    icon = Icons.Default.List,
                    onClick = onOpenLibrary,
                )
            )
        }
    }
    HomeActionDialog(
        title = title,
        subtitle = subtitle.ifBlank { null },
        actions = actions,
        onDismiss = onDismiss,
    )
}
