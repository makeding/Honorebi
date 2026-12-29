package com.beeregg2001.komorebi.ui.reserve
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.*
import com.beeregg2001.komorebi.data.resolveSettingsRepository
import com.beeregg2001.komorebi.data.model.ReserveRecordSettings
import com.beeregg2001.komorebi.ui.setting.SelectionDialog
import com.beeregg2001.komorebi.ui.theme.SystemFontFamily
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.common.UserFacingFailure
import com.beeregg2001.komorebi.util.SharedGson
import com.beeregg2001.komorebi.viewmodel.PostRecordingBatch
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@RequiresApi(Build.VERSION_CODES.O)
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun ReserveSettingsDialog(
    programTitle: String,
    initialSettings: ReserveRecordSettings,
    isNewReservation: Boolean,
    isSubmitting: Boolean = false,
    failure: UserFacingFailure? = null,
    onConfirm: (ReserveRecordSettings) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember(context) { resolveSettingsRepository(context) }
    val colors = KomorebiTheme.colors
    val gson = SharedGson.instance

    var isEnabled by remember { mutableStateOf(initialSettings.isEnabled) }
    var priority by remember { mutableIntStateOf(initialSettings.priority) }
    var isEventRelay by remember { mutableStateOf(initialSettings.isEventRelayFollowEnabled) }

    var selectedBatPath by remember { mutableStateOf(initialSettings.postRecordingBatFilePath) }
    var isBatSelectionOpen by remember { mutableStateOf(false) }

    val batchListJson = repository.postRecordingBatchList.collectAsStateWithLifecycle(initialValue = "[]").value
    val batchList = remember(batchListJson) {
        try {
            val type = object : TypeToken<List<PostRecordingBatch>>() {}.type
            gson.fromJson<List<PostRecordingBatch>>(batchListJson, type) ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    val firstItemFocusRequester = remember { FocusRequester() }
    val batSelectionFocusRequester = remember { FocusRequester() }
    // 初回起動時の判定フラグ
    var isFirstEnter by remember { mutableStateOf(true) }

    // 起動時の初期フォーカス設定
    LaunchedEffect(Unit) {
        delay(50)
        firstItemFocusRequester.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusRestorer()
            .focusGroup()
            .onKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BACK) {
                    if (isBatSelectionOpen) {
                        isBatSelectionOpen = false
                    } else if (!isSubmitting) {
                        onDismiss()
                    }
                    true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .width(640.dp)
                .border(1.dp, colors.textPrimary.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                .focusProperties {
                    enter = {
                        if (isFirstEnter) {
                            isFirstEnter = false
                            firstItemFocusRequester
                        } else {
                            FocusRequester.Default
                        }
                    }
                }
                .focusRestorer()
                .focusGroup(),
            shape = RoundedCornerShape(16.dp),
            colors = SurfaceDefaults.colors(
                containerColor = colors.surface,
                contentColor = colors.textPrimary
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (isNewReservation) stringResource(R.string.epg_extra_20) else stringResource(R.string.epg_extra_21),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontFamily = SystemFontFamily,
                    )
                    Text(
                        text = programTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                HorizontalDivider(
                    color = colors.textPrimary.copy(alpha = 0.12f),
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                ReserveSettingRow(label = stringResource(R.string.epg_extra_22)) {
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { isEnabled = it },
                        modifier = Modifier.focusRequester(firstItemFocusRequester),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (colors.isDark) Color.Black else Color.White,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.textPrimary,
                            uncheckedTrackColor = colors.textPrimary.copy(alpha = 0.2f)
                        )
                    )
                }

                ReserveSettingRow(label = stringResource(R.string.epg_extra_15)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PriorityCircleButton(
                            icon = Icons.Default.Remove,
                            enabled = priority > 1,
                            onClick = { priority-- }
                        )
                        Text(
                            text = priority.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(28.dp),
                            textAlign = TextAlign.Center
                        )
                        PriorityCircleButton(
                            icon = Icons.Default.Add,
                            enabled = priority < 5,
                            onClick = { priority++ }
                        )
                    }
                }

                ReserveSettingRow(label = stringResource(R.string.epg_extra_23)) {
                    val currentBatName =
                        batchList.find { it.path == selectedBatPath }?.name ?: stringResource(R.string.epg_extra_24)
                    Button(
                        onClick = { isBatSelectionOpen = true },
                        modifier = Modifier.focusRequester(batSelectionFocusRequester),
                        colors = ButtonDefaults.colors(
                            containerColor = colors.textPrimary.copy(alpha = 0.1f),
                            contentColor = colors.textPrimary
                        )
                    ) {
                        Text(
                            text = currentBatName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                ReserveSettingRow(label = stringResource(R.string.epg_extra_16)) {
                    Switch(
                        checked = isEventRelay,
                        onCheckedChange = { isEventRelay = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = if (colors.isDark) Color.Black else Color.White,
                            checkedTrackColor = colors.accent,
                            uncheckedThumbColor = colors.textPrimary,
                            uncheckedTrackColor = colors.textPrimary.copy(alpha = 0.2f)
                        )
                    )
                }

                HorizontalDivider(
                    color = colors.textPrimary.copy(alpha = 0.10f),
                    modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Reserve a stable slot next to the footer actions so failure messages never shift layout.
                    Text(
                        text = failure?.let { "${it.message} [${it.code}]" } ?: " ",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (failure != null) MaterialTheme.colorScheme.error else Color.Transparent,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )

                    DialogActionButton(
                        DialogActionRole.Secondary,
                        { if (!isSubmitting) onDismiss() },
                        modifier = Modifier.semantics { if (isSubmitting) disabled() },
                    ) {
                        Text(stringResource(R.string.epg_extra_18), fontWeight = FontWeight.Bold)
                    }

                    DialogActionButton(
                        DialogActionRole.Primary,
                        onClick = {
                            val newSettings = initialSettings.copy(
                                isEnabled = isEnabled,
                                priority = priority,
                                recordingMode = "SpecifiedService",
                                postRecordingBatFilePath = selectedBatPath,
                                isEventRelayFollowEnabled = isEventRelay
                            )
                            if (!isSubmitting) onConfirm(newSettings)
                        },
                        modifier = Modifier.semantics { if (isSubmitting) disabled() }
                    ) {
                        Text(
                            if (isSubmitting) stringResource(R.string.epg_extra_25) else if (isNewReservation) stringResource(R.string.epg_extra_26) else stringResource(R.string.epg_extra_27),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // バッチ選択用ダイアログ
        if (isBatSelectionOpen) {
            val options = listOf(stringResource(R.string.epg_extra_24) to null) + batchList.map { it.name to it.path }
            SelectionDialog(
                title = stringResource(R.string.epg_extra_28),
                options = options.map { it.first to (it.second ?: "") },
                current = selectedBatPath ?: "",
                onDismiss = {
                    batSelectionFocusRequester.requestFocus()
                    isBatSelectionOpen = false
                },
                onSelect = {
                    selectedBatPath = if (it.isEmpty()) null else it
                    batSelectionFocusRequester.requestFocus()
                    isBatSelectionOpen = false
                }
            )
        }
    }
}

@Composable
private fun ReserveSettingRow(label: String, content: @Composable () -> Unit) {
    val colors = KomorebiTheme.colors
    var isRowFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = if (isRowFocused) colors.textPrimary.copy(alpha = 0.12f) else colors.textPrimary.copy(alpha = 0.04f),
                shape = RoundedCornerShape(10.dp)
            )
            .border(
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isRowFocused) colors.accent.copy(alpha = 0.85f) else colors.textPrimary.copy(alpha = 0.06f)
                ),
                shape = RoundedCornerShape(10.dp)
            )
            .onFocusChanged { isRowFocused = it.hasFocus }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.textPrimary,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isRowFocused) FontWeight.Bold else FontWeight.Medium
        )
        content()
    }
}

@Composable
fun SettingRow(label: String, content: @Composable () -> Unit) {
    val colors = KomorebiTheme.colors
    var isRowFocused by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                color = if (isRowFocused) colors.textPrimary.copy(alpha = 0.15f) else Color.Transparent,
                shape = RoundedCornerShape(8.dp)
            )
            .onFocusChanged { isRowFocused = it.hasFocus }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.textPrimary,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isRowFocused) FontWeight.Bold else FontWeight.Normal
        )
        content()
    }
}
