@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.jellyfin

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
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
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
import com.beeregg2001.komorebi.viewmodel.JellyfinMusicSubTab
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
internal fun JellyfinMusicSubTabBar(
    selectedTab: JellyfinMusicSubTab,
    subTabRequesters: Map<JellyfinMusicSubTab, FocusRequester>,
    upTargetRequester: FocusRequester,
    downTargetRequester: FocusRequester,
    onSelectTab: (JellyfinMusicSubTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val labelStyle = MaterialTheme.typography.labelMedium.copy(
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = MusicPillLineHeightStyle,
    )

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .graphicsLayer { clip = false },
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(JellyfinMusicSubTab.entries, key = { _, it -> it.name }) { _, tab ->
            val isSelected = tab == selectedTab
            val requester = subTabRequesters[tab] ?: remember { FocusRequester() }
            Surface(
                onClick = { onSelectTab(tab) },
                modifier = Modifier
                    .height(34.dp)
                    .focusRequester(requester)
                    .focusProperties {
                        up = upTargetRequester
                        down = downTargetRequester
                    },
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(17.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isSelected) colors.accent.copy(alpha = 0.24f) else colors.surface.copy(alpha = 0.55f),
                    contentColor = if (isSelected) colors.accent else colors.textSecondary,
                    focusedContainerColor = colors.textPrimary,
                    focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                ),
                border = ClickableSurfaceDefaults.border(
                    border = Border(
                        BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) colors.accent else colors.borderSubtle,
                        ),
                    ),
                    focusedBorder = Border(BorderStroke(2.dp, colors.accent)),
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tab.label,
                        style = labelStyle.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        maxLines = 1,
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
        item.isPlaylist -> item.childCount?.let { "${it}曲" } ?: "プレイリスト"
        item.isMusicAlbum -> listOfNotNull(
            item.displayArtist.takeIf { it.isNotBlank() },
            item.productionYear?.toString(),
            item.childCount?.takeIf { it > 0 }?.let { "${it}曲" },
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
                            contentDescription = "お気に入り",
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
    val subText = item.childCount?.takeIf { it > 0 }?.let { "${it} アルバム" } ?: "アーティスト"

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
                contentDescription = if (track.isFavorite) "お気に入り解除" else "お気に入り登録",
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

    val totalDurationLabel = remember(tracks, album.durationMs) {
        val totalMs = tracks.sumOf { it.durationMs }.takeIf { it > 0L } ?: album.durationMs
        val mins = (totalMs / 60_000L).toInt()
        if (mins > 0) "${mins}分" else ""
    }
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
                "${tracks.size.takeIf { it > 0 } ?: album.childCount ?: 0}曲",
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
                playLabel = "再生",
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
                            text = "曲が見つかりません",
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
                text = "${albums.size} アルバム · ${tracks.size} 曲",
                style = MaterialTheme.typography.labelMedium.tnum,
                color = colors.textSecondary,
            )

            Spacer(Modifier.height(16.dp))

            MusicDetailActionRow(
                playLabel = "すべて再生",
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
                            text = "アルバム・曲が見つかりません",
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
                                    text = "アルバム",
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
                                                album.childCount?.takeIf { it > 0 }?.let { "${it}曲" },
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
                                    text = "曲",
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
    val totalDurationLabel = remember(tracks) {
        val totalMs = tracks.sumOf { it.durationMs }
        val mins = (totalMs / 60_000L).toInt()
        if (mins > 0) "${mins}分" else ""
    }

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
                    "${tracks.size.takeIf { it > 0 } ?: playlist.childCount ?: 0}曲",
                    totalDurationLabel.takeIf { it.isNotBlank() },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium.tnum,
                color = colors.textSecondary,
            )

            Spacer(Modifier.height(16.dp))

            MusicDetailActionRow(
                playLabel = "再生",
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
                            text = "プレイリストに曲がありません",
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
            Text("シャッフル", maxLines = 1)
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
                contentDescription = if (isFavorite) "お気に入り解除" else "お気に入り登録",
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
                Text("再試行")
            }
        }
    }
}
