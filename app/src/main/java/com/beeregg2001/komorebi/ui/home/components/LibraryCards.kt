@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.home.components
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.common.UrlBuilder
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.util.toDeviceTime
import com.beeregg2001.komorebi.ui.components.rememberChannelLogoImageLoader
import com.beeregg2001.komorebi.ui.components.recordedThumbnailCacheKey
import com.beeregg2001.komorebi.ui.components.recordedThumbnailModel
import com.beeregg2001.komorebi.ui.components.tvConfirmOrMenuAction
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFamily
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidthCard
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusGrid
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusListRow
import com.beeregg2001.komorebi.ui.theme.tnum
import com.beeregg2001.komorebi.ui.theme.tvCardFocus
import com.beeregg2001.komorebi.ui.theme.tvCardMarquee
import com.beeregg2001.komorebi.ui.video.components.SeriesThumbnailCollage
import com.beeregg2001.komorebi.viewmodel.SeriesInfo
import java.time.OffsetDateTime

private val VideoCardWidth = 236.dp
private val VideoCardThumbHeight = 132.dp
private val VideoCardMetaHeight = 66.dp
private val VideoCardTotalHeight = VideoCardThumbHeight + VideoCardMetaHeight
private val CornerBadgeBg = Color(0xC7000000)

internal fun formatDurationBadge(seconds: Double): String {
    val totalSec = seconds.toLong()
    if (totalSec <= 0L) return ""
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, secs)
    } else {
        "%02d:%02d".format(minutes, secs)
    }
}

