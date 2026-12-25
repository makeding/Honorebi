package com.beeregg2001.komorebi.ui.home.components
import androidx.compose.ui.res.stringResource

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FiberSmartRecord
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsInputHdmi
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.beeregg2001.komorebi.data.HomeQuickShortcut
import com.beeregg2001.komorebi.ui.components.tvConfirmOrMenuAction
import com.beeregg2001.komorebi.ui.home.bottomBoundaryDown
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
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Scale
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.ProgramTimeFormatter
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.data.model.UiChannelState
import com.beeregg2001.komorebi.data.util.toDeviceTime
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.StatusRecordingColor
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidthCard
import com.beeregg2001.komorebi.ui.theme.TvCardFocusScaleListRow
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusGrid
import com.beeregg2001.komorebi.ui.theme.tnum
import java.time.Instant
import java.time.OffsetDateTime

data class HomeHeroInfo(
    val title: String,
    val subtitle: String,
    val description: String = "",
    val imageUrl: String? = null,
    val channelId: String? = null, // ★ 追加: チャンネルロゴを非同期で解決するためのID
    val isThumbnail: Boolean = false,
    val tag: String = "",
    val progress: Float? = null
)

private sealed interface QuickResumeTarget {
    data class Recorded(
        val history: KonomiHistoryProgram,
        val channelName: String?,
        val dateLabel: String,
        val remainingMinutes: Int?,
        val resumePositionLabel: String,
        val progress: Float,
    ) : QuickResumeTarget

    data class Jellyfin(
        val item: JellyfinVodItem,
        val title: String,
        val subtitle: String,
        val remainingMinutes: Int?,
        val resumePositionLabel: String,
        val progress: Float,
    ) : QuickResumeTarget

    data class Live(
        val channel: Channel,
        val programTitle: String,
        val subtitle: String,
        val forceLabel: String? = null,
    ) : QuickResumeTarget

    data object Empty : QuickResumeTarget
}

