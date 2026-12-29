package com.beeregg2001.komorebi.ui.live

import com.beeregg2001.komorebi.media.live.SignalMetadata

import com.beeregg2001.komorebi.data.PlayerClockMode

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.decorateLiveProgramTitle
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.PaidProgramBadge
import com.beeregg2001.komorebi.ui.player.PlayerOverlayEdgePaddingHorizontal
import com.beeregg2001.komorebi.ui.player.PlayerOverlayEdgePaddingVertical
import com.beeregg2001.komorebi.ui.player.PlayerChannelStatus
import com.beeregg2001.komorebi.ui.player.PlayerTimelineTitle
import com.beeregg2001.komorebi.ui.player.PlayerTimelineRow
import com.beeregg2001.komorebi.ui.player.PlayerTimelineTrack
import com.beeregg2001.komorebi.ui.player.formatPlayerEndTime
import com.beeregg2001.komorebi.ui.player.PlayerWallClock
import androidx.compose.ui.platform.testTag
import java.time.ZonedDateTime
import com.beeregg2001.komorebi.ui.player.LivePlayerCropInputProfile
import com.beeregg2001.komorebi.ui.player.PlayerLCropOverlay
import com.beeregg2001.komorebi.ui.player.liveChannelNumberLabel
import com.beeregg2001.komorebi.ui.player.liveChannelTitle
import com.beeregg2001.komorebi.ui.subtitle.rememberCaptionTextBounds
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.delay
import java.util.*

/**
 * REGZA風の信号情報オーバーレイ (コンパクト2カラムHUD)
 */
@Composable
fun SignalInfoOverlay(info: SignalMetadata) {
    val colors = KomorebiTheme.colors
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = PlayerOverlayEdgePaddingHorizontal,
                bottom = PlayerOverlayEdgePaddingVertical
            ),
        contentAlignment = Alignment.BottomStart
    ) {
        Column(
            modifier = Modifier
                .background(com.beeregg2001.komorebi.ui.theme.OsdHudSurface, RoundedCornerShape(8.dp))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                .padding(14.dp)
                .width(460.dp)
        ) {
            Text(
                text = stringResource(R.string.live_signal_info),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                color = colors.accent,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                // Column 1 (Video)
                Column(modifier = Modifier.weight(1f)) {
                    CompactSignalRow(stringResource(R.string.live_resolution), info.videoRes)
                    CompactSignalRow(stringResource(R.string.live_frequency), info.verticalFreq)
                    CompactSignalRow(stringResource(R.string.live_video_format), info.videoCodec)
                    CompactSignalRow(stringResource(R.string.live_bitrate), info.videoBitrate)
                    val isDropped = (info.droppedFrames.toIntOrNull() ?: 0) > 0
                    CompactSignalRow(
                        stringResource(R.string.live_drops),
                        info.droppedFrames,
                        valueColor = if (isDropped) colors.danger else Color.White
                    )
                }

                // Column 2 (Audio & Buffer)
                Column(modifier = Modifier.weight(1f)) {
                    CompactSignalRow(stringResource(R.string.live_audio_format), info.audioCodec)
                    CompactSignalRow(stringResource(R.string.live_audio_output), info.audioChannels)
                    CompactSignalRow(stringResource(R.string.live_sampling), info.audioSampleRate)
                    CompactSignalRow(stringResource(R.string.live_buffer), info.bufferDuration)
                }
            }
        }
    }
}

@Composable
private fun CompactSignalRow(
    label: String,
    value: String,
    valueColor: Color = Color.White
) {
    val colors = KomorebiTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.width(68.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 13.sp),
            color = colors.textSecondary.copy(alpha = 0.85f),
            maxLines = 1
        )
        Text(
            text = ": $value",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 13.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum"
            ),
            color = valueColor,
            maxLines = 1
        )
    }
}


