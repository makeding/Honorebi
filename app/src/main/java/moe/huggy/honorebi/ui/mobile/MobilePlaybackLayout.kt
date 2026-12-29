package moe.huggy.honorebi.ui.mobile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.beeregg2001.komorebi.ui.live.logoUrlFor
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import com.beeregg2001.komorebi.ui.live.LiveProgramTimeline
import com.beeregg2001.komorebi.viewmodel.ChannelViewModel
import moe.huggy.honorebi.ui.player.PlayerPresentationState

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
    player: @Composable () -> Unit,
) {
    val stations = remember(grouped) { grouped.values.flatten().distinctBy { it.id } }
    val target = playback.session.renderPlaybackTarget
    val live = (target as? PlaybackTarget.Live)?.channel
    val channel = stations.firstOrNull { it.id == live?.id } ?: live
    val program = (target as? PlaybackTarget.Recorded)?.program
    val view = LocalView.current
    val window = LocalActivity.current?.window
    val layoutDirection = LocalLayoutDirection.current
    val audio = target is PlaybackTarget.JellyfinAudio
    val mini = playback.isMiniPlayerMode && !osPip
    val logos by channels.channelLogoUrls.collectAsStateWithLifecycle()
    val watch = remember(channel?.id, program?.id, target::class) { MobileWatchState() }
    val panel = remember(target::class) { MobilePanelState() }
    val timeline = remember(channel?.programPresent) { LiveProgramTimeline.from(channel?.programPresent) }
    // PiP also resizes the Activity. Keep explicit choices in the two app layouts independent.
    var wideExpanded by remember { mutableStateOf(true) }
    var tallExpanded by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscapePhone = maxWidth > maxHeight && maxHeight < 600.dp
        val expanded = if (landscapePhone) wideExpanded else tallExpanded
        fun setExpanded(value: Boolean) {
            if (landscapePhone) wideExpanded = value else tallExpanded = value
        }
        val full = !mini && (audio || expanded || osPip)
        val split = !full && !mini && maxWidth >= 840.dp
        val inset = WindowInsets.safeDrawing.asPaddingValues()
        val top = inset.calculateTopPadding()
        val bottom = inset.calculateBottomPadding()
        val bodyWidth = maxWidth - inset.calculateLeftPadding(layoutDirection) - inset.calculateRightPadding(layoutDirection)
        val bodyHeight = maxHeight - top - bottom
        val width = when {
            audio -> bodyWidth
            full -> maxWidth
            mini -> minOf(bodyWidth - 24.dp, (bodyWidth * .55f).coerceIn(192.dp, 244.dp))
            split -> bodyWidth * .60f
            else -> bodyWidth
        }
        val height = when {
            audio && mini -> 76.dp
            full -> maxHeight
            mini -> width * 9 / 16
            else -> minOf(width * 9 / 16, bodyHeight * if (split) .85f else .56f)
        }
        val videoHeight = minOf(height, width * 9 / 16)
        val fontSize = (videoHeight * .065f).coerceIn(7.dp, 26.dp)
        val mode = MobilePlayerMode(
            commentBasePx = with(LocalDensity.current) { fontSize.toPx() },
            cast = cast, watch = watch, timeline = timeline,
            logo = channel?.let { logos.logoUrlFor(it) }.orEmpty(),
            fullScreen = full, mini = mini, osPip = osPip,
            toggleFullScreen = { setExpanded(!expanded) },
            minimize = { playback.enterMiniPlayer() },
            expand = playback::exitMiniPlayer,
            close = { playback.leavePlayback() },
        )
        BackHandler(!osPip) {
            when {
                mini -> mode.close()
                full && !audio -> setExpanded(false)
                else -> mode.minimize()
            }
        }
        DisposableEffect(view, window, full, audio, osPip) {
            val bars = window?.let { WindowCompat.getInsetsController(it, view) }
            val previous = bars?.systemBarsBehavior
            if (full && !audio && !osPip) {
                bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                bars?.hide(WindowInsetsCompat.Type.systemBars())
            }
            onDispose {
                if (full && !audio && !osPip) {
                    bars?.show(WindowInsetsCompat.Type.systemBars())
                    if (previous != null) bars.systemBarsBehavior = previous
                }
            }
        }
        if (!mini) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        if (!full && !mini) {
            val panelModifier = Modifier.fillMaxSize().padding(inset).padding(
                start = if (split) width else 0.dp,
                top = if (split) 0.dp else height,
            )
            MobileWatchPanel(
                panelModifier, panel, watch, target, channel, grouped, logos, timeFormat,
                canReserve, playback, onRecording,
            )
        }
        // Always one composition site for the media host, even during rotation and PiP.
        val placement = when {
            audio && mini -> Modifier.align(Alignment.BottomCenter).padding(inset).padding(bottom = if (maxWidth < 600.dp) 80.dp else 0.dp)
            audio -> Modifier.fillMaxSize().padding(inset)
            full -> Modifier.fillMaxSize()
            mini -> Modifier.align(Alignment.BottomEnd).padding(inset)
                .padding(end = 12.dp, bottom = if (maxWidth < 600.dp) 92.dp else 12.dp)
            split -> Modifier.align(Alignment.CenterStart).padding(inset)
            else -> Modifier.align(Alignment.TopStart).padding(inset)
        }
        Box(placement.size(width, height).background(Color.Black)
            .then(if (full && !audio) Modifier else Modifier.consumeWindowInsets(inset))) {
            CompositionLocalProvider(LocalMobilePlayer provides mode) { player() }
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
