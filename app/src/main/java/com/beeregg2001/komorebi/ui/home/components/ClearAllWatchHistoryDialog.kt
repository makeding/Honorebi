@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.home.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.overlay,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            Text(
                text = "視聴履歴をすべて削除",
                style = MaterialTheme.typography.titleLarge,
                color = colors.textPrimary,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "• ローカル履歴: この端末の「TV録画視聴履歴」と「SMB動画視聴履歴」をすべて削除します。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
                if (isHonomiLoggedIn) {
                    Text(
                        text = "• クラウド履歴（HonomiTV）: サーバー上のTV録画視聴履歴もすべて削除します（SMB動画の履歴は端末ローカル専用のためクラウドには保存されません）。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                } else {
                    Text(
                        text = "現在 HonomiTV にログインしていないため、この端末のローカル履歴（TV録画・SMB動画）のみ削除できます。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.ignoreUnpairedConfirmKeyUp(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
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
                    Text("キャンセル")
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
                    Text(if (isHonomiLoggedIn) "ローカルのみ削除" else "ローカル履歴を削除")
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
                        Text("ローカル＋クラウド削除")
                    }
                }
            }
        },
    )
}