@Composable
fun StatusOverlay(
    channel: Channel,
    logoUrl: String,
    shouldCropLogo: Boolean, // ★ 追加: クロップフラグ
    timeFormatSetting: String = "24H",
    now: () -> ZonedDateTime = { ZonedDateTime.now() },
    isRecording: Boolean = false,
    clockMode: PlayerClockMode = PlayerClockMode.ALWAYS_ON,
) {
    val playerContext = androidx.compose.ui.platform.LocalContext.current
    Box(Modifier.fillMaxSize().padding(24.dp)) {
        val program = channel.programPresent
        val timeline = remember(program) { LiveProgramTimeline.from(program) }
        val showCurrentTime = clockMode.showsCurrentTime(program?.genres?.map { it.major })
        val unknownEndTime = stringResource(R.string.live_unknown_end_time)
        val endText = remember(timeline, timeFormatSetting, unknownEndTime) {
            { current: ZonedDateTime ->
                when {
                    timeline == null -> ""
                    current.toInstant() >= timeline.end -> unknownEndTime
                    else -> formatPlayerEndTime(playerContext, current, timeline.end.atZone(current.zone), timeFormatSetting)
                }
            }
        }
        if (showCurrentTime || timeline != null) {
            PlayerWallClock(
                timeFormatSetting,
                Modifier.align(Alignment.TopStart).testTag("live-wall-clock"),
                now = now, secondaryText = endText,
                secondaryModifier = Modifier.testTag("live-end-time"),
                showCurrentTime = showCurrentTime,
            )
        }
        Column(Modifier.align(Alignment.TopEnd), horizontalAlignment = Alignment.End) {
        PlayerChannelStatus(
            channelName = channel.name,
            logoUrl = logoUrl,
            shouldCropLogo = shouldCropLogo,
            modifier = Modifier.testTag("live-channel-status"),
            nameModifier = Modifier.testTag("live-channel-name"),
        )
            if (channel.hasPaidProgram) {
                Spacer(Modifier.height(6.dp))
                PaidProgramBadge(compact = true)
            }
            if (isRecording) {
                Spacer(Modifier.height(8.dp))
                RecordingIndicator()
            }
        }
    }
}

@Composable
fun LiveProgramTransitionHost(
    channel: Channel,
    timeFormatSetting: String = "24H",
    clockVisible: Boolean = true,
    now: () -> ZonedDateTime = { ZonedDateTime.now() },
) {
    val present = channel.programPresent
    val following = channel.programFollowing
    val currentNow by rememberUpdatedState(now)
    val nextLabel = stringResource(R.string.live_transition_next)
    val onAirLabel = stringResource(R.string.live_transition_on_air)
    var notice by remember(present, following, timeFormatSetting, nextLabel, onAirLabel) {
        val current = currentNow()
        mutableStateOf(
            resolveProgramTransitionNotice(
                present = present,
                following = following,
                now = current.toInstant(),
                timeFormatSetting = timeFormatSetting,
                zoneId = current.zone,
                nextLabel = nextLabel,
                onAirLabel = onAirLabel,
            )
        )
    }

    LaunchedEffect(present, following, timeFormatSetting, nextLabel, onAirLabel) {
        if (LiveProgramTimeline.from(present) == null) {
            notice = null
            return@LaunchedEffect
        }
        while (true) {
            val current = currentNow()
            val latest = resolveProgramTransitionNotice(
                present = present,
                following = following,
                now = current.toInstant(),
                timeFormatSetting = timeFormatSetting,
                zoneId = current.zone,
                nextLabel = nextLabel,
                onAirLabel = onAirLabel,
            )
            if (latest != notice) notice = latest
            delay(1_000)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = 24.dp,
                top = if (clockVisible) 88.dp else 24.dp,
            ),
        contentAlignment = Alignment.TopStart,
    ) {
        androidx.compose.animation.AnimatedVisibility(
            visible = notice != null,
            enter = androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.fadeOut(),
        ) {
            val currentNotice = notice ?: return@AnimatedVisibility
            ProgramTransitionBadge(currentNotice)
        }
    }
}

