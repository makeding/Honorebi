package moe.huggy.honorebi.ui.mobile

import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.ui.components.DecoratedProgramText
import com.beeregg2001.komorebi.ui.live.LiveProgramTimeline
import com.beeregg2001.komorebi.ui.video.player.PLAYBACK_SPEEDS
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal data class MobileQuickChannel(
    val id: String,
    val name: String,
    val channelNumber: String,
    val logoUrl: String,
    val isIptv: Boolean,
    val isEpisode: Boolean = false,
    val isCurrent: Boolean = false,
    val programTitle: String,
    val timeRange: String = "",
    val progress: Float? = null,
    val nextProgramTitle: String = "",
    val onSelect: () -> Unit,
)

internal data class MobileQuickChannelGroup(
    val name: String,
    val channels: List<MobileQuickChannel>,
    val isEpisodeGroup: Boolean = false,
)

/** The playback scene owns transport; the mobile host owns presentation and panels. */
internal class MobilePlayerMode(
    val watch: MobileWatchState,
    val timeline: LiveProgramTimeline?,
    val settingsHost: MobileSettingsHostState,
    val quickChannelGroups: List<MobileQuickChannelGroup> = emptyList(),
    val activeQuickChannelGroup: String = "",
    val fullScreen: Boolean,
    val mini: Boolean,
    val osPip: Boolean,
    val commentBasePx: Float,
    val cast: ((Long) -> Unit)?,
    val channelLogoUrl: String = "",
    val channelIsIptv: Boolean = false,
    val toggleFullScreen: () -> Unit,
    val minimize: () -> Unit,
    val expand: () -> Unit,
    val close: () -> Unit,
    val onDragProgress: (Float?, Float, Float) -> Unit = { _, _, _ -> },
    val onPullDownMinimize: (Float, Float) -> Unit = { _, _ -> },
    val onMiniDrag: (Float, Float) -> Unit = { _, _ -> },
    val onMiniDragEnd: (Float, Float) -> Unit = { _, _ -> },
)

internal val LocalMobilePlayer = compositionLocalOf<MobilePlayerMode?> { null }

