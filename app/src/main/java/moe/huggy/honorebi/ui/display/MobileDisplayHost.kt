package moe.huggy.honorebi.ui.display

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.pm.PackageManager
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

internal val LocalOpenExternalDisplay = staticCompositionLocalOf<(() -> Unit)?> { null }

internal data class OutputDisplay(val id: Int, val name: String)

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
                    session.end(active)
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
    if (active != null) {
        PhoneRemote(active, onDisconnect = { session.end(active) })
        return
    }

    // DisplayManager orders presentation displays by preference.
    val display = monitors.firstOrNull()
    val open = display?.let { target ->
        {
            acknowledged = target.id
            activity.launchTvOutput(target)
        }
    }
    CompositionLocalProvider(LocalOpenExternalDisplay provides open) {
        state.SaveableStateProvider("mobile") { content() }
    }
    if (display == null || open == null || promptBlocked) return
    val failed = session.launchFailed
    if (acknowledged == display.id && !failed) return
    val dismiss = {
        acknowledged = display.id
        session.dismissFailure()
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(if (failed) R.string.output_failed else R.string.output_prompt, display.name)) },
        text = { Text(stringResource(if (failed) R.string.output_failure_details else R.string.output_description)) },
        confirmButton = {
            TextButton(onClick = open) {
                Text(stringResource(if (failed) R.string.onair_retry else R.string.output_start))
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(stringResource(R.string.mobile_keep_touch_mode)) }
        },
    )
}
