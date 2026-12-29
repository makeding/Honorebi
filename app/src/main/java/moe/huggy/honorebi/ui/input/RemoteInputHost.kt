package moe.huggy.honorebi.ui.input

import android.view.Window
import androidx.annotation.MainThread
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/** Only the display host owns windows. A controller gets just [dispatcher]. */
@MainThread
internal class RemoteInputHost {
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
    }

    fun dismissDialog(window: Window) {
        if (dialogs.lastOrNull() === window) dispatcher.cancel()
        dialogs.remove(window)
    }
}

internal val LocalRemoteInputHost = staticCompositionLocalOf<RemoteInputHost?> { null }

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
    Dialog(onDismissRequest, properties) {
        RegisterDialogWindow()
        content()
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
        modifier = modifier,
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