@Composable
private fun CornerDurationBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    if (text.isBlank()) return
    Box(
        modifier = modifier
            .background(CornerBadgeBg, RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.tnum.copy(
                lineHeight = 13.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            ),
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Composable
private fun CardBottomProgressBar(
    progress: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(Color.White.copy(alpha = 0.22f)),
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
private fun BelowCardMetadata(
    title: String,
    subtitle: String,
    isFocused: Boolean,
    logoUrl: String = "",
    shouldCropLogo: Boolean = false,
    allowNetworkImages: Boolean = true,
    isSmb: Boolean = false,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val channelLogoImageLoader = rememberChannelLogoImageLoader()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(VideoCardMetaHeight)
            .padding(top = 6.dp, start = 2.dp, end = 2.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(lineHeight = 19.sp),
            fontWeight = FontWeight.Bold,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = if (isFocused) colors.textPrimary else colors.textSecondary,
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(16.dp),
            ) {
                if (logoUrl.isNotBlank()) {
                    val logoRequest = remember(logoUrl, allowNetworkImages) {
                        ImageRequest.Builder(context)
                            .data(logoUrl)
                            .memoryCachePolicy(CachePolicy.ENABLED)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .networkCachePolicy(if (allowNetworkImages) CachePolicy.ENABLED else CachePolicy.DISABLED)
                            .build()
                    }
                    AsyncImage(
                        imageLoader = channelLogoImageLoader,
                        model = logoRequest,
                        contentDescription = null,
                        contentScale = if (shouldCropLogo) ContentScale.Crop else ContentScale.Fit,
                        modifier = Modifier
                            .width(24.dp)
                            .height(13.dp)
                            .clip(RoundedCornerShape(2.dp)),
                    )
                } else if (isSmb) {
                    Box(
                        modifier = Modifier
                            .height(13.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(colors.accent.copy(alpha = 0.22f))
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "SMB",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                lineHeight = 9.sp,
                                fontWeight = FontWeight.Bold,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            color = colors.accent,
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium.tnum.copy(
                        fontSize = 12.sp,
                        lineHeight = 12.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = if (isFocused) colors.textSecondary else colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun VideoRecentRecordCard(
    program: RecordedProgram,
    history: KonomiHistoryProgram?,
    konomiIp: String,
    konomiPort: String,
    backendType: String,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrentlyRecording: Boolean = false,
    focusRequester: FocusRequester,
    timeFormat: String,
    allowNetworkImages: Boolean = true,
    getLogoUrl: suspend (String) -> String = { "" },
    shouldCropLogo: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = KomorebiTheme.colors
    val focusSpec = tvCardFocus(TvCardFamily.GRID)
    var isFocused by remember { mutableStateOf(false) }
    val channelId = program.channel?.id.orEmpty()
    val logoUrl = if (channelId.isNotBlank()) {
        com.beeregg2001.komorebi.ui.components.rememberChannelLogoUrl(channelId, getLogoUrl)
    } else ""

    val fallbackUrl = program.apiThumbnailUrl ?: UrlBuilder.getThumbnailUrl(
        backendType,
        konomiIp,
        konomiPort,
        program.id.toString()
    )
    val primaryUrl = program.directThumbnailUrl ?: fallbackUrl
    var currentThumbnailUrl by remember(program.id, primaryUrl) { mutableStateOf(primaryUrl) }

    val duration = if (program.duration > 0) program.duration else program.recordedVideo.duration
    val progress = if (history != null && duration > 0 && history.playback_position > 5.0) {
        (history.playback_position / duration).toFloat().coerceIn(0f, 1f)
    } else null
    val durationBadge = remember(duration) { formatDurationBadge(duration) }

    val startFormat = remember(program.startTime, timeFormat) {
        try {
            ProgramTimeFormatter.formatDateTime(
                OffsetDateTime.parse(program.startTime).toDeviceTime(),
                timeFormat,
                "M/d(E)",
            )
        } catch (e: Exception) {
            program.startTime
        }
    }
    val metaLine = remember(program.channel?.name, startFormat) {
        listOfNotNull(
            program.channel?.name?.takeIf { it.isNotBlank() },
            startFormat.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val thumbWidthPx = remember(density) { with(density) { VideoCardWidth.roundToPx() }.coerceAtLeast(1) }
    val thumbHeightPx = remember(density) { with(density) { VideoCardThumbHeight.roundToPx() }.coerceAtLeast(1) }
    val imageRequest = remember(
        program.recordedThumbnailCacheKey(currentThumbnailUrl),
        currentThumbnailUrl,
        allowNetworkImages,
        thumbWidthPx,
        thumbHeightPx,
    ) {
        val thumbnailCacheKey = program.recordedThumbnailCacheKey(currentThumbnailUrl)
        ImageRequest.Builder(context)
            .data(program.recordedThumbnailModel(currentThumbnailUrl))
            .size(thumbWidthPx, thumbHeightPx)
            .allowRgb565(true)
            .placeholder(com.beeregg2001.komorebi.R.drawable.dark_image)
            .error(com.beeregg2001.komorebi.R.drawable.dark_image)
            .fallback(com.beeregg2001.komorebi.R.drawable.dark_image)
            .crossfade(false)
            .memoryCacheKey(thumbnailCacheKey)
            .diskCacheKey(thumbnailCacheKey)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(if (allowNetworkImages) CachePolicy.ENABLED else CachePolicy.DISABLED)
            .build()
    }

    val thumbShape = RoundedCornerShape(TvCardRadiusGrid)

    Surface(
        onClick = onClick,
        enabled = true,
        modifier = modifier
            .width(VideoCardWidth)
            .height(VideoCardTotalHeight)
            .focusRequester(focusRequester)
            .tvConfirmOrMenuAction(onClick = onClick, onMenuAction = onLongClick)
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus; if (isFocused) onFocus() },
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusSpec.focusedScale),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary
        ),
        shape = ClickableSurfaceDefaults.shape(RectangleShape),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None
        )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(VideoCardThumbHeight)
                    .clip(thumbShape)
                    .background(colors.surface1)
                    .border(
                        width = if (isFocused) TvCardFocusBorderWidthCard else 1.dp,
                        color = if (isFocused) colors.accent else colors.borderSubtle,
                        shape = thumbShape,
                    )
            ) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    onError = {
                        if (currentThumbnailUrl == primaryUrl && primaryUrl != fallbackUrl) {
                            currentThumbnailUrl = fallbackUrl
                        }
                    }
                )
                if (isCurrentlyRecording) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .background(colors.recording, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "REC",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                lineHeight = 13.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = LineHeightStyle(
                                    alignment = LineHeightStyle.Alignment.Center,
                                    trim = LineHeightStyle.Trim.Both,
                                ),
                            ),
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
                CornerDurationBadge(
                    text = durationBadge,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 6.dp, bottom = 7.dp),
                )
                if (progress != null && !isCurrentlyRecording) {
                    CardBottomProgressBar(
                        progress = progress,
                        accentColor = colors.accent,
                        modifier = Modifier.align(Alignment.BottomStart),
                    )
                }
            }
            val watchedPos = history?.playback_position ?: program.playbackPosition
            BelowCardMetadata(
                title = maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, 
                    program.title,
                    enabled = LocalSpoilerBlurEnabled.current,
                    isWatched = watchedPos > 5.0,
                ),
                subtitle = metaLine,
                isFocused = isFocused,
                logoUrl = logoUrl,
                shouldCropLogo = shouldCropLogo,
                allowNetworkImages = allowNetworkImages,
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun VideoWatchHistoryCard(
    historyItem: KonomiHistoryProgram,
    matchedProgram: RecordedProgram?,
    konomiIp: String,
    konomiPort: String,
    backendType: String,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester,
    timeFormat: String,
    allowNetworkImages: Boolean = true,
    getLogoUrl: suspend (String) -> String = { "" },
    shouldCropLogo: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = KomorebiTheme.colors
    val focusSpec = tvCardFocus(TvCardFamily.GRID)
    var isFocused by remember { mutableStateOf(false) }
    val channelId = matchedProgram?.channel?.id.orEmpty()
    val logoUrl = if (channelId.isNotBlank()) {
        com.beeregg2001.komorebi.ui.components.rememberChannelLogoUrl(channelId, getLogoUrl)
    } else ""
    val videoId = matchedProgram?.id ?: try {
        historyItem.program.id.toString().toInt()
    } catch (e: Exception) {
        0
    }

    val fallbackUrl = matchedProgram?.apiThumbnailUrl ?: UrlBuilder.getThumbnailUrl(
        backendType,
        konomiIp,
        konomiPort,
        videoId.toString()
    )
    val primaryUrl = historyItem.smbThumbnailPath?.let { "file://$it" }
        ?: matchedProgram?.directThumbnailUrl
        ?: fallbackUrl
    var currentThumbnailUrl by remember(videoId, primaryUrl) { mutableStateOf(primaryUrl) }

    val duration = matchedProgram?.duration ?: 0.0
    val progress = if (duration > 0) (historyItem.playback_position / duration).toFloat()
        .coerceIn(0f, 1f) else null
    val broadcastStart = matchedProgram?.startTime ?: historyItem.program.start_time
    val broadcastDate = remember(broadcastStart, timeFormat) {
        runCatching {
            ProgramTimeFormatter.formatDateTime(
                OffsetDateTime.parse(broadcastStart).toDeviceTime(),
                timeFormat,
                "M/d(E)",
            )
        }.getOrDefault("")
    }
    val watchedTime = remember(historyItem.playback_position) {
        val pos = historyItem.playback_position.coerceAtLeast(0.0)
        formatDurationBadge(pos).ifBlank { "00:00" }
    }
    val metaLine = remember(matchedProgram?.channel?.name, broadcastDate) {
        listOfNotNull(
            matchedProgram?.channel?.name?.takeIf { it.isNotBlank() },
            broadcastDate.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val thumbWidthPx = remember(density) { with(density) { VideoCardWidth.roundToPx() }.coerceAtLeast(1) }
    val thumbHeightPx = remember(density) { with(density) { VideoCardThumbHeight.roundToPx() }.coerceAtLeast(1) }
    val imageRequest = remember(
        matchedProgram?.recordedThumbnailCacheKey(currentThumbnailUrl),
        currentThumbnailUrl,
        allowNetworkImages,
        thumbWidthPx,
        thumbHeightPx,
    ) {
        val thumbnailCacheKey = matchedProgram?.recordedThumbnailCacheKey(currentThumbnailUrl)
            ?: currentThumbnailUrl
        ImageRequest.Builder(context)
            .data(matchedProgram?.recordedThumbnailModel(currentThumbnailUrl) ?: currentThumbnailUrl)
            .size(thumbWidthPx, thumbHeightPx)
            .allowRgb565(true)
            .placeholder(com.beeregg2001.komorebi.R.drawable.dark_image)
            .error(com.beeregg2001.komorebi.R.drawable.dark_image)
            .fallback(com.beeregg2001.komorebi.R.drawable.dark_image)
            .crossfade(false)
            .memoryCacheKey(thumbnailCacheKey)
            .diskCacheKey(thumbnailCacheKey)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(if (allowNetworkImages) CachePolicy.ENABLED else CachePolicy.DISABLED)
            .build()
    }

    val thumbShape = RoundedCornerShape(TvCardRadiusGrid)

    Surface(
        onClick = onClick,
        modifier = modifier
            .width(VideoCardWidth)
            .height(VideoCardTotalHeight)
            .focusRequester(focusRequester)
            .tvConfirmOrMenuAction(onClick = onClick, onMenuAction = onLongClick)
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus; if (isFocused) onFocus() },
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusSpec.focusedScale),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary
        ),
        shape = ClickableSurfaceDefaults.shape(RectangleShape),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None
        )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(VideoCardThumbHeight)
                    .clip(thumbShape)
                    .background(colors.surface1)
                    .border(
                        width = if (isFocused) TvCardFocusBorderWidthCard else 1.dp,
                        color = if (isFocused) colors.accent else colors.borderSubtle,
                        shape = thumbShape,
                    )
            ) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    onError = {
                        if (currentThumbnailUrl == primaryUrl && primaryUrl != fallbackUrl) {
                            currentThumbnailUrl = fallbackUrl
                        }
                    }
                )
                CornerDurationBadge(
                    text = watchedTime,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 6.dp, bottom = 7.dp),
                )
                if (progress != null) {
                    CardBottomProgressBar(
                        progress = progress,
                        accentColor = colors.accent,
                        modifier = Modifier.align(Alignment.BottomStart),
                    )
                }
            }
            BelowCardMetadata(
                title = maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, 
                    historyItem.program.title,
                    enabled = LocalSpoilerBlurEnabled.current,
                    isWatched = historyItem.playback_position > 5.0,
                ),
                subtitle = metaLine,
                isFocused = isFocused,
                logoUrl = logoUrl,
                shouldCropLogo = shouldCropLogo,
                allowNetworkImages = allowNetworkImages,
                isSmb = historyItem.smbPath != null,
            )
        }
    }
}

