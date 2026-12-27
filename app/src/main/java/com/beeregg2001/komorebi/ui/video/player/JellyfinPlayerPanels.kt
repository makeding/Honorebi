@file:OptIn(androidx.media3.common.util.UnstableApi::class, ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinServerConfig
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.ui.player.PlayerProgramPanel
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitlePanel
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSize
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleSourceType
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleStyle
import com.beeregg2001.komorebi.ui.video.smb.subtitle.SmbSubtitleTrack
import kotlinx.coroutines.launch

@Composable
internal fun JellyfinTrackPanel(
    player: Player,
    audioGroups: List<Tracks.Group>,
    textGroups: List<Tracks.Group>,
    playbackInfo: JellyfinVodPlaybackInfo?,
    isSubtitleEnabled: Boolean,
    subtitleStyle: SmbSubtitleStyle,
    subtitleSize: SmbSubtitleSize,
    onSelectSubtitleOff: () -> Unit,
    onSelectSubtitleTrack: (Tracks.Group) -> Unit,
    onSelectAudioTrack: (Tracks.Group) -> Unit,
    onCycleStyle: () -> Unit,
    onCycleSize: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val context = LocalContext.current
    val isTextDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)
    val isSubtitleOff = !isSubtitleEnabled || isTextDisabled || textGroups.none { it.isSelected }
    val selectedTint = if (colors.isDark) colors.accent else Color.White
    val subtitleTracks = remember(textGroups, playbackInfo) {
        textGroups.mapIndexed { idx, group ->
            val format = group.getTrackFormat(0)
            val label = format.label?.takeIf { it.isNotBlank() }
                ?: playbackInfo?.subtitleStreams?.getOrNull(idx)?.displayTitle
                ?: format.language?.let { context.getString(R.string.video_subtitle_with_language, it) }
                ?: context.getString(R.string.video_subtitle_number, idx + 1)
            SmbSubtitleTrack(
                id = "jf:$idx",
                label = label,
                sourceType = SmbSubtitleSourceType.EMBEDDED,
                embeddedGroupIndex = idx,
            )
        }
    }
    val selectedTrackId = if (isSubtitleOff) null else textGroups.indexOfFirst { it.isSelected }.takeIf { it >= 0 }?.let { "jf:$it" }

    SmbSubtitlePanel(
        tracks = subtitleTracks,
        selectedTrackId = selectedTrackId,
        isSubtitleEnabled = !isSubtitleOff,
        subtitleStyle = subtitleStyle,
        subtitleSize = subtitleSize,
        title = stringResource(R.string.video_ui_a18ef0dc08d6),
        showExternalPicker = false,
        showShiftControl = false,
        onSelectOff = onSelectSubtitleOff,
        onSelectTrack = { track ->
            textGroups.getOrNull(track.embeddedGroupIndex)?.let(onSelectSubtitleTrack)
        },
        onCycleStyle = onCycleStyle,
        onCycleSize = onCycleSize,
        audioSection = if (audioGroups.isNotEmpty()) {
            {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Audiotrack,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = Color.White.copy(alpha = 0.72f),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.video_ui_a1e9a7cfd669),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                }
                audioGroups.forEachIndexed { idx, group ->
                    val label = resolveAudioLabel(context, group, idx, playbackInfo)
                    TrackPanelRow(
                        title = label,
                        selected = group.isSelected,
                        selectedTint = selectedTint,
                        onClick = { onSelectAudioTrack(group) },
                    )
                }
            }
        } else null,
        onClose = onClose,
    )
}

