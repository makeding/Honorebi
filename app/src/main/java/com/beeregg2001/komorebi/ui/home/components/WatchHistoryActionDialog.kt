package com.beeregg2001.komorebi.ui.home.components

import com.beeregg2001.komorebi.ui.components.CardActionDialog
import com.beeregg2001.komorebi.ui.components.CardActionItem
import com.beeregg2001.komorebi.ui.components.CardActionRole
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram

@Composable
fun WatchHistoryActionDialog(
    history: KonomiHistoryProgram,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    onClearAll: (() -> Unit)? = null,
    onOpenSeries: (() -> Unit)? = null,
    seriesLabel: String = stringResource(R.string.home_series_view),
    onDismiss: () -> Unit,
) {
    val smbFile = stringResource(R.string.home_smb_file)
    val recordedProgram = stringResource(R.string.home_recorded_program)
    val subtitlePosition = stringResource(R.string.home_subtitle_position)
    val subtitle = run {
        val posSec = history.playback_position.toLong().coerceAtLeast(0L)
        val posLabel = if (posSec >= 3600L) {
            "%d:%02d:%02d".format(posSec / 3600L, (posSec % 3600L) / 60L, posSec % 60L)
        } else {
            "%02d:%02d".format(posSec / 60L, posSec % 60L)
        }
        val source = if (history.smbPath != null) {
            smbFile
        } else {
            history.channel?.name?.takeIf { it.isNotBlank() } ?: recordedProgram
        }
        if (posSec > 0L) subtitlePosition.format(source, posLabel) else source
    }

    CardActionDialog(
        title = maskSpoilerTitle(
            LocalContext.current,
            history.program.title,
            enabled = LocalSpoilerBlurEnabled.current,
            isWatched = history.playback_position > 5.0,
        ),
        subtitle = subtitle,
        actions = buildList {
            add(CardActionItem(
                id = "play",
                label = stringResource(if (history.playback_position > 5.0) R.string.home_conditional_1 else R.string.home_conditional_2),
                icon = Icons.Default.PlayArrow,
                role = CardActionRole.PRIMARY,
                onClick = onPlay,
            ))
            if (onOpenSeries != null) {
                add(CardActionItem(
                    id = "series",
                    label = seriesLabel,
                    icon = Icons.Default.VideoLibrary,
                    onClick = onOpenSeries,
                ))
            }
            add(CardActionItem(
                id = "delete",
                label = stringResource(R.string.home_ui_28),
                icon = Icons.Default.Delete,
                role = CardActionRole.DESTRUCTIVE,
                onClick = onDelete,
            ))
            if (onClearAll != null) {
                add(CardActionItem(
                    id = "clear_all",
                    label = stringResource(R.string.home_ui_29),
                    icon = Icons.Default.DeleteSweep,
                    role = CardActionRole.DESTRUCTIVE,
                    onClick = onClearAll,
                ))
            }
        },
        onDismiss = onDismiss,
    )
}