@Composable
fun VideoSeriesCard(
    series: SeriesInfo,
    konomiIp: String,
    konomiPort: String,
    backendType: String,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
    allowNetworkImages: Boolean = true
) {
    val colors = KomorebiTheme.colors
    val focusSpec = tvCardFocus(TvCardFamily.GRID)
    var isFocused by remember { mutableStateOf(false) }
    val thumbShape = RoundedCornerShape(TvCardRadiusGrid)

    Surface(
        onClick = onClick,
        modifier = modifier
            .width(VideoCardWidth)
            .height(VideoCardTotalHeight)
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus; if (isFocused) onFocus() },
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusSpec.focusedScale),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary
        ),
        shape = ClickableSurfaceDefaults.shape(RectangleShape),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None
        )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(VideoCardThumbHeight)
                    .clip(thumbShape)
                    .background(colors.surface1)
                    .border(
                        width = if (isFocused) TvCardFocusBorderWidthCard else 1.dp,
                        color = if (isFocused) colors.accent else colors.borderSubtle,
                        shape = thumbShape,
                    )
            ) {
                SeriesThumbnailCollage(
                    series = series,
                    backendType = backendType,
                    konomiIp = konomiIp,
                    konomiPort = konomiPort,
                    modifier = Modifier.fillMaxSize(),
                    allowNetworkImages = allowNetworkImages,
                )
            }
            BelowCardMetadata(
                title = series.displayTitle,
                subtitle = stringResource(R.string.home_episode_count, series.programCount),
                isFocused = isFocused,
            )
        }
    }
}

