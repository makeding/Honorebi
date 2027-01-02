package moe.huggy.honorebi.ui.display

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.theme.AppTheme
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.delay
import moe.huggy.honorebi.ui.mobile.MobileTheme

internal val LocalOpenExternalDisplay = staticCompositionLocalOf<(() -> Unit)?> { null }

internal data class ExternalDisplayCastController(
    val displayName: String,
    val onOpen: (com.beeregg2001.komorebi.navigation.PlaybackOpenRequest) -> Unit,
    val onHandoff: (ExternalPlaybackSnapshot) -> Unit,
    val onSwitchToRemote: () -> Unit,
    val onDisconnect: () -> Unit,
)

internal val LocalExternalDisplayCast = staticCompositionLocalOf<ExternalDisplayCastController?> { null }

internal data class OutputDisplay(val id: Int, val name: String)

private const val OUTPUT_START_TIMEOUT_MS = 5_000L
internal const val EXTERNAL_HANDOFF_GRACE_MS = 1_500L
internal const val EXTERNAL_HANDOFF_AUTO_DISMISS_MS = 20_000L

internal fun DisplayManager.externalDisplays(): List<OutputDisplay> =
    getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        .filter { it.displayId != Display.DEFAULT_DISPLAY && it.flags and Display.FLAG_PRIVATE == 0 && it.isValid }
        .map { OutputDisplay(it.displayId, it.name) }

@RequiresApi(Build.VERSION_CODES.O)
@Suppress("DEPRECATION")
internal fun Activity.tvLaunchOptions(display: Display): ActivityOptions {
    val options = ActivityOptions.makeBasic().setLaunchDisplayId(display.displayId)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        packageManager.hasSystemFeature(PackageManager.FEATURE_FREEFORM_WINDOW_MANAGEMENT)
    ) {
        val size = Point()
        display.getRealSize(size)
        options.setLaunchBounds(Rect(0, 0, size.x, size.y))
    }
    return options
}

@RequiresApi(Build.VERSION_CODES.O)
internal fun Activity.launchTvOutput(display: OutputDisplay) {
    val session = ExternalDisplaySession
    val output = session.begin(display.id, display.name)
    val intent = ExternalTvActivity.launchIntent(this, output)
    val target = getSystemService(DisplayManager::class.java).getDisplay(display.id)
    if (target == null || !packageManager.hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS)) {
        session.end(output, failed = true)
        return
    }
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            !getSystemService(ActivityManager::class.java).isActivityStartAllowedOnDisplay(this, display.id, intent)
        ) {
            session.end(output, failed = true)
            return
        }
        output.updateModes(target)
        startActivity(intent, tvLaunchOptions(target).toBundle())
    } catch (_: SecurityException) {
        session.end(output, failed = true)
    } catch (_: IllegalArgumentException) {
        // The monitor can be removed between the policy check and startActivity.
        session.end(output, failed = true)
    }
}

internal object ExternalDisplayPrefs {
    private const val PREFS_NAME = "honorebi_external_display"
    private const val KEY_AUTO_LAUNCH = "auto_launch"

    fun isAutoLaunch(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_AUTO_LAUNCH, false)

    fun setAutoLaunch(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_LAUNCH, enabled)
            .apply()
    }
}

