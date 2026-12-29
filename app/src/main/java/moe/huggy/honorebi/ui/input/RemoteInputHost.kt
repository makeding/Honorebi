package moe.huggy.honorebi.ui.input

import android.view.Window
import androidx.annotation.MainThread
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/** Only the display host owns windows. A controller gets just [dispatcher]. */
@MainThread
internal class RemoteInputHost(private val onDialogShown: ((Window) -> Unit)? = null) {
    private var main: Window? = null
    private val dialogs = mutableListOf<Window>()
    val dispatcher = RemoteInputDispatcher {
        main?.let { (dialogs.lastOrNull() ?: it).callback }
    }

    fun start(window: Window) {
        main = window
    }

    fun stop() {
        dispatcher.cancel()
        main = null
    }

    fun showDialog(window: Window) {
        dispatcher.cancel()
        dialogs.add(window)
        onDialogShown?.invoke(window)
    }

    fun dismissDialog(window: Window) {
        if (dialogs.lastOrNull() === window) dispatcher.cancel()
        dialogs.remove(window)
    }
}

internal val LocalRemoteInputHost = staticCompositionLocalOf<RemoteInputHost?> { null }

/** Suppress canceled confirmation clicks, but let an owner with a pending gesture clean it up. */
internal fun Modifier.remoteConfirmBoundary(host: RemoteInputHost?): Modifier =
    if (host == null) this else onPreviewKeyEvent { event ->
        if (event.nativeKeyEvent.repeatCount == 0) {
            host.dispatcher.onConfirmCancel(event.nativeKeyEvent) {}
        }
        false
    }

@Composable
private fun RegisterDialogWindow() {
    val host = LocalRemoteInputHost.current ?: return
    val window = (LocalView.current.parent as DialogWindowProvider).window
    DisposableEffect(host, window) {
        host.showDialog(window)
        onDispose { host.dismissDialog(window) }
    }
}

@Composable
internal fun RemoteDialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    // The dialog owns a separate Compose view; retain the TV window's logical size.
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    Dialog(onDismissRequest, properties) {
        RegisterDialogWindow()
        CompositionLocalProvider(LocalDensity provides density, LocalConfiguration provides configuration) {
            Box(Modifier.remoteConfirmBoundary(LocalRemoteInputHost.current), propagateMinConstraints = true) {
                content()
            }
        }
    }
}

@Composable
internal fun RemoteAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    containerColor: Color = AlertDialogDefaults.containerColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    properties: DialogProperties = DialogProperties(),
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier.remoteConfirmBoundary(LocalRemoteInputHost.current),
        properties = properties,
        containerColor = containerColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        title = title,
        text = text,
        confirmButton = {
            RegisterDialogWindow()
            confirmButton()
        },
        dismissButton = dismissButton,
    )
}