@Composable
private fun VideoQuickEntryPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val focusSpec = tvCardFocus(TvCardFamily.LIST_ROW)
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvCardRadiusListRow)

    Surface(
        onClick = onClick,
        modifier = modifier
            .height(40.dp)
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus; if (isFocused) onFocus() },
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusSpec.focusedScale),
        shape = ClickableSurfaceDefaults.shape(shape),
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
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isFocused) colors.accent else colors.textSecondary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    lineHeight = 16.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                    lineHeightStyle = LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.Both,
                    ),
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun RecordListBannerButton(
    onClick: () -> Unit,
    onFocus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    VideoQuickEntryPill(
        label = stringResource(R.string.home_detail_9),
        icon = Icons.Default.List,
        onClick = onClick,
        onFocus = onFocus,
        modifier = modifier,
    )
}

@Composable
fun OnAirBannerButton(
    onClick: () -> Unit,
    onFocus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    VideoQuickEntryPill(
        label = stringResource(R.string.home_extra_kanji_5),
        icon = Icons.Default.LiveTv,
        onClick = onClick,
        onFocus = onFocus,
        modifier = modifier,
    )
}

@Composable
fun SmbLibraryBannerButton(
    onClick: () -> Unit,
    onFocus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    VideoQuickEntryPill(
        label = stringResource(R.string.home_detail_10),
        icon = Icons.Default.FolderShared,
        onClick = onClick,
        onFocus = onFocus,
        modifier = modifier,
    )
}