@Composable
internal fun MobileDisplayHost(promptBlocked: Boolean, content: @Composable () -> Unit) {
    val activity = LocalActivity.current
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || activity == null ||
        activity.hostDisplayId() != Display.DEFAULT_DISPLAY
    ) {
        content()
        return
    }
    val manager = remember(activity) { activity.getSystemService(DisplayManager::class.java) }
    val session = ExternalDisplaySession
    var monitors by remember(manager) { mutableStateOf(manager.externalDisplays()) }
    var acknowledged by rememberSaveable { mutableStateOf<Int?>(null) }
    DisposableEffect(manager, activity) {
        fun refresh() {
            monitors = manager.externalDisplays()
            if (monitors.none { it.id == acknowledged }) acknowledged = null
            session.current?.let { active ->
                val display = manager.getDisplay(active.displayId)
                if (display == null || monitors.none { it.id == active.displayId }) {
                    session.end(active, ExternalDisplayEndReason.UNPLUGGED)
                } else {
                    active.updateModes(display)
                }
            }
            if (monitors.isEmpty()) session.dismissFailure()
        }
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = refresh()
            override fun onDisplayRemoved(displayId: Int) = refresh()
            override fun onDisplayChanged(displayId: Int) = refresh()
        }
        manager.registerDisplayListener(listener, null)
        refresh()
        onDispose {
            manager.unregisterDisplayListener(listener)
            if (!activity.isChangingConfigurations) session.current?.let { session.end(it) }
        }
    }

    val state = rememberSaveableStateHolder()
    val active = session.current
    val rawPendingHandoff = session.rawPendingPhoneHandoff
    var visiblePhoneHandoff by remember { mutableStateOf<PendingPhoneHandoff?>(null) }
    LaunchedEffect(rawPendingHandoff, active, monitors.isEmpty()) {
        if (rawPendingHandoff == null || active != null || monitors.isNotEmpty()) {
            visiblePhoneHandoff = null
            return@LaunchedEffect
        }
        // Grace period absorbs brief cable contact bounce before showing the gentle resume bar.
        delay(EXTERNAL_HANDOFF_GRACE_MS)
        visiblePhoneHandoff = rawPendingHandoff
        delay(EXTERNAL_HANDOFF_AUTO_DISMISS_MS)
        if (session.rawPendingPhoneHandoff?.generation == rawPendingHandoff.generation) {
            session.dismissPhoneHandoff()
        }
    }
    val handoffController = remember(visiblePhoneHandoff) {
        ExternalDisplayHandoffController(
            pendingPhoneHandoff = visiblePhoneHandoff,
            consumePhoneHandoff = session::consumePhoneHandoff,
            dismissPhoneHandoff = session::dismissPhoneHandoff,
        )
    }
    var externalCastMode by rememberSaveable(active?.generation) { mutableStateOf(false) }
    if (active != null && active.restoreTask != null) {
        if (externalCastMode) {
            val controller = remember(active) {
                ExternalDisplayCastController(
                    displayName = active.name,
                    onOpen = active::open,
                    onHandoff = active::handoff,
                    onSwitchToRemote = { externalCastMode = false },
                    onDisconnect = {
                        externalCastMode = false
                        session.end(active, ExternalDisplayEndReason.MANUAL)
                    },
                )
            }
            CompositionLocalProvider(
                LocalExternalDisplayCast provides controller,
                LocalExternalDisplayHandoff provides null,
            ) {
                state.SaveableStateProvider("phone", content)
            }
        } else {
            PhoneRemote(
                output = active,
                onDisconnect = { session.end(active, ExternalDisplayEndReason.MANUAL) },
                onSwitchToCastMode = { externalCastMode = true },
            )
        }
        return
    }

    // DisplayManager orders presentation displays by preference.
    val display = monitors.firstOrNull()
    val theme = KomorebiTheme.theme
    val needsPhoneTask = Build.VERSION.SDK_INT >= 37 && session.hasHostedTask
    val open = display?.let { target ->
        {
            acknowledged = target.id
            if (needsPhoneTask) {
                ExternalDisplayPromptActivity.show(activity, target, theme, session.launchFailed)
                session.dismissFailure()
            } else {
                activity.launchTvOutput(target)
            }
        }
    }
    CompositionLocalProvider(
        LocalOpenExternalDisplay provides open,
        LocalExternalDisplayHandoff provides handoffController,
    ) {
        state.SaveableStateProvider("mobile") { content() }
    }
    if (active != null) {
        // A blocked cross-display start can return normally without creating an Activity.
        // Only onStart attaching the dispatcher acknowledges the launch.
        LaunchedEffect(active) {
            delay(OUTPUT_START_TIMEOUT_MS)
            if (active.restoreTask == null) session.end(active, failed = true)
        }
        val cancel = { session.end(active) }
        AlertDialog(
            onDismissRequest = cancel,
            title = { Text(active.name) },
            text = { CircularProgressIndicator() },
            confirmButton = {
                TextButton(onClick = cancel) { Text(stringResource(R.string.mobile_keep_touch_mode)) }
            },
        )
        return
    }
    if (display == null || open == null || promptBlocked) return
    val failed = session.launchFailed
    if (acknowledged == display.id && !failed) return
    if (!failed && !needsPhoneTask && ExternalDisplayPrefs.isAutoLaunch(activity)) {
        LaunchedEffect(display.id) { open() }
        return
    }
    if (needsPhoneTask) {
        if (LocalWindowInfo.current.isWindowFocused) {
            LaunchedEffect(display.id, failed) { open() }
        }
        return
    }
    OutputPrompt(
        display = display,
        failed = failed,
        open = { dontAskAgain ->
            if (dontAskAgain) ExternalDisplayPrefs.setAutoLaunch(activity, true)
            open()
        },
        dismiss = {
            acknowledged = display.id
            session.dismissFailure()
        },
    )
}

