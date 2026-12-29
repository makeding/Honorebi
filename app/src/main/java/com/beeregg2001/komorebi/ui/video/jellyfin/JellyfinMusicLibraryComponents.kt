@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.jellyfin

import com.beeregg2001.komorebi.ui.focus.rememberVerticalRows


import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.home.components.JellyfinContinueAudioCard
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFamily
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidthCard
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleListRow
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusGrid
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusListRow
import com.beeregg2001.komorebi.ui.theme.tnum
import com.beeregg2001.komorebi.ui.theme.tvCardFocus
import com.beeregg2001.komorebi.ui.theme.tvCardMarquee
import com.beeregg2001.komorebi.viewmodel.JellyfinMusicCategory
import java.util.Locale

private val MusicPillLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.Both,
)

private val MusicFavoriteHeartColor = Color(0xFFF43F5E)

internal fun formatTrackDuration(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    if (totalSeconds <= 0L) return ""
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

internal fun formatAudioSpecBadge(
    item: JellyfinVodItem,
    includeSampleRate: Boolean = false,
): String? {
    val codec = item.audioCodec?.trim()?.takeIf { it.isNotEmpty() }?.uppercase() ?: return null
    val bitDepth = item.bitDepth?.takeIf { it > 0 }?.let { "${it}bit" }
    val sampleRate = if (includeSampleRate) {
        item.sampleRate?.takeIf { it > 0 }?.let { rate ->
            if (rate % 1000 == 0) "${rate / 1000}kHz"
            else String.format(Locale.US, "%.1fkHz", rate / 1000f)
        }
    } else null
    val detail = listOfNotNull(bitDepth, sampleRate).joinToString("/")
    return if (detail.isNotEmpty()) "$codec $detail" else codec
}

@Composable
private fun rememberJellyfinAuthImageRequest(
    imageUrl: String,
    serverConfig: JellyfinServerConfig,
): ImageRequest? {
    val context = LocalContext.current
    return remember(imageUrl, serverConfig) {
        if (imageUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(imageUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .crossfade(true)
                .build()
        }
    }
}

@Composable
internal fun JellyfinMusicHubContent(
    recentTracks: List<JellyfinVodItem>,
    resumeTrack: JellyfinVodItem?,
    albums: List<JellyfinVodItem>,
    playlists: List<JellyfinVodItem>,
    artists: List<JellyfinVodItem>,
    albumsTotal: Int,
    artistsTotal: Int,
    playlistsTotal: Int,
    tracksTotal: Int,
    serverConfig: JellyfinServerConfig,
    getImageUrl: (String, String, Int, Int) -> String,
    hubListState: LazyListState,
    recentRowState: LazyListState,
    albumsRowState: LazyListState,
    playlistsRowState: LazyListState,
    artistsRowState: LazyListState,
    heroRequester: FocusRequester,
    topBarRequester: FocusRequester,
    leftNavRequester: FocusRequester? = null,
    categoryTileRequesters: Map<JellyfinMusicCategory, FocusRequester>,
    recentRequesters: MutableMap<String, FocusRequester>,
    albumRequesters: MutableMap<String, FocusRequester>,
    playlistRequesters: MutableMap<String, FocusRequester>,
    artistRequesters: MutableMap<String, FocusRequester>,
    firstRecentRequester: FocusRequester,
    firstAlbumRequester: FocusRequester,
    firstPlaylistRequester: FocusRequester,
    firstArtistRequester: FocusRequester,
    onPlayRecent: (startIndex: Int, fromHero: Boolean) -> Unit,
    onOpenCategory: (JellyfinMusicCategory) -> Unit,
    onAlbumClick: (JellyfinVodItem) -> Unit,
    onPlaylistClick: (JellyfinVodItem) -> Unit,
    onArtistClick: (JellyfinVodItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val albumLink = remember { FocusRequester() }
    val playlistLink = remember { FocusRequester() }
    val artistLink = remember { FocusRequester() }
    val verticalRows = rememberVerticalRows(hubListState, buildList {
        var item = 1
        if (recentTracks.isNotEmpty()) add("recent" to item++)
        if (albums.isNotEmpty()) {
            add("albums/link" to item)
            add("albums" to item++)
        }
        if (playlists.isNotEmpty()) {
            add("playlists/link" to item)
            add("playlists" to item++)
        }
        if (artists.isNotEmpty()) {
            add("artists/link" to item)
            add("artists" to item)
        }
    })
    val firstLowerZoneRequester = when {
        recentTracks.isNotEmpty() -> firstRecentRequester
        albums.isNotEmpty() -> albumLink
        playlists.isNotEmpty() -> playlistLink
        artists.isNotEmpty() -> artistLink
        else -> null
    }
    val tile0Requester = categoryTileRequesters[JellyfinMusicCategory.ALBUMS] ?: remember { FocusRequester() }
    val tile1Requester = categoryTileRequesters[JellyfinMusicCategory.ARTISTS] ?: remember { FocusRequester() }
    val tile2Requester = categoryTileRequesters[JellyfinMusicCategory.PLAYLISTS] ?: remember { FocusRequester() }
    val tile3Requester = categoryTileRequesters[JellyfinMusicCategory.TRACKS] ?: remember { FocusRequester() }
    val favoritesRequester = categoryTileRequesters[JellyfinMusicCategory.FAVORITES] ?: remember { FocusRequester() }
    val lyricFavoritesRequester = categoryTileRequesters[JellyfinMusicCategory.FAVORITES_WITH_LYRICS] ?: remember { FocusRequester() }

    LazyColumn(
        state = hubListState,
        contentPadding = PaddingValues(start = 8.dp, top = 4.dp, end = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { clip = false },
    ) {
        // Zone 1: Resume Hero (42%) + 3x2 Category Shortcuts Grid (58%)
        item(key = "music_hub_zone1") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .graphicsLayer { clip = false },
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                JellyfinMusicResumeHeroCard(
                    recentTrack = resumeTrack ?: recentTracks.firstOrNull(),
                    serverConfig = serverConfig,
                    getImageUrl = getImageUrl,
                    onClick = {
                        if (resumeTrack != null || recentTracks.isNotEmpty()) {
                            onPlayRecent(0, true)
                        } else {
                            onOpenCategory(JellyfinMusicCategory.ALBUMS)
                        }
                    },
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .focusRequester(heroRequester)
                        .focusProperties {
                            up = topBarRequester
                            if (leftNavRequester != null) left = leftNavRequester
                            right = tile0Requester
                            if (firstLowerZoneRequester != null) down = firstLowerZoneRequester
                        },
                )

                JellyfinMusicCategoryGrid(
                    albumsTotal = albumsTotal,
                    artistsTotal = artistsTotal,
                    playlistsTotal = playlistsTotal,
                    tracksTotal = tracksTotal,
                    heroRequester = heroRequester,
                    topBarRequester = topBarRequester,
                    tile0Requester = tile0Requester,
                    tile1Requester = tile1Requester,
                    tile2Requester = tile2Requester,
                    tile3Requester = tile3Requester,
                    favoritesRequester = favoritesRequester,
                    lyricFavoritesRequester = lyricFavoritesRequester,
                    downTargetRequester = firstLowerZoneRequester,
                    onOpenCategory = onOpenCategory,
                    modifier = Modifier.weight(0.58f),
                )
            }
        }

        // Zone 2: Continue Listening / Recently Played
        if (recentTracks.isNotEmpty()) {
            item(key = "music_hub_recent") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MusicHubSectionHeader(
                        title = stringResource(R.string.video_library_fcda229105ce),
                        icon = Icons.Default.History,
                    )
                    val firstVisibleRecentIdx = recentRowState.firstVisibleItemIndex.coerceIn(0, recentTracks.lastIndex)
                    LazyRow(
                        state = recentRowState,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = verticalRows.row("recent") { firstRecentRequester.requestFocus() }
                            .fillMaxWidth()
                            .graphicsLayer { clip = false },
                    ) {
                        itemsIndexed(recentTracks, key = { _, track -> "hub_rec_${track.id}" }) { index, track ->
                            val req = recentRequesters.getOrPut(track.id) { FocusRequester() }
                            JellyfinContinueAudioCard(
                                item = track,
                                imageUrl = getImageUrl(track.effectiveArtworkItemId, "Primary", 360, 360),
                                serverConfig = serverConfig,
                                focusRequester = req,
                                onClick = { onPlayRecent(index, false) },
                                modifier = Modifier
                                    .then(if (index == firstVisibleRecentIdx) Modifier.focusRequester(firstRecentRequester) else Modifier)
                                    .focusProperties {
                                        if (index == 0 && leftNavRequester != null) left = leftNavRequester
                                        if (index == recentTracks.lastIndex) right = FocusRequester.Cancel
                                    },
                            )
                        }
                    }
                }
            }
        }

        // Zone 3: Recent Albums
        if (albums.isNotEmpty()) {
            item(key = "music_hub_albums") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MusicHubSectionHeader(
                        title = stringResource(R.string.video_library_3ad83697f465),
                        icon = Icons.Default.Album,
                        onSeeAll = { onOpenCategory(JellyfinMusicCategory.ALBUMS) },
                        seeAllModifier = verticalRows.button("albums/link", albumLink),
                    )
                    val firstVisibleAlbumIdx = albumsRowState.firstVisibleItemIndex.coerceIn(0, albums.lastIndex)
                    LazyRow(
                        state = albumsRowState,
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = verticalRows.row("albums") { firstAlbumRequester.requestFocus() }
                            .fillMaxWidth()
                            .graphicsLayer { clip = false },
                    ) {
                        itemsIndexed(albums, key = { _, album -> "hub_alb_${album.id}" }) { index, album ->
                            val req = albumRequesters.getOrPut(album.id) { FocusRequester() }
                            JellyfinMusicSquareCard(
                                item = album,
                                imageUrl = getImageUrl(album.effectiveArtworkItemId, "Primary", 480, 480),
                                serverConfig = serverConfig,
                                onClick = { onAlbumClick(album) },
                                modifier = Modifier
                                    .width(124.dp)
                                    .focusRequester(req)
                                    .then(if (index == firstVisibleAlbumIdx) Modifier.focusRequester(firstAlbumRequester) else Modifier)
                                    .focusProperties {
                                        if (index == 0 && leftNavRequester != null) left = leftNavRequester
                                        if (index == albums.lastIndex) right = FocusRequester.Cancel
                                    },
                            )
                        }
                    }
                }
            }
        }

        // Zone 4: Playlists
        if (playlists.isNotEmpty()) {
            item(key = "music_hub_playlists") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MusicHubSectionHeader(
                        title = stringResource(R.string.video_library_cb0602a69b22),
                        icon = Icons.Default.QueueMusic,
                        onSeeAll = { onOpenCategory(JellyfinMusicCategory.PLAYLISTS) },
                        seeAllModifier = verticalRows.button("playlists/link", playlistLink),
                    )
                    val firstVisiblePlaylistIdx = playlistsRowState.firstVisibleItemIndex.coerceIn(0, playlists.lastIndex)
                    LazyRow(
                        state = playlistsRowState,
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = verticalRows.row("playlists") { firstPlaylistRequester.requestFocus() }
                            .fillMaxWidth()
                            .graphicsLayer { clip = false },
                    ) {
                        itemsIndexed(playlists, key = { _, pl -> "hub_pl_${pl.id}" }) { index, playlist ->
                            val req = playlistRequesters.getOrPut(playlist.id) { FocusRequester() }
                            JellyfinMusicSquareCard(
                                item = playlist,
                                imageUrl = getImageUrl(playlist.effectiveArtworkItemId, "Primary", 480, 480),
                                serverConfig = serverConfig,
                                fallbackIcon = Icons.Default.QueueMusic,
                                onClick = { onPlaylistClick(playlist) },
                                modifier = Modifier
                                    .width(124.dp)
                                    .focusRequester(req)
                                    .then(if (index == firstVisiblePlaylistIdx) Modifier.focusRequester(firstPlaylistRequester) else Modifier)
                                    .focusProperties {
                                        if (index == 0 && leftNavRequester != null) left = leftNavRequester
                                        if (index == playlists.lastIndex) right = FocusRequester.Cancel
                                    },
                            )
                        }
                    }
                }
            }
        }

        // Zone 5: Artists
        if (artists.isNotEmpty()) {
            item(key = "music_hub_artists") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MusicHubSectionHeader(
                        title = stringResource(R.string.video_library_adcb0fa2e25f),
                        icon = Icons.Default.Person,
                        onSeeAll = { onOpenCategory(JellyfinMusicCategory.ARTISTS) },
                        seeAllModifier = verticalRows.button("artists/link", artistLink),
                    )
                    val firstVisibleArtistIdx = artistsRowState.firstVisibleItemIndex.coerceIn(0, artists.lastIndex)
                    LazyRow(
                        state = artistsRowState,
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = verticalRows.row("artists") { firstArtistRequester.requestFocus() }
                            .fillMaxWidth()
                            .graphicsLayer { clip = false },
                    ) {
                        itemsIndexed(artists, key = { _, artist -> "hub_art_${artist.id}" }) { index, artist ->
                            val req = artistRequesters.getOrPut(artist.id) { FocusRequester() }
                            JellyfinMusicArtistCard(
                                item = artist,
                                imageUrl = getImageUrl(artist.effectiveArtworkItemId, "Primary", 480, 480),
                                serverConfig = serverConfig,
                                onClick = { onArtistClick(artist) },
                                modifier = Modifier
                                    .width(116.dp)
                                    .focusRequester(req)
                                    .then(if (index == firstVisibleArtistIdx) Modifier.focusRequester(firstArtistRequester) else Modifier)
                                    .focusProperties {
                                        if (index == 0 && leftNavRequester != null) left = leftNavRequester
                                        if (index == artists.lastIndex) right = FocusRequester.Cancel
                                    },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun JellyfinMusicResumeHeroCard(
    recentTrack: JellyfinVodItem?,
    serverConfig: JellyfinServerConfig,
    getImageUrl: (String, String, Int, Int) -> String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val artShape = RoundedCornerShape(12.dp)
    val artUrl = recentTrack?.let { getImageUrl(it.effectiveArtworkItemId, "Primary", 360, 360) }.orEmpty()
    val artRequest = rememberJellyfinAuthImageRequest(artUrl, serverConfig)

    val specBadge = remember(recentTrack) {
        recentTrack?.let { formatAudioSpecBadge(it, includeSampleRate = false) }
    }
    val timeLabel = remember(recentTrack?.playbackPositionMs, recentTrack?.durationMs) {
        val total = recentTrack?.durationMs?.takeIf { it > 0L }?.let(::formatTrackDuration).orEmpty()
        val pos = recentTrack?.playbackPositionMs?.takeIf { it > 1_000L }?.let(::formatTrackDuration).orEmpty()
        when {
            pos.isNotBlank() && total.isNotBlank() -> "$pos / $total"
            total.isNotBlank() -> total
            else -> ""
        }
    }
    val rightMeta = remember(specBadge, timeLabel) {
        listOfNotNull(
            specBadge?.takeIf { it.isNotBlank() },
            timeLabel.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }
    val emptySubtitle = stringResource(R.string.video_music_start_hint)
    val subtitle = remember(recentTrack, emptySubtitle) {
        if (recentTrack == null) {
            emptySubtitle
        } else {
            listOfNotNull(
                recentTrack.displayArtist.takeIf { it.isNotBlank() },
                recentTrack.albumName?.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
        }
    }
    val rawProgress = recentTrack?.progressFraction?.takeIf { it > 0f && it < 1f }

    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidthCard, colors.accent), shape = shape),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top row: accentSoft pill + right codec/time
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.accentSoft)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = stringResource(if (rawProgress != null) R.string.video_music_resume else if (recentTrack != null) R.string.video_play else R.string.video_music_library),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.accent,
                        maxLines = 1,
                    )
                }

                if (rightMeta.isNotBlank()) {
                    Text(
                        text = rightMeta,
                        style = MaterialTheme.typography.labelMedium.tnum,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Middle: 88dp rounded-xl art + bold titleLarge + artist · album
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(artShape)
                        .background(colors.background)
                        .border(1.dp, colors.borderSubtle, artShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (artRequest != null) {
                        AsyncImage(
                            model = artRequest,
                            contentDescription = recentTrack?.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = recentTrack?.name ?: stringResource(R.string.video_no_recent_tracks),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Bottom: 4dp accent progress bar
            if (rawProgress != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.textPrimary.copy(alpha = 0.14f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(rawProgress)
                            .fillMaxHeight()
                            .background(colors.accent),
                    )
                }
            } else {
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun JellyfinMusicCategoryGrid(
    albumsTotal: Int,
    artistsTotal: Int,
    playlistsTotal: Int,
    tracksTotal: Int,
    heroRequester: FocusRequester,
    topBarRequester: FocusRequester,
    tile0Requester: FocusRequester,
    tile1Requester: FocusRequester,
    tile2Requester: FocusRequester,
    tile3Requester: FocusRequester,
    favoritesRequester: FocusRequester,
    lyricFavoritesRequester: FocusRequester,
    downTargetRequester: FocusRequester?,
    onOpenCategory: (JellyfinMusicCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer { clip = false },
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            JellyfinMusicCategoryTile(
                title = stringResource(JellyfinMusicCategory.FAVORITES.label),
                subtitle = null,
                icon = Icons.Default.Favorite,
                onClick = { onOpenCategory(JellyfinMusicCategory.FAVORITES) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(favoritesRequester)
                    .focusProperties {
                        up = topBarRequester
                        left = heroRequester
                        right = tile0Requester
                        down = lyricFavoritesRequester
                    },
            )
            JellyfinMusicCategoryTile(
                title = stringResource(JellyfinMusicCategory.ALBUMS.label),
                subtitle = if (albumsTotal > 0) stringResource(R.string.video_albums_count, albumsTotal) else null,
                icon = Icons.Default.Album,
                onClick = { onOpenCategory(JellyfinMusicCategory.ALBUMS) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(tile0Requester)
                    .focusProperties {
                        up = topBarRequester
                        left = favoritesRequester
                        right = tile2Requester
                        down = tile1Requester
                    },
            )
            JellyfinMusicCategoryTile(
                title = stringResource(JellyfinMusicCategory.PLAYLISTS.label),
                subtitle = if (playlistsTotal > 0) stringResource(R.string.video_playlists_count, playlistsTotal) else null,
                icon = Icons.Default.QueueMusic,
                onClick = { onOpenCategory(JellyfinMusicCategory.PLAYLISTS) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(tile2Requester)
                    .focusProperties {
                        up = topBarRequester
                        left = tile0Requester
                        right = FocusRequester.Cancel
                        down = tile3Requester
                    },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            JellyfinMusicCategoryTile(
                title = stringResource(JellyfinMusicCategory.FAVORITES_WITH_LYRICS.label),
                titleMaxLines = 2,
                subtitle = null,
                icon = Icons.Default.MusicNote,
                onClick = { onOpenCategory(JellyfinMusicCategory.FAVORITES_WITH_LYRICS) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(lyricFavoritesRequester)
                    .focusProperties {
                        up = favoritesRequester
                        left = heroRequester
                        right = tile1Requester
                        if (downTargetRequester != null) down = downTargetRequester
                    },
            )
            JellyfinMusicCategoryTile(
                title = stringResource(JellyfinMusicCategory.ARTISTS.label),
                subtitle = if (artistsTotal > 0) stringResource(R.string.video_artists_count, artistsTotal) else null,
                icon = Icons.Default.Person,
                onClick = { onOpenCategory(JellyfinMusicCategory.ARTISTS) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(tile1Requester)
                    .focusProperties {
                        up = tile0Requester
                        left = lyricFavoritesRequester
                        right = tile3Requester
                        if (downTargetRequester != null) down = downTargetRequester
                    },
            )
            JellyfinMusicCategoryTile(
                title = stringResource(JellyfinMusicCategory.TRACKS.label),
                subtitle = if (tracksTotal > 0) stringResource(R.string.video_tracks_count_spaced, tracksTotal) else null,
                icon = Icons.Default.MusicNote,
                onClick = { onOpenCategory(JellyfinMusicCategory.TRACKS) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(tile3Requester)
                    .focusProperties {
                        up = tile2Requester
                        left = tile1Requester
                        right = FocusRequester.Cancel
                        if (downTargetRequester != null) down = downTargetRequester
                    },
            )
        }
    }
}

@Composable
private fun JellyfinMusicCategoryTile(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    titleMaxLines: Int = 1,
) {
    val colors = KomorebiTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvCardRadiusGrid)
    val hasSubtitle = !subtitle.isNullOrBlank()

    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { isFocused = it.isFocused || it.hasFocus },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = shape),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = shape),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = if (hasSubtitle) Arrangement.SpaceBetween else Arrangement.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isFocused) colors.accent else colors.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.textPrimary,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasSubtitle) {
                Text(
                    text = subtitle.orEmpty(),
                    style = MaterialTheme.typography.labelMedium.tnum,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MusicHubSectionHeader(
    title: String,
    icon: ImageVector,
    onSeeAll: (() -> Unit)? = null,
    seeAllModifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    var seeAllFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textPrimary,
            )
        }

        if (onSeeAll != null) {
            val pillShape = RoundedCornerShape(14.dp)
            Surface(
                onClick = onSeeAll,
                modifier = seeAllModifier
                    .height(28.dp)
                    .onFocusChanged { seeAllFocused = it.isFocused || it.hasFocus },
                shape = ClickableSurfaceDefaults.shape(pillShape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = colors.surface1,
                    focusedContainerColor = colors.surface2,
                    contentColor = colors.textSecondary,
                    focusedContentColor = colors.accent,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = pillShape),
                    focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = pillShape),
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.video_library_4cb1db67fa03),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = MusicPillLineHeightStyle,
                        ),
                        color = if (seeAllFocused) colors.accent else colors.textSecondary,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(3.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = if (seeAllFocused) colors.accent else colors.textSecondary,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun JellyfinMusicSquareCard(
    item: JellyfinVodItem,
    imageUrl: String,
    serverConfig: JellyfinServerConfig,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fallbackIcon: ImageVector = Icons.Default.Album,
    subtitleOverride: String? = null,
) {
    val colors = KomorebiTheme.colors
    val focusSpec = tvCardFocus(TvCardFamily.GRID)
    var isFocused by remember { mutableStateOf(false) }
    val imageRequest = rememberJellyfinAuthImageRequest(imageUrl, serverConfig)
    val artShape = RoundedCornerShape(TvCardRadiusGrid)

    val subtitle = subtitleOverride ?: when {
        item.isPlaylist -> item.childCount?.let { stringResource(R.string.video_tracks_count, it) } ?: stringResource(R.string.video_playlist)
        item.isMusicAlbum -> listOfNotNull(
            item.displayArtist.takeIf { it.isNotBlank() },
            item.productionYear?.toString(),
            item.childCount?.takeIf { it > 0 }?.let { stringResource(R.string.video_tracks_count, it) },
        ).joinToString(" · ")
        else -> item.displayArtist
    }

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus },
        shape = ClickableSurfaceDefaults.shape(RectangleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusSpec.focusedScale),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(artShape)
                    .background(colors.surface1)
                    .border(
                        width = if (isFocused) TvCardFocusBorderWidthCard else 1.dp,
                        color = if (isFocused) colors.accent else colors.borderSubtle,
                        shape = artShape,
                    ),
            ) {
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = fallbackIcon,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }

                if (item.isFavorite) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                            .padding(4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = stringResource(R.string.video_library_15708cdc6107),
                            tint = MusicFavoriteHeartColor,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, start = 2.dp, end = 2.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = if (isFocused) colors.textPrimary else colors.textPrimary.copy(alpha = 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.tvCardMarquee(isFocused),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle.ifBlank { " " },
                    style = MaterialTheme.typography.labelSmall.tnum.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = if (isFocused) colors.textSecondary else colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun JellyfinMusicArtistCard(
    item: JellyfinVodItem,
    imageUrl: String,
    serverConfig: JellyfinServerConfig,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val focusSpec = tvCardFocus(TvCardFamily.GRID)
    var isFocused by remember { mutableStateOf(false) }
    val imageRequest = rememberJellyfinAuthImageRequest(imageUrl, serverConfig)
    val subText = item.childCount?.takeIf { it > 0 }?.let { stringResource(R.string.video_albums_count, it) } ?: stringResource(R.string.video_artist)

    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus },
        shape = ClickableSurfaceDefaults.shape(RectangleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusSpec.focusedScale),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(CircleShape)
                    .background(colors.surface1)
                    .border(
                        width = if (isFocused) TvCardFocusBorderWidthCard else 1.dp,
                        color = if (isFocused) colors.accent else colors.borderSubtle,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(40.dp),
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = item.name,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                color = if (isFocused) colors.textPrimary else colors.textPrimary.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .tvCardMarquee(isFocused),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subText,
                style = MaterialTheme.typography.labelSmall.tnum.copy(
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                color = if (isFocused) colors.textSecondary else colors.textMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun JellyfinMusicTrackRow(
    track: JellyfinVodItem,
    trackNumberLabel: String,
    imageUrl: String,
    serverConfig: JellyfinServerConfig,
    rowRequester: FocusRequester,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryRowRequester: FocusRequester? = null,
    leftRequester: FocusRequester? = null,
    upRequester: FocusRequester? = null,
    downRequester: FocusRequester? = null,
) {
    val colors = KomorebiTheme.colors
    var isRowFocused by remember { mutableStateOf(false) }
    val favRequester = remember { FocusRequester() }
    val imageRequest = rememberJellyfinAuthImageRequest(imageUrl, serverConfig)
    val specBadge = remember(track) { formatAudioSpecBadge(track) }
    val durationLabel = remember(track.durationMs) { formatTrackDuration(track.durationMs) }
    val subtitle = remember(track) {
        listOfNotNull(
            track.displayArtist.takeIf { it.isNotBlank() },
            track.albumName?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .focusRequester(rowRequester)
                .then(if (secondaryRowRequester != null) Modifier.focusRequester(secondaryRowRequester) else Modifier)
                .focusProperties {
                    right = favRequester
                    if (leftRequester != null) left = leftRequester
                    if (upRequester != null) up = upRequester
                    if (downRequester != null) down = downRequester
                }
                .onFocusChanged {
                    isRowFocused = it.isFocused || it.hasFocus
                    if (isRowFocused) onFocus()
                },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(TvCardRadiusListRow)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = colors.surface.copy(alpha = 0.72f),
                contentColor = colors.textPrimary,
                focusedContainerColor = colors.surface2,
                focusedContentColor = colors.textPrimary,
            ),
            border = ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, colors.borderSubtle)),
                focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent)),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = trackNumberLabel,
                    style = MaterialTheme.typography.labelMedium.tnum.copy(
                        fontWeight = FontWeight.Medium,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = if (isRowFocused) colors.accent else colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(30.dp),
                )

                Spacer(Modifier.width(10.dp))

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.background),
                    contentAlignment = Alignment.Center,
                ) {
                    if (imageRequest != null) {
                        AsyncImage(
                            model = imageRequest,
                            contentDescription = track.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Spacer(Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.name,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.tvCardMarquee(isRowFocused),
                    )
                    if (subtitle.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (specBadge != null) {
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .background(colors.accent.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                            .border(
                                width = 1.dp,
                                color = colors.accent.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(4.dp),
                            )
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = specBadge,
                            style = MaterialTheme.typography.labelSmall.tnum.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = MusicPillLineHeightStyle,
                            ),
                            color = colors.accent,
                            maxLines = 1,
                        )
                    }
                }

                if (durationLabel.isNotBlank()) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = durationLabel,
                        style = MaterialTheme.typography.labelMedium.tnum,
                        color = colors.textSecondary,
                    )
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier
                .size(44.dp)
                .focusRequester(favRequester)
                .focusProperties {
                    left = rowRequester
                    right = FocusRequester.Cancel
                }
                .onFocusChanged { if (it.isFocused) onFocus() },
            colors = IconButtonDefaults.colors(
                containerColor = colors.surface.copy(alpha = 0.6f),
                contentColor = if (track.isFavorite) MusicFavoriteHeartColor else colors.textSecondary,
                focusedContainerColor = colors.textPrimary,
                focusedContentColor = if (track.isFavorite) MusicFavoriteHeartColor else if (colors.isDark) Color.Black else Color.White,
            ),
        ) {
            Icon(
                imageVector = if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = stringResource(if (track.isFavorite) R.string.video_favorite_remove else R.string.video_favorite_add),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun JellyfinAlbumDetailContent(
    album: JellyfinVodItem,
    tracks: List<JellyfinVodItem>,
    isLoading: Boolean,
    errorMessage: String?,
    serverConfig: JellyfinServerConfig,
    getImageUrl: (String, String, Int, Int) -> String,
    playButtonRequester: FocusRequester,
    firstTrackRequester: FocusRequester,
    trackRequesters: MutableMap<String, FocusRequester>,
    trackListState: LazyListState,
    onPlayQueue: (tracks: List<JellyfinVodItem>, startIndex: Int, shuffle: Boolean) -> Unit,
    onToggleFavorite: (JellyfinVodItem) -> Unit,
    onArtistClick: (String) -> Unit,
    onTrackFocus: (JellyfinVodItem) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val coverUrl = getImageUrl(album.effectiveArtworkItemId, "Primary", 600, 600)
    val coverRequest = rememberJellyfinAuthImageRequest(coverUrl, serverConfig)
    val retryRequester = remember { FocusRequester() }
    val shuffleRequester = remember { FocusRequester() }
    val favRequester = remember { FocusRequester() }

    val totalDurationMinutes = remember(tracks, album.durationMs) {
        val totalMs = tracks.sumOf { it.durationMs }.takeIf { it > 0L } ?: album.durationMs
        val mins = (totalMs / 60_000L).toInt()
        mins
    }
    val totalDurationLabel = if (totalDurationMinutes > 0) stringResource(R.string.video_minutes, totalDurationMinutes) else ""
    val albumCodecBadge = remember(tracks) {
        tracks.firstOrNull()?.let { formatAudioSpecBadge(it, includeSampleRate = true) }
    }
    val discNumbers = remember(tracks) {
        tracks.mapNotNull { it.parentIndexNumber }.distinct()
    }
    val hasMultipleDiscs = discNumbers.size > 1

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Left 40% sticky cover & actions
        Column(
            modifier = Modifier
                .weight(0.4f)
                .fillMaxHeight()
                .padding(vertical = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(204.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface1)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (coverRequest != null) {
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = album.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Album,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(64.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = album.name,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val artistLabel = album.displayArtist
            if (artistLabel.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    onClick = { onArtistClick(artistLabel) },
                    modifier = Modifier.focusProperties {
                        if (tracks.isNotEmpty()) right = firstTrackRequester
                    },
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = colors.surface.copy(alpha = 0.5f),
                        contentColor = colors.accent,
                        focusedContainerColor = colors.textPrimary,
                        focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                    ),
                    border = ClickableSurfaceDefaults.border(
                        border = Border(BorderStroke(1.dp, colors.borderSubtle)),
                        focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = artistLabel,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            val metaLine = listOfNotNull(
                album.productionYear?.toString(),
                stringResource(R.string.video_tracks_count, tracks.size.takeIf { it > 0 } ?: album.childCount ?: 0),
                totalDurationLabel.takeIf { it.isNotBlank() },
            ).joinToString(" · ")

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelMedium.tnum,
                    color = colors.textSecondary,
                )
                if (albumCodecBadge != null) {
                    Box(
                        modifier = Modifier
                            .background(colors.accent.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = albumCodecBadge,
                            style = MaterialTheme.typography.labelSmall.tnum,
                            color = colors.accent,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            MusicDetailActionRow(
                playLabel = stringResource(R.string.video_play),
                isFavorite = album.isFavorite,
                hasTracks = tracks.isNotEmpty(),
                playRequester = playButtonRequester,
                shuffleRequester = shuffleRequester,
                favRequester = favRequester,
                rightTargetRequester = if (tracks.isNotEmpty()) firstTrackRequester else null,
                onPlay = { onPlayQueue(tracks, 0, false) },
                onShuffle = { onPlayQueue(tracks, 0, true) },
                onToggleFavorite = { onToggleFavorite(album) },
            )
        }

        // Right 60% track list
        Box(
            modifier = Modifier
                .weight(0.6f)
                .fillMaxHeight(),
        ) {
            when {
                isLoading && tracks.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                }
                errorMessage != null && tracks.isEmpty() -> {
                    MusicDetailErrorState(
                        message = errorMessage,
                        retryRequester = retryRequester,
                        onRetry = onRetry,
                    )
                }
                tracks.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.video_library_fe26010334d1),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = trackListState,
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { clip = false },
                    ) {
                        if (hasMultipleDiscs) {
                            val indexedTracks = tracks.mapIndexed { idx, t -> idx to t }
                            val grouped = indexedTracks.groupBy { (_, t) -> t.parentIndexNumber ?: 1 }
                            grouped.forEach { (discNumber, discTracks) ->
                                item(key = "disc_$discNumber") {
                                    Text(
                                        text = "Disc $discNumber",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = colors.accent,
                                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
                                    )
                                }
                                itemsIndexed(discTracks, key = { _, (flatIdx, t) -> "alb_${t.id}_$flatIdx" }) { _, (flatIdx, track) ->
                                    val req = trackRequesters.getOrPut(track.id) { FocusRequester() }
                                    JellyfinMusicTrackRow(
                                        track = track,
                                        trackNumberLabel = (track.indexNumber ?: (flatIdx + 1)).toString(),
                                        imageUrl = getImageUrl(track.effectiveArtworkItemId, "Primary", 160, 160),
                                        serverConfig = serverConfig,
                                        rowRequester = req,
                                        secondaryRowRequester = if (flatIdx == 0) firstTrackRequester else null,
                                        leftRequester = playButtonRequester,
                                        onClick = { onPlayQueue(tracks, flatIdx, false) },
                                        onToggleFavorite = { onToggleFavorite(track) },
                                        onFocus = { onTrackFocus(track) },
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(tracks, key = { idx, t -> "alb_${t.id}_$idx" }) { index, track ->
                                val req = trackRequesters.getOrPut(track.id) { FocusRequester() }
                                JellyfinMusicTrackRow(
                                    track = track,
                                    trackNumberLabel = (track.indexNumber ?: (index + 1)).toString(),
                                    imageUrl = getImageUrl(track.effectiveArtworkItemId, "Primary", 160, 160),
                                    serverConfig = serverConfig,
                                    rowRequester = req,
                                    secondaryRowRequester = if (index == 0) firstTrackRequester else null,
                                    leftRequester = playButtonRequester,
                                    onClick = { onPlayQueue(tracks, index, false) },
                                    onToggleFavorite = { onToggleFavorite(track) },
                                    onFocus = { onTrackFocus(track) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun JellyfinArtistDetailContent(
    artist: JellyfinVodItem,
    albums: List<JellyfinVodItem>,
    tracks: List<JellyfinVodItem>,
    isLoading: Boolean,
    errorMessage: String?,
    serverConfig: JellyfinServerConfig,
    getImageUrl: (String, String, Int, Int) -> String,
    playButtonRequester: FocusRequester,
    firstAlbumRequester: FocusRequester,
    firstTrackRequester: FocusRequester,
    albumRequesters: MutableMap<String, FocusRequester>,
    trackRequesters: MutableMap<String, FocusRequester>,
    listState: LazyListState,
    onAlbumClick: (JellyfinVodItem) -> Unit,
    onPlayQueue: (tracks: List<JellyfinVodItem>, startIndex: Int, shuffle: Boolean) -> Unit,
    onToggleFavorite: (JellyfinVodItem) -> Unit,
    onItemFocus: (JellyfinVodItem) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val artistImageUrl = getImageUrl(artist.effectiveArtworkItemId, "Primary", 600, 600)
    val artistRequest = rememberJellyfinAuthImageRequest(artistImageUrl, serverConfig)
    val retryRequester = remember { FocusRequester() }
    val shuffleRequester = remember { FocusRequester() }
    val favRequester = remember { FocusRequester() }
    val rightFirstRequester = when {
        albums.isNotEmpty() -> firstAlbumRequester
        tracks.isNotEmpty() -> firstTrackRequester
        else -> null
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // Left 40% artist profile & actions
        Column(
            modifier = Modifier
                .weight(0.4f)
                .fillMaxHeight()
                .padding(vertical = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(188.dp)
                    .clip(CircleShape)
                    .background(colors.surface1)
                    .border(1.5.dp, colors.borderSubtle, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (artistRequest != null) {
                    AsyncImage(
                        model = artistRequest,
                        contentDescription = artist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(64.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.video_albums_tracks_count, albums.size, tracks.size),
                style = MaterialTheme.typography.labelMedium.tnum,
                color = colors.textSecondary,
            )

            Spacer(Modifier.height(16.dp))

            MusicDetailActionRow(
                playLabel = stringResource(R.string.video_play_all),
                isFavorite = artist.isFavorite,
                hasTracks = tracks.isNotEmpty(),
                playRequester = playButtonRequester,
                shuffleRequester = shuffleRequester,
                favRequester = favRequester,
                rightTargetRequester = rightFirstRequester,
                onPlay = { onPlayQueue(tracks, 0, false) },
                onShuffle = { onPlayQueue(tracks, 0, true) },
                onToggleFavorite = { onToggleFavorite(artist) },
            )
        }

        // Right 60% albums row + tracks list
        Box(
            modifier = Modifier
                .weight(0.6f)
                .fillMaxHeight(),
        ) {
            when {
                isLoading && albums.isEmpty() && tracks.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                }
                errorMessage != null && albums.isEmpty() && tracks.isEmpty() -> {
                    MusicDetailErrorState(
                        message = errorMessage,
                        retryRequester = retryRequester,
                        onRetry = onRetry,
                    )
                }
                albums.isEmpty() && tracks.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.video_library_ca46dbe342f5),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { clip = false },
                    ) {
                        if (albums.isNotEmpty()) {
                            item(key = "artist_albums_header") {
                                Text(
                                    text = stringResource(R.string.video_library_84224c1aa684),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary,
                                )
                            }
                            item(key = "artist_albums_row") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer { clip = false },
                                ) {
                                    itemsIndexed(albums, key = { _, alb -> alb.id }) { idx, album ->
                                        val req = albumRequesters.getOrPut(album.id) { FocusRequester() }
                                        JellyfinMusicSquareCard(
                                            item = album,
                                            imageUrl = getImageUrl(album.effectiveArtworkItemId, "Primary", 360, 360),
                                            serverConfig = serverConfig,
                                            onClick = { onAlbumClick(album) },
                                            subtitleOverride = listOfNotNull(
                                                album.productionYear?.toString(),
                                                album.childCount?.takeIf { it > 0 }?.let { stringResource(R.string.video_tracks_count, it) },
                                            ).joinToString(" · "),
                                            modifier = Modifier
                                                .width(136.dp)
                                                .focusRequester(req)
                                                .then(if (idx == 0) Modifier.focusRequester(firstAlbumRequester) else Modifier)
                                                .focusProperties {
                                                    if (idx == 0) left = playButtonRequester
                                                    if (tracks.isNotEmpty()) down = firstTrackRequester
                                                }
                                                .onFocusChanged { if (it.isFocused) onItemFocus(album) },
                                        )
                                    }
                                }
                            }
                        }

                        if (tracks.isNotEmpty()) {
                            item(key = "artist_tracks_header") {
                                Text(
                                    text = stringResource(R.string.video_library_ea91843a706b),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = colors.textPrimary,
                                    modifier = Modifier.padding(top = if (albums.isNotEmpty()) 6.dp else 0.dp),
                                )
                            }
                            itemsIndexed(tracks, key = { idx, t -> "art_${t.id}_$idx" }) { index, track ->
                                val req = trackRequesters.getOrPut(track.id) { FocusRequester() }
                                JellyfinMusicTrackRow(
                                    track = track,
                                    trackNumberLabel = (index + 1).toString(),
                                    imageUrl = getImageUrl(track.effectiveArtworkItemId, "Primary", 160, 160),
                                    serverConfig = serverConfig,
                                    rowRequester = req,
                                    secondaryRowRequester = if (index == 0) firstTrackRequester else null,
                                    leftRequester = playButtonRequester,
                                    onClick = { onPlayQueue(tracks, index, false) },
                                    onToggleFavorite = { onToggleFavorite(track) },
                                    onFocus = { onItemFocus(track) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun JellyfinPlaylistDetailContent(
    playlist: JellyfinVodItem,
    tracks: List<JellyfinVodItem>,
    isLoading: Boolean,
    errorMessage: String?,
    serverConfig: JellyfinServerConfig,
    getImageUrl: (String, String, Int, Int) -> String,
    playButtonRequester: FocusRequester,
    firstTrackRequester: FocusRequester,
    trackRequesters: MutableMap<String, FocusRequester>,
    trackListState: LazyListState,
    onPlayQueue: (tracks: List<JellyfinVodItem>, startIndex: Int, shuffle: Boolean) -> Unit,
    onToggleFavorite: (JellyfinVodItem) -> Unit,
    onTrackFocus: (JellyfinVodItem) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val coverUrl = getImageUrl(playlist.effectiveArtworkItemId, "Primary", 600, 600)
    val coverRequest = rememberJellyfinAuthImageRequest(coverUrl, serverConfig)
    val retryRequester = remember { FocusRequester() }
    val shuffleRequester = remember { FocusRequester() }
    val favRequester = remember { FocusRequester() }
    val totalDurationMinutes = remember(tracks) {
        val totalMs = tracks.sumOf { it.durationMs }
        val mins = (totalMs / 60_000L).toInt()
        mins
    }
    val totalDurationLabel = if (totalDurationMinutes > 0) stringResource(R.string.video_minutes, totalDurationMinutes) else ""

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(0.4f)
                .fillMaxHeight()
                .padding(vertical = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(204.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surface1)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (coverRequest != null) {
                    AsyncImage(
                        model = coverRequest,
                        contentDescription = playlist.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.QueueMusic,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(64.dp),
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = listOfNotNull(
                    stringResource(R.string.video_tracks_count, tracks.size.takeIf { it > 0 } ?: playlist.childCount ?: 0),
                    totalDurationLabel.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium.tnum,
                color = colors.textSecondary,
            )

            Spacer(Modifier.height(16.dp))

            MusicDetailActionRow(
                playLabel = stringResource(R.string.video_play),
                isFavorite = playlist.isFavorite,
                hasTracks = tracks.isNotEmpty(),
                playRequester = playButtonRequester,
                shuffleRequester = shuffleRequester,
                favRequester = favRequester,
                rightTargetRequester = if (tracks.isNotEmpty()) firstTrackRequester else null,
                onPlay = { onPlayQueue(tracks, 0, false) },
                onShuffle = { onPlayQueue(tracks, 0, true) },
                onToggleFavorite = { onToggleFavorite(playlist) },
            )
        }

        Box(
            modifier = Modifier
                .weight(0.6f)
                .fillMaxHeight(),
        ) {
            when {
                isLoading && tracks.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                }
                errorMessage != null && tracks.isEmpty() -> {
                    MusicDetailErrorState(
                        message = errorMessage,
                        retryRequester = retryRequester,
                        onRetry = onRetry,
                    )
                }
                tracks.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.video_library_4eecf92edc52),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = trackListState,
                        contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { clip = false },
                    ) {
                        itemsIndexed(tracks, key = { idx, t -> "pl_${t.id}_$idx" }) { index, track ->
                            val req = trackRequesters.getOrPut(track.id) { FocusRequester() }
                            JellyfinMusicTrackRow(
                                track = track,
                                trackNumberLabel = (index + 1).toString(),
                                imageUrl = getImageUrl(track.effectiveArtworkItemId, "Primary", 160, 160),
                                serverConfig = serverConfig,
                                rowRequester = req,
                                secondaryRowRequester = if (index == 0) firstTrackRequester else null,
                                leftRequester = playButtonRequester,
                                onClick = { onPlayQueue(tracks, index, false) },
                                onToggleFavorite = { onToggleFavorite(track) },
                                onFocus = { onTrackFocus(track) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicDetailActionRow(
    playLabel: String,
    isFavorite: Boolean,
    hasTracks: Boolean,
    playRequester: FocusRequester,
    shuffleRequester: FocusRequester,
    favRequester: FocusRequester,
    rightTargetRequester: FocusRequester?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = onPlay,
            enabled = hasTracks,
            modifier = Modifier
                .focusRequester(playRequester)
                .focusProperties {
                    right = shuffleRequester
                },
            colors = ButtonDefaults.colors(
                containerColor = colors.accent,
                contentColor = colors.onAccent,
                focusedContainerColor = colors.textPrimary,
                focusedContentColor = if (colors.isDark) Color.Black else Color.White,
            ),
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(playLabel, maxLines = 1)
        }

        Button(
            onClick = onShuffle,
            enabled = hasTracks,
            modifier = Modifier
                .focusRequester(shuffleRequester)
                .focusProperties {
                    left = playRequester
                    right = favRequester
                },
            colors = ButtonDefaults.colors(
                containerColor = colors.surface,
                contentColor = colors.textPrimary,
                focusedContainerColor = colors.textPrimary,
                focusedContentColor = if (colors.isDark) Color.Black else Color.White,
            ),
        ) {
            Icon(Icons.Default.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.video_text_265f5d386d2e), maxLines = 1)
        }

        IconButton(
            onClick = onToggleFavorite,
            modifier = Modifier
                .size(40.dp)
                .focusRequester(favRequester)
                .focusProperties {
                    left = shuffleRequester
                    right = rightTargetRequester ?: FocusRequester.Cancel
                },
            colors = IconButtonDefaults.colors(
                containerColor = colors.surface,
                contentColor = if (isFavorite) MusicFavoriteHeartColor else colors.textPrimary,
                focusedContainerColor = colors.textPrimary,
                focusedContentColor = if (isFavorite) MusicFavoriteHeartColor else if (colors.isDark) Color.Black else Color.White,
            ),
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = stringResource(if (isFavorite) R.string.video_favorite_remove else R.string.video_favorite_add),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun MusicDetailErrorState(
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
