@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.home.components
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.LocalSpoilerBlurEnabled
import com.beeregg2001.komorebi.common.maskSpoilerTitle
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.model.KonomiHistoryProgram
import com.beeregg2001.komorebi.ui.components.ignoreUnpairedConfirmKeyUp
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusListRow
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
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
    val closeFocusRequester = remember { FocusRequester() }
    val colors = KomorebiTheme.colors
    val buttonShape = RoundedCornerShape(TvCardRadiusListRow)

    LaunchedEffect(history.program.id) {
        delay(80)
        closeFocusRequester.safeRequestFocusWithRetry("WatchHistoryAction")
    }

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

    val maxDialogWidth = minOf(680, LocalConfiguration.current.screenWidthDp - 64).coerceAtLeast(320).dp

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 320.dp, max = maxDialogWidth).padding(horizontal = 16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = colors.overlay,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            Column {
                Text(
                    text = maskSpoilerTitle(androidx.compose.ui.platform.LocalContext.current, 
                        history.program.title,
                        enabled = LocalSpoilerBlurEnabled.current,
                        isWatched = history.playback_position > 5.0,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.ignoreUnpairedConfirmKeyUp(),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.focusRequester(closeFocusRequester),
                        shape = ButtonDefaults.shape(buttonShape),
                        colors = ButtonDefaults.colors(
                            containerColor = colors.surface1,
                            focusedContainerColor = colors.surface2,
                            contentColor = colors.textSecondary,
                            focusedContentColor = colors.textPrimary,
                        ),
                        border = ButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = buttonShape),
                            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = buttonShape),
                        ),
                    ) {
                        Text(stringResource(R.string.home_ui_4), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = onPlay,
                        shape = ButtonDefaults.shape(buttonShape),
                        colors = ButtonDefaults.colors(
                            containerColor = colors.surface1,
                            focusedContainerColor = colors.surface2,
                            contentColor = colors.textPrimary,
                            focusedContentColor = colors.textPrimary,
                        ),
                        border = ButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = buttonShape),
                            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = buttonShape),
                        ),
                    ) {
                        Text(
                            text = if (history.playback_position > 5.0) stringResource(R.string.home_conditional_1) else stringResource(R.string.home_conditional_2),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (onOpenSeries != null) {
                        Button(
                            onClick = onOpenSeries,
                            shape = ButtonDefaults.shape(buttonShape),
                            colors = ButtonDefaults.colors(
                                containerColor = colors.accentSoft,
                                focusedContainerColor = colors.surface2,
                                contentColor = colors.accent,
                                focusedContentColor = colors.textPrimary,
                            ),
                            border = ButtonDefaults.border(
                                border = Border(BorderStroke(1.dp, colors.accent.copy(alpha = 0.4f)), shape = buttonShape),
                                focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.accent), shape = buttonShape),
                            ),
                        ) {
                            Text(seriesLabel, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        WatchHistoryDestructiveActions(
                            onDelete = onDelete,
                            onClearAll = onClearAll,
                            buttonShape = buttonShape,
                        )
                    }
                }
                if (onOpenSeries != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        WatchHistoryDestructiveActions(
                            onDelete = onDelete,
                            onClearAll = onClearAll,
                            buttonShape = buttonShape,
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun WatchHistoryDestructiveActions(
    onDelete: () -> Unit,
    onClearAll: (() -> Unit)?,
    buttonShape: RoundedCornerShape,
) {
    val colors = KomorebiTheme.colors
    Button(
        onClick = onDelete,
        shape = ButtonDefaults.shape(buttonShape),
        colors = ButtonDefaults.colors(
            containerColor = colors.surface1,
            focusedContainerColor = colors.danger.copy(alpha = 0.22f),
            contentColor = colors.danger,
            focusedContentColor = colors.textPrimary,
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(1.dp, colors.danger.copy(alpha = 0.35f)), shape = buttonShape),
            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.danger), shape = buttonShape),
        ),
    ) {
        Text(stringResource(R.string.home_ui_28), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
    if (onClearAll != null) {
        Button(
            onClick = onClearAll,
            shape = ButtonDefaults.shape(buttonShape),
            colors = ButtonDefaults.colors(
                containerColor = colors.surface1,
                focusedContainerColor = colors.danger.copy(alpha = 0.22f),
                contentColor = colors.danger,
                focusedContentColor = colors.textPrimary,
            ),
            border = ButtonDefaults.border(
                border = Border(BorderStroke(1.dp, colors.danger.copy(alpha = 0.35f)), shape = buttonShape),
                focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.danger), shape = buttonShape),
            ),
        ) {
            Text(stringResource(R.string.home_ui_29), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}
