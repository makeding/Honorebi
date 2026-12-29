package moe.huggy.honorebi.ui.display

import android.view.Display
import android.view.Window
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.R
import java.util.Locale

@Composable
internal fun ApplyExternalDisplayMode(window: Window, modeId: Int) {
    LaunchedEffect(window, modeId) {
        if (window.attributes.preferredDisplayModeId != modeId) {
            window.attributes = window.attributes.apply { preferredDisplayModeId = modeId }
        }
    }
}

private fun Display.Mode.label(): String {
    val hz = String.format(Locale.ROOT, "%.2f", refreshRate).trimEnd('0').trimEnd('.')
    return "${physicalWidth}×${physicalHeight} · $hz Hz"
}

@Composable
internal fun DisplayModeMenu(
    output: TvOutput,
    modifier: Modifier,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    val current = output.currentMode
    val title = stringResource(R.string.output_display_mode)
    Row(
        modifier.heightIn(min = 48.dp).clickable(
            enabled = current != null, role = Role.Button, onClickLabel = title,
        ) { onExpandedChange(true) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Default.Tv, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(output.name, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            if (current != null) {
                Text(current.label(), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (current != null) Icon(Icons.Default.ArrowDropDown, null)
    }

    if (!expanded || current == null) return
    AlertDialog(
        onDismissRequest = { onExpandedChange(false) },
        title = { Text(title) },
        text = {
            Column {
                Text(stringResource(R.string.output_current_mode, current.label()))
                Text(stringResource(R.string.output_mode_preference), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 8.dp))
                Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                    for (mode in listOf(null) + output.modes) {
                        val id = mode?.modeId ?: 0
                        val selected = output.preferredModeId == id
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected, role = Role.RadioButton) { output.preferMode(id) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected, onClick = null)
                            Text(mode?.label() ?: stringResource(R.string.output_mode_default))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onExpandedChange(false) }) { Text(stringResource(R.string.components_close)) }
        },
    )
}