@Composable
private fun ProgramTransitionBadge(notice: ProgramTransitionNotice) {
    val colors = KomorebiTheme.colors
    val badgeColor = if (notice.isNextProgram) colors.accent else Color(0xFF66BB6A)
    Row(
        modifier = Modifier
            .widthIn(max = 460.dp)
            .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(8.dp))
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("live-program-transition-badge"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = notice.label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .background(badgeColor.copy(alpha = 0.9f), RoundedCornerShape(4.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1,
        )
        if (!notice.startTimeText.isNullOrBlank()) {
            Text(
                text = notice.startTimeText,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
        }
        Text(
            text = notice.title,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun LiveOverlayUI(
    channel: Channel,
    programTitle: String,
    logoUrl: String,
    shouldCropLogo: Boolean, // ★ 追加: クロップフラグ
    showDesc: Boolean,
    isRecording: Boolean,
    scrollState: ScrollState,
    timeFormatSetting: String = "24H",
    restingRootOrigin: Offset = Offset.Zero,
    onAvoidanceObstaclesChanged: (List<Rect>) -> Unit = {},
    now: () -> ZonedDateTime = { ZonedDateTime.now() },
) {
    val program = channel.programPresent
    val timeline = remember(program) { LiveProgramTimeline.from(program) }
    val currentNow by rememberUpdatedState(now)
    var currentTime by remember(timeline) { mutableStateOf(currentNow().toInstant()) }
    val hasTiming = timeline != null && currentTime < timeline.end
    val positionMs = if (hasTiming) timeline.positionMs(currentTime) else null
    val durationMs = if (hasTiming) timeline.durationMs else null
    val density = LocalDensity.current
    val obstaclePaddingPx = with(density) { 8.dp.toPx() }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var bottomBarSize by remember { mutableStateOf(IntSize.Zero) }
    val latestOnAvoidanceObstaclesChanged by rememberUpdatedState(onAvoidanceObstaclesChanged)

    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val panelObstacle = remember(configuration.screenWidthDp, configuration.screenHeightDp, density) {
        val rootWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
        val rootHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
        val panelHeightPx = with(density) { 440.dp.toPx() }
        listOf(
            Rect(
                left = 0f,
                top = (rootHeightPx - panelHeightPx).coerceAtLeast(0f),
                right = rootWidthPx,
                bottom = rootHeightPx
            )
        )
    }
    val restingBottomBarObstacle = remember(
        restingRootOrigin, rootSize, bottomBarSize, obstaclePaddingPx
    ) {
        if (rootSize == IntSize.Zero || bottomBarSize == IntSize.Zero) {
            emptyList()
        } else {
            val left = restingRootOrigin.x + ((rootSize.width - bottomBarSize.width) / 2f)
            val top = restingRootOrigin.y + (rootSize.height - bottomBarSize.height).coerceAtLeast(0)
            listOf(
                Rect(
                    left = (left - obstaclePaddingPx).coerceAtLeast(restingRootOrigin.x),
                    top = (top - obstaclePaddingPx).coerceAtLeast(restingRootOrigin.y),
                    right = left + bottomBarSize.width + obstaclePaddingPx,
                    bottom = top + bottomBarSize.height + obstaclePaddingPx,
                )
            )
        }
    }
    val activeObstacles = if (showDesc) panelObstacle else restingBottomBarObstacle

    LaunchedEffect(activeObstacles) {
        latestOnAvoidanceObstaclesChanged(activeObstacles)
    }

    // Read once immediately on entry/EPG change, then update only this visible timeline.
    LaunchedEffect(timeline) {
        if (timeline != null) {
            while (true) {
                currentTime = currentNow().toInstant()
                delay(1_000)
            }
        }
    }

    if (showDesc) {
        val decoratedTitle = remember(programTitle, program, channel.hasPaidProgram) {
            decorateLiveProgramTitle(programTitle, program, channel.hasPaidProgram)
        }
        com.beeregg2001.komorebi.ui.player.PlayerProgramPanel(
            channelName = liveChannelTitle(androidx.compose.ui.platform.LocalContext.current, channel),
            logoUrl = logoUrl, shouldCropLogo = shouldCropLogo, title = decoratedTitle,
            description = program?.description, detail = program?.detail,
            metadata = listOf(stringResource(R.string.live_broadcast_time) to (program?.let {
                com.beeregg2001.komorebi.ui.video.player.formatBroadcastTime(it.startTime, it.endTime, timeFormatSetting)
            } ?: stringResource(R.string.live_no_program_info))), scrollState = scrollState,
            feedbackHeight = 88.dp,
            channelAdornment = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (channel.hasPaidProgram) PaidProgramBadge()
                    if (isRecording) RecordingIndicator()
                }
            },
            feedback = {
                Column(Modifier.fillMaxWidth()) {
                    PlayerTimelineRow(positionMs, durationMs) {
                        PlayerTimelineTrack(positionMs ?: 0, durationMs ?: 0)
                    }
                    Text(stringResource(R.string.live_program_controls), color = Color.White.copy(0.7f),
                        modifier = Modifier.padding(top = 8.dp))
                }
            }
        )
        return
    }

    val bottomBarGradient = remember {
        Brush.verticalGradient(
            listOf(
                Color.Transparent,
                Color.Black.copy(0.95f)
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { if (it != rootSize) rootSize = it },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { if (it != bottomBarSize) bottomBarSize = it }
                .background(bottomBarGradient)
                .padding(
                    horizontal = PlayerOverlayEdgePaddingHorizontal,
                    vertical = PlayerOverlayEdgePaddingVertical
                )
        ) {
            val decoratedTitle = remember(programTitle, program, channel.hasPaidProgram) {
                decorateLiveProgramTitle(programTitle, program, channel.hasPaidProgram)
            }
            PlayerTimelineTitle(
                decoratedTitle, Modifier.testTag("live-title"),
            )
            Spacer(Modifier.height(8.dp))
            PlayerTimelineRow(
                positionMs, durationMs,
            ) {
                PlayerTimelineTrack(
                    positionMs ?: 0, durationMs ?: 0,
                )
            }
        }
    }
}


@Composable
fun RecordingIndicator(onBoundsChanged: (Rect) -> Unit = {}) {
    Box(
        modifier = Modifier
            .onGloballyPositioned { coordinates -> onBoundsChanged(Rect(coordinates.positionInRoot(), Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))) }
            .background(Color.Black.copy(0.5f), RoundedCornerShape(16.dp))
            .border(1.dp, Color(0xFFFF5252).copy(0.5f), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(Color(0xFFFF5252), CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.live_recording),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LiveErrorDialog(
    errorMessage: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    onCheckCapabilities: (() -> Unit)? = null
) {
    val colors = KomorebiTheme.colors
    val retryButtonFocusRequester = remember { FocusRequester() }
    val capabilityButtonFocusRequester = remember { FocusRequester() }
    BackHandler { onBack() }
    LaunchedEffect(onCheckCapabilities) {
        withFrameNanos { }
        (if (onCheckCapabilities != null) capabilityButtonFocusRequester else retryButtonFocusRequester)
            .safeRequestFocusWithRetry("LiveErrorDialog")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.85f)),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            colors = androidx.tv.material3.SurfaceDefaults.colors(containerColor = colors.surface),
            modifier = Modifier.width(450.dp)
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = Color(0xFFFF5252),
                    modifier = Modifier
                        .size(48.dp)
                        .padding(bottom = 16.dp)
                )
                Text(
                    text = stringResource(R.string.appstrings_live_player_error_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color(0xFFFF5252),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(32.dp))
                if (onCheckCapabilities != null) {
                    DialogActionButton(
                        role = DialogActionRole.Primary,
                        onClick = onCheckCapabilities,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(capabilityButtonFocusRequester)
                    ) {
                        Icon(Icons.Default.Memory, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.live_check_playback_capability))
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    DialogActionButton(
                        role = DialogActionRole.Secondary,
                        onClick = onBack,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(stringResource(R.string.appstrings_button_back))
                    }
                    DialogActionButton(
                        role = DialogActionRole.Primary,
                        onClick = onRetry,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(retryButtonFocusRequester)
                    ) {
                        Text(stringResource(R.string.appstrings_button_retry))
                    }
                }
            }
        }
    }
}

/**
 * L字クロップ機能の設定・調整用オーバーレイ
 * (パネル本体は ui/player/PlayerCropOverlay.kt のライブ/録画共通実装に委譲)
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LCropOverlay(
    state: LivePlayerState,
    onClose: () -> Unit
) {
    PlayerLCropOverlay(
        crop = state.crop,
        onClose = onClose,
        inputProfile = LivePlayerCropInputProfile,
    )
}
