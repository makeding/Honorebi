package moe.huggy.honorebi.ui.display

import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.beeregg2001.komorebi.R
import kotlin.math.abs
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.huggy.honorebi.media.PlaybackAudioOutput
import moe.huggy.honorebi.ui.input.RemoteInputDispatcher
import moe.huggy.honorebi.ui.input.RemoteKey

private const val REMOTE_IDLE_MS = 15_000L

@RequiresApi(Build.VERSION_CODES.O)
@Composable
internal fun PhoneRemote(name: String, input: RemoteInputDispatcher?, audio: PlaybackAudioOutput, onDisconnect: () -> Unit) {
    RemoteStatusBar()
    var gestures by rememberSaveable { mutableStateOf(false) }
    var blank by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(false) }
    var audioMenuOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var timeout by remember { mutableStateOf<Job?>(null) }
    fun restartTimeout() {
        timeout?.cancel()
        if (resumed && input != null && !audioMenuOpen) {
            timeout = scope.launch {
                delay(REMOTE_IDLE_MS)
                blank = true
            }
        }
    }
    val devices = rememberMediaOutputs(audio)
    val view = LocalView.current
    LifecycleResumeEffect(input, view) {
        val keepScreenOn = view.keepScreenOn
        if (input != null) view.keepScreenOn = true
        resumed = true
        restartTimeout()
        onPauseOrDispose {
            resumed = false
            timeout?.cancel()
            view.keepScreenOn = keepScreenOn
            input?.cancel()
            blank = false
        }
    }
    BackHandler {
        if (blank) blank = false else input?.tap(RemoteKey.BACK)
        restartTimeout()
    }
    if (blank) {
        BlankPhoneScreen {
            blank = false
            restartTimeout()
        }
        return
    }
    Column(
        Modifier.fillMaxSize()
            .pointerInput(input) {
                // Observe before the D-pad, touchpad and scroll handlers consume the gesture.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    timeout?.cancel()
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                        } while (event.changes.any { it.pressed })
                    } finally {
                        restartTimeout()
                    }
                }
            }
            .safeDrawingPadding().padding(horizontal = 16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(Icons.Default.Tv, null, tint = MaterialTheme.colorScheme.primary)
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            AudioOutputMenu(audio, devices, audioMenuOpen) {
                audioMenuOpen = it
                restartTimeout()
            }
            TextButton(onClick = onDisconnect) { Text(stringResource(R.string.output_disconnect)) }
        }
        if (input == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.output_waiting), textAlign = TextAlign.Center)
            }
            return@Column
        }
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val wide = maxWidth >= 520.dp && maxWidth > maxHeight
            val pad = if (wide) (maxHeight - 12.dp).coerceIn(168.dp, 320.dp)
                else minOf(maxWidth, (maxHeight - 284.dp).coerceIn(192.dp, 320.dp))
            val switchMode: (Boolean) -> Unit = {
                input.cancel()
                gestures = it
            }
            if (wide) {
                Row(Modifier.widthIn(max = 800.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        ControlPad(input, gestures, Modifier.size(pad))
                    }
                    Column(Modifier.weight(1f).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ModeSwitch(gestures, switchMode)
                        RemoteActions(input)
                    }
                }
            } else {
                Column(
                    Modifier.widthIn(max = 420.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    ModeSwitch(gestures, switchMode)
                    ControlPad(input, gestures, Modifier.size(pad))
                    RemoteActions(input)
                }
            }
        }
    }
}

@Composable
private fun BlankPhoneScreen(onWake: () -> Unit) {
    val window = checkNotNull(LocalActivity.current).window
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val behavior = bars.systemBarsBehavior
        val brightness = window.attributes.screenBrightness
        window.attributes = window.attributes.apply {
            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF
        }
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            bars.systemBarsBehavior = behavior
            bars.show(WindowInsetsCompat.Type.systemBars())
            window.attributes = window.attributes.apply { screenBrightness = brightness }
        }
    }
    val wake = stringResource(R.string.output_wake_phone)
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .semantics { contentDescription = wake }
            .clickable(interactionSource = null, indication = null, onClick = onWake),
    )
}

@Suppress("DEPRECATION")
@RequiresApi(Build.VERSION_CODES.O)
@Composable
private fun RemoteStatusBar() {
    val window = LocalActivity.current?.window ?: return
    val darkIcons = MaterialTheme.colorScheme.background.luminance() > 0.5f
    DisposableEffect(window, darkIcons) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val previousColor = window.statusBarColor
        val previousContrast = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && window.isStatusBarContrastEnforced
        val previousIcons = bars.isAppearanceLightStatusBars
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isStatusBarContrastEnforced = false
        bars.isAppearanceLightStatusBars = darkIcons
        onDispose {
            bars.isAppearanceLightStatusBars = previousIcons
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isStatusBarContrastEnforced = previousContrast
            window.statusBarColor = previousColor
            WindowCompat.setDecorFitsSystemWindows(window, true)
        }
    }
}

@Composable
private fun ModeSwitch(gestures: Boolean, onSelect: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(selected = !gestures, onClick = { onSelect(false) },
            shape = SegmentedButtonDefaults.itemShape(0, 2)) {
            Text(stringResource(R.string.output_dpad))
        }
        SegmentedButton(selected = gestures, onClick = { onSelect(true) },
            shape = SegmentedButtonDefaults.itemShape(1, 2)) {
            Text(stringResource(R.string.output_touchpad))
        }
    }
}