@Composable
private fun TrackPanelActionRow(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = ButtonDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LocalContentColor.current.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun JellyfinCornerLogoBadge(
    itemId: String,
    contentDescription: String,
    logoUrl: String,
    bannerUrl: String,
    serverConfig: JellyfinServerConfig,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var imageTier by remember(itemId, logoUrl, bannerUrl) { mutableIntStateOf(0) }
    var imageLoaded by remember(itemId, logoUrl, bannerUrl) { mutableStateOf(false) }

    val currentArtUrl = when (imageTier) {
        0 -> logoUrl
        1 -> bannerUrl
        else -> ""
    }
    if (currentArtUrl.isBlank()) return

    val imageRequest = remember(currentArtUrl, serverConfig) {
        ImageRequest.Builder(context)
            .data(currentArtUrl)
            .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
            .crossfade(false)
            .build()
    }

    AsyncImage(
        model = imageRequest,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .heightIn(max = 52.dp)
            .widthIn(max = 260.dp)
            .alpha(if (imageLoaded) 1f else 0f)
            .then(if (imageTier == 1) Modifier.clip(RoundedCornerShape(6.dp)) else Modifier),
        onSuccess = { imageLoaded = true },
        onError = {
            imageLoaded = false
            imageTier += 1
        },
    )
}

@Composable
private fun TrackPanelRow(
    title: String,
    selected: Boolean,
    selectedTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = ButtonDefaults.colors(
            containerColor = if (selected) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Icon(
            imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected && LocalContentColor.current == Color.White) selectedTint else LocalContentColor.current,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun JellyfinProgramInfoPanel(
    item: JellyfinVodItem,
    logoUrl: String,
    bannerUrl: String,
    serverConfig: JellyfinServerConfig,
    closeFocusRequester: FocusRequester,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    var imageTier by remember(item.id, logoUrl, bannerUrl) { mutableIntStateOf(0) }
    var imageLoaded by remember(item.id, logoUrl, bannerUrl) { mutableStateOf(false) }

    val currentArtUrl = when (imageTier) {
        0 -> logoUrl
        1 -> bannerUrl
        else -> ""
    }
    val imageRequest = remember(currentArtUrl, serverConfig) {
        if (currentArtUrl.isBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(currentArtUrl)
                .addHeader(JellyfinAuthHeader.HEADER_NAME, JellyfinAuthHeader.build(serverConfig))
                .crossfade(false)
                .build()
        }
    }

    val localeConfig = androidx.compose.ui.platform.LocalConfiguration.current
    val titleText = remember(item, imageLoaded, localeConfig) {
        if (imageLoaded && item.isEpisode && !item.seriesName.isNullOrBlank()) {
            val epPrefix = item.indexNumber?.let { context.getString(R.string.video_episode_number, it) + " " } ?: ""
            "$epPrefix${item.name}"
        } else {
            buildString {
                if (!item.seriesName.isNullOrBlank() && item.seriesName != item.name) {
                    append(item.seriesName).append(" ")
                }
                if (item.isEpisode && item.indexNumber != null) {
                    append(context.getString(R.string.video_episode_number, item.indexNumber)).append(" ")
                }
                append(item.name)
            }
        }
    }

    val metadataRows = remember(item, localeConfig) {
        val durationMin = (item.durationMs / 60_000L).toInt()
        buildList {
            item.seriesName?.takeIf { it.isNotBlank() }?.let { add(context.getString(R.string.video_category_series_short) to it) }
            val epLabel = when {
                item.parentIndexNumber != null && item.indexNumber != null ->
                    "S${item.parentIndexNumber} E${item.indexNumber}"
                item.indexNumber != null -> context.getString(R.string.video_episode_number, item.indexNumber)
                else -> null
            }
            epLabel?.let { add(context.getString(R.string.video_info_episode) to it) }
            item.productionYear?.let { add(context.getString(R.string.video_info_release_year) to context.getString(R.string.video_year, it)) }
            durationMin.takeIf { it > 0 }?.let { add(context.getString(R.string.video_info_play_duration) to context.getString(R.string.video_minutes, it)) }
            item.communityRating?.takeIf { it > 0f }?.let { add(context.getString(R.string.video_info_rating) to "★ %.1f".format(it)) }
            add(context.getString(R.string.video_info_source) to "Jellyfin")
        }
    }

    BackHandler { onClose() }

    PlayerProgramPanel(
        channelName = item.seriesName?.takeIf { it.isNotBlank() } ?: "Jellyfin",
        logoUrl = "",
        shouldCropLogo = false,
        title = titleText,
        description = item.overview,
        detail = null,
        metadata = metadataRows,
        scrollState = scrollState,
        emptyDescriptionText = stringResource(R.string.video_no_overview),
        emptyDetailText = null,
        modifier = Modifier
            .zIndex(30f)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.DirectionDown -> {
                            scope.launch {
                                scrollState.animateScrollTo((scrollState.value + 160).coerceAtMost(scrollState.maxValue))
                            }
                            true
                        }
                        Key.DirectionUp -> {
                            scope.launch {
                                scrollState.animateScrollTo((scrollState.value - 160).coerceAtLeast(0))
                            }
                            true
                        }
                        Key.Back, Key.Escape -> {
                            onClose()
                            true
                        }
                        else -> false
                    }
                } else false
            },
        header = if (imageRequest != null && imageTier == 0) {
            {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(45.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.seriesName ?: item.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .heightIn(max = 45.dp)
                            .widthIn(max = 320.dp),
                        onSuccess = { imageLoaded = true },
                        onError = {
                            imageLoaded = false
                            imageTier += 1
                        },
                    )
                }
            }
        } else null,
        feedback = {
            Text(
                text = stringResource(R.string.video_ui_a1ac3e00dc18),
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = onClose,
                modifier = Modifier
                    .width(120.dp)
                    .focusRequester(closeFocusRequester),
                colors = ButtonDefaults.colors(
                    containerColor = Color.White.copy(alpha = 0.14f),
                    contentColor = Color.White,
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color.Black,
                ),
            ) {
                Text(stringResource(R.string.video_text_f6c244f98893))
            }
        },
    )
}

internal fun resolveAudioLabel(
    context: android.content.Context,
    group: Tracks.Group,
    index: Int,
    playbackInfo: JellyfinVodPlaybackInfo?,
): String {
    val format = group.getTrackFormat(0)
    return format.label?.takeIf { it.isNotBlank() }
        ?: playbackInfo?.audioStreams?.getOrNull(index)?.displayTitle
        ?: format.language?.let { context.getString(R.string.video_audio_with_language, it) }
        ?: context.getString(R.string.video_audio_number, index + 1)
}
