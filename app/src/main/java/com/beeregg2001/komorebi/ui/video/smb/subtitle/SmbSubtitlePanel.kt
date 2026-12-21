@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.smb.subtitle

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
    title: String = "字幕設定 (SMB)",
    showExternalPicker: Boolean = true,
    showShiftControl: Boolean = true,
    audioSection: (@Composable () -> Unit)? = null,
    episodeSection: (@Composable () -> Unit)? = null,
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
                .padding(horizontal = 24.dp, vertical = 28.dp),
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
                    text = "字幕トラック",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f),
                )

                val isOff = !isSubtitleEnabled || activeTrack == null
                SubtitleTrackRow(
                    title = "オフ (OFF)",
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
                        badge = track.sourceType.badge,
                        selected = isSelected,
                        selectedTint = selectedTint,
                        onClick = { onSelectTrack(track) },
                        modifier = if (isSelected) Modifier.focusRequester(initialFocusRequester) else Modifier,
                    )
                }

                if (showExternalPicker) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "外部字幕を読み込む",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    PanelActionRow(
                        title = "SMB フォルダから .ass / .srt を選択…",
                        subtitle = null,
                        icon = Icons.Default.FolderOpen,
                        enabled = true,
                        onClick = onOpenFilePicker,
                    )
                }

                if (showShiftControl) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "タイミング調整 (Shift)",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.72f),
                    )
                    PanelActionRow(
                        title = "タイミングを調整（現在: ${formatSubtitleShift(shiftMs)}）",
                        subtitle = if (canShift) {
                            "画面を見ながらリアルタイムで微調整"
                        } else {
                            "外部 .ass / .srt 選択時に利用できます"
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

                if (episodeSection != null) {
                    Spacer(Modifier.height(6.dp))
                    episodeSection()
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "スタイル設定",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f),
                )
                PanelActionRow(
                    title = "字幕の標準スタイル: ${subtitleStyle.label}",
                    subtitle = "一部の字幕は元のスタイルを優先",
                    icon = Icons.Default.Palette,
                    enabled = true,
                    onClick = onCycleStyle,
                )
                PanelActionRow(
                    title = "文字サイズ: ${subtitleSize.label}",
                    subtitle = "押して切り替え（小 / 標準 / 大 / 特大）",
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
                        Text("戻る", fontWeight = FontWeight.Medium)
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
