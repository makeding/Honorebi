@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.jellyfin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocus
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.components.MediaOverlayCard
import com.beeregg2001.komorebi.ui.home.components.formatDurationBadge
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.tnum
import com.beeregg2001.komorebi.viewmodel.JellyfinVodSortBy
import com.beeregg2001.komorebi.viewmodel.JellyfinVodSortOrder

private const val COMPONENTS_TAG = "JellyfinLibraryScreen"

internal val ScreenHorizontalPadding = 20.dp
internal val ContentVisualInset = 8.dp
internal val TopBarControlHeight = 38.dp
internal val FocusedMetaBarHeight = 36.dp
internal val OverlayCardMinWidth = 196.dp
internal val PillLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.Both,
)

@Composable
internal fun JellyfinFocusedMetadataBar(
    item: JellyfinVodItem?,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val localeConfig = LocalConfiguration.current
    val metaParts = remember(item, localeConfig) {
        if (item == null) {
            emptyList()
        } else {
            buildList {
                when {
                    item.isAudio -> {
                        item.displayArtist.takeIf { it.isNotBlank() }?.let { add(it) }
                        item.albumName?.takeIf { it.isNotBlank() }?.let { add(it) }
                        formatAudioSpecBadge(item, includeSampleRate = true)?.let { add(it) }
                        formatTrackDuration(item.durationMs).takeIf { it.isNotBlank() }?.let { add(it) }
                        if (item.isFavorite) add(context.getString(R.string.video_favorite_badge))
                    }
                    item.isMusicAlbum -> {
                        item.displayArtist.takeIf { it.isNotBlank() }?.let { add(it) }
                        item.productionYear?.let { add(it.toString()) }
                        item.childCount?.takeIf { it > 0 }?.let { add(context.getString(R.string.video_tracks_count, it)) }
                        if (item.isFavorite) add(context.getString(R.string.video_favorite_badge))
                    }
                    item.isMusicArtist -> {
                        add(context.getString(R.string.video_artist))
                        item.childCount?.takeIf { it > 0 }?.let { add(context.getString(R.string.video_albums_count_compact, it)) }
                        if (item.isFavorite) add(context.getString(R.string.video_favorite_badge))
                    }
                    item.isPlaylist -> {
                        add(context.getString(R.string.video_playlist))
                        item.childCount?.takeIf { it > 0 }?.let { add(context.getString(R.string.video_tracks_count, it)) }
                        if (item.isFavorite) add(context.getString(R.string.video_favorite_badge))
                    }
                    else -> {
                        item.seriesName?.takeIf { it.isNotBlank() && it != item.name }?.let { add(it) }
                        if (item.isEpisode && item.indexNumber != null) {
                            val seasonPrefix = item.parentIndexNumber?.let { "S${it} " } ?: ""
                            add(seasonPrefix + context.getString(R.string.video_episode_number, item.indexNumber))
                        }
                        item.productionYear?.let { add(it.toString()) }
                        val durationMin = (item.durationMs / 60_000L).toInt()
                        if (durationMin > 0) add(context.getString(R.string.video_minutes, durationMin))
                        if (item.isSeries && (item.unplayedItemCount ?: 0) > 0) {
                            add(context.getString(R.string.video_unwatched_count, item.unplayedItemCount))
                        }
                        if (item.playbackPositionMs > 5_000L) {
                            val posMin = (item.playbackPositionMs / 60_000L).toInt()
                            add(context.getString(R.string.video_resume_minutes, posMin))
                        } else if (item.played && !item.isSeries) {
                            add(context.getString(R.string.video_watched))
                        }
                    }
                }
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(FocusedMetaBarHeight)
            .background(colors.surface.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (item != null) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.Bold,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = PillLineHeightStyle,
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium.tnum.copy(
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = PillLineHeightStyle,
                    ),
                    color = colors.accent,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun JellyfinProgressBar(
    progress: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(Color.Black.copy(alpha = 0.55f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(accentColor),
        )
    }
}

@Composable
internal fun JellyfinOverlayCard(
    item: JellyfinVodItem,
    imageUrl: String,
    fallbackImageUrl: String = "",
    serverConfig: JellyfinServerConfig,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    var activeImageUrl by remember(item.id, imageUrl) { mutableStateOf(imageUrl) }

    val imageRequest = remember(activeImageUrl, serverConfig) {
        if (activeImageUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(activeImageUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .crossfade(true)
                .build()
        }
    }

    val displayTitle = remember(item) {
        if (item.isEpisode && !item.seriesName.isNullOrBlank()) {
            item.seriesName
        } else {
            item.name
        }
    }
    val durationBadge = remember(item.durationMs) {
        if (item.durationMs > 0L) formatDurationBadge(item.durationMs / 1000.0) else ""
    }
    val localeConfig = LocalConfiguration.current
    val subtitleText = remember(item, durationBadge, localeConfig) {
        when {
            item.isEpisode -> listOfNotNull(
                item.indexNumber?.let { context.getString(R.string.video_episode_number, it) },
                item.name.takeIf { it.isNotBlank() && !item.seriesName.isNullOrBlank() },
            ).joinToString(" · ")
            item.isSeries -> item.productionYear?.toString().orEmpty()
            else -> listOfNotNull(
                item.productionYear?.toString(),
                durationBadge.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
        }
    }
    val progress = item.progressFraction?.takeIf { it > 0f }
    val topEndBadge = remember(item, localeConfig) {
        when {
            item.isSeries && (item.unplayedItemCount ?: 0) > 0 -> context.getString(R.string.video_unwatched_count, item.unplayedItemCount)
            item.isEpisode && item.indexNumber != null && !item.played -> context.getString(R.string.video_episode_number, item.indexNumber)
            item.played -> context.getString(R.string.video_watched)
            else -> null
        }
    }
    val bottomEndText = remember(item, durationBadge) {
        when {
            item.isEpisode && durationBadge.isNotBlank() -> durationBadge
            item.isSeries && (item.communityRating ?: 0f) > 0f -> "★ %.1f".format(item.communityRating)
            else -> null
        }
    }

    MediaOverlayCard(
        title = displayTitle,
        subtitle = subtitleText,
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth(),
        accentBarVisible = false,
        topEndBadge = topEndBadge,
        topEndBadgeHighlighted = false,
        bottomProgress = if (item.played) null else progress,
        showGradient = imageRequest != null,
        bottomEndContent = if (bottomEndText != null) {
            {
                Text(
                    text = bottomEndText,
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    style = MaterialTheme.typography.labelSmall.tnum,
                    maxLines = 1,
                )
            }
        } else null,
    ) {
        if (imageRequest != null) {
            AsyncImage(
                model = imageRequest,
                contentDescription = displayTitle,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = {
                    if (activeImageUrl == imageUrl && fallbackImageUrl.isNotBlank() && fallbackImageUrl != imageUrl) {
                        activeImageUrl = fallbackImageUrl
                    }
                },
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
internal fun JellyfinErrorState(
    message: String,
    retryRequester: FocusRequester,
    onRetry: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = onRetry,
                modifier = Modifier.focusRequester(retryRequester),
                colors = ButtonDefaults.colors(
                    containerColor = colors.surface,
                    contentColor = colors.textPrimary,
                    focusedContainerColor = colors.textPrimary,
                    focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                ),
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.video_text_fb6cc190949d))
            }
        }
    }
}

@Composable
internal fun JellyfinSortDialog(
    currentSortBy: JellyfinVodSortBy,
    currentSortOrder: JellyfinVodSortOrder,
    onSelectSort: (JellyfinVodSortBy, JellyfinVodSortOrder) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val firstOptionRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        firstOptionRequester.safeRequestFocus(COMPONENTS_TAG)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .zIndex(20f),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.width(380.dp),
            shape = RoundedCornerShape(14.dp),
            colors = SurfaceDefaults.colors(
                containerColor = colors.surface,
                contentColor = colors.textPrimary,
            ),
            border = Border(BorderStroke(1.dp, colors.borderSubtle)),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.video_library_c39159201743),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.textPrimary,
                )
                Spacer(Modifier.height(14.dp))
                JellyfinVodSortBy.entries.forEachIndexed { idx, option ->
                    val isSelected = option == currentSortBy
                    val nextOrder = if (isSelected && option != JellyfinVodSortBy.RANDOM) {
                        if (currentSortOrder == JellyfinVodSortOrder.ASC) JellyfinVodSortOrder.DESC else JellyfinVodSortOrder.ASC
                    } else {
                        JellyfinVodSortOrder.ASC
                    }
                    Surface(
                        onClick = { onSelectSort(option, nextOrder) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .then(if (idx == 0) Modifier.focusRequester(firstOptionRequester) else Modifier),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) colors.accent.copy(alpha = 0.2f) else Color.Transparent,
                            contentColor = colors.textPrimary,
                            focusedContainerColor = colors.textPrimary,
                            focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(option.label),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                if (option != JellyfinVodSortBy.RANDOM) {
                                    Text(
                                        text = stringResource(currentSortOrder.label),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End),
                    colors = ButtonDefaults.colors(
                        containerColor = colors.surface,
                        contentColor = colors.textPrimary,
                        focusedContainerColor = colors.textPrimary,
                        focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                    ),
                ) {
                    Text(stringResource(R.string.video_text_f6c244f98893))
                }
            }
        }
    }
}