/** Both the broadcast video plane and its ARIB overlays use this centered viewport. */
internal fun Modifier.mobileBroadcastViewport(): Modifier = wrapContentSize().aspectRatio(16f / 9f)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MobilePlayerControls(
    mode: MobilePlayerMode,
    player: Player?,
    title: String,
    buffering: Boolean,
    failure: String?,
    retry: () -> Unit,
    qualities: List<StreamQuality> = emptyList(),
    quality: StreamQuality? = null,
    selectQuality: ((StreamQuality) -> Unit)? = null,
    subtitles: Boolean,
    toggleSubtitles: () -> Unit,
    comments: Boolean = false,
    toggleComments: (() -> Unit)? = null,
    logo: String = "",
    goLive: (() -> Unit)? = null,
    audio: AudioMode? = null,
    toggleAudio: (() -> Unit)? = null,
    speed: Float? = null,
    changeSpeed: ((Float) -> Unit)? = null,
    settings: MobilePlayerSettingsConfig = MobilePlayerSettingsConfig(),
    previous: (() -> Unit)? = null,
    next: (() -> Unit)? = null,
    durationMs: Long = 0L,
    position: () -> Long = { 0L },
    seek: ((Long) -> Unit)? = null,
) {
    if (mode.osPip) return
    var playing by remember(player) { mutableStateOf(player?.playWhenReady == true) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                playing = playWhenReady
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    fun toggle() {
        if (player != null) {
            if (player.playWhenReady) player.pause() else {
                if (player.playbackState == Player.STATE_ENDED) seek?.invoke(0L)
                player.play()
            }
        }
    }
    var visible by remember(player, mode.mini, mode.fullScreen) { mutableStateOf(!mode.mini) }
    var screenLocked by remember(player) { mutableStateOf(false) }
    var radialOpen by remember(player, mode.fullScreen) { mutableStateOf(false) }
    val currentActiveGroup by rememberUpdatedState(mode.activeQuickChannelGroup)
    var radialGroupName by remember(player, mode.fullScreen, mode.activeQuickChannelGroup) {
        mutableStateOf(mode.activeQuickChannelGroup)
    }
    LaunchedEffect(mode.activeQuickChannelGroup) {
        if (!radialOpen && mode.activeQuickChannelGroup.isNotBlank()) {
            radialGroupName = mode.activeQuickChannelGroup
        }
    }
    var radialSelectedIndex by remember(player, mode.fullScreen) { mutableIntStateOf(-1) }
    var radialAimedChannel by remember(player, mode.fullScreen) { mutableStateOf<MobileQuickChannel?>(null) }
    val menuOpen = mode.settingsHost.isOpen
    val remoteOpen = menuOpen && mode.settingsHost.subPage == MobileSettingsSubPage.DATA_BROADCASTING
    // リモコンはプレイヤーと並べて使う。画面回転時も映像側の操作表示だけを閉じる。
    LaunchedEffect(remoteOpen, mode.fullScreen) {
        if (remoteOpen) visible = false
    }
    val currentScreenLocked by rememberUpdatedState(screenLocked)
    LaunchedEffect(mode.fullScreen, mode.mini) {
        if (!mode.fullScreen || mode.mini) {
            screenLocked = false
            radialOpen = false
            radialSelectedIndex = -1
        }
    }
    BackHandler(enabled = screenLocked && mode.fullScreen && !mode.mini) {
        visible = true
    }
    val effectiveSettings = settings.copy(
        subtitles = subtitles,
        toggleSubtitles = settings.toggleSubtitles ?: toggleSubtitles,
        comments = comments,
        toggleComments = settings.toggleComments ?: toggleComments,
        audio = settings.audio ?: audio,
        toggleAudio = settings.toggleAudio ?: toggleAudio,
        speed = settings.speed ?: speed,
        changeSpeed = settings.changeSpeed ?: changeSpeed,
        qualities = settings.qualities.ifEmpty { qualities },
        quality = settings.quality ?: quality,
        selectQuality = settings.selectQuality ?: selectQuality,
    )
    SideEffect {
        mode.settingsHost.config = effectiveSettings
    }
    DisposableEffect(mode.settingsHost) {
        onDispose {
            if (mode.settingsHost.config === effectiveSettings) {
                mode.settingsHost.config = null
            }
        }
    }
    fun openSettings() {
        if (remoteOpen) {
            mode.settingsHost.open(MobileSettingsSubPage.MAIN, direct = false)
            visible = false
        } else if (mode.mini) {
            mode.expand()
            mode.settingsHost.open(MobileSettingsSubPage.MAIN, direct = false)
        } else if (mode.settingsHost.isOpen) {
            mode.settingsHost.close()
        } else {
            mode.settingsHost.open(MobileSettingsSubPage.MAIN, direct = false)
            if (mode.fullScreen) visible = false
        }
    }
    var dragging by remember(player) { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    val canSeek = seek != null && durationMs > 0L
    var skipTarget by remember(player, mode.watch) { mutableStateOf<Long?>(null) }
    var skipSeconds by remember(player, mode.watch) { mutableIntStateOf(0) }
    fun skip(forward: Boolean) {
        if (canSeek) {
            val step = if (forward) 10 else -10
            val target = ((skipTarget ?: position()) + step * 1000L).coerceIn(0L, durationMs)
            skipTarget = target
            skipSeconds += step
            seek.invoke(target)
        } else if (forward) next?.invoke() else previous?.invoke()
        interaction++
    }
    LaunchedEffect(skipTarget, skipSeconds) {
        if (skipTarget != null) {
            delay(800)
            skipTarget = null
            skipSeconds = 0
        }
    }
    val skipNow by rememberUpdatedState<(Boolean) -> Unit>(::skip)
    val currentMode by rememberUpdatedState(mode)
    val currentSpeed by rememberUpdatedState(speed)
    val currentChangeSpeed by rememberUpdatedState(changeSpeed)
    val currentPosition by rememberUpdatedState(position)
    val currentSeek by rememberUpdatedState(seek)
    val currentDurationMs by rememberUpdatedState(durationMs)
    val currentSkipSeconds by rememberUpdatedState(skipSeconds)
    var holdFastForward by remember(player, mode.mini) { mutableStateOf(false) }
    var scrubPreviewMs by remember(player, mode.watch) { mutableStateOf<Long?>(null) }
    var scrubDeltaSec by remember(player, mode.watch) { mutableIntStateOf(0) }
    var hudKind by remember { mutableStateOf<String?>(null) } // "brightness" or "volume"
    var hudFraction by remember { mutableFloatStateOf(0f) }
    val context = LocalContext.current
    val activity = LocalActivity.current
    val haptic = LocalHapticFeedback.current
    DisposableEffect(screenLocked, mode.fullScreen, activity) {
        if (screenLocked && mode.fullScreen && activity != null) {
            val prev = activity.requestedOrientation
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
            onDispose {
                if (activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_LOCKED) {
                    activity.requestedOrientation = prev
                }
            }
        } else {
            onDispose {}
        }
    }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    // Safe gesture inset margins matching Android's system navigation/notification/cutout edge zones (even while hidden in immersive fullscreen).
    val systemGestureInsets = WindowInsets.systemGestures
        .union(WindowInsets.navigationBarsIgnoringVisibility)
        .union(WindowInsets.statusBarsIgnoringVisibility)
        .union(WindowInsets.displayCutout)
        .asPaddingValues()
    val edgeLeftPx = with(density) { maxOf(systemGestureInsets.calculateLeftPadding(layoutDirection), 32.dp).toPx() }
    val edgeRightPx = with(density) { maxOf(systemGestureInsets.calculateRightPadding(layoutDirection), 32.dp).toPx() }
    val edgeTopPx = with(density) { maxOf(systemGestureInsets.calculateTopPadding() + (if (mode.fullScreen) 12.dp else 0.dp), if (mode.fullScreen) 44.dp else 32.dp).toPx() }
    val edgeBottomPx = with(density) {
        if (mode.fullScreen) {
            maxOf(systemGestureInsets.calculateBottomPadding() + 32.dp, 64.dp).toPx()
        } else {
            maxOf(systemGestureInsets.calculateBottomPadding(), 28.dp).toPx()
        }
    }
    val currentEdgeLeft by rememberUpdatedState(edgeLeftPx)
    val currentEdgeRight by rememberUpdatedState(edgeRightPx)
    val currentEdgeTop by rememberUpdatedState(edgeTopPx)
    val currentEdgeBottom by rememberUpdatedState(edgeBottomPx)
    val keepControlsVisible = menuOpen && !remoteOpen
    LaunchedEffect(visible, playing, buffering, dragging, keepControlsVisible, radialOpen, interaction, mode.mini, mode.fullScreen) {
        if (visible && playing && !buffering && !dragging && !keepControlsVisible && !radialOpen) {
            delay(3000)
            visible = false
        }
    }
    val liveLabel = stringResource(R.string.mobile_go_live)
    val transport: @Composable RowScope.() -> Unit = {
        if (failure != null) {
            Text(failure, Modifier.weight(1f), color = Color.White, maxLines = if (mode.mini) 2 else 4,
                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = retry) { Text(stringResource(R.string.player_retry), color = Color.White) }
        } else {
            val centerIconSize = if (mode.fullScreen) 44.dp else 36.dp
            val centerButtonSize = if (mode.fullScreen) 72.dp else 58.dp
            val sideIconSize = if (mode.fullScreen) 38.dp else 32.dp
            val sideButtonSize = if (mode.fullScreen) 60.dp else 52.dp
            if (!canSeek && previous != null) Control(
                Icons.Default.SkipPrevious,
                R.string.mobile_previous,
                { skip(false) },
                iconSize = sideIconSize,
                buttonSize = sideButtonSize,
            )
            if (buffering) Box(Modifier.size(centerButtonSize), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(if (mode.fullScreen) 38.dp else 28.dp), color = Color.White)
            } else Control(
                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                if (playing) R.string.video_pause else R.string.video_play,
                { toggle(); interaction++ },
                iconSize = centerIconSize,
                buttonSize = centerButtonSize,
            )
            if (!canSeek && next != null) Control(
                Icons.Default.SkipNext,
                R.string.mobile_next,
                { skip(true) },
                iconSize = sideIconSize,
                buttonSize = sideButtonSize,
            )
        }
    }
    val liveButton: @Composable () -> Unit = {
        if (goLive != null) Text(
            "● LIVE",
            color = Color.White,
            style = if (mode.fullScreen) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelMedium,
            fontWeight = if (mode.fullScreen) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.semantics { contentDescription = liveLabel }
                .clickable { goLive(); interaction++ }
                .padding(horizontal = if (mode.fullScreen) 14.dp else 10.dp, vertical = 14.dp),
        )
    }
    Box(Modifier.fillMaxSize().zIndex(8f)) {
        // A sibling behind the controls: drags starting on buttons or the slider are never swipes.
        Box(Modifier.matchParentSize()
            .pointerInput(player, mode.mini, mode.fullScreen, canSeek) {
                detectTapGestures(
                    onTap = { point ->
                        if (currentScreenLocked) {
                            visible = !visible
                            return@detectTapGestures
                        }
                        val activeSkip = currentSkipSeconds
                        val rightSide = point.x >= size.width / 2
                        // Standard mobile player pattern: single tap on the same side during the skip window keeps accumulating.
                        if (!mode.mini && canSeek && activeSkip != 0 && ((activeSkip > 0 && rightSide) || (activeSkip < 0 && !rightSide))) {
                            skipNow(rightSide)
                        } else {
                            visible = !visible
                        }
                    },
                    onDoubleTap = { point ->
                        if (currentScreenLocked) {
                            visible = true
                            return@detectTapGestures
                        }
                        if (currentMode.mini) {
                            currentMode.expand()
                        } else {
                            val relX = point.x / size.width.coerceAtLeast(1)
                            when {
                                relX < 0.32f -> skipNow(false)
                                relX > 0.68f -> skipNow(true)
                                else -> { toggle(); interaction++ }
                            }
                        }
                    },
                    onPress = { offset ->
                        if (currentScreenLocked) {
                            tryAwaitRelease()
                            return@detectTapGestures
                        }
                        val inEdge = !currentMode.mini && (
                            offset.x < currentEdgeLeft ||
                                offset.x > size.width - currentEdgeRight ||
                                offset.y < currentEdgeTop ||
                                offset.y > size.height - currentEdgeBottom
                            )
                        val setter = currentChangeSpeed
                        val base = currentSpeed
                        if (!inEdge && !mode.mini && canSeek && setter != null && base != null) {
                            coroutineScope {
                                val boostJob = launch {
                                    delay(380L)
                                    if (scrubPreviewMs == null && hudKind == null) {
                                        holdFastForward = true
                                        setter(2.0f)
                                    }
                                }
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    boostJob.cancel()
                                    if (holdFastForward) {
                                        holdFastForward = false
                                        setter(base)
                                    }
                                }
                            }
                        } else {
                            tryAwaitRelease()
                        }
                    },
                )
            }
            .pointerInput(mode.mini, mode.fullScreen, canSeek) {
                val velocity = VelocityTracker()
                var totalX = 0f
                var totalY = 0f
                var startX = 0f
                // -1 = ignored (system edge zone), 0 = undecided, 1 = horizontal seek, 2 = vertical minimize/mini, 3 = brightness, 4 = volume
                var gestureKind = 0
                var seekOriginMs = 0L
                var currentBrightness = 0.5f
                var currentVolume = 0f
                var lastAppliedVolumeStep = -1
                val dragSpanPx = 260.dp.toPx()
                detectDragGestures(
                    onDragStart = { offset ->
                        totalX = 0f
                        totalY = 0f
                        startX = offset.x
                        val inSystemEdge = currentScreenLocked || (!currentMode.mini && (
                            offset.x < currentEdgeLeft ||
                                offset.x > size.width - currentEdgeRight ||
                                offset.y < currentEdgeTop ||
                                offset.y > size.height - currentEdgeBottom
                            ))
                        gestureKind = if (inSystemEdge) -1 else 0
                        velocity.resetTracking()
                    },
                    onDrag = { change, dragAmount ->
                        if (gestureKind == -1) return@detectDragGestures
                        if (currentMode.mini) {
                            totalX += dragAmount.x
                            totalY += dragAmount.y
                            velocity.addPosition(change.uptimeMillis, Offset(totalX, totalY))
                            currentMode.onMiniDrag(dragAmount.x, dragAmount.y)
                            return@detectDragGestures
                        }
                        totalX += dragAmount.x
                        totalY += dragAmount.y
                        velocity.addPosition(change.uptimeMillis, change.position)
                        if (gestureKind == 0 && (abs(totalX) > 10f || abs(totalY) > 10f)) {
                            gestureKind = when {
                                !currentMode.mini && canSeek && abs(totalX) > abs(totalY) * 1.15f -> {
                                    seekOriginMs = currentPosition()
                                    dragging = true
                                    1
                                }
                                currentMode.fullScreen && abs(totalY) >= abs(totalX) -> {
                                    val relX = startX / size.width.coerceAtLeast(1)
                                    when {
                                        relX < 0.32f -> {
                                            val w = activity?.window
                                            val cur = w?.attributes?.screenBrightness ?: -1f
                                            currentBrightness = if (cur in 0f..1f) {
                                                cur
                                            } else {
                                                val sys = runCatching {
                                                    Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                                                }.getOrDefault(128)
                                                (sys / 255f).coerceIn(0.02f, 1f)
                                            }
                                            hudKind = "brightness"
                                            hudFraction = currentBrightness
                                            3
                                        }
                                        relX > 0.68f -> {
                                            val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
                                            val curVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
                                            currentVolume = curVol.toFloat() / maxVol.toFloat()
                                            lastAppliedVolumeStep = curVol
                                            hudKind = "volume"
                                            hudFraction = currentVolume
                                            4
                                        }
                                        // Middle 36% dead zone: avoid accidental brightness/volume/minimize triggers in fullscreen.
                                        else -> -1
                                    }
                                }
                                // Fullscreen never triggers pull-down minimize (e.g. horizontal drags on live streams where canSeek == false).
                                currentMode.fullScreen -> -1
                                else -> 2
                            }
                        }
                        when (gestureKind) {
                            1 -> {
                                val spanMs = minOf(90_000L, currentDurationMs.coerceAtLeast(10_000L))
                                val deltaMs = ((totalX / size.width.coerceAtLeast(1)) * spanMs).toLong()
                                val target = (seekOriginMs + deltaMs).coerceIn(0L, currentDurationMs)
                                scrubPreviewMs = target
                                scrubDeltaSec = ((target - seekOriginMs) / 1000L).toInt()
                            }
                            2 -> {
                                val fraction = if (currentMode.mini) {
                                    (1f + totalY / dragSpanPx).coerceIn(0f, 1f)
                                } else {
                                    (totalY / dragSpanPx).coerceIn(0f, 1f)
                                }
                                currentMode.onDragProgress(fraction, totalX, totalY)
                            }
                            3 -> {
                                val span = (size.height.coerceAtLeast(1) * 0.75f)
                                currentBrightness = (currentBrightness - dragAmount.y / span).coerceIn(0.02f, 1f)
                                activity?.window?.let { w ->
                                    val lp = w.attributes
                                    lp.screenBrightness = currentBrightness
                                    w.attributes = lp
                                }
                                hudKind = "brightness"
                                hudFraction = currentBrightness
                            }
                            4 -> {
                                val span = (size.height.coerceAtLeast(1) * 0.75f)
                                currentVolume = (currentVolume - dragAmount.y / span).coerceIn(0f, 1f)
                                audioManager?.let { am ->
                                    val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val step = (currentVolume * maxVol).roundToInt().coerceIn(0, maxVol)
                                    if (step != lastAppliedVolumeStep) {
                                        lastAppliedVolumeStep = step
                                        am.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0)
                                    }
                                }
                                hudKind = "volume"
                                hudFraction = currentVolume
                            }
                        }
                    },
                    onDragCancel = {
                        if (currentMode.mini) {
                            currentMode.onMiniDragEnd(0f, 0f)
                            return@detectDragGestures
                        }
                        if (gestureKind == 1) {
                            scrubPreviewMs = null
                            scrubDeltaSec = 0
                            dragging = false
                        }
                        if (gestureKind == 2) currentMode.onDragProgress(null, 0f, 0f)
                        if (gestureKind == 3 || gestureKind == 4) hudKind = null
                        gestureKind = 0
                    },
                    onDragEnd = {
                        if (currentMode.mini) {
                            val v = velocity.calculateVelocity()
                            currentMode.onMiniDragEnd(v.x, v.y)
                            return@detectDragGestures
                        }
                        when (gestureKind) {
                            1 -> {
                                scrubPreviewMs?.let { currentSeek?.invoke(it) }
                                scrubPreviewMs = null
                                scrubDeltaSec = 0
                                dragging = false
                            }
                            2 -> {
                                val v = velocity.calculateVelocity()
                                val speedY = v.y
                                val threshold = if (currentMode.mini) 40.dp else 84.dp
                                val flick = abs(totalY) >= 24.dp.toPx() && abs(speedY) >= 380.dp.toPx() && speedY * totalY > 0
                                if (abs(totalY) >= threshold.toPx() || flick) {
                                    when {
                                        currentMode.mini && totalY < 0 -> currentMode.expand()
                                        currentMode.mini -> currentMode.close()
                                        totalY > 0 -> {
                                            currentMode.onPullDownMinimize(v.x, v.y)
                                            currentMode.minimize()
                                        }
                                    }
                                }
                                currentMode.onDragProgress(null, 0f, 0f)
                            }
                            3, 4 -> hudKind = null
                        }
                        gestureKind = 0
                    },
                )
            })
        AnimatedVisibility(
            visible = holdFastForward,
            enter = fadeIn(tween(140)) + slideInVertically(tween(160)) { -it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .then(
                    if (mode.fullScreen) {
                        Modifier.windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout))
                    } else Modifier,
                )
                .padding(top = 14.dp),
        ) {
            FastForwardPill()
        }
        AnimatedVisibility(
            visible = scrubPreviewMs != null,
            enter = fadeIn(tween(120)) + scaleIn(tween(140), initialScale = 0.92f),
            exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.94f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val previewMs = scrubPreviewMs ?: 0L
            val sign = if (scrubDeltaSec >= 0) "+" else ""
            val fraction = if (durationMs > 0L) (previewMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
            Column(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = .78f))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        clock(previewMs),
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "/ ${clock(durationMs)}",
                        color = Color.White.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    "${sign}${scrubDeltaSec}s",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.width(124.dp).height(3.dp).clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.25f),
                )
            }
        }
        val isBrightHud = hudKind == "brightness"
        AnimatedVisibility(
            visible = hudKind != null,
            enter = fadeIn(tween(120)) + scaleIn(tween(140), initialScale = 0.92f),
            exit = fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.94f),
            // Show on the opposite side of the active thumb so the vertical meter is never obscured.
            modifier = Modifier
                .align(if (isBrightHud) Alignment.CenterEnd else Alignment.CenterStart)
                .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility.union(WindowInsets.displayCutout))
                .padding(horizontal = 32.dp),
        ) {
            val smoothFraction by animateFloatAsState(hudFraction, spring(stiffness = Spring.StiffnessHigh), label = "hud")
            val activeColor = MaterialTheme.colorScheme.primary
            Column(
                Modifier
                    .width(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color.Black.copy(alpha = .78f))
                    .padding(vertical = 14.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "${(smoothFraction * 100).roundToInt()}%",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Canvas(Modifier.width(6.dp).height(112.dp)) {
                    val r = size.width / 2f
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.25f),
                        topLeft = Offset.Zero,
                        size = size,
                        cornerRadius = CornerRadius(r, r),
                    )
                    val fillH = (size.height * smoothFraction.coerceIn(0f, 1f))
                    if (fillH > 0f) {
                        drawRoundRect(
                            color = activeColor,
                            topLeft = Offset(0f, size.height - fillH),
                            size = Size(size.width, fillH),
                            cornerRadius = CornerRadius(r, r),
                        )
                    }
                }
                Icon(
                    when {
                        isBrightHud -> Icons.Default.BrightnessHigh
                        smoothFraction <= 0.01f -> Icons.Default.VolumeOff
                        else -> Icons.Default.VolumeUp
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        // Curved side glow + animated chevron wave for left/right consecutive skip gesture
        SkipSideOverlay(
            visible = skipSeconds < 0,
            forward = false,
            seconds = skipSeconds,
            modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(0.40f),
        )
        SkipSideOverlay(
            visible = skipSeconds > 0,
            forward = true,
            seconds = skipSeconds,
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(0.40f),
        )
        val showChrome = visible || radialOpen || failure != null || (mode.mini && !playing)
        if (!showChrome && buffering) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), color = Color.White)
        }
        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (mode.mini) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .46f))) {
                    Control(
                        Icons.Outlined.Settings,
                        R.string.player_settings,
                        ::openSettings,
                        iconSize = 20.dp,
                        buttonSize = 36.dp,
                        modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                    )
                    Control(
                        Icons.Default.Close,
                        R.string.components_close,
                        mode.close,
                        iconSize = 20.dp,
                        buttonSize = 36.dp,
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                    )
                    if (failure != null) {
                        Row(
                            Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(failure, Modifier.weight(1f), color = Color.White, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = retry) { Text(stringResource(R.string.player_retry), color = Color.White) }
                        }
                    } else {
                        Control(
                            Icons.Default.Fullscreen,
                            R.string.mobile_expand,
                            mode.expand,
                            iconSize = 26.dp,
                            buttonSize = 40.dp,
                            modifier = Modifier.align(Alignment.Center),
                        )
                        Row(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (canSeek || previous != null) {
                                Control(
                                    if (canSeek) Icons.Default.FastRewind else Icons.Default.SkipPrevious,
                                    if (canSeek) R.string.mobile_rewind else R.string.mobile_previous,
                                    { skip(false) },
                                    iconSize = 24.dp,
                                    buttonSize = 38.dp,
                                )
                            }
                            if (buffering) {
                                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                                }
                            } else {
                                Control(
                                    if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    if (playing) R.string.video_pause else R.string.video_play,
                                    { toggle(); interaction++ },
                                    iconSize = 26.dp,
                                    buttonSize = 38.dp,
                                )
                            }
                            if (canSeek || next != null) {
                                Control(
                                    if (canSeek) Icons.Default.FastForward else Icons.Default.SkipNext,
                                    if (canSeek) R.string.mobile_forward else R.string.mobile_next,
                                    { skip(true) },
                                    iconSize = 24.dp,
                                    buttonSize = 38.dp,
                                )
                            }
                        }
                    }
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        PlaybackProgress(mode.timeline, durationMs, position)
                    }
                }
            } else if (screenLocked && mode.fullScreen) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility.union(WindowInsets.displayCutout))
                        .padding(start = 20.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            screenLocked = false
                            visible = true
                            interaction++
                        },
                        shape = RoundedCornerShape(26.dp),
                        color = Color.Black.copy(alpha = 0.76f),
                        modifier = Modifier.height(52.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Default.Lock,
                                contentDescription = "Unlock",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = "ロック中",
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            } else {
                val barIconSize = if (mode.fullScreen) 28.dp else 24.dp
                val barCcIconSize = if (mode.fullScreen) 30.dp else 26.dp
                val barButtonSize = if (mode.fullScreen) 52.dp else 44.dp
                val fullSafeModifier = if (mode.fullScreen) {
                    val safePad = WindowInsets.navigationBarsIgnoringVisibility
                        .union(WindowInsets.displayCutout)
                        .asPaddingValues()
                    val symmetricHorizontal = maxOf(
                        safePad.calculateLeftPadding(layoutDirection),
                        safePad.calculateRightPadding(layoutDirection),
                    ) + 14.dp
                    Modifier.padding(
                        start = symmetricHorizontal,
                        end = symmetricHorizontal,
                        top = safePad.calculateTopPadding() + 6.dp,
                        bottom = safePad.calculateBottomPadding() + 6.dp,
                    )
                } else {
                    Modifier.displayCutoutPadding()
                }
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = .46f))
                        .then(fullSafeModifier),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = if (mode.fullScreen) 4.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                        val effectiveLogo = logo.ifBlank { mode.channelLogoUrl }
                        if (!mode.fullScreen) {
                            Control(Icons.Default.KeyboardArrowDown, R.string.mobile_minimize, mode.minimize, iconSize = barIconSize, buttonSize = barButtonSize)
                            if (effectiveLogo.isNotBlank()) ChannelLogoBox(
                                logoUrl = effectiveLogo,
                                isIptv = mode.channelIsIptv,
                                width = 44.dp,
                                height = 25.dp,
                                cornerRadius = 3.dp,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        } else {
                            Control(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                R.string.mobile_exit_fullscreen,
                                mode.toggleFullScreen,
                                iconSize = barIconSize,
                                buttonSize = barButtonSize,
                            )
                            if (effectiveLogo.isNotBlank()) ChannelLogoBox(
                                logoUrl = effectiveLogo,
                                isIptv = mode.channelIsIptv,
                                width = 54.dp,
                                height = 31.dp,
                                cornerRadius = 4.dp,
                                modifier = Modifier.padding(end = 10.dp),
                            )
                        }
                        DecoratedProgramText(
                            title,
                            Modifier.weight(1f),
                            color = Color.White,
                            fontSize = if (mode.fullScreen) 17.sp else 15.sp,
                            fontWeight = if (mode.fullScreen) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            preserveTrailingBadges = true,
                        )
                        if (mode.fullScreen) {
                            if (mode.settingsHost.config?.seriesOptions?.isNotEmpty() == true) {
                                Control(
                                    Icons.Default.VideoLibrary,
                                    R.string.home_series,
                                    {
                                        mode.settingsHost.open(MobileSettingsSubPage.SERIES, direct = true)
                                        visible = false
                                    },
                                    iconSize = barIconSize,
                                    buttonSize = barButtonSize,
                                )
                            }
                            FullscreenClockText(Modifier.padding(start = 8.dp, end = 6.dp))
                        } else {
                            mode.cast?.let { send -> Control(Icons.Default.Cast, R.string.mobile_send, { send(position()) }, iconSize = barIconSize, buttonSize = barButtonSize) }
                            Control(Icons.Default.Close, R.string.components_close, mode.close, iconSize = barIconSize, buttonSize = barButtonSize)
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        Row(
                            Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 12.dp)
                                .graphicsLayer { alpha = if (radialOpen) 0f else 1f },
                            horizontalArrangement = Arrangement.spacedBy(if (mode.fullScreen) 32.dp else 20.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                            content = transport,
                        )
                        if (mode.fullScreen) {
                            if (!radialOpen) {
                                Control(
                                    Icons.Default.LockOpen,
                                    R.string.player_settings,
                                    {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        mode.settingsHost.close()
                                        screenLocked = true
                                        visible = true
                                        interaction++
                                    },
                                    iconSize = barIconSize,
                                    buttonSize = barButtonSize,
                                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp),
                                )
                            }
                            val activeRadialGroup = mode.quickChannelGroups.firstOrNull { it.name == radialGroupName }
                                ?: mode.quickChannelGroups.firstOrNull()
                            if (radialOpen) {
                                RadialChannelPreviewCard(
                                    channel = radialAimedChannel,
                                    activeGroupName = activeRadialGroup?.name.orEmpty(),
                                    isEpisodeMode = activeRadialGroup?.isEpisodeGroup == true,
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .padding(start = 12.dp),
                                )
                            }
                            if (mode.quickChannelGroups.isNotEmpty()) {
                                RadialChannelTrigger(
                                    groups = mode.quickChannelGroups,
                                    activeGroupName = activeRadialGroup?.name.orEmpty(),
                                    isOpen = radialOpen,
                                    selectedIndex = radialSelectedIndex,
                                    onOpenChange = { open ->
                                        radialOpen = open
                                        if (open) {
                                            visible = true
                                            interaction++
                                            radialGroupName = currentActiveGroup
                                        } else {
                                            radialSelectedIndex = -1
                                            radialAimedChannel = null
                                            interaction++
                                        }
                                    },
                                    onGroupChange = { newGroup ->
                                        if (newGroup != radialGroupName) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            radialGroupName = newGroup
                                            radialSelectedIndex = -1
                                            radialAimedChannel = null
                                        }
                                    },
                                    onSelectedIndexChange = { idx, aimed ->
                                        if (idx != radialSelectedIndex || aimed?.id != radialAimedChannel?.id) {
                                            if (idx >= 0) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            radialSelectedIndex = idx
                                            radialAimedChannel = aimed
                                        }
                                    },
                                    onConfirm = { ch ->
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        radialOpen = false
                                        radialSelectedIndex = -1
                                        radialAimedChannel = null
                                        visible = false
                                        ch.onSelect()
                                    },
                                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp),
                                )
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (canSeek) {
                            Spacer(Modifier.width(10.dp))
                            SeekBar(
                                duration = durationMs,
                                position = position,
                                externalPreviewMs = scrubPreviewMs,
                                seek = seek,
                                onDrag = { dragging = it; skipTarget = null; skipSeconds = 0 },
                                fullScreen = mode.fullScreen,
                            )
                        } else {
                            liveButton()
                            Text(
                                quality?.label.orEmpty(),
                                Modifier.weight(1f),
                                color = Color.White,
                                style = if (mode.fullScreen) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        if (toggleComments != null) Control(Icons.Default.ChatBubble, R.string.player_comments, {
                            toggleComments(); interaction++
                        }, active = comments, iconSize = barIconSize, buttonSize = barButtonSize)
                        Control(Icons.Default.ClosedCaption, R.string.player_subtitles, {
                            toggleSubtitles(); interaction++
                        }, active = subtitles, iconSize = barCcIconSize, buttonSize = barButtonSize)
                        if (mode.fullScreen && effectiveSettings.dataBroadcastingAvailable && effectiveSettings.onDataBroadcastingKey != null) {
                            Control(
                                ImageVector.vectorResource(R.drawable.ic_data_broadcasting),
                                R.string.live_menu_data_broadcast,
                                {
                                    if (!effectiveSettings.dataBroadcastingActive) effectiveSettings.onDataBroadcastingKey.invoke("data")
                                    mode.settingsHost.open(MobileSettingsSubPage.DATA_BROADCASTING, direct = true)
                                    visible = false
                                },
                                iconSize = barIconSize,
                                buttonSize = barButtonSize,
                            )
                        }
                        Control(Icons.Default.Settings, R.string.player_settings, ::openSettings, iconSize = barIconSize, buttonSize = barButtonSize)
                        Control(
                            if (mode.fullScreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            if (mode.fullScreen) R.string.mobile_exit_fullscreen else R.string.mobile_fullscreen,
                            mode.toggleFullScreen,
                            iconSize = barIconSize,
                            buttonSize = barButtonSize,
                        )
                    }
                    if (goLive != null) PlaybackProgress(
                        mode.timeline,
                        0L,
                        position,
                        modifier = if (mode.fullScreen) Modifier.padding(horizontal = 4.dp) else Modifier,
                    )
                }
            }
        }
    }
}