private fun formatResumePosition(seconds: Double): String {
    val totalSec = seconds.toLong().coerceAtLeast(0L)
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, secs)
    } else {
        "%02d:%02d".format(minutes, secs)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun QuickResumeHeroCard(
    watchHistory: List<KonomiHistoryProgram>,
    recentRecordings: List<RecordedProgram>,
    lastWatchedChannels: List<Channel>,
    hotChannels: List<UiChannelState>,
    groupedChannels: Map<String, List<Channel>>,
    timeFormat: String,
    isLoading: Boolean = false,
    isWatchHistoryReady: Boolean = true,
    continueWatchEntries: List<ContinueWatchingEntry> = emptyList(),
    onHistoryClick: (KonomiHistoryProgram) -> Unit,
    onJellyfinClick: (JellyfinVodItem) -> Unit = {},
    onChannelClick: (Channel) -> Unit,
    onNavigateToTab: (String) -> Unit,
    onHistoryLongClick: ((KonomiHistoryProgram) -> Unit)? = null,
    onJellyfinLongClick: ((JellyfinVodItem) -> Unit)? = null,
    onChannelLongClick: ((Channel) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val commentCountFormat = stringResource(R.string.home_comment_count)
    val episodeFormat = stringResource(R.string.home_episode_number)

    val target = remember(
        commentCountFormat,
        episodeFormat,
        watchHistory,
        recentRecordings,
        lastWatchedChannels,
        hotChannels,
        groupedChannels,
        timeFormat,
        isLoading,
        isWatchHistoryReady,
        continueWatchEntries,
    ) {
        val allChannels = groupedChannels.values.flatten()
        val firstEntry = continueWatchEntries.firstOrNull()
        val firstHistory = when (firstEntry) {
            is ContinueWatchingEntry.History -> firstEntry.item
            is ContinueWatchingEntry.Jellyfin -> null
            null -> com.beeregg2001.komorebi.data.watchnext.WatchProgressPolicy
                .filterInProgressHistory(watchHistory, recentRecordings)
                .firstOrNull()
        }
        val firstLastWatched = lastWatchedChannels.firstOrNull()
        val firstHot = hotChannels.firstOrNull()
        when {
            firstEntry is ContinueWatchingEntry.Jellyfin -> {
                val item = firstEntry.item
                val totalSec = (item.runTimeTicks ?: 0L) / 10_000_000.0
                val posSec = item.playbackPositionTicks / 10_000_000.0
                val progress = if (totalSec > 0.0) (posSec / totalSec).toFloat().coerceIn(0f, 1f) else 0f
                val remainingMin = if (totalSec > 0.0) {
                    ((totalSec - posSec).coerceAtLeast(0.0) / 60.0).toInt().takeIf { it >= 1 }
                } else null
                val title = item.seriesName?.takeIf { it.isNotBlank() } ?: item.name
                val episodeLabel = if (!item.seriesName.isNullOrBlank()) {
                    listOfNotNull(
                        item.indexNumber?.let { episodeFormat.format(it) },
                        item.name.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                } else {
                    ""
                }
                val resumeLabel = formatResumePosition(posSec)
                val subtitle = listOfNotNull(
                    episodeLabel.takeIf { it.isNotBlank() },
                    resumeLabel.takeIf { posSec > 0.0 },
                ).joinToString(" · ")
                QuickResumeTarget.Jellyfin(
                    item = item,
                    title = title,
                    subtitle = subtitle,
                    remainingMinutes = remainingMin,
                    resumePositionLabel = resumeLabel,
                    progress = progress,
                )
            }

            firstHistory != null -> {
                val program = firstHistory.program
                val matched = recentRecordings.find { it.id.toString() == program.id }
                val channelName = matched?.channel?.name
                    ?: allChannels.find { it.id == program.channel_id }?.name
                val totalSeconds = matched?.duration?.takeIf { it > 0.0 }
                    ?: matched?.recordedVideo?.duration?.takeIf { it > 0.0 }
                    ?: runCatching {
                        val start = OffsetDateTime.parse(program.start_time).toEpochSecond()
                        val end = OffsetDateTime.parse(program.end_time).toEpochSecond()
                        (end - start).toDouble()
                    }.getOrDefault(0.0)
                val progress = if (totalSeconds > 0.0) {
                    (firstHistory.playback_position / totalSeconds).toFloat().coerceIn(0f, 1f)
                } else 0f
                val remainingMin = if (totalSeconds > 0.0) {
                    ((totalSeconds - firstHistory.playback_position).coerceAtLeast(0.0) / 60.0)
                        .toInt()
                        .takeIf { it >= 1 }
                } else null
                val dateLabel = runCatching {
                    val start = OffsetDateTime.parse(program.start_time).toDeviceTime()
                    ProgramTimeFormatter.formatDateTime(start, timeFormat, "MM/dd")
                }.getOrDefault("")
                QuickResumeTarget.Recorded(
                    history = firstHistory,
                    channelName = channelName,
                    dateLabel = dateLabel,
                    remainingMinutes = remainingMin,
                    resumePositionLabel = formatResumePosition(firstHistory.playback_position),
                    progress = progress,
                )
            }

            !isWatchHistoryReady -> QuickResumeTarget.Empty

            firstLastWatched != null -> {
                val liveChannel = allChannels.find { it.id == firstLastWatched.id }
                val programTitle = liveChannel?.programPresent?.title?.takeIf { it.isNotBlank() }
                    ?: firstLastWatched.name
                val timeRange = liveChannel?.programPresent?.let { prog ->
                    runCatching {
                        val s = OffsetDateTime.parse(prog.startTime).toDeviceTime()
                        val e = OffsetDateTime.parse(prog.endTime).toDeviceTime()
                        "${ProgramTimeFormatter.formatTime(s.toLocalTime(), timeFormat)}〜${ProgramTimeFormatter.formatTime(e.toLocalTime(), timeFormat)}"
                    }.getOrNull()
                }
                val subtitle = listOfNotNull(firstLastWatched.name, timeRange).joinToString(" · ")
                QuickResumeTarget.Live(
                    channel = firstLastWatched,
                    programTitle = programTitle,
                    subtitle = subtitle,
                )
            }

            !isLoading && firstHot != null -> {
                QuickResumeTarget.Live(
                    channel = firstHot.channel,
                    programTitle = firstHot.programTitle.ifBlank { firstHot.name },
                    subtitle = firstHot.name,
                    forceLabel = commentCountFormat.format(firstHot.jikkyoForce ?: 0),
                )
            }

            else -> QuickResumeTarget.Empty
        }
    }

    val shape = RoundedCornerShape(14.dp)

    val heroClick: () -> Unit = {
        when (target) {
            is QuickResumeTarget.Recorded -> onHistoryClick(target.history)
            is QuickResumeTarget.Jellyfin -> onJellyfinClick(target.item)
            is QuickResumeTarget.Live -> onChannelClick(target.channel)
            QuickResumeTarget.Empty -> onNavigateToTab("ライブ")
        }
    }
    val heroLongClick: (() -> Unit)? = when (target) {
        is QuickResumeTarget.Recorded -> onHistoryLongClick?.let { cb -> { cb(target.history) } }
        is QuickResumeTarget.Jellyfin -> onJellyfinLongClick?.let { cb -> { cb(target.item) } }
        is QuickResumeTarget.Live -> onChannelLongClick?.let { cb -> { cb(target.channel) } }
        QuickResumeTarget.Empty -> null
    }

    Surface(
        onClick = heroClick,
        modifier = modifier
            .fillMaxHeight()
            .tvConfirmOrMenuAction(onClick = heroClick, onMenuAction = heroLongClick),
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
            // Top row: accent pill + right status/meta
            if (target !is QuickResumeTarget.Empty) {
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
                            text = stringResource(R.string.home_ui_21),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.accent,
                            maxLines = 1,
                        )
                    }

                    when (target) {
                        is QuickResumeTarget.Recorded -> {
                            val rightMeta = listOfNotNull(
                                target.channelName?.takeIf { it.isNotBlank() },
                                target.remainingMinutes?.let { stringResource(R.string.home_remaining_minutes, it) },
                            ).joinToString(" · ")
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

                        is QuickResumeTarget.Jellyfin -> {
                            val rightMeta = listOfNotNull(
                                "Jellyfin",
                                target.remainingMinutes?.let { stringResource(R.string.home_remaining_minutes, it) },
                            ).joinToString(" · ")
                            Text(
                                text = rightMeta,
                                style = MaterialTheme.typography.labelMedium.tnum,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        is QuickResumeTarget.Live -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (target.forceLabel != null) {
                                    Text(
                                        text = target.forceLabel,
                                        style = MaterialTheme.typography.labelMedium.tnum,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(StatusRecordingColor.copy(alpha = 0.18f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(StatusRecordingColor, CircleShape)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "LIVE",
                                        style = MaterialTheme.typography.labelSmall.tnum,
                                        color = StatusRecordingColor,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        QuickResumeTarget.Empty -> Unit
                    }
                }
            }

            // Middle: 2-line titleLarge + 1-line bodyMedium
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val spoilerBlurEnabled = LocalSpoilerBlurEnabled.current
                val mainTitle = when (target) {
                    is QuickResumeTarget.Recorded -> maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, 
                        target.history.program.title,
                        enabled = spoilerBlurEnabled,
                        isWatched = target.history.playback_position > 5.0,
                    )
                    is QuickResumeTarget.Jellyfin -> maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, 
                        target.title,
                        enabled = spoilerBlurEnabled,
                        isWatched = target.progress > 0f,
                    )
                    is QuickResumeTarget.Live -> target.programTitle
                    QuickResumeTarget.Empty -> stringResource(R.string.home_no_watch_history)
                }
                val subLine = when (target) {
                    is QuickResumeTarget.Recorded -> listOfNotNull(
                        target.dateLabel.takeIf { it.isNotBlank() },
                        target.resumePositionLabel,
                    ).joinToString(" · ")
                    is QuickResumeTarget.Jellyfin -> target.subtitle
                    is QuickResumeTarget.Live -> target.subtitle
                    QuickResumeTarget.Empty -> ""
                }
                Text(
                    text = mainTitle,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subLine.isNotBlank()) {
                    Text(
                        text = subLine,
                        style = MaterialTheme.typography.bodyMedium.tnum,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Bottom: progress bar (if recorded or Jellyfin)
            val heroProgress = when (target) {
                is QuickResumeTarget.Recorded -> target.progress
                is QuickResumeTarget.Jellyfin -> target.progress
                else -> null
            }
            if (heroProgress != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.textPrimary.copy(alpha = 0.14f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(heroProgress)
                            .fillMaxHeight()
                            .background(colors.accent)
                    )
                }
            }
        }
    }
}

@Composable
internal fun homeShortcutIcon(shortcut: HomeQuickShortcut): ImageVector = when (shortcut) {
    HomeQuickShortcut.LIVE -> Icons.Default.LiveTv
    HomeQuickShortcut.CHANNEL -> Icons.Default.LiveTv
    HomeQuickShortcut.ON_AIR -> Icons.Default.Schedule
    HomeQuickShortcut.RECORDINGS -> Icons.Default.VideoLibrary
    HomeQuickShortcut.EPG -> Icons.Default.DateRange
    HomeQuickShortcut.RESERVE -> Icons.Default.FiberSmartRecord
    HomeQuickShortcut.SERIES -> Icons.Default.List
    HomeQuickShortcut.VIDEO -> Icons.Default.PlayCircle
    HomeQuickShortcut.SMB_LIBRARY -> Icons.Default.FolderShared
    HomeQuickShortcut.JELLYFIN_LIBRARY -> ImageVector.vectorResource(R.drawable.ic_jellyfin_logo)
    HomeQuickShortcut.APPS -> Icons.Default.Apps
    HomeQuickShortcut.TV_INPUTS -> Icons.Default.SettingsInputHdmi
    HomeQuickShortcut.NOTIFICATIONS -> Icons.Default.Notifications
    HomeQuickShortcut.SCREENSAVER -> Icons.Default.Wallpaper
    HomeQuickShortcut.SETTINGS -> Icons.Default.Settings
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@RequiresApi(Build.VERSION_CODES.O)
@Composable
fun QuickShortcutsGrid(
    slots: List<HomeQuickShortcut?>,
    channelNames: List<String?> = emptyList(),
    lastWatchedChannelName: String?,
    recentRecordingsCount: Int,
    upcomingReserves: List<ReserveItem>,
    timeFormat: String,
    heroRequester: FocusRequester,
    topBarRequester: FocusRequester,
    tile0Requester: FocusRequester,
    tile1Requester: FocusRequester,
    tile2Requester: FocusRequester,
    tile3Requester: FocusRequester,
    onSlotClick: (Int, HomeQuickShortcut) -> Unit,
    onSlotEdit: (Int) -> Unit,
    modifier: Modifier = Modifier,
    isBottomRow: Boolean = false,
    onNextTab: (() -> Unit)? = null,
) {
    val nextReserveBadge = remember(upcomingReserves, timeFormat) {
        upcomingReserves.firstOrNull()?.let { reserve ->
            runCatching {
                val start = OffsetDateTime.parse(reserve.program.startTime).toDeviceTime()
                "${ProgramTimeFormatter.formatTime(start.toLocalTime(), timeFormat)}〜"
            }.getOrNull()
        }
    }

    @Composable
    fun renderSlot(slotIndex: Int, tileModifier: Modifier) {
        val shortcut = slots.getOrNull(slotIndex)
        val taggedModifier = tileModifier.testTag("home_shortcut_tile_$slotIndex")
        if (shortcut == null) {
            QuickAddShortcutTile(
                onClick = { onSlotEdit(slotIndex) },
                modifier = taggedModifier,
            )
        } else {
            val subtitle = when (shortcut) {
                HomeQuickShortcut.LIVE -> lastWatchedChannelName
                HomeQuickShortcut.RECORDINGS -> if (recentRecordingsCount > 0) stringResource(R.string.home_program_count, recentRecordingsCount) else null
                HomeQuickShortcut.RESERVE -> if (upcomingReserves.isNotEmpty()) stringResource(R.string.home_reserve_count, upcomingReserves.size) else null
                else -> null
            }
            val badgeText = when (shortcut) {
                HomeQuickShortcut.LIVE -> "LIVE"
                HomeQuickShortcut.RESERVE -> nextReserveBadge
                else -> null
            }
            QuickShortcutTile(
                title = if (shortcut == HomeQuickShortcut.CHANNEL) channelNames.getOrNull(slotIndex) ?: stringResource(shortcut.titleRes) else stringResource(shortcut.titleRes),
                subtitle = subtitle,
                icon = homeShortcutIcon(shortcut),
                badgeText = badgeText,
                badgeIsRecording = shortcut == HomeQuickShortcut.LIVE,
                onClick = { onSlotClick(slotIndex, shortcut) },
                onLongClick = { onSlotEdit(slotIndex) },
                modifier = taggedModifier,
            )
        }
    }

    Column(
        modifier = modifier.fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            renderSlot(
                slotIndex = 0,
                tileModifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(tile0Requester)
                    .focusProperties {
                        up = topBarRequester
                        left = heroRequester
                        right = tile1Requester
                        down = tile2Requester
                    },
            )
            renderSlot(
                slotIndex = 1,
                tileModifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(tile1Requester)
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
            renderSlot(
                slotIndex = 2,
                tileModifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(tile2Requester)
                    .focusProperties {
                        up = tile0Requester
                        left = heroRequester
                        right = tile3Requester
                    }
                    .bottomBoundaryDown(isBottomRow, onNextTab),
            )
            renderSlot(
                slotIndex = 3,
                tileModifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(tile3Requester)
                    .focusProperties {
                        up = tile1Requester
                        left = tile2Requester
                        right = FocusRequester.Cancel
                    }
                    .bottomBoundaryDown(isBottomRow, onNextTab),
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QuickAddShortcutTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvCardRadiusGrid)

    Surface(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .tvConfirmOrMenuAction(onClick = onClick, onMenuAction = onClick),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = TvCardFocusScaleListRow),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = colors.surface2,
            contentColor = colors.textSecondary,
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(R.string.home_detail_3),
                tint = if (isFocused) colors.accent else colors.textSecondary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.home_ui_22),
                style = MaterialTheme.typography.titleSmall,
                color = if (isFocused) colors.textPrimary else colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun QuickShortcutTile(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeIsRecording: Boolean = false,
) {
    val colors = KomorebiTheme.colors
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(TvCardRadiusGrid)
    val hasSubtitle = !subtitle.isNullOrBlank()

    Surface(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .tvConfirmOrMenuAction(onClick = onClick, onMenuAction = onLongClick),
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
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false),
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!badgeText.isNullOrBlank()) {
                    Spacer(Modifier.width(6.dp))
                    val badgeBg = if (badgeIsRecording) {
                        StatusRecordingColor.copy(alpha = 0.18f)
                    } else {
                        colors.accentSoft
                    }
                    val badgeFg = if (badgeIsRecording) StatusRecordingColor else colors.accent
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(badgeBg)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.tnum,
                            color = badgeFg,
                            maxLines = 1,
                        )
                    }
                }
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
