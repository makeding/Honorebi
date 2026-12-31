package moe.huggy.honorebi.ui.mobile

import android.content.pm.ActivityInfo
import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.beeregg2001.komorebi.MainActivity
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import com.beeregg2001.komorebi.ui.live.LiveProgramTimeline
import com.beeregg2001.komorebi.ui.components.isPlayableForBrowse
import com.beeregg2001.komorebi.ui.live.logoUrlFor
import com.beeregg2001.komorebi.ui.video.player.formatBroadcastTime
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.huggy.honorebi.ui.player.PlayerPresentationState
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MobilePlaybackLayout(
    playback: PlayerPresentationState,
    channels: ChannelViewModel,
    grouped: Map<String, List<Channel>>,
    timeFormat: String,
    canReserve: Boolean,
    osPip: Boolean,
    onRecording: (RecordedProgram) -> Unit,
    cast: ((Long) -> Unit)?,
    onRevealCatalogue: (Boolean) -> Unit = {},
    onFullScreenChanged: (Boolean) -> Unit = {},
    player: @Composable () -> Unit,
) {
    val stations = remember(grouped) { grouped.values.flatten().distinctBy { it.id } }
    val target = playback.session.renderPlaybackTarget
    val live = (target as? PlaybackTarget.Live)?.channel
    val channel = stations.firstOrNull { it.id == live?.id } ?: live
    val program = (target as? PlaybackTarget.Recorded)?.program
    val view = LocalView.current
    val activity = LocalActivity.current
    val window = activity?.window
    val mainActivity = activity as? MainActivity
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val mini = playback.isMiniPlayerMode && !osPip
    val logos by channels.channelLogoUrls.collectAsStateWithLifecycle()
    val pinnedIds by channels.pinnedChannelIds.collectAsStateWithLifecycle()
    val channelIdForLogo = channel?.id ?: program?.channel?.id
    val channelIsIptv = (channel?.type ?: program?.channel?.type).equals("IPTV", ignoreCase = true)
    var resolvedLogoUrl by remember(channelIdForLogo) {
        mutableStateOf(channelIdForLogo?.let { logos[it] }.orEmpty())
    }
    LaunchedEffect(channelIdForLogo, logos) {
        val id = channelIdForLogo ?: return@LaunchedEffect
        val cached = logos[id]
        if (!cached.isNullOrBlank()) resolvedLogoUrl = cached
        else resolvedLogoUrl = runCatching { channels.getChannelLogoUrl(id) }.getOrDefault("")
    }
    val watch = remember(channel?.id, program?.id, playback.smbPlayback?.item?.path, playback.jellyfinPlayback?.item?.id,
        (target as? PlaybackTarget.LocalFile)?.recording) {
        MobileWatchState()
    }
    val panel = remember(target::class) { MobilePanelState() }
    val settingsHost = remember { MobileSettingsHostState() }
    val timeline = remember(channel?.programPresent) { LiveProgramTimeline.from(channel?.programPresent) }
    LaunchedEffect(
        channel?.id,
        program?.id,
        playback.smbPlayback?.item?.path,
        playback.jellyfinPlayback?.item?.id,
        (target as? PlaybackTarget.LocalFile)?.recording,
    ) {
        settingsHost.close()
    }
    // PiP also resizes the Activity. Keep explicit choices in the two app layouts independent.
    var wideExpanded by remember { mutableStateOf(true) }
    var tallExpanded by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val miniProgress = remember { Animatable(if (mini) 1f else 0f) }
    var dragging by remember { mutableStateOf(false) }
    var miniDragging by remember { mutableStateOf(false) }
    var miniStashedSide by remember { mutableIntStateOf(0) }
    var pullDragX by remember { mutableFloatStateOf(0f) }
    var pullDragY by remember { mutableFloatStateOf(0f) }
    // Free-floating PiP-like position for the in-app miniplayer (snaps to left/right edges).
    val miniPosX = remember { Animatable(0f) }
    val miniPosY = remember { Animatable(0f) }
    var miniPositioned by remember { mutableStateOf(false) }
    LaunchedEffect(mini, osPip, dragging) {
        if (osPip) {
            dragging = false
            miniProgress.snapTo(0f)
        } else if (!dragging) {
            miniProgress.animateTo(
                targetValue = if (mini) 1f else 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }
    val progress = if (osPip) 0f else miniProgress.value.coerceIn(0f, 1f)
    val shouldRevealCatalogue = !osPip && (mini || progress > 0.001f)
    LaunchedEffect(shouldRevealCatalogue) {
        onRevealCatalogue(shouldRevealCatalogue)
    }
    var pendingPortraitRelease by remember { mutableIntStateOf(0) }
    LaunchedEffect(pendingPortraitRelease) {
        if (pendingPortraitRelease > 0) {
            delay(1200L)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    LaunchedEffect(mini, osPip) {
        if (osPip && playback.isMiniPlayerMode) {
            playback.exitMiniPlayer()
        }
        if (!mini || osPip) {
            miniDragging = false
            miniStashedSide = 0
        }
        if (mini || osPip) {
            settingsHost.close()
            if (osPip) {
                // Returning from OS PiP in portrait should restore normal portrait layout instead of portrait fullscreen.
                tallExpanded = false
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    DisposableEffect(mainActivity, activity) {
        onDispose {
            mainActivity?.updatePipSourceRectHint(null)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isPhone = minOf(maxWidth, maxHeight) < 600.dp
        val landscapePhone = isPhone && maxWidth > maxHeight
        // On a phone, landscape orientation is always fullscreen (portrait split cannot fit vertically).
        val expanded = if (landscapePhone) true else tallExpanded
        fun setExpanded(value: Boolean) {
            if (isPhone && !osPip) {
                if (value) {
                    tallExpanded = true
                    wideExpanded = true
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    tallExpanded = false
                    wideExpanded = true
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                    pendingPortraitRelease++
                }
            } else {
                if (landscapePhone) wideExpanded = value else tallExpanded = value
            }
        }
        val full = !mini && (expanded || osPip) && progress < 0.01f
        LaunchedEffect(full) { onFullScreenChanged(full) }
        val split = !full && !mini && maxWidth >= 840.dp
        val systemInset = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
        val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        val leftInset = systemInset.calculateLeftPadding(layoutDirection)
        val rightInset = systemInset.calculateRightPadding(layoutDirection)
        val topInset = systemInset.calculateTopPadding()
        val bottomInset = systemInset.calculateBottomPadding()
        val imeVisible = imeBottom > 0.dp
        val panelBottomInset = if (imeVisible) maxOf(bottomInset, imeBottom) else 0.dp
        val panelInnerBottomInset = if (imeVisible) 0.dp else bottomInset
        val bodyWidth = (maxWidth - leftInset - rightInset).coerceAtLeast(0.dp)
        val bodyHeight = (maxHeight - topInset - bottomInset).coerceAtLeast(0.dp)

        // Expanded / normal geometry
        val normalWidth = when {
            osPip || expanded -> maxWidth
            split -> bodyWidth * .60f
            else -> bodyWidth
        }
        val normalHeight = when {
            osPip || expanded -> maxHeight
            else -> minOf(normalWidth * 9 / 16, bodyHeight * if (split) .85f else .56f)
        }
        val normalX = when {
            osPip || expanded -> 0.dp
            else -> leftInset
        }
        val normalY = when {
            osPip || expanded -> 0.dp
            split -> topInset + ((bodyHeight - normalHeight) / 2f).coerceAtLeast(0.dp)
            else -> topInset
        }

        // Miniplayer geometry (supports free dragging anywhere inside safe bounds like an in-app PiP window)
        val miniWidth = minOf((bodyWidth - 24.dp).coerceAtLeast(0.dp), (bodyWidth * .55f).coerceIn(192.dp, 244.dp))
        val miniHeight = miniWidth * 9 / 16
        val miniBottomMargin = if (maxWidth < 600.dp) 92.dp else 12.dp
        val screenWidthPx = with(density) { maxWidth.toPx() }
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val miniWidthPx = with(density) { miniWidth.toPx() }
        val miniHeightPx = with(density) { miniHeight.toPx() }
        val stashPeekPx = with(density) { 28.dp.toPx() }
        val stashTriggerPx = with(density) { 52.dp.toPx() }
        val minMiniX = with(density) { (leftInset + 12.dp).toPx() }
        val maxMiniX = with(density) { (maxWidth - rightInset - miniWidth - 12.dp).coerceAtLeast(leftInset + 12.dp).toPx() }
        val minMiniY = with(density) { (topInset + 12.dp).toPx() }
        val maxMiniY = with(density) { (maxHeight - bottomInset - miniHeight - miniBottomMargin).coerceAtLeast(topInset + 12.dp).toPx() }
        val dismissCenterX = screenWidthPx / 2f
        val dismissCenterY = screenHeightPx - with(density) { (bottomInset + 56.dp).toPx() }
        val dismissRadiusPx = with(density) { 74.dp.toPx() }
        val inDismissZone = miniDragging && kotlin.math.hypot(
            (miniPosX.value + miniWidthPx / 2f - dismissCenterX).toDouble(),
            (miniPosY.value + miniHeightPx / 2f - dismissCenterY).toDouble(),
        ) < dismissRadiusPx
        LaunchedEffect(inDismissZone) {
            if (inDismissZone) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        val defaultMiniX = maxMiniX
        val defaultMiniY = maxMiniY
        LaunchedEffect(defaultMiniX, defaultMiniY, minMiniX, maxMiniX, minMiniY, maxMiniY) {
            if (!miniPositioned) {
                miniPosX.snapTo(defaultMiniX)
                miniPosY.snapTo(defaultMiniY)
                miniPositioned = true
            } else if (miniStashedSide == 0) {
                miniPosX.snapTo(miniPosX.value.coerceIn(minMiniX, maxMiniX))
                miniPosY.snapTo(miniPosY.value.coerceIn(minMiniY, maxMiniY))
            }
        }
        val miniX = with(density) { miniPosX.value.toDp() }
        val miniY = with(density) { miniPosY.value.toDp() }

        // Interpolated geometry between normal and miniplayer
        val drawerOpen = full && !mini && !osPip && settingsHost.isOpen && settingsHost.config != null
        // データ放送のリモコンは 16:9 の映像の余白に収める。狭い画面ではキーの操作幅を確保する。
        val remoteOpen = drawerOpen && settingsHost.subPage == MobileSettingsSubPage.DATA_BROADCASTING
        val drawerWidth = if (remoteOpen) {
            val endInset = WindowInsets.displayCutout.union(WindowInsets.navigationBarsIgnoringVisibility)
                .asPaddingValues().calculateEndPadding(layoutDirection)
            (maxWidth - maxHeight * 16 / 9).coerceIn(156.dp + endInset, 192.dp + endInset)
        } else {
            minOf(maxWidth * 0.40f, 320.dp).coerceAtLeast(268.dp)
        }
        val drawerProgress by animateFloatAsState(
            targetValue = if (drawerOpen) 1f else 0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "landscapeSettingsDrawer",
        )
        // Only data broadcasting remote runs side-by-side so BML screens stay unobscured;
        // all settings & L-crop drawers overlay the right edge consistently without jumping video size.
        val videoAvoidProgress by animateFloatAsState(
            targetValue = if (remoteOpen) 1f else 0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "landscapeSettingsVideoAvoid",
        )
        val width = (lerp(normalWidth, miniWidth, progress) - drawerWidth * videoAvoidProgress).coerceAtLeast(0.dp)
        val height = lerp(normalHeight, miniHeight, progress)
        val gestureOffsetX = with(density) {
            (normalX.toPx() + (normalWidth.toPx() - width.toPx()) / 2f + pullDragX)
                .coerceIn(minMiniX - 36f, maxMiniX + 36f).toDp()
        }
        val gestureOffsetY = with(density) {
            (normalY.toPx() + pullDragY.coerceAtLeast(0f))
                .coerceIn(normalY.toPx(), maxMiniY + 36f).toDp()
        }
        val offsetX = if (dragging && !mini) gestureOffsetX else lerp(normalX, miniX, progress)
        val offsetY = if (dragging && !mini) gestureOffsetY else lerp(normalY, miniY, progress)
        val cornerRadius = lerp(0.dp, 12.dp, progress)
        val elevation = lerp(0.dp, 8.dp, progress)

        val videoHeight = minOf(height, width * 9 / 16)
        val fontSize = (videoHeight * .065f).coerceIn(7.dp, 26.dp)
        val fullscreenSeriesOptions = remember(
            target,
            watch.series,
            watch.jellyfinItem,
            watch.jellyfinEpisodes,
            watch.smbSections,
            playback.returnState.lastPlayedJellyfinItemId,
            timeFormat,
        ) {
            when (target) {
                is PlaybackTarget.Recorded -> {
                    val rec = target.program
                    val list = if (watch.series.any { it.id == rec.id }) watch.series else listOf(rec) + watch.series
                    if (list.size > 1) {
                        list.map { ep ->
                            MobileSettingsOption(
                                id = "rec_${ep.id}",
                                label = ep.title,
                                subtitle = listOfNotNull(
                                    ep.channel?.name?.takeIf { it.isNotBlank() },
                                    formatBroadcastTime(ep.startTime, ep.endTime, timeFormat),
                                ).joinToString(" · ").ifBlank { null },
                                selected = ep.id == rec.id,
                                onSelect = { if (ep.id != rec.id && ep.isPlayableForBrowse()) onRecording(ep) },
                            )
                        }
                    } else emptyList()
                }
                is PlaybackTarget.Jellyfin -> {
                    val episodes = watch.jellyfinEpisodes.ifEmpty { target.episodes }
                    val currentId = watch.jellyfinItem?.id ?: playback.returnState.lastPlayedJellyfinItemId ?: target.item.id
                    if (episodes.size > 1) {
                        episodes.map { ep ->
                            val epLabel = buildString {
                                if (ep.parentIndexNumber != null && episodes.mapNotNull { it.parentIndexNumber }.distinct().size > 1) {
                                    append("S").append(ep.parentIndexNumber).append(" ")
                                }
                                ep.indexNumber?.let { append("#$it ") }
                                append(ep.name)
                            }
                            MobileSettingsOption(
                                id = "jf_${ep.id}",
                                label = epLabel,
                                subtitle = (ep.durationMs / 60_000L).takeIf { it > 0 }?.let { "${it}分" },
                                selected = ep.id == currentId,
                                onSelect = {
                                    if (ep.id != currentId) {
                                        watch.onSelectJellyfinEpisode?.invoke(ep)
                                            ?: playback.enterJellyfin(ep, episodes)
                                    }
                                },
                            )
                        }
                    } else emptyList()
                }
                is PlaybackTarget.Smb -> {
                    val multiSeason = watch.smbSections.size > 1
                    val allItems = watch.smbSections.flatMap { section ->
                        section.items.map { ep ->
                            MobileSettingsOption(
                                id = "smb_${ep.id}",
                                label = ep.title,
                                subtitle = if (multiSeason) section.title else ep.subtitle.takeIf { it.isNotBlank() },
                                selected = ep.isCurrent,
                                onSelect = ep.onSelect,
                            )
                        }
                    }
                    if (allItems.size > 1) allItems else emptyList()
                }
                else -> emptyList()
            }
        }
        SideEffect {
            val existing = settingsHost.config
            if (existing != null && existing.seriesOptions != fullscreenSeriesOptions) {
                settingsHost.config = existing.copy(seriesOptions = fullscreenSeriesOptions)
            }
        }
        val quickChannelGroups = remember(
            target,
            channel?.id,
            grouped,
            logos,
            pinnedIds,
            watch.series,
            watch.jellyfinItem,
            watch.jellyfinEpisodes,
            watch.smbSections,
            playback.returnState.lastPlayedJellyfinItemId,
            timeFormat,
        ) {
            val active = channel
            if (active != null) {
                val nowMs = Instant.now().toEpochMilli()
                fun toQuickChannel(station: Channel): MobileQuickChannel {
                    val present = station.programPresent
                    val progress = present?.let { p ->
                        runCatching {
                            val start = OffsetDateTime.parse(p.startTime).toInstant().toEpochMilli()
                            val end = OffsetDateTime.parse(p.endTime).toInstant().toEpochMilli()
                            val span = (end - start).coerceAtLeast(1L)
                            ((nowMs - start).toFloat() / span.toFloat()).coerceIn(0f, 1f)
                        }.getOrNull()
                    }
                    return MobileQuickChannel(
                        id = station.id,
                        name = station.name,
                        channelNumber = station.channelNumber,
                        logoUrl = logos.logoUrlFor(station),
                        isIptv = station.type.equals("IPTV", ignoreCase = true),
                        isCurrent = station.id == active.id,
                        programTitle = present?.title.orEmpty(),
                        timeRange = present?.let { mobileProgramTimeRange(it.startTime, it.endTime) }.orEmpty(),
                        progress = progress,
                        nextProgramTitle = station.programFollowing?.title.orEmpty(),
                        onSelect = { if (station.id != active.id) playback.enterLive(station) },
                    )
                }
                return@remember buildList {
                    if (pinnedIds.isNotEmpty()) {
                        val byId = stations.associateBy { it.id }
                        val pinnedStations = pinnedIds.mapNotNull { byId[it] }
                        if (pinnedStations.isNotEmpty()) {
                            add(MobileQuickChannelGroup(name = "ピン留め", channels = pinnedStations.map(::toQuickChannel)))
                        }
                    }
                    grouped.entries.forEach { (groupName, list) ->
                        if (list.isNotEmpty()) {
                            add(MobileQuickChannelGroup(name = groupName, channels = list.map(::toQuickChannel)))
                        }
                    }
                }
            }
            when (target) {
                is PlaybackTarget.Recorded -> {
                    val rec = target.program
                    val all = watch.series.filter { it.isPlayableForBrowse() || it.id == rec.id }.take(14)
                    if (all.size <= 1) emptyList()
                    else listOf(
                        MobileQuickChannelGroup(
                            name = "",
                            isEpisodeGroup = true,
                            channels = all.mapIndexed { idx, ep ->
                                val durMin = (ep.recordedVideo.duration / 60.0).toInt()
                                val meta = listOfNotNull(
                                    ep.channel?.name?.takeIf { it.isNotBlank() },
                                    formatBroadcastTime(ep.startTime, ep.endTime, timeFormat),
                                ).joinToString(" · ")
                                MobileQuickChannel(
                                    id = "rec_${ep.id}",
                                    name = meta.ifBlank { "#${idx + 1}" },
                                    channelNumber = ep.episodeNumber?.takeIf { it.isNotBlank() } ?: "#${idx + 1}",
                                    logoUrl = (ep.directThumbnailUrl ?: ep.apiThumbnailUrl).orEmpty(),
                                    isIptv = false,
                                    isEpisode = true,
                                    isCurrent = ep.id == rec.id,
                                    programTitle = ep.title,
                                    timeRange = if (durMin > 0) "${durMin}分" else "",
                                    onSelect = { if (ep.id != rec.id) onRecording(ep) },
                                )
                            },
                        ),
                    )
                }
                is PlaybackTarget.Jellyfin -> {
                    val all = watch.jellyfinEpisodes.ifEmpty { target.episodes }
                    val currentId = watch.jellyfinItem?.id ?: playback.returnState.lastPlayedJellyfinItemId ?: target.item.id
                    val curIdx = all.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
                    val window = if (all.size <= 14) {
                        all
                    } else {
                        val start = (curIdx - 7).coerceIn(0, (all.size - 14).coerceAtLeast(0))
                        all.subList(start, (start + 14).coerceAtMost(all.size))
                    }
                    if (window.size <= 1) emptyList()
                    else listOf(
                        MobileQuickChannelGroup(
                            name = "",
                            isEpisodeGroup = true,
                            channels = window.mapIndexed { idx, ep ->
                                val durMin = (ep.durationMs / 60_000L).toInt()
                                val label = ep.indexNumber?.let { "#$it" } ?: "#${idx + 1}"
                                MobileQuickChannel(
                                    id = "jf_${ep.id}",
                                    name = label,
                                    channelNumber = label,
                                    logoUrl = "",
                                    isIptv = false,
                                    isEpisode = true,
                                    isCurrent = ep.id == currentId,
                                    programTitle = ep.name,
                                    timeRange = if (durMin > 0) "${durMin}分" else "",
                                    progress = ep.progressFraction?.takeIf { it > 0f },
                                    onSelect = {
                                        if (ep.id != currentId) {
                                            watch.onSelectJellyfinEpisode?.invoke(ep)
                                                ?: playback.enterJellyfin(ep, all)
                                        }
                                    },
                                )
                            },
                        ),
                    )
                }
                is PlaybackTarget.Smb -> {
                    val all = watch.smbSections.flatMap { it.items }
                    val curIdx = all.indexOfFirst { it.isCurrent }.coerceAtLeast(0)
                    val window = if (all.size <= 14) {
                        all
                    } else {
                        val start = (curIdx - 7).coerceIn(0, (all.size - 14).coerceAtLeast(0))
                        all.subList(start, (start + 14).coerceAtMost(all.size))
                    }
                    if (window.size <= 1) emptyList()
                    else listOf(
                        MobileQuickChannelGroup(
                            name = "",
                            isEpisodeGroup = true,
                            channels = window.mapIndexed { idx, ep ->
                                val label = "#${idx + 1}"
                                MobileQuickChannel(
                                    id = "smb_${ep.id}",
                                    name = label,
                                    channelNumber = label,
                                    logoUrl = "",
                                    isIptv = false,
                                    isEpisode = true,
                                    isCurrent = ep.isCurrent,
                                    programTitle = ep.title,
                                    onSelect = ep.onSelect,
                                )
                            },
                        ),
                    )
                }
                else -> emptyList()
            }
        }
        val activeQuickChannelGroup = remember(channel?.id, channel?.type, grouped, pinnedIds) {
            val active = channel ?: return@remember ""
            if (active.id in pinnedIds) return@remember "ピン留め"
            grouped.entries.firstOrNull { (_, list) -> list.any { it.id == active.id } }?.key
                ?: grouped.keys.firstOrNull { it.equals(active.type, ignoreCase = true) }
                ?: grouped.keys.firstOrNull().orEmpty()
        }
        val mode = MobilePlayerMode(
            commentBasePx = with(density) { fontSize.toPx() },
            cast = cast, watch = watch, timeline = timeline,
            settingsHost = settingsHost,
            quickChannelGroups = quickChannelGroups,
            activeQuickChannelGroup = activeQuickChannelGroup,
            fullScreen = full, mini = mini, osPip = osPip,
            channelLogoUrl = resolvedLogoUrl,
            channelIsIptv = channelIsIptv,
            toggleFullScreen = { setExpanded(!expanded) },
            minimize = { playback.enterMiniPlayer() },
            expand = playback::exitMiniPlayer,
            close = { playback.leavePlayback() },
            onDragProgress = { fraction, dx, dy ->
                if (fraction == null) {
                    dragging = false
                    pullDragX = 0f
                    pullDragY = 0f
                } else {
                    dragging = true
                    pullDragX = dx
                    pullDragY = dy
                    scope.launch { miniProgress.snapTo(fraction.coerceIn(0f, 1f)) }
                }
            },
            onPullDownMinimize = { vx, vy ->
                val releaseX = with(density) { gestureOffsetX.toPx() }
                val releaseY = with(density) { gestureOffsetY.toPx() }
                val decay = exponentialDecay<Float>(frictionMultiplier = 2.2f)
                val projectedX = decay.calculateTargetValue(releaseX, vx)
                val projectedY = decay.calculateTargetValue(releaseY, vy)
                val midX = (minMiniX + maxMiniX) / 2f
                val targetX = if (projectedX < midX) minMiniX else maxMiniX
                val targetY = projectedY.coerceIn(minMiniY, maxMiniY)
                val pipSpring = spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
                miniPositioned = true
                scope.launch {
                    miniPosX.snapTo(releaseX)
                    miniPosX.animateTo(targetX, animationSpec = pipSpring, initialVelocity = vx)
                }
                scope.launch {
                    miniPosY.snapTo(releaseY)
                    miniPosY.animateTo(targetY, animationSpec = pipSpring, initialVelocity = vy)
                }
            },
            onMiniDrag = { dx, dy ->
                miniDragging = true
                scope.launch {
                    miniPosX.snapTo((miniPosX.value + dx).coerceIn(-miniWidthPx * 0.7f, screenWidthPx - miniWidthPx * 0.3f))
                    miniPosY.snapTo((miniPosY.value + dy).coerceIn(minMiniY - 36f, screenHeightPx - miniHeightPx * 0.35f))
                }
            },
            onMiniDragEnd = { vx, vy ->
                val shouldDismiss = inDismissZone
                miniDragging = false
                if (shouldDismiss) {
                    playback.leavePlayback()
                } else {
                    val decay = exponentialDecay<Float>(frictionMultiplier = 2.2f)
                    val projectedX = decay.calculateTargetValue(miniPosX.value, vx)
                    val projectedY = decay.calculateTargetValue(miniPosY.value, vy)
                    val midX = (minMiniX + maxMiniX) / 2f
                    val stashLeft = miniPosX.value < minMiniX - stashTriggerPx ||
                        (miniPosX.value < minMiniX + stashPeekPx && vx < -1500f)
                    val stashRight = miniPosX.value > maxMiniX + stashTriggerPx ||
                        (miniPosX.value > maxMiniX - stashPeekPx && vx > 1500f)
                    val targetX = when {
                        stashLeft -> {
                            miniStashedSide = -1
                            -miniWidthPx + stashPeekPx
                        }
                        stashRight -> {
                            miniStashedSide = 1
                            screenWidthPx - stashPeekPx
                        }
                        else -> {
                            miniStashedSide = 0
                            if (projectedX < midX) minMiniX else maxMiniX
                        }
                    }
                    val targetY = projectedY.coerceIn(minMiniY, maxMiniY)
                    val pipSpring = spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
                    scope.launch {
                        miniPosX.animateTo(targetX, animationSpec = pipSpring, initialVelocity = vx)
                    }
                    scope.launch {
                        miniPosY.animateTo(targetY, animationSpec = pipSpring, initialVelocity = vy)
                    }
                }
            },
        )
        BackHandler(!osPip) {
            when {
                full -> setExpanded(false)
                else -> mode.close()
            }
        }
        val isDarkTheme = com.beeregg2001.komorebi.ui.theme.KomorebiTheme.colors.isDark
        val videoAtTop = !mini && !osPip && !split
        DisposableEffect(view, window, full, osPip, videoAtTop, isDarkTheme) {
            val bars = window?.let { WindowCompat.getInsetsController(it, view) }
            val previous = bars?.systemBarsBehavior
            if (videoAtTop || (full && !osPip)) {
                bars?.isAppearanceLightStatusBars = false
            }
            if (full && !osPip) {
                bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars?.hide(WindowInsetsCompat.Type.systemBars())
            }
            onDispose {
                bars?.isAppearanceLightStatusBars = !isDarkTheme
                if (full && !osPip) {
                    bars?.show(WindowInsetsCompat.Type.systemBars())
                    if (previous != null) bars.systemBarsBehavior = previous
                }
            }
        }
        val backdropAlpha = (1f - progress * 1.25f).coerceIn(0f, 1f)
        if (backdropAlpha > 0.001f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = backdropAlpha }
                    .background(if (full) Color.Black else MaterialTheme.colorScheme.background)
            )
            if (videoAtTop && !full && topInset > 0.dp) {
                // Seamless pure-black status bar / punch-hole strip above portrait video like YouTube/Bilibili.
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(topInset)
                        .graphicsLayer { alpha = backdropAlpha }
                        .background(Color.Black)
                )
            }
        }
        val panelAlpha = (1f - progress * 1.6f).coerceIn(0f, 1f)
        if (!full && !osPip && panelAlpha > 0.001f) {
            val panelModifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = panelAlpha
                    translationY = with(density) { (48.dp * progress).toPx() }
                }
                .padding(
                    start = leftInset + if (split) normalWidth else 0.dp,
                    end = rightInset,
                    top = topInset + if (split) 0.dp else normalHeight,
                    bottom = panelBottomInset,
                )
            Box(panelModifier) {
                MobileWatchPanel(
                    Modifier.fillMaxSize(), panel, watch, target, channel, grouped, logos, channels, timeFormat,
                    canReserve, playback, onRecording,
                    bottomInset = panelInnerBottomInset,
                    imeVisible = imeVisible,
                )
                AnimatedVisibility(
                    visible = settingsHost.isOpen && settingsHost.config != null,
                    enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { it / 8 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 8 },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    settingsHost.config?.let { cfg ->
                        MobilePlayerSettingsPanel(
                            config = cfg,
                            isOverlayDark = false,
                            onClose = { settingsHost.close() },
                            modifier = Modifier.fillMaxSize(),
                            bottomInset = panelInnerBottomInset,
                            subPage = settingsHost.subPage,
                            openedDirectly = settingsHost.openedDirectly,
                            onSubPageChange = {
                                if (it == MobileSettingsSubPage.MAIN) settingsHost.openedDirectly = false
                                settingsHost.subPage = it
                            },
                        )
                    }
                }
            }
        }
        // Always one composition site for the media host, even during rotation and PiP.
        val shape = RoundedCornerShape(cornerRadius)
        Box(
            Modifier
                .offset {
                    IntOffset(
                        with(density) { offsetX.toPx() }.roundToInt(),
                        with(density) { offsetY.toPx() }.roundToInt(),
                    )
                }
                .size(width, height)
                .shadow(elevation, shape, clip = false)
                .clip(shape)
                .background(Color.Black)
                .onGloballyPositioned { coords ->
                    if (!osPip) {
                        val b = coords.boundsInWindow()
                        mainActivity?.updatePipSourceRectHint(
                            Rect(b.left.roundToInt(), b.top.roundToInt(), b.right.roundToInt(), b.bottom.roundToInt())
                        )
                    }
                }
                .then(if (full) Modifier else Modifier.consumeWindowInsets(systemInset))
        ) {
            CompositionLocalProvider(LocalMobilePlayer provides mode) { player() }
            if (mini && !osPip && miniStashedSide != 0) {
                val isLeft = miniStashedSide < 0
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(25f)
                        .pointerInput(miniStashedSide) {
                            detectTapGestures {
                                val targetX = if (isLeft) minMiniX else maxMiniX
                                miniStashedSide = 0
                                scope.launch {
                                    miniPosX.animateTo(
                                        targetX,
                                        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
                                    )
                                }
                            }
                        }
                        .pointerInput(miniStashedSide) {
                            val tracker = VelocityTracker()
                            var accX = 0f
                            var accY = 0f
                            detectDragGestures(
                                onDragStart = {
                                    tracker.resetTracking()
                                    accX = 0f
                                    accY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    accX += dragAmount.x
                                    accY += dragAmount.y
                                    tracker.addPosition(change.uptimeMillis, Offset(accX, accY))
                                    mode.onMiniDrag(dragAmount.x, dragAmount.y)
                                },
                                onDragCancel = { mode.onMiniDragEnd(0f, 0f) },
                                onDragEnd = {
                                    val v = tracker.calculateVelocity()
                                    mode.onMiniDragEnd(v.x, v.y)
                                },
                            )
                        },
                ) {
                    if (!miniDragging) {
                        Box(
                            modifier = Modifier
                                .align(if (isLeft) Alignment.CenterEnd else Alignment.CenterStart)
                                .width(28.dp)
                                .fillMaxHeight()
                                .background(Color.Black.copy(alpha = 0.65f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (isLeft) Icons.Default.ChevronRight else Icons.Default.ChevronLeft,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            if (drawerOpen && !remoteOpen) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .zIndex(20f)
                        .pointerInput(Unit) {
                            detectTapGestures { settingsHost.close() }
                        }
                )
            }
        }
        AnimatedVisibility(
            visible = miniDragging && mini && !osPip,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomInset + 28.dp)
                .zIndex(30f),
        ) {
            val dismissScale by animateFloatAsState(
                targetValue = if (inDismissZone) 1.18f else 1f,
                animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
                label = "pipDismissScale",
            )
            Surface(
                shape = CircleShape,
                color = if (inDismissZone) Color(0xFFD32F2F) else Color(0xCC1E1E24),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .size(56.dp)
                    .graphicsLayer { scaleX = dismissScale; scaleY = dismissScale },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
        if (full && !mini && !osPip && drawerProgress > 0.001f) {
            settingsHost.config?.let { cfg ->
                val allowDrawerSwipeClose = !remoteOpen &&
                    settingsHost.subPage != MobileSettingsSubPage.LCROP &&
                    !(settingsHost.subPage == MobileSettingsSubPage.MAIN && cfg.commentOpacity != null)
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .width(drawerWidth)
                        .fillMaxHeight()
                        .zIndex(21f)
                        .graphicsLayer {
                            translationX = with(density) { (drawerWidth * (1f - drawerProgress)).toPx() }
                        }
                        .pointerInput(allowDrawerSwipeClose) {
                            if (!allowDrawerSwipeClose) return@pointerInput
                            var dragX = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { dragX = 0f },
                                onHorizontalDrag = { _, dragAmount -> dragX += dragAmount },
                                onDragEnd = { if (dragX > 56.dp.toPx()) settingsHost.close() },
                            )
                        }
                ) {
                    val drawerBg = when (settingsHost.subPage) {
                        MobileSettingsSubPage.DATA_BROADCASTING -> Color.Transparent
                        MobileSettingsSubPage.LCROP -> Color(0xFF14161A).copy(alpha = 0.52f)
                        else -> Color(0xFF14161A).copy(alpha = 0.90f)
                    }
                    MobilePlayerSettingsPanel(
                        config = cfg.copy(seriesOptions = fullscreenSeriesOptions),
                        isOverlayDark = true,
                        onClose = { settingsHost.close() },
                        subPage = settingsHost.subPage,
                        openedDirectly = settingsHost.openedDirectly,
                        onSubPageChange = {
                            if (it == MobileSettingsSubPage.MAIN) settingsHost.openedDirectly = false
                            settingsHost.subPage = it
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .background(drawerBg)
                            .windowInsetsPadding(
                                WindowInsets.displayCutout
                                    .union(WindowInsets.navigationBarsIgnoringVisibility)
                                    .only(WindowInsetsSides.End + WindowInsetsSides.Vertical),
                            ),
                    )
                    if (!remoteOpen) Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .width(1.dp)
                            .background(Color.White.copy(alpha = 0.12f))
                    )
                }
            }
        }
    }
    if (channel != null) {
        LaunchedEffect(stations.map { it.id }) { channels.prefetchChannelLogoUrls(stations) }
        DisposableEffect(channels) {
            channels.setLiveOverlayPollingActive(true)
            onDispose { channels.setLiveOverlayPollingActive(false) }
        }
    }
}