@Composable
fun JellyfinLibraryBannerButton(
    onClick: () -> Unit,
    onFocus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    VideoQuickEntryPill(
        label = "Jellyfin",
        icon = ImageVector.vectorResource(com.beeregg2001.komorebi.R.drawable.ic_jellyfin_logo),
        onClick = onClick,
        onFocus = onFocus,
        modifier = modifier,
    )
}

@Composable
fun GachaBannerButton(
    onClick: () -> Unit,
    onFocus: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    VideoQuickEntryPill(
        label = stringResource(R.string.home_detail_11),
        icon = Icons.Default.Shuffle,
        onClick = onClick,
        onFocus = onFocus,
        modifier = modifier,
    )
}

internal sealed interface JellyfinCardBadge {
    data class Text(val value: String) : JellyfinCardBadge
    data class TrackCount(val count: Int) : JellyfinCardBadge
    data object Watched : JellyfinCardBadge
}

internal fun jellyfinCardStatusBadge(item: JellyfinVodItem, showWatchedBadge: Boolean): JellyfinCardBadge? = when {
    item.isAudio && !item.audioCodec.isNullOrBlank() -> JellyfinCardBadge.Text(item.audioCodec.uppercase())
    (item.isMusicAlbum || item.isPlaylist) && (item.childCount ?: 0) > 0 -> JellyfinCardBadge.TrackCount(item.childCount!!)
    item.isSeries && (item.unplayedItemCount ?: 0) > 0 -> JellyfinCardBadge.Text(item.unplayedItemCount.toString())
    item.played && showWatchedBadge -> JellyfinCardBadge.Watched
    else -> null
}

