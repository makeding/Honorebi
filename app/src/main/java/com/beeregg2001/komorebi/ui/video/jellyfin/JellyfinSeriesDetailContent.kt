@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.jellyfin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleListRow
import com.beeregg2001.komorebi.ui.theme.tnum

@Composable
internal fun JellyfinSeriesDetailContent(
    series: JellyfinVodItem,
    seasons: List<JellyfinVodItem>,
    selectedSeasonId: String?,
    episodes: List<JellyfinVodItem>,
    isLoading: Boolean,
    errorMessage: String?,
    serverConfig: JellyfinServerConfig,
    getImageUrl: (String, String, Int, Int) -> String,
    heroPlayRequester: FocusRequester,
    backButtonRequester: FocusRequester,
    leftNavFocusRequester: FocusRequester,
    retryRequester: FocusRequester,
    firstSeasonRequester: FocusRequester,
    firstEpisodeRequester: FocusRequester,
    contentEntryRequester: FocusRequester,
    rememberedEpisodeId: String?,
    episodeRequesters: MutableMap<String, FocusRequester>,
    episodeListState: LazyListState,
    onSelectSeason: (String?) -> Unit,
    onEpisodeClick: (JellyfinVodItem) -> Unit,
    onEpisodeFocus: (JellyfinVodItem) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current

    val primaryActionEpisode = remember(episodes) {
        episodes.firstOrNull { !it.played && (it.progressFraction ?: 0f) > 0f }
            ?: episodes.firstOrNull { !it.played }
            ?: episodes.firstOrNull()
    }
    val localeConfig = LocalConfiguration.current
    val primaryActionLabel = remember(primaryActionEpisode, localeConfig) {
        val ep = primaryActionEpisode ?: return@remember context.getString(R.string.video_play)
        val prefix = ep.indexNumber?.let { context.getString(R.string.video_episode_number, it) } ?: ep.name
        when {
            !ep.played && (ep.progressFraction ?: 0f) > 0f -> context.getString(R.string.video_resume_episode, prefix)
            !ep.played -> context.getString(R.string.video_play_episode, prefix)
            else -> context.getString(R.string.video_play_from_start)
        }
    }

    val backdropUrl = remember(series.id, series.hasBackdropImage, serverConfig) {
        if (series.hasBackdropImage) getImageUrl(series.id, "Backdrop", 1280, 720) else ""
    }
    val posterUrl = remember(series.effectiveArtworkItemId, serverConfig) {
        getImageUrl(series.effectiveArtworkItemId, "Primary", 360, 540)
    }
    val backdropRequest = remember(backdropUrl, serverConfig) {
        if (backdropUrl.isBlank()) null else {
            ImageRequest.Builder(context)
                .data(backdropUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .crossfade(true)
                .build()
        }
    }
    val posterRequest = remember(posterUrl, serverConfig) {
        if (posterUrl.isBlank()) null else {
            ImageRequest.Builder(context)
                .data(posterUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .crossfade(true)
                .build()
        }
    }
    val watchedCount = remember(episodes) { episodes.count { it.played } }
    val seriesMetaLine = remember(series, episodes.size, watchedCount, localeConfig) {
        val durationMin = (series.durationMs / 60_000L).toInt()
        listOfNotNull(
            series.productionYear?.toString(),
            series.communityRating?.takeIf { it > 0f }?.let { "★ %.1f".format(it) },
            durationMin.takeIf { it > 0 }?.let { context.getString(R.string.video_minutes, it) },
            when {
                episodes.isNotEmpty() && watchedCount > 0 -> context.getString(R.string.video_watched_count, watchedCount, episodes.size)
                (series.unplayedItemCount ?: 0) > 0 -> context.getString(R.string.video_unwatched_count, series.unplayedItemCount)
                episodes.isNotEmpty() -> context.getString(R.string.video_all_episodes, episodes.size)
                else -> null
            },
        ).joinToString(" · ")
    }

    val seasonListState = rememberLazyListState()
    val seasonRequesters = remember { mutableStateMapOf<String, FocusRequester>() }
    val activeSeasonRequester = selectedSeasonId
        ?.takeIf { id -> seasons.any { it.id == id } }
        ?.let { seasonRequesters.getOrPut(it) { FocusRequester() } }
        ?: firstSeasonRequester
    LaunchedEffect(selectedSeasonId, seasons) {
        val idx = seasons.indexOfFirst { it.id == selectedSeasonId }
        if (idx >= 0) seasonListState.scrollToItem(idx)
    }

    val visibleKeys = episodeListState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }.toSet()
    val entryEpisodeId = rememberedEpisodeId?.takeIf { it in visibleKeys }
        ?: episodes.firstOrNull { it.id in visibleKeys }?.id

    LazyColumn(
        state = episodeListState,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(
            start = ContentVisualInset,
            top = 4.dp,
            end = ContentVisualInset,
            bottom = 24.dp,
        ),
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { clip = false },
    ) {
        // Scrollable Series Hero Banner (+ single-season section label when there is no season row)
        item(key = "series_hero") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(172.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface.copy(alpha = 0.85f)),
                ) {
            if (backdropRequest != null) {
                AsyncImage(
                    model = backdropRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    alpha = 0.55f,
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            0f to colors.surface.copy(alpha = 0.94f),
                            0.55f to colors.surface.copy(alpha = 0.78f),
                            1f to colors.surface.copy(alpha = 0.35f),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.7f to Color.Black.copy(alpha = 0.12f),
                            1f to Color.Black.copy(alpha = 0.45f),
                        ),
                    ),
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .width(94.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.background.copy(alpha = 0.6f)),
                ) {
                    if (posterRequest != null) {
                        AsyncImage(
                            model = posterRequest,
                            contentDescription = series.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.align(Alignment.Center).size(28.dp),
                        )
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (seriesMetaLine.isNotBlank()) {
                            Text(
                                text = seriesMetaLine,
                                style = MaterialTheme.typography.labelMedium.tnum.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                color = colors.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (series.overview.isNotBlank()) {
                            Text(
                                text = series.overview,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = colors.textPrimary.copy(alpha = 0.86f),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (primaryActionEpisode != null) {
                            Surface(
                                onClick = { onEpisodeClick(primaryActionEpisode) },
                                modifier = Modifier
                                    .height(36.dp)
                                    .focusRequester(heroPlayRequester)
                                    .then(if (entryEpisodeId == null) Modifier.focusRequester(contentEntryRequester) else Modifier)
                                    .focusProperties {
                                        up = backButtonRequester
                                        left = leftNavFocusRequester
                                        down = when {
                                            seasons.size > 1 -> activeSeasonRequester
                                            episodes.isNotEmpty() -> firstEpisodeRequester
                                            else -> FocusRequester.Default
                                        }
                                    },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = colors.accent,
                                    contentColor = if (colors.isDark) Color.Black else Color.White,
                                    focusedContainerColor = colors.textPrimary,
                                    focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                                ),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxHeight().padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = primaryActionLabel,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.Bold,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            lineHeightStyle = PillLineHeightStyle,
                                        ),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
                if (seasons.size <= 1 && (seasons.isNotEmpty() || episodes.isNotEmpty())) {
                    Spacer(Modifier.height(10.dp))
                    val episodeLabel = stringResource(R.string.video_episodes)
                    val countLabel = stringResource(R.string.video_episode_total, episodes.size)
                    val sectionTitle = buildString {
                        if (seasons.isNotEmpty()) append(seasons.first().name) else append(episodeLabel)
                        if (episodes.isNotEmpty()) append(" · ").append(countLabel)
                    }
                    Text(
                        text = sectionTitle,
                        style = MaterialTheme.typography.labelMedium.tnum.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textSecondary,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                    )
                }
            }
        }

        // Season switcher (only show pills when multiple seasons exist)
        if (seasons.size > 1) {
            item(key = "season_switcher") {
                val seasonDownRequester = rememberedEpisodeId
                    ?.takeIf { it in visibleKeys }
                    ?.let { episodeRequesters[it] }
                    ?: if (episodes.isNotEmpty()) firstEpisodeRequester else FocusRequester.Default
                LazyRow(
                    state = seasonListState,
                    contentPadding = PaddingValues(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .graphicsLayer { clip = false },
                ) {
                    itemsIndexed(seasons, key = { _, it -> it.id }) { index, season ->
                        val isSelected = season.id == selectedSeasonId
                        val seasonReq = seasonRequesters.getOrPut(season.id) { FocusRequester() }
                        Surface(
                            onClick = { onSelectSeason(season.id) },
                            modifier = Modifier
                                .height(34.dp)
                                .focusRequester(seasonReq)
                                .then(if (index == 0) Modifier.focusRequester(firstSeasonRequester) else Modifier)
                                .focusProperties {
                                    if (index == 0) left = leftNavFocusRequester
                                    if (primaryActionEpisode == null) up = backButtonRequester
                                    down = seasonDownRequester
                                },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(17.dp)),
                            colors = ClickableSurfaceDefaults.colors(
                                containerColor = if (isSelected) colors.accent.copy(alpha = 0.25f) else colors.surface.copy(alpha = 0.6f),
                                contentColor = if (isSelected) colors.accent else colors.textPrimary,
                                focusedContainerColor = colors.textPrimary,
                                focusedContentColor = if (colors.isDark) Color.Black else Color.White,
                            ),
                            border = ClickableSurfaceDefaults.border(
                                border = Border(BorderStroke(1.dp, if (isSelected) colors.accent else colors.borderSubtle)),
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
                                    text = season.name,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        lineHeightStyle = PillLineHeightStyle,
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        when {
            isLoading && episodes.isEmpty() -> {
                item(key = "episodes_loading") {
                    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = colors.accent)
                    }
                }
            }
            errorMessage != null && episodes.isEmpty() -> {
                item(key = "episodes_error") {
                    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                        JellyfinErrorState(
                            message = errorMessage,
                            retryRequester = retryRequester,
                            onRetry = onRetry,
                        )
                    }
                }
            }
            episodes.isEmpty() -> {
                item(key = "episodes_empty") {
                    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.video_library_dc49740d6d73),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
            else -> {
                itemsIndexed(episodes, key = { _, it -> it.id }) { index, ep ->
                            val epRequester = episodeRequesters.getOrPut(ep.id) { FocusRequester() }
                            var isEpFocused by remember { mutableStateOf(false) }
                            val candidateThumbUrls = remember(
                                ep.id,
                                ep.hasPrimaryImage,
                                series.id,
                                series.hasBackdropImage,
                                series.effectiveArtworkItemId,
                                series.hasPrimaryImage,
                                serverConfig,
                            ) {
                                buildList {
                                    if (ep.hasPrimaryImage) {
                                        add(getImageUrl(ep.id, "Primary", 480, 270))
                                    }
                                    if (series.hasBackdropImage) {
                                        add(getImageUrl(series.id, "Backdrop", 480, 270))
                                    }
                                    if (series.hasPrimaryImage) {
                                        add(getImageUrl(series.effectiveArtworkItemId, "Primary", 480, 270))
                                    }
                                }.filter { it.isNotBlank() }.distinct()
                            }
                            var thumbAttemptIndex by remember(ep.id, candidateThumbUrls) { mutableStateOf(0) }
                            val activeThumbUrl = candidateThumbUrls.getOrNull(thumbAttemptIndex)
                            val imageRequest = remember(activeThumbUrl, serverConfig) {
                                activeThumbUrl?.let { url ->
                                    ImageRequest.Builder(context)
                                        .data(url)
                                        .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                                        .crossfade(true)
                                        .build()
                                }
                            }
                            Surface(
                                onClick = { onEpisodeClick(ep) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(92.dp)
                                    .focusRequester(epRequester)
                                    .then(if (index == 0) Modifier.focusRequester(firstEpisodeRequester) else Modifier)
                                    .then(if (ep.id == entryEpisodeId) Modifier.focusRequester(contentEntryRequester) else Modifier)
                                    .focusProperties {
                                        left = leftNavFocusRequester
                                        if (index == 0) {
                                            when {
                                                seasons.size > 1 -> up = activeSeasonRequester
                                                primaryActionEpisode == null -> up = backButtonRequester
                                            }
                                        }
                                    }
                                    .onFocusChanged {
                                        isEpFocused = it.isFocused || it.hasFocus
                                        if (it.isFocused) onEpisodeFocus(ep)
                                    },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = colors.surface.copy(alpha = 0.42f),
                                    contentColor = colors.textPrimary,
                                    focusedContainerColor = colors.surface,
                                    focusedContentColor = colors.textPrimary,
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    border = Border(BorderStroke(1.dp, colors.textPrimary.copy(alpha = 0.05f))),
                                    focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent)),
                                ),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(136.dp)
                                            .fillMaxHeight()
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(colors.background),
                                    ) {
                                        if (imageRequest != null) {
                                            AsyncImage(
                                                model = imageRequest,
                                                contentDescription = ep.name,
                                                contentScale = ContentScale.Crop,
                                                alpha = if (ep.played && !isEpFocused) 0.6f else 1f,
                                                modifier = Modifier.fillMaxSize(),
                                                onError = {
                                                    if (thumbAttemptIndex < candidateThumbUrls.size) {
                                                        thumbAttemptIndex += 1
                                                    }
                                                },
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Movie,
                                                contentDescription = null,
                                                tint = colors.textSecondary,
                                                modifier = Modifier.align(Alignment.Center).size(24.dp),
                                            )
                                        }
                                        if (ep.played) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(4.dp)
                                                    .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(4.dp))
                                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.video_library_493f4da75144),
                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                        fontSize = 10.sp,
                                                        lineHeight = 12.sp,
                                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                                        lineHeightStyle = PillLineHeightStyle,
                                                    ),
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                        val progress = ep.progressFraction
                                        if (progress != null && progress > 0f && !ep.played) {
                                            JellyfinProgressBar(
                                                progress = progress,
                                                accentColor = colors.accent,
                                                modifier = Modifier.align(Alignment.BottomCenter),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        val epPrefix = ep.indexNumber?.let { stringResource(R.string.video_episode_number, it) + " " } ?: ""
                                        Text(
                                            text = "$epPrefix${ep.name}",
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = if (ep.played && !isEpFocused) colors.textSecondary else colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (ep.overview.isNotBlank()) {
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = ep.overview,
                                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                                                color = colors.textSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    val durationMin = (ep.durationMs / 60_000L).toInt()
                                    if (durationMin > 0) {
                                        Text(
                                            text = stringResource(R.string.video_minutes, durationMin),
                                            style = MaterialTheme.typography.labelMedium.tnum,
                                            color = if (isEpFocused) colors.textPrimary else colors.textSecondary,
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    when {
                                        isEpFocused -> Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = stringResource(R.string.video_library_d25e1490afd4),
                                            tint = colors.accent,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        ep.played -> Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = stringResource(R.string.video_library_493f4da75144),
                                            tint = colors.textSecondary.copy(alpha = 0.7f),
                                            modifier = Modifier.size(18.dp),
                                        )
                                        else -> Spacer(Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