@Composable
private fun OutputPrompt(
    display: OutputDisplay,
    failed: Boolean,
    open: (dontAskAgain: Boolean) -> Unit,
    dismiss: () -> Unit,
) {
    var dontAskAgain by remember(display.id, failed) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(if (failed) R.string.output_failed else R.string.output_prompt, display.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(if (failed) R.string.output_failure_details else R.string.output_description))
                if (!failed) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { dontAskAgain = !dontAskAgain },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = dontAskAgain, onCheckedChange = { dontAskAgain = it })
                        Text(
                            stringResource(R.string.mobile_output_dont_ask_again),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open(dontAskAgain) }) {
                Text(stringResource(if (failed) R.string.onair_retry else R.string.output_start))
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(stringResource(R.string.mobile_keep_touch_mode)) }
        },
    )
}

/**
 * On Android 17 removing the external task can record a focus loss on display 0
 * for the whole UID. A Dialog in the still-visible phone task doesn't regain task
 * focus. Present the reconnect choice in its own phone task, before the user's tap.
 */
@RequiresApi(37)
internal class ExternalDisplayPromptActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(EXTRA_DISPLAY, Display.INVALID_DISPLAY)
        val manager = getSystemService(DisplayManager::class.java)
        val target = manager.externalDisplays().firstOrNull { it.id == id }
        if (target == null || hostDisplayId() != Display.DEFAULT_DISPLAY) {
            finish()
            return
        }
        val theme = AppTheme.valueOf(checkNotNull(intent.getStringExtra(EXTRA_THEME)))
        setContent {
            DisposableEffect(manager) {
                val listener = object : DisplayManager.DisplayListener {
                    override fun onDisplayAdded(displayId: Int) = Unit
                    override fun onDisplayChanged(displayId: Int) = Unit
                    override fun onDisplayRemoved(displayId: Int) {
                        if (displayId == id) finish()
                    }
                }
                manager.registerDisplayListener(listener, null)
                onDispose { manager.unregisterDisplayListener(listener) }
            }
            MobileTheme(theme) {
                OutputPrompt(target, intent.getBooleanExtra(EXTRA_FAILED, false), open = {
                    launchTvOutput(target)
                    finish()
                }, dismiss = { finish() })
            }
        }
    }

    companion object {
        private const val EXTRA_DISPLAY = "displayId"
        private const val EXTRA_THEME = "theme"
        private const val EXTRA_FAILED = "failed"

        fun show(activity: Activity, display: OutputDisplay, theme: AppTheme, failed: Boolean) {
            activity.startActivity(
                Intent(activity, ExternalDisplayPromptActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(EXTRA_DISPLAY, display.id)
                    .putExtra(EXTRA_THEME, theme.name)
                    .putExtra(EXTRA_FAILED, failed),
            )
        }
    }
}