@Composable
fun JellyfinVodRowCard(
    item: JellyfinVodItem,
    imageUrl: String,
    onClick: () -> Unit,
    showWatchedBadge: Boolean,
    onFocus: () -> Unit = {},
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    allowNetworkImages: Boolean = true,
    cardWidth: Dp = VideoCardWidth,
    thumbHeight: Dp = VideoCardThumbHeight,
    fillWidth: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = KomorebiTheme.colors
    val focusSpec = tvCardFocus(TvCardFamily.GRID)
    var isFocused by remember { mutableStateOf(false) }

    val isSquareMusicItem = item.isAudio || item.isMusicAlbum || item.isMusicArtist || item.isPlaylist
    val resolvedCardWidth = if (isSquareMusicItem) thumbHeight else cardWidth

    val displayTitle = remember(item) {
        if (item.isEpisode && !item.seriesName.isNullOrBlank()) {
            item.seriesName
        } else {
            item.name
        }
    }
    val context = LocalContext.current
    val metaLine = run {
        when {
            item.isAudio -> listOfNotNull(
                item.displayArtist.takeIf { it.isNotBlank() },
                item.albumName?.takeIf { it.isNotBlank() },
            ).joinToString(" · ").ifBlank { context.getString(R.string.home_music) }
            item.isMusicAlbum -> listOfNotNull(
                item.displayArtist.takeIf { it.isNotBlank() },
                item.productionYear?.toString(),
            ).joinToString(" · ").ifBlank { context.getString(R.string.home_album) }
            item.isMusicArtist -> item.childCount?.takeIf { it > 0 }?.let { context.getString(R.string.home_album_count, it) } ?: context.getString(R.string.home_artist)
            item.isPlaylist -> item.childCount?.takeIf { it > 0 }?.let { context.getString(R.string.home_playlist_count, it) } ?: context.getString(R.string.home_playlist)
            item.isEpisode -> listOfNotNull(
                item.indexNumber?.let { context.getString(R.string.home_episode_number, it) },
                item.name.takeIf { it.isNotBlank() && !item.seriesName.isNullOrBlank() },
            ).joinToString(" · ").ifBlank { "Jellyfin" }
            item.isSeries -> listOfNotNull(
                item.productionYear?.toString(),
                item.unplayedItemCount?.takeIf { it > 0 }?.let { context.getString(R.string.home_unwatched_count, it) },
                context.getString(R.string.home_series),
            ).joinToString(" · ")
            else -> listOfNotNull(
                item.productionYear?.toString(),
                "Jellyfin",
            ).joinToString(" · ")
        }
    }
    val durationBadge = remember(item.durationMs) {
        if (item.durationMs > 0L) formatDurationBadge(item.durationMs / 1000.0) else ""
    }
    val progress = item.progressFraction?.takeIf { it > 0f }
    val statusBadge = when (val badge = jellyfinCardStatusBadge(item, showWatchedBadge)) {
        is JellyfinCardBadge.Text -> badge.value
        is JellyfinCardBadge.TrackCount -> stringResource(R.string.home_track_count, badge.count)
        JellyfinCardBadge.Watched -> stringResource(R.string.home_watched_short)
        null -> null
    }
    val fallbackIcon = when {
        item.isMusicAlbum -> Icons.Default.Album
        item.isAudio -> Icons.Default.MusicNote
        item.isMusicArtist -> Icons.Default.Person
        item.isPlaylist -> Icons.Default.QueueMusic
        else -> Icons.Default.VideoLibrary
    }

    val imageRequest = remember(imageUrl, allowNetworkImages) {
        if (imageUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(imageUrl)
                .placeholder(com.beeregg2001.komorebi.R.drawable.dark_image)
                .error(com.beeregg2001.komorebi.R.drawable.dark_image)
                .fallback(com.beeregg2001.komorebi.R.drawable.dark_image)
                .crossfade(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .networkCachePolicy(if (allowNetworkImages) CachePolicy.ENABLED else CachePolicy.DISABLED)
                .build()
        }
    }

    val thumbShape = RoundedCornerShape(TvCardRadiusGrid)

    Surface(
        onClick = onClick,
        modifier = modifier
            .then(
                if (fillWidth) {
                    Modifier.fillMaxWidth()
                } else {
                    Modifier
                        .width(resolvedCardWidth)
                        .height(thumbHeight + VideoCardMetaHeight)
                },
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .tvConfirmOrMenuAction(onClick = onClick, onMenuAction = onLongClick)
            .onFocusChanged {
                isFocused = it.isFocused || it.hasFocus
                if (isFocused) onFocus()
            },
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusSpec.focusedScale),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        shape = ClickableSurfaceDefaults.shape(RectangleShape),
        border = ClickableSurfaceDefaults.border(
            border = Border.None,
            focusedBorder = Border.None,
        ),
    ) {
        Column(modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (fillWidth) {
                            Modifier.aspectRatio(if (isSquareMusicItem) 1f else 16f / 9f)
                        } else {
                            Modifier.height(thumbHeight)
                        },
                    )
                    .clip(thumbShape)
                    .background(colors.surface1)
                    .border(
                        width = if (isFocused) TvCardFocusBorderWidthCard else 1.dp,
                        color = if (isFocused) colors.accent else colors.borderSubtle,
                        shape = thumbShape,
                    ),
            ) {
                if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = fallbackIcon,
                            contentDescription = null,
                            tint = colors.textSecondary,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }

                if (statusBadge != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(CornerBadgeBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = statusBadge,
                            style = MaterialTheme.typography.labelSmall.tnum,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }

                if (durationBadge.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 6.dp, bottom = if (progress != null) 7.dp else 6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(CornerBadgeBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = durationBadge,
                            style = MaterialTheme.typography.labelSmall.tnum,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }

                if (progress != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.White.copy(alpha = 0.22f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .fillMaxHeight()
                                .background(colors.accent),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(VideoCardMetaHeight)
                    .padding(top = 6.dp, start = 2.dp, end = 2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall.copy(lineHeight = 19.sp),
                    fontWeight = FontWeight.Bold,
                    color = if (isFocused) colors.textPrimary else colors.textPrimary.copy(alpha = 0.88f),
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val ContinueAudioCardWidth = 264.dp
private val ContinueAudioCardHeight = 104.dp
private val ContinueAudioArtSize = 76.dp

@Composable
fun JellyfinContinueAudioCard(
    item: JellyfinVodItem,
    imageUrl: String,
    onClick: () -> Unit,
    onFocus: () -> Unit = {},
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    serverConfig: JellyfinServerConfig? = null,
    allowNetworkImages: Boolean = true,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = KomorebiTheme.colors
    val focusSpec = tvCardFocus(TvCardFamily.WIDE_CARD)
    var isFocused by remember { mutableStateOf(false) }

    val musicLabel = stringResource(R.string.home_music)
    val subtitle = remember(item, musicLabel) {
        listOfNotNull(
            item.displayArtist.takeIf { it.isNotBlank() },
            item.albumName?.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { musicLabel }
    }
    val durationText = remember(item.durationMs) {
        if (item.durationMs > 0L) formatDurationBadge(item.durationMs / 1000.0) else ""
    }
    val artBadgeText = remember(item.playbackPositionMs, durationText) {
        if (item.playbackPositionMs > 1_000L) {
            formatDurationBadge(item.playbackPositionMs / 1000.0).ifBlank { durationText }
        } else {
            durationText
        }
    }
    val rawProgress = item.progressFraction?.takeIf { it > 0f && it < 1f }

    val context = LocalContext.current
    val imageRequest = remember(imageUrl, serverConfig, allowNetworkImages) {
        if (imageUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(imageUrl)
                .apply {
                    if (serverConfig != null && serverConfig.isReady) {
                        addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                    }
                }
                .placeholder(com.beeregg2001.komorebi.R.drawable.dark_image)
                .error(com.beeregg2001.komorebi.R.drawable.dark_image)
                .fallback(com.beeregg2001.komorebi.R.drawable.dark_image)
                .crossfade(false)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .networkCachePolicy(if (allowNetworkImages) CachePolicy.ENABLED else CachePolicy.DISABLED)
                .build()
        }
    }

    val cardShape = RoundedCornerShape(12.dp)
    val artShape = RoundedCornerShape(8.dp)

    Surface(
        onClick = onClick,
        modifier = modifier
            .width(ContinueAudioCardWidth)
            .height(ContinueAudioCardHeight)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .tvConfirmOrMenuAction(onClick = onClick, onMenuAction = onLongClick)
            .onFocusChanged {
                isFocused = it.isFocused || it.hasFocus
                if (isFocused) onFocus()
            },
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusSpec.focusedScale),
        shape = ClickableSurfaceDefaults.shape(cardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textPrimary,
            focusedContentColor = colors.textPrimary,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = cardShape),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidthCard, colors.accent), shape = cardShape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(ContinueAudioArtSize)
                    .clip(artShape)
                    .background(colors.background)
                    .border(1.dp, colors.borderSubtle, artShape),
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
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(28.dp),
                    )
                }
                if (artBadgeText.isNotBlank()) {
                    CornerDurationBadge(
                        text = artBadgeText,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(colors.accentSoft)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(11.dp),
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = if (rawProgress != null) stringResource(R.string.home_detail_12) else stringResource(R.string.home_extra_kanji_10),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = LineHeightStyle(
                                    alignment = LineHeightStyle.Alignment.Center,
                                    trim = LineHeightStyle.Trim.Both,
                                ),
                            ),
                            color = colors.accent,
                            maxLines = 1,
                        )
                    }
                    if (durationText.isNotBlank()) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = durationText,
                            style = MaterialTheme.typography.labelSmall.tnum.copy(
                                fontSize = 11.sp,
                                lineHeight = 13.sp,
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            color = colors.textSecondary,
                            maxLines = 1,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.tvCardMarquee(isFocused),
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        color = if (isFocused) colors.textSecondary else colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (rawProgress != null) Box(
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
                } else Spacer(Modifier.height(4.dp))
            }
        }
    }
}
