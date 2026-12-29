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
import moe.huggy.honorebi.ui.input.RemoteAlertDialog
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
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.ui.components.ignoreUnpairedConfirmKeyUp
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.TvCardFocusBorderWidth
import com.beeregg2001.komorebi.ui.theme.TvCardRadiusListRow
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClearAllWatchHistoryDialog(
    isHonomiLoggedIn: Boolean,
    onClearLocalOnly: () -> Unit,
    onClearLocalAndCloud: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cancelFocusRequester = remember { FocusRequester() }
    val colors = KomorebiTheme.colors
    val buttonShape = RoundedCornerShape(TvCardRadiusListRow)

    LaunchedEffect(isHonomiLoggedIn) {
        delay(80)
        cancelFocusRequester.safeRequestFocusWithRetry("ClearAllWatchHistory")
    }

    val maxDialogWidth = minOf(680, LocalConfiguration.current.screenWidthDp - 64).coerceAtLeast(320).dp

    RemoteAlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 320.dp, max = maxDialogWidth).padding(horizontal = 16.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = colors.overlay,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            Text(
                text = stringResource(R.string.home_ui_30),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.home_ui_31),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                if (isHonomiLoggedIn) {
                    Text(
                        text = stringResource(R.string.home_ui_32),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.home_ui_33),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                }
            }
        },
        confirmButton = {
            FlowRow(
                modifier = Modifier.ignoreUnpairedConfirmKeyUp(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.focusRequester(cancelFocusRequester),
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
                    Text(stringResource(R.string.home_ui_34), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
                Button(
                    onClick = onClearLocalOnly,
                    shape = ButtonDefaults.shape(buttonShape),
                    colors = ButtonDefaults.colors(
                        containerColor = colors.surface1,
                        focusedContainerColor = colors.danger.copy(alpha = 0.22f),
                        contentColor = colors.textPrimary,
                        focusedContentColor = colors.textPrimary,
                    ),
                    border = ButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, colors.borderSubtle), shape = buttonShape),
                        focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.danger), shape = buttonShape),
                    ),
                ) {
                    Text(
                        text = if (isHonomiLoggedIn) stringResource(R.string.home_detail_1) else stringResource(R.string.home_detail_2),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (isHonomiLoggedIn) {
                    Button(
                        onClick = onClearLocalAndCloud,
                        shape = ButtonDefaults.shape(buttonShape),
                        colors = ButtonDefaults.colors(
                            containerColor = colors.danger.copy(alpha = 0.16f),
                            focusedContainerColor = colors.danger.copy(alpha = 0.30f),
                            contentColor = colors.danger,
                            focusedContentColor = colors.textPrimary,
                        ),
                        border = ButtonDefaults.border(
                            border = Border(BorderStroke(1.dp, colors.danger.copy(alpha = 0.45f)), shape = buttonShape),
                            focusedBorder = Border(BorderStroke(TvCardFocusBorderWidth, colors.danger), shape = buttonShape),
                        ),
                    ) {
                        Text(stringResource(R.string.home_ui_35), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
    )
}