private data class RadialSlot(
    val index: Int,
    val radiusDp: Dp,
    val angleDeg: Float,
)

private fun buildRadialGroupSlots(count: Int, maxYDp: Float): List<RadialSlot> {
    if (count <= 0) return emptyList()
    // Generous innermost arc for broadcast wave groups so adjacent pills (e.g. SKY / BS4K / IPTV) have clear separation.
    val radius = 96f
    val maxHalfDeg = if (maxYDp >= radius * 0.98f) 78f else (asin((maxYDp / radius).coerceIn(0.2f, 0.98f)) * 180.0 / PI).toFloat()
    val spread = minOf(maxHalfDeg * 2f, (count - 1) * 32f)
    return List(count) { i ->
        val angle = if (count == 1) 180f else 180f - spread / 2f + spread * (i.toFloat() / (count - 1))
        RadialSlot(index = i, radiusDp = radius.dp, angleDeg = angle)
    }
}

private fun buildRadialChannelSlots(count: Int, hasGroupRing: Boolean, maxYDp: Float, maxRadiusDp: Float): List<RadialSlot> {
    if (count <= 0) return emptyList()
    // Automatically allocate rings with comfortable breathing room:
    // - <= 5 items: 1 spacious ring
    // - 6..14 items: split evenly across 2 spacious rings instead of cramming all into ring 1
    // - > 14 items: pack across 3+ rings within screen bounds
    val firstRadius = if (hasGroupRing) 160f else 106f
    val ringStep = 58f
    val tilePitchDp = 38f

    data class RingSpec(val radius: Float, val maxHalfDeg: Float, val cap: Int)
    val availableRings = mutableListOf<RingSpec>()
    var rIdx = 0
    while (true) {
        val radius = firstRadius + rIdx * ringStep
        if (rIdx > 0 && radius > maxRadiusDp) break
        val maxHalfRad = if (maxYDp >= radius * 0.96f) {
            72.0 * PI / 180.0
        } else {
            asin((maxYDp / radius).coerceIn(0.18f, 0.96f).toDouble())
        }
        val maxHalfDeg = (maxHalfRad * 180.0 / PI).toFloat()
        val arcLen = (radius * (maxHalfRad * 2.0)).toFloat()
        val cap = (arcLen / tilePitchDp).toInt().coerceIn(2, 12)
        availableRings += RingSpec(radius, maxHalfDeg, cap)
        rIdx++
    }
    if (availableRings.isEmpty()) return emptyList()

    val ringCounts: List<Int> = when {
        count <= 5 || availableRings.size == 1 -> listOf(minOf(count, availableRings[0].cap))
        count <= 14 && availableRings.size >= 2 -> {
            val first = minOf(count / 2, availableRings[0].cap)
            val second = minOf(count - first, availableRings[1].cap)
            listOf(first, second)
        }
        else -> {
            val counts = mutableListOf<Int>()
            var rem = count
            for (spec in availableRings) {
                if (rem <= 0) break
                val take = minOf(rem, spec.cap)
                counts += take
                rem -= take
            }
            counts
        }
    }

    val slots = mutableListOf<RadialSlot>()
    var idx = 0
    ringCounts.forEachIndexed { ring, take ->
        val spec = availableRings[ring]
        val comfortablePitch = if (count <= 14) 56f else tilePitchDp
        val idealSpread = (take - 1) * (comfortablePitch / spec.radius * (180.0 / PI)).toFloat()
        val spread = if (take == 1) 0f else minOf(spec.maxHalfDeg * 2f, idealSpread)
        for (i in 0 until take) {
            val angle = if (take == 1) 180f else 180f - spread / 2f + spread * (i.toFloat() / (take - 1))
            slots += RadialSlot(index = idx++, radiusDp = spec.radius.dp, angleDeg = angle)
        }
    }
    return slots
}

