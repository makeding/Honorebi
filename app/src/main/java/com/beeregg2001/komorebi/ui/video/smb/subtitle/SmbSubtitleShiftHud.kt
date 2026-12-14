@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.beeregg2001.komorebi.ui.video.smb.subtitle

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import androidx.compose.runtime.withFrameNanos

@Composable
fun SmbSubtitleShiftHud(
    shiftMs: Long,
    isPlaying: Boolean,
    trackLabel: String,
    onShiftChange: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    val hudFocusRequester = remember { FocusRequester() }

    BackHandler { onClose() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        hudFocusRequester.safeRequestFocusWithRetry(tag = "SmbSubtitleShiftHud")
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 24.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .background(colors.surface.copy(alpha = 0.90f), RoundedCornerShape(16.dp))
                .border(1.dp, colors.accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .focusRequester(hudFocusRequester)
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    onShiftChange(shiftMs - 100L)
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    onShiftChange(shiftMs + 100L)
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_UP -> {
                                    onShiftChange(shiftMs + 500L)
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    onShiftChange(shiftMs - 500L)
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_CENTER,
                                KeyEvent.KEYCODE_ENTER,
                                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                                    onTogglePlayPause()
                                    true
                                }
                                KeyEvent.KEYCODE_BACK,
                                KeyEvent.KEYCODE_ESCAPE -> {
                                    onClose()
                                    true
                                }
                                else -> false
                            }
                        }
                        .background(colors.accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                        .border(1.dp, colors.accent.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "字幕タイミング",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textSecondary,
                        )
                        Text(
                            text = "◀ ${formatSubtitleShift(shiftMs)} ▶",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colors.accent,
                        )
                    }
                }

                HudActionButton(
                    label = if (isPlaying) "一時停止" else "再生",
                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    onClick = onTogglePlayPause,
                )
                HudActionButton(
                    label = "0.0s",
                    icon = Icons.Default.Refresh,
                    onClick = { onShiftChange(0L) },
                )
                HudActionButton(
                    label = "完了",
                    icon = null,
                    onClick = onClose,
                )
            }

            Text(
                text = "$trackLabel   |   ◀▶ ±0.1s   ▲▼ ±0.5s   決定: 再生/一時停止   戻る: 完了",
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
            )
        }
    }
}

@Composable
private fun HudActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    Button(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        colors = ButtonDefaults.colors(
            containerColor = colors.textPrimary.copy(alpha = 0.10f),
            contentColor = colors.textPrimary,
            focusedContainerColor = colors.textPrimary,
            focusedContentColor = Color.Black,
        ),
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.dp)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null)
            }
            Text(text = label, style = MaterialTheme.typography.labelLarge)
        }
    }
}
