@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.setting

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay

@Composable
fun AccountRecoveryLandingDialog(
    state: SettingsViewModel.AccountRecoveryState,
    onImportPrevious: () -> Unit,
    onStartFresh: () -> Unit,
) {
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        AccountRecoveryLandingContent(
            state = state,
            onImportPrevious = onImportPrevious,
            onStartFresh = onStartFresh,
        )
    }
}

@Composable
internal fun AccountRecoveryLandingContent(
    state: SettingsViewModel.AccountRecoveryState,
    onImportPrevious: () -> Unit,
    onStartFresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val importFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(120)
        importFocusRequester.safeRequestFocusWithRetry("AccountRecovery_Import")
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = 48.dp, vertical = 20.dp)
            .testTag("account_recovery_landing"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 920.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.honorebi_mark),
                            contentDescription = stringResource(id = R.string.app_name),
                            modifier = Modifier
                                .size(32.dp)
                                .testTag("account_recovery_logo"),
                        )
                        Text(
                            text = stringResource(id = R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .background(colors.accent.copy(alpha = 0.16f), RoundedCornerShape(999.dp))
                            .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.setting_text_858f90419669),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.setting_text_68aebdf46ac9),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )

                Text(
                    text = stringResource(R.string.setting_text_fceed0e8bab9),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1.15f)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = SurfaceDefaults.colors(
                        containerColor = colors.surface1,
                        contentColor = colors.textPrimary,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 18.dp, vertical = 14.dp)
                            .focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.setting_text_d1aa5d251745),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface2, RoundedCornerShape(12.dp))
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (!state.userName.isNullOrBlank()) {
                                RecoveryItemRow(
                                    icon = Icons.Default.Person,
                                    label = stringResource(R.string.setting_text_fa7fd28a21ad),
                                    value = state.userName,
                                )
                            }
                            if (state.connectionLabels.isNotEmpty()) {
                                RecoveryItemRow(
                                    icon = Icons.Default.SettingsEthernet,
                                    label = stringResource(R.string.setting_text_52ca74314ef6),
                                    value = state.connectionLabels.joinToString(" / "),
                                )
                            }
                            if (state.userName.isNullOrBlank() && state.connectionLabels.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.setting_text_b374aba41fd3),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                )
                            }
                        }

                        DialogActionButton(
                            role = DialogActionRole.Secondary,
                            onClick = onImportPrevious,
                            enabled = !state.isApplying,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(importFocusRequester)
                                .testTag("account_recovery_import_button"),
                        ) {
                            Text(
                                text = if (state.isApplying) stringResource(R.string.setting_text_7a2be222e86c) else stringResource(R.string.setting_text_731e4024b02a),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        DialogActionButton(
                            role = DialogActionRole.Secondary,
                            onClick = onStartFresh,
                            enabled = !state.isApplying,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_recovery_fresh_button"),
                        ) {
                            Text(stringResource(R.string.setting_text_123881c91b6b))
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .weight(0.85f)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = SurfaceDefaults.colors(
                        containerColor = colors.surface1,
                        contentColor = colors.textPrimary,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .background(colors.accent.copy(alpha = 0.16f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CleaningServices,
                                    contentDescription = null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = stringResource(R.string.setting_text_0dca622adb53),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                            )
                        }

                        Text(
                            text = stringResource(R.string.setting_text_9ed2d4fd1c01),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface2, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            CacheHintBullet(stringResource(R.string.setting_text_d51c79059cb9))
                            CacheHintBullet(stringResource(R.string.setting_text_7210e3ed0d89))
                            CacheHintBullet(stringResource(R.string.setting_text_f155ca3b1cfd))
                        }

                        Text(
                            text = stringResource(R.string.setting_text_af2c1bd37721),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textMuted,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecoveryItemRow(
    icon: ImageVector,
    label: String,
    value: String,
) {
    val colors = KomorebiTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.textMuted,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = colors.textPrimary,
            )
        }
    }
}

@Composable
private fun CacheHintBullet(text: String) {
    val colors = KomorebiTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(colors.accent, CircleShape),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textPrimary,
        )
    }
}
