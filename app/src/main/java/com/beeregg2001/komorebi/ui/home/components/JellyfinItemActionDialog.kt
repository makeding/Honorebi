package com.beeregg2001.komorebi.ui.home.components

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
            "音楽",
        ).joinToString(" · ")
        item.isMusicAlbum -> listOfNotNull(
            item.displayArtist.takeIf { it.isNotBlank() },
            item.productionYear?.toString(),
            "アルバム",
        ).joinToString(" · ")
        item.isEpisode -> listOfNotNull(
            item.indexNumber?.let { "第${it}話" },
            item.name.takeIf { it.isNotBlank() && !item.seriesName.isNullOrBlank() },
        ).joinToString(" · ")
        item.isSeries -> listOfNotNull(
            item.productionYear?.toString(),
            item.unplayedItemCount?.takeIf { it > 0 }?.let { "未視聴 ${it}話" },
            "シリーズ",
        ).joinToString(" · ")
        else -> listOfNotNull(item.productionYear?.toString(), "Jellyfin").joinToString(" · ")
    }
    val seriesTarget = resolveJellyfinSeriesTarget(item)
    val actions = buildList {
        if (!item.isSeries && !item.isMusicAlbum && !item.isMusicArtist && !item.isPlaylist) {
            add(
                HomeActionItem(
                    id = "play",
                    label = if (item.playbackPositionMs > 5_000L) "続きから再生" else "再生する",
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
                    label = "シリーズを開く",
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
                    label = "Jellyfin ライブラリを開く",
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
