package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.huggy.honorebi.ui.input.RemoteDialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.setup.ConnectionSetupUiState
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.DialogQrCard
import com.beeregg2001.komorebi.ui.components.DialogUrlBox
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import kotlinx.coroutines.delay

@Composable
fun ScreensaverWebSetupDialog(
    serverIp: String,
    state: ConnectionSetupUiState,
    savedImageCount: Int,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val closeR = remember { FocusRequester() }
    DisposableEffect(Unit) { onStart(); onDispose { onStop() } }
    LaunchedEffect(Unit) {
        delay(120)
        closeR.safeRequestFocusWithRetry("ScreensaverWebSetup_Close")
    }
    val url = state.session?.let { "http://$serverIp:8081/screensaver/#${it.token}" }
    val bitmap = url?.let { rememberQrBitmap(it, 300, margin = 1) }

    RemoteDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = true,
        ),
    ) {
        ThemedDialogSurface(width = 680.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Text(
                    text = stringResource(R.string.setting_text_ac291faba0c9),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.setting_text_a14a49267346),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary,
                        )

                        DialogUrlBox(
                            url = url ?: stringResource(R.string.setting_text_007abd76613a),
                            label = stringResource(R.string.setting_text_fa54fe7ec4b0),
                        )

                        Text(
                            text = stringResource(R.string.setting_text_c0077643dca3 , savedImageCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary,
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 24.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (state.error != null) {
                                Text(
                                    text = state.error,
                                    color = colors.danger,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }

                        if (state.error != null) {
                            DialogActionButton(DialogActionRole.Secondary, onStart) {
                                Text(stringResource(R.string.setting_text_5213848aa02c))
                            }
                        }
                    }

                    DialogQrCard(
                        bitmap = bitmap,
                        contentDescription = stringResource(R.string.setting_text_ccef987d2b16),
                        size = 212.dp,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    DialogActionButton(
                        role = DialogActionRole.Secondary,
                        onClick = onDismiss,
                        modifier = Modifier.focusRequester(closeR),
                    ) { Text(stringResource(R.string.setting_text_3da5c1855151)) }
                }
            }
        }
    }
}
