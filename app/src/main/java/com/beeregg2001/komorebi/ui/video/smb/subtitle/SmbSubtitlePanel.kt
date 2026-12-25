@file:OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.beeregg2001.komorebi.ui.video.smb.subtitle

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import androidx.compose.runtime.withFrameNanos

@Composable
fun SmbSubtitlePanel(
    tracks: List<SmbSubtitleTrack>,
    selectedTrackId: String?,
    isSubtitleEnabled: Boolean,
    shiftMs: Long = 0L,
    subtitleStyle: SmbSubtitleStyle = SmbSubtitleStyle.OUTLINE,
    subtitleSize: SmbSubtitleSize = SmbSubtitleSize.MEDIUM,
    title: String = stringResource(R.string.video_subtitle_settings),
    showExternalPicker: Boolean = true,
    showShiftControl: Boolean = true,
    audioSection: (@Composable () -> Unit)? = null,
    onSelectOff: () -> Unit,
    onSelectTrack: (SmbSubtitleTrack) -> Unit,
    onOpenFilePicker: () -> Unit = {},
    onOpenShiftHud: () -> Unit = {},
    onCycleStyle: () -> Unit = {},
    onCycleSize: () -> Unit = {},
    onClose: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val initialFocusRequester = remember { FocusRequester() }
    val activeTrack = if (isSubtitleEnabled) tracks.firstOrNull { it.id == selectedTrackId } else null
    val canShift = activeTrack != null && activeTrack.sourceType != SmbSubtitleSourceType.EMBEDDED

    BackHandler { onClose() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        initialFocusRequester.safeRequestFocusWithRetry(tag = "SmbSubtitlePanel")
    }

    val panelShape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp)
    val panelBrush = remember {
        Brush.horizontalGradient(
            colors = listOf(
                Color.Black.copy(alpha = 0.36f),
                Color.Black.copy(alpha = 0.58f),
            ),
        )
    }
    val selectedTint = if (colors.isDark) colors.accent else Color.White

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f)
            .background(Color.Black.copy(alpha = 0.10f))
            .onPreviewKeyEvent {
                val code = it.nativeKeyEvent.keyCode
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                    if (it.type == KeyEventType.KeyDown) onClose()
                    true
                } else false
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(380.dp)
                .clip(panelShape)
                .background(panelBrush, panelShape)
                .border(1.dp, Color.White.copy(alpha = 0.16f), panelShape)
                .padding(horizontal = 24.dp, vertical = 28.dp)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Subtitles, contentDescription = null, tint = Color.White)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
            Spacer(Modifier.height(18.dp))

            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.video_ui_80832c2d100a),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f),
                )

                val isOff = !isSubtitleEnabled || activeTrack == null
                SubtitleTrackRow(
                    title = stringResource(R.string.video_ui_aa51716c7cf9),
                    badge = "",
                    selected = isOff,
                    selectedTint = selectedTint,
                    onClick = onSelectOff,
                    modifier = if (isOff) Modifier.focusRequester(initialFocusRequester) else Modifier,
                )

                tracks.forEachIndexed { index, track ->
                    val isSelected = isSubtitleEnabled && track.id == selectedTrackId
                    SubtitleTrackRow(
                        title = "Sub ${index + 1} · ${track.label}",
                        badge = stringResource(track.sourceType.badge),
                        selected = isSelected,
                        selectedTint = selectedTint,
                        onClick = { onSelectTrack(track) },
                        modifier = if (isSelected) Modifier.focusRequester(initialFocusRequester) else Modifier,
                    )
                }

                if (showExternalPicker) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.video_ui_0d9266118b80),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    PanelActionRow(
                        title = stringResource(R.string.video_ui_b841b47b828b),
                        subtitle = null,
                        icon = Icons.Default.FolderOpen,
                        enabled = true,
                        onClick = onOpenFilePicker,
                    )
                }

                if (showShiftControl) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.video_ui_4c6d26687d08),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    PanelActionRow(
                        title = stringResource(R.string.video_subtitle_adjust, formatSubtitleShift(shiftMs)),
                        subtitle = if (canShift) {
                            stringResource(R.string.video_subtitle_adjust_live)
                        } else {
                            stringResource(R.string.video_subtitle_adjust_external)
                        },
                        icon = Icons.Default.Schedule,
                        enabled = canShift,
                        onClick = onOpenShiftHud,
                    )
                }

                if (audioSection != null) {
                    Spacer(Modifier.height(6.dp))
                    audioSection()
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.video_ui_18c8141edd8f),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f),
                )
                PanelActionRow(
                    title = stringResource(R.string.video_subtitle_style, stringResource(subtitleStyle.label)),
                    subtitle = stringResource(R.string.video_ui_ecd8f252a350),
                    icon = Icons.Default.Palette,
                    enabled = true,
                    onClick = onCycleStyle,
                )
                PanelActionRow(
                    title = stringResource(R.string.video_subtitle_size, stringResource(subtitleSize.label)),
                    subtitle = stringResource(R.string.video_ui_a3c6da87c8a4),
                    icon = Icons.Default.FormatSize,
                    enabled = true,
                    onClick = onCycleSize,
                )

                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    colors = ButtonDefaults.colors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = Color.White,
                        focusedContainerColor = Color.White,
                        focusedContentColor = Color.Black,
                    ),
                    shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.video_text_8fc7f899161b), fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleTrackRow(
    title: String,
    badge: String,
    selected: Boolean,
    selectedTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = ButtonDefaults.colors(
            containerColor = if (selected) colors.accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.10f),
            contentColor = if (selected) selectedTint else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = null,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                )
            }
            if (badge.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) selectedTint else Color.White.copy(alpha = 0.72f),
                )
            }
        }
    }
}

@Composable
private fun PanelActionRow(
    title: String,
    subtitle: String?,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        colors = ButtonDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.10f),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
            disabledContainerColor = Color.White.copy(alpha = 0.05f),
            disabledContentColor = Color.White.copy(alpha = 0.42f),
        ),
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalContentColor.current.copy(alpha = 0.72f),
                    )
                }
            }
        }
    }
}