@Composable
private fun ControlPad(input: RemoteInputDispatcher, gestures: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    if (gestures) {
        Box(
            modifier.clip(RoundedCornerShape(32.dp)).background(colors.surfaceVariant)
                .semantics { onClick { input.tap(RemoteKey.CONFIRM); true } }
                .touchpad(input),
            contentAlignment = Alignment.Center,
        ) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.Swipe, null, Modifier.size(36.dp), tint = colors.primary)
                Text(stringResource(R.string.output_touch_hint), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
    } else {
        BoxWithConstraints(modifier.background(colors.surfaceVariant, CircleShape)) {
            val button = Modifier.size(maxWidth / 3)
            RemoteButton(input, RemoteKey.UP, Icons.Default.KeyboardArrowUp, R.string.output_up, button.align(Alignment.TopCenter))
            RemoteButton(input, RemoteKey.LEFT, Icons.Default.KeyboardArrowLeft, R.string.output_left, button.align(Alignment.CenterStart))
            RemoteButton(input, RemoteKey.CONFIRM, Icons.Default.Check, R.string.epg_confirm, button.align(Alignment.Center))
            RemoteButton(input, RemoteKey.RIGHT, Icons.Default.KeyboardArrowRight, R.string.output_right, button.align(Alignment.CenterEnd))
            RemoteButton(input, RemoteKey.DOWN, Icons.Default.KeyboardArrowDown, R.string.output_down, button.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun RemoteActions(input: RemoteInputDispatcher) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val key = Modifier.weight(1f).height(54.dp)
        RemoteButton(input, RemoteKey.BACK, Icons.AutoMirrored.Filled.ArrowBack, R.string.epg_back, key)
        RemoteButton(input, RemoteKey.MENU, Icons.Default.Menu, R.string.output_menu, key)
        RemoteButton(input, RemoteKey.GUIDE, Icons.Default.CalendarViewWeek, R.string.output_guide, key)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val key = Modifier.weight(1f).height(54.dp)
        RemoteButton(input, RemoteKey.CHANNEL_DOWN, Icons.Default.KeyboardDoubleArrowDown, R.string.output_ch_down, key)
        RemoteButton(input, RemoteKey.REWIND, Icons.Default.FastRewind, R.string.video_rewind, key)
        RemoteButton(input, RemoteKey.PLAY_PAUSE, Icons.Default.PlayArrow, R.string.output_play_pause, key)
        RemoteButton(input, RemoteKey.FAST_FORWARD, Icons.Default.FastForward, R.string.video_fast_forward, key)
        RemoteButton(input, RemoteKey.CHANNEL_UP, Icons.Default.KeyboardDoubleArrowUp, R.string.output_ch_up, key)
    }
}

@Composable
private fun RemoteButton(
    input: RemoteInputDispatcher,
    key: RemoteKey,
    icon: ImageVector,
    label: Int,
    modifier: Modifier,
) {
    var pressed by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val primary = key == RemoteKey.CONFIRM
    val direction = key == RemoteKey.UP || key == RemoteKey.DOWN || key == RemoteKey.LEFT || key == RemoteKey.RIGHT
    val background = when {
        pressed -> colors.primary.copy(alpha = 0.7f)
        primary -> colors.primary
        direction -> androidx.compose.ui.graphics.Color.Transparent
        else -> colors.surfaceVariant
    }
    Box(
        modifier.clip(CircleShape).background(background)
            .semantics { role = Role.Button; onClick { input.tap(key); true } }
            .pointerInput(input, key) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                    pressed = true
                    input.press(key)
                    try {
                        val up = waitForUpOrCancellation()
                        if (up != null) {
                            up.consume()
                            input.release(key)
                            pressed = false
                        }
                    } finally {
                        if (pressed) input.cancel()
                        pressed = false
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, stringResource(label), Modifier.size(if (primary || direction) 32.dp else 24.dp),
            tint = if (primary || pressed) colors.onPrimary else colors.onSurface)
    }
}

/** Gestures produce discrete D-pad steps, not mouse coordinates on the other display. */
private fun Modifier.touchpad(input: RemoteInputDispatcher): Modifier = pointerInput(input) {
    val step = 36.dp.toPx()
    awaitEachGesture {
        val first = awaitFirstDown()
        first.consume()
        var origin = first.position
        var moved = false
        val finished = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            while (true) {
                val change = awaitPointerEvent().changes.first { it.id == first.id }
                if (change.isConsumed) return@withTimeoutOrNull true
                if (!change.pressed) {
                    change.consume()
                    input.tap(RemoteKey.CONFIRM)
                    return@withTimeoutOrNull true
                }
                if ((change.position - origin).getDistance() >= viewConfiguration.touchSlop) {
                    moved = true
                    break
                }
            }
            false
        }
        if (finished == true) return@awaitEachGesture
        if (!moved) {
            input.press(RemoteKey.CONFIRM)
            try {
                if (waitForUpOrCancellation() != null) input.release(RemoteKey.CONFIRM)
            } finally {
                input.cancel()
            }
            return@awaitEachGesture
        }
        do {
            val change = currentEvent.changes.first { it.id == first.id }
            if (change.isConsumed || !change.pressed) break
            change.consume()
            val delta = change.position - origin
            if (maxOf(abs(delta.x), abs(delta.y)) >= step) {
                val key = when {
                    abs(delta.x) > abs(delta.y) -> if (delta.x > 0) RemoteKey.RIGHT else RemoteKey.LEFT
                    else -> if (delta.y > 0) RemoteKey.DOWN else RemoteKey.UP
                }
                input.tap(key)
                origin = change.position
            }
            awaitPointerEvent()
        } while (true)
    }
}