@Composable
private fun RadialChannelPreviewCard(
    channel: MobileQuickChannel?,
    activeGroupName: String = "",
    isEpisodeMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Black.copy(alpha = 0.84f),
        border = BorderStroke(1.dp, if (channel != null) accent.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.2f)),
        shadowElevation = 8.dp,
        modifier = modifier.widthIn(min = 210.dp, max = 290.dp),
    ) {
        if (channel == null) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (activeGroupName.isNotBlank()) {
                    Text(
                        text = activeGroupName,
                        color = accent,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = if (isEpisodeMode) "エピソードへスライドして切替" else "内周で放送波・外周でチャンネル選択",
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        } else {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (channel.isEpisode && channel.logoUrl.isNotBlank()) {
                        AsyncImage(
                            model = channel.logoUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(56.dp, 32.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF1F232B)),
                        )
                    } else if (!channel.isEpisode) {
                        ChannelLogoBox(
                            logoUrl = channel.logoUrl,
                            isIptv = channel.isIptv,
                            fallbackText = channel.channelNumber.ifBlank { channel.name.take(3) },
                            width = 44.dp,
                            height = 25.dp,
                            cornerRadius = 4.dp,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            color = accent,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (channel.timeRange.isNotBlank()) {
                            Text(
                                text = channel.timeRange,
                                color = Color.White.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (channel.programTitle.isNotBlank()) {
                    DecoratedProgramText(
                        text = channel.programTitle,
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        preserveTrailingBadges = true,
                    )
                }
                if (channel.progress != null) {
                    LinearProgressIndicator(
                        progress = { channel.progress },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                        color = accent,
                        trackColor = Color.White.copy(alpha = 0.22f),
                        drawStopIndicator = {},
                    )
                }
                if (channel.nextProgramTitle.isNotBlank()) {
                    DecoratedProgramText(
                        text = "${stringResource(R.string.home_ui_14)} · ${channel.nextProgramTitle}",
                        color = Color.White.copy(alpha = 0.68f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        preserveTrailingBadges = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun RadialChannelTrigger(
    groups: List<MobileQuickChannelGroup>,
    activeGroupName: String,
    isOpen: Boolean,
    selectedIndex: Int,
    onOpenChange: (Boolean) -> Unit,
    onGroupChange: (String) -> Unit,
    onSelectedIndexChange: (Int, MobileQuickChannel?) -> Unit,
    onConfirm: (MobileQuickChannel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasGroupRing = groups.size > 1
    val activeGroup = groups.firstOrNull { it.name == activeGroupName } ?: groups.firstOrNull()
    val allChannels = activeGroup?.channels.orEmpty()
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    // Use the full vertical height inside top/bottom margins (~22dp) so 35-40+ channels fit comfortably per page.
    val maxYDp = (config.screenHeightDp / 2f - 22f).coerceAtLeast(130f)
    val maxRadiusDp = (config.screenWidthDp * 0.64f).coerceIn(240f, 520f)
    val maxPageCapacity = remember(hasGroupRing, maxYDp, maxRadiusDp) {
        buildRadialChannelSlots(64, hasGroupRing, maxYDp, maxRadiusDp).size.coerceAtLeast(1)
    }
    var pageIndex by remember(activeGroup?.name, isOpen) { mutableIntStateOf(0) }
    val pageCount = ((allChannels.size + maxPageCapacity - 1) / maxPageCapacity).coerceAtLeast(1)
    val safePage = pageIndex.coerceIn(0, pageCount - 1)
    val channels = remember(allChannels, safePage, maxPageCapacity) {
        val from = safePage * maxPageCapacity
        val to = (from + maxPageCapacity).coerceAtMost(allChannels.size)
        if (from < to) allChannels.subList(from, to) else emptyList()
    }
    // Keep the inner broadcast-wave ring 100% fixed to `groups` only so wave pills never shift when paging CS.
    val hasPagerPill = pageCount > 1
    val groupSlots = remember(groups.size, hasGroupRing, maxYDp) {
        if (hasGroupRing) buildRadialGroupSlots(groups.size, maxYDp) else emptyList()
    }
    val channelSlots = remember(channels.size, hasGroupRing, maxYDp, maxRadiusDp) {
        buildRadialChannelSlots(channels.size, hasGroupRing, maxYDp, maxRadiusDp)
    }
    val latestGroups by rememberUpdatedState(groups)
    val latestChannels by rememberUpdatedState(channels)
    val latestGroupSlots by rememberUpdatedState(groupSlots)
    val latestChannelSlots by rememberUpdatedState(channelSlots)
    val latestHasGroupRing by rememberUpdatedState(hasGroupRing)
    val latestHasPagerPill by rememberUpdatedState(hasPagerPill)
    val latestPageCount by rememberUpdatedState(pageCount)
    val latestOnOpenChange by rememberUpdatedState(onOpenChange)
    val latestOnGroupChange by rememberUpdatedState(onGroupChange)
    val latestOnSelectedChange by rememberUpdatedState(onSelectedIndexChange)
    val latestOnConfirm by rememberUpdatedState(onConfirm)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val expandProgress by animateFloatAsState(
        targetValue = if (isOpen) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "radialChannelFan",
    )
    val outerMaxRadiusDp = channelSlots.maxOfOrNull { it.radiusDp }
        ?: groupSlots.maxOfOrNull { it.radiusDp }
        ?: 124.dp
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = if (accent.luminance() > 0.55f) Color(0xFF141414) else Color.White
    // Short dwell-time guard (140ms) for the inner ring (broadcast wave & page switch) so fast pass-through swipes don't misfire.
    var pendingHoverGroup by remember { mutableStateOf<String?>(null) }
    var pendingPageTurn by remember { mutableStateOf(false) }
    LaunchedEffect(isOpen) {
        if (!isOpen) {
            pendingHoverGroup = null
            pendingPageTurn = false
        }
    }
    LaunchedEffect(pendingHoverGroup, isOpen) {
        val target = pendingHoverGroup
        if (isOpen && target != null && target != activeGroup?.name) {
            delay(140L)
            latestOnGroupChange(target)
        }
    }
    LaunchedEffect(pendingPageTurn, isOpen) {
        if (isOpen && pendingPageTurn && latestPageCount > 1) {
            delay(180L)
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            pageIndex = (pageIndex + 1) % latestPageCount
            pendingPageTurn = false
        }
    }

    Box(
        modifier = modifier.size(54.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Multi-ring concentric fan: inner ring = broadcast waves, outer rings = auto-fitted channels
        if (expandProgress > 0.01f && (channelSlots.isNotEmpty() || groupSlots.isNotEmpty())) {
            val outerPx = with(density) { (outerMaxRadiusDp * expandProgress).toPx() }
            Canvas(
                modifier = Modifier
                    .size(outerMaxRadiusDp * 2 + 120.dp)
                    .graphicsLayer { alpha = expandProgress },
            ) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val padPx = 36.dp.toPx()
                drawArc(
                    color = Color.Black.copy(alpha = 0.56f),
                    startAngle = 92f,
                    sweepAngle = 176f,
                    useCenter = true,
                    topLeft = Offset(cx - outerPx - padPx, cy - outerPx - padPx),
                    size = Size((outerPx + padPx) * 2f, (outerPx + padPx) * 2f),
                )
                val allRingRadii = (groupSlots.map { it.radiusDp } + channelSlots.map { it.radiusDp }).distinct()
                allRingRadii.forEach { rDp ->
                    val rPx = rDp.toPx() * expandProgress
                    drawArc(
                        color = Color.White.copy(alpha = 0.11f),
                        startAngle = 98f,
                        sweepAngle = 164f,
                        useCenter = false,
                        topLeft = Offset(cx - rPx, cy - rPx),
                        size = Size(rPx * 2f, rPx * 2f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
                    )
                }
                val aimedSlot = channelSlots.getOrNull(selectedIndex)
                if (aimedSlot != null) {
                    val rad = aimedSlot.angleDeg * (PI / 180.0)
                    val rPx = aimedSlot.radiusDp.toPx() * expandProgress
                    val tx = cx + (cos(rad) * rPx).toFloat()
                    val ty = cy + (sin(rad) * rPx).toFloat()
                    drawLine(
                        color = accent.copy(alpha = 0.9f),
                        start = Offset(cx, cy),
                        end = Offset(tx, ty),
                        strokeWidth = 2.5.dp.toPx(),
                    )
                }
            }

            // Innermost ring: fixed broadcast wave pills only (never shifted by pagination)
            groupSlots.forEach { slot ->
                val grp = groups.getOrNull(slot.index) ?: return@forEach
                val rad = slot.angleDeg * (PI / 180.0)
                val rPx = with(density) { (slot.radiusDp * expandProgress).toPx() }
                val ox = (cos(rad) * rPx).roundToInt()
                val oy = (sin(rad) * rPx).roundToInt()
                val isCurrentGroup = grp.name == activeGroup?.name
                val isHovering = grp.name == pendingHoverGroup && !isCurrentGroup
                val pillLabel = if (grp.name == "ピン留め") "ピン" else grp.name
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = when {
                        isCurrentGroup -> accent
                        isHovering -> Color(0xEB2A303D)
                        else -> Color(0xD91A1D24)
                    },
                    border = BorderStroke(
                        width = if (isCurrentGroup || isHovering) 1.5.dp else 1.dp,
                        color = when {
                            isCurrentGroup -> Color.White
                            isHovering -> accent
                            else -> Color.White.copy(alpha = 0.30f)
                        },
                    ),
                    shadowElevation = if (isCurrentGroup) 6.dp else 2.dp,
                    modifier = Modifier
                        .offset { IntOffset(ox, oy) }
                        .graphicsLayer {
                            alpha = expandProgress
                            scaleX = expandProgress
                            scaleY = expandProgress
                        },
                ) {
                    Text(
                        text = pillLabel,
                        color = if (isCurrentGroup) onAccent else Color.White,
                        fontSize = 11.sp,
                        fontWeight = if (isCurrentGroup) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }

            // Dedicated fixed pager pill directly below the trigger hub when >1 page (keeps inner wave ring stable)
            if (hasPagerPill) {
                val pagerY = with(density) { (68.dp * expandProgress).toPx().roundToInt() }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (pendingPageTurn) Color(0xEB2A303D) else Color(0xE6202530),
                    border = BorderStroke(
                        width = if (pendingPageTurn) 1.5.dp else 1.dp,
                        color = if (pendingPageTurn) accent else accent.copy(alpha = 0.65f),
                    ),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .offset { IntOffset(0, pagerY) }
                        .graphicsLayer {
                            alpha = expandProgress
                            scaleX = expandProgress
                            scaleY = expandProgress
                        },
                ) {
                    Text(
                        text = "${safePage + 1}/$pageCount ↻",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
            }

            // Outer 1-2 rings: channels of the currently selected broadcast wave
            channelSlots.forEach { slot ->
                val ch = channels[slot.index]
                val rad = slot.angleDeg * (PI / 180.0)
                val rPx = with(density) { (slot.radiusDp * expandProgress).toPx() }
                val ox = (cos(rad) * rPx).roundToInt()
                val oy = (sin(rad) * rPx).roundToInt()
                val active = slot.index == selectedIndex
                val bubbleScale by animateFloatAsState(
                    targetValue = if (active) 1.20f else 1f,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium),
                    label = "fanBubbleScale",
                )
                val tileShape = RoundedCornerShape(6.dp)
                val tileWidth = if (ch.isEpisode) 54.dp else 48.dp
                val tileHeight = if (ch.isEpisode) 30.dp else 28.dp
                Box(
                    modifier = Modifier
                        .offset { IntOffset(ox, oy) }
                        .graphicsLayer {
                            alpha = expandProgress
                            scaleX = bubbleScale * expandProgress
                            scaleY = bubbleScale * expandProgress
                        }
                        .size(tileWidth, tileHeight)
                        .clip(tileShape)
                        .background(Color(0xD6121419))
                        .then(
                            when {
                                active -> Modifier.border(2.dp, accent, tileShape)
                                ch.isCurrent -> Modifier.border(1.5.dp, Color.White.copy(alpha = 0.7f), tileShape)
                                else -> Modifier
                            },
                        ),
                ) {
                    if (ch.isEpisode) {
                        if (ch.logoUrl.isNotBlank()) {
                            AsyncImage(
                                model = ch.logoUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = ch.channelNumber,
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                    } else {
                        ChannelLogoBox(
                            logoUrl = ch.logoUrl,
                            isIptv = ch.isIptv,
                            fallbackText = ch.channelNumber.ifBlank { ch.name.take(3) },
                            width = tileWidth,
                            height = tileHeight,
                            cornerRadius = 0.dp,
                        )
                    }
                    if (ch.progress != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .background(Color.Black.copy(alpha = 0.45f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(ch.progress.coerceIn(0f, 1f))
                                    .background(accent),
                            )
                        }
                    }
                }
            }
        }

        // Trigger hub with Honorebi outline icon (press & hold -> inner ring wave -> outer ring channel -> release)
        Surface(
            shape = RoundedCornerShape(27.dp),
            color = if (isOpen) accent.copy(alpha = 0.35f) else Color.Black.copy(alpha = 0.45f),
            border = BorderStroke(1.2.dp, if (isOpen) accent else Color.White.copy(alpha = 0.35f)),
            modifier = Modifier
                .size(54.dp)
                .pointerInput(Unit) {
                    val cancelRadiusPx = 42.dp.toPx()
                    val groupOuterBoundaryPx = 128.dp.toPx()
                    val snapMaxPx = 56.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        down.consume()
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        latestOnOpenChange(true)
                        var currentSel = -1
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    pendingHoverGroup = null
                                    pendingPageTurn = false
                                    val list = latestChannels
                                    if (currentSel in list.indices) {
                                        latestOnConfirm(list[currentSel])
                                    } else {
                                        latestOnOpenChange(false)
                                    }
                                    break
                                }
                                change.consume()
                                val dx = change.position.x - cx
                                val dy = change.position.y - cy
                                val dist = sqrt(dx * dx + dy * dy)
                                val pagerCenterY = 68.dp.toPx()
                                val inDedicatedPager = latestHasPagerPill &&
                                    abs(dx) <= 44.dp.toPx() &&
                                    abs(dy - pagerCenterY) <= 32.dp.toPx()
                                if (inDedicatedPager) {
                                    pendingHoverGroup = null
                                    pendingPageTurn = true
                                    if (currentSel != -1) {
                                        currentSel = -1
                                        latestOnSelectedChange(-1, null)
                                    }
                                } else if (dist < cancelRadiusPx || dx > 20f) {
                                    pendingHoverGroup = null
                                    pendingPageTurn = false
                                    if (currentSel != -1) {
                                        currentSel = -1
                                        latestOnSelectedChange(-1, null)
                                    }
                                } else if (latestHasGroupRing && dist <= groupOuterBoundaryPx) {
                                    // Inner ring: fixed broadcast wave pills only; 140ms dwell debounce prevents pass-through misfires.
                                    pendingPageTurn = false
                                    val gSlots = latestGroupSlots
                                    var bestSlotIdx = -1
                                    var bestDist = Float.MAX_VALUE
                                    for (slot in gSlots) {
                                        val rad = slot.angleDeg * (PI / 180.0)
                                        val rPx = slot.radiusDp.toPx()
                                        val sx = (cos(rad) * rPx).toFloat()
                                        val sy = (sin(rad) * rPx).toFloat()
                                        val d = sqrt((dx - sx) * (dx - sx) + (dy - sy) * (dy - sy))
                                        if (d < bestDist) {
                                            bestDist = d
                                            bestSlotIdx = slot.index
                                        }
                                    }
                                    pendingHoverGroup = if (bestSlotIdx in latestGroups.indices && bestDist <= 64.dp.toPx()) {
                                        latestGroups[bestSlotIdx].name
                                    } else {
                                        null
                                    }
                                    if (currentSel != -1) {
                                        currentSel = -1
                                        latestOnSelectedChange(-1, null)
                                    }
                                } else {
                                    pendingHoverGroup = null
                                    pendingPageTurn = false
                                    // Outer ring(s): select nearest channel tile
                                    val cSlots = latestChannelSlots
                                    var bestIdx = -1
                                    var bestDist = Float.MAX_VALUE
                                    for (slot in cSlots) {
                                        val rad = slot.angleDeg * (PI / 180.0)
                                        val rPx = slot.radiusDp.toPx()
                                        val sx = (cos(rad) * rPx).toFloat()
                                        val sy = (sin(rad) * rPx).toFloat()
                                        val d = sqrt((dx - sx) * (dx - sx) + (dy - sy) * (dy - sy))
                                        if (d < bestDist) {
                                            bestDist = d
                                            bestIdx = slot.index
                                        }
                                    }
                                    val nextSel = if (bestDist <= snapMaxPx) bestIdx else -1
                                    if (nextSel != currentSel) {
                                        currentSel = nextSel
                                        latestOnSelectedChange(nextSel, latestChannels.getOrNull(nextSel))
                                    }
                                }
                            }
                        } catch (_: Throwable) {
                            latestOnOpenChange(false)
                        }
                    }
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.ic_honorebi_outline),
                    contentDescription = stringResource(R.string.video_info_channel),
                    tint = Color.White,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
    }
}

@Composable
private fun FullscreenClockText(modifier: Modifier = Modifier) {
    var nowText by remember { mutableStateOf(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))) }
    LaunchedEffect(Unit) {
        while (true) {
            nowText = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
            delay(15_000L)
        }
    }
    Text(
        nowText,
        modifier = modifier,
        color = Color.White.copy(alpha = 0.9f),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun FastForwardPill() {
    val transition = rememberInfiniteTransition(label = "ff")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750, easing = LinearEasing), RepeatMode.Restart),
        label = "ffPhase",
    )
    Row(
        Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.Black.copy(alpha = .76f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("2.0x ", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        repeat(3) { idx ->
            val alpha = ((phase * 3f - idx + 3f) % 3f).let { if (it < 1f) 1f else 0.35f }
            Text("▶", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary.copy(alpha = alpha))
        }
    }
}

@Composable
private fun SkipSideOverlay(
    visible: Boolean,
    forward: Boolean,
    seconds: Int,
    modifier: Modifier = Modifier,
) {
    val shape = if (forward) {
        RoundedCornerShape(topStart = 140.dp, bottomStart = 140.dp)
    } else {
        RoundedCornerShape(topEnd = 140.dp, bottomEnd = 140.dp)
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(110)) + scaleIn(tween(140), initialScale = 0.9f),
        exit = fadeOut(tween(220)) + scaleOut(tween(220), targetScale = 0.95f),
        modifier = modifier,
    ) {
        val transition = rememberInfiniteTransition(label = "skipWave")
        val wave by transition.animateFloat(
            initialValue = 0f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Restart),
            label = "skipPhase",
        )
        val popScale by animateFloatAsState(
            targetValue = if (seconds != 0) 1f else 0.85f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
            label = "skipPop",
        )
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(Color.White.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.graphicsLayer { scaleX = popScale; scaleY = popScale },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    val order = if (forward) listOf(0, 1, 2) else listOf(2, 1, 0)
                    order.forEach { step ->
                        val alpha = (1f - abs(wave - step).coerceAtMost(1f)).coerceIn(0.3f, 1f)
                        Text(
                            if (forward) "›" else "‹",
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White.copy(alpha = alpha),
                        )
                    }
                }
                Text(
                    if (forward) "+${abs(seconds)}s" else "-${abs(seconds)}s",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun PlaybackProgress(
    timeline: LiveProgramTimeline?,
    duration: Long,
    position: () -> Long,
    modifier: Modifier = Modifier,
) {
    if (timeline == null && duration <= 0L) return
    val latestPosition by rememberUpdatedState(position)
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(timeline, duration) {
        while (true) {
            progress = if (timeline != null) timeline.positionMs(Instant.now()).toFloat() / timeline.durationMs
                else (latestPosition().toFloat() / duration).coerceIn(0f, 1f)
            delay(if (timeline != null) 5000L else 500L)
        }
    }
    LinearProgressIndicator(progress = { progress }, modifier = modifier.fillMaxWidth().height(3.dp),
        trackColor = Color.White.copy(alpha = .32f))
}

@Composable
private fun Control(
    icon: ImageVector,
    @StringRes label: Int,
    action: () -> Unit,
    active: Boolean = true,
    iconSize: Dp = 20.dp,
    buttonSize: Dp = 38.dp,
    modifier: Modifier = Modifier,
) {
    IconButton(onClick = action, modifier = modifier.size(buttonSize)) {
        Icon(
            icon,
            stringResource(label),
            modifier = Modifier.size(iconSize),
            tint = if (active) Color.White else Color.White.copy(alpha = 0.42f),
        )
    }
}

@Composable
private fun RowScope.SeekBar(
    duration: Long,
    position: () -> Long,
    externalPreviewMs: Long?,
    seek: (Long) -> Unit,
    onDrag: (Boolean) -> Unit,
    fullScreen: Boolean = false,
) {
    val latestPosition by rememberUpdatedState(position)
    val latestSeek by rememberUpdatedState(seek)
    val latestOnDrag by rememberUpdatedState(onDrag)
    var current by remember(duration) { mutableLongStateOf(position()) }
    var dragMs by remember(duration) { mutableStateOf<Long?>(null) }
    var pendingSeekMs by remember(duration) { mutableStateOf<Long?>(null) }
    var isBarDragging by remember { mutableStateOf(false) }

    LaunchedEffect(duration) {
        while (true) {
            val pos = latestPosition()
            current = pos
            val pending = pendingSeekMs
            if (pending != null && abs(pos - pending) <= 1500L) {
                pendingSeekMs = null
            }
            delay(250L)
        }
    }
    LaunchedEffect(pendingSeekMs) {
        if (pendingSeekMs != null) {
            delay(1500L)
            pendingSeekMs = null
        }
    }

    val displayedMs = dragMs ?: externalPreviewMs ?: pendingSeekMs ?: current
    val fraction = if (duration > 0L) (displayedMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
    val active = isBarDragging || externalPreviewMs != null
    val trackHeight by animateDpAsState(
        when {
            fullScreen && active -> 9.dp
            fullScreen -> 5.dp
            active -> 7.dp
            else -> 4.dp
        },
        spring(stiffness = Spring.StiffnessMedium),
        label = "trackH",
    )
    val thumbRadius by animateDpAsState(
        when {
            fullScreen && active -> 11.dp
            fullScreen -> 8.dp
            active -> 8.dp
            else -> 6.dp
        },
        spring(stiffness = Spring.StiffnessMedium),
        label = "thumbR",
    )
    val activeColor = MaterialTheme.colorScheme.primary
    val timeStyle = if (fullScreen) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.labelSmall

    Text(clock(displayedMs), color = Color.White, style = timeStyle)
    Box(
        modifier = Modifier
            .weight(1f)
            .height(if (fullScreen) 52.dp else 44.dp)
            .padding(horizontal = if (fullScreen) 12.dp else 8.dp)
            .pointerInput(duration) {
                if (duration <= 0L) return@pointerInput
                detectTapGestures { offset ->
                    val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val target = (ratio * duration).toLong()
                    pendingSeekMs = target
                    current = target
                    latestSeek(target)
                }
            }
            .pointerInput(duration) {
                if (duration <= 0L) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isBarDragging = true
                        latestOnDrag(true)
                        val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        dragMs = (ratio * duration).toLong()
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val ratio = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        dragMs = (ratio * duration).toLong()
                    },
                    onDragCancel = {
                        dragMs = null
                        isBarDragging = false
                        latestOnDrag(false)
                    },
                    onDragEnd = {
                        val target = dragMs
                        dragMs = null
                        isBarDragging = false
                        latestOnDrag(false)
                        if (target != null) {
                            pendingSeekMs = target
                            current = target
                            latestSeek(target)
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val cy = size.height / 2f
            val h = trackHeight.toPx()
            val r = h / 2f
            val fillW = (size.width * fraction).coerceIn(0f, size.width)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.28f),
                topLeft = Offset(0f, cy - r),
                size = Size(size.width, h),
                cornerRadius = CornerRadius(r, r),
            )
            if (fillW > 0f) {
                drawRoundRect(
                    color = activeColor,
                    topLeft = Offset(0f, cy - r),
                    size = Size(fillW, h),
                    cornerRadius = CornerRadius(r, r),
                )
            }
            drawCircle(
                color = Color.White,
                radius = thumbRadius.toPx(),
                center = Offset(fillW.coerceIn(thumbRadius.toPx(), (size.width - thumbRadius.toPx()).coerceAtLeast(thumbRadius.toPx())), cy),
            )
        }
    }
    Text(clock(duration), color = Color.White, style = timeStyle)
}

internal fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000L
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}
