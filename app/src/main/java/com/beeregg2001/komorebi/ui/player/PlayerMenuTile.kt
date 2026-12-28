package com.beeregg2001.komorebi.ui.player

import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme

/** Visual differences are explicit, so shared tile behavior does not pick a player style. */
data class PlayerMenuTileStyle(val disabledAlpha: Float)

val LivePlayerMenuTileStyle = PlayerMenuTileStyle(disabledAlpha = 0.5f)
val RecordedPlayerMenuTileStyle = PlayerMenuTileStyle(disabledAlpha = 0.4f)

@Composable
fun PlayerMenuTile(
    title: String,
    icon: ImageVector,
    subtitle: String,
    onClick: () -> Unit,
    style: PlayerMenuTileStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    width: Dp = 160.dp,
    height: Dp = 100.dp,
    contentColor: Color = Color.White
) {
    val colors = KomorebiTheme.colors
    val focusedContent = if (colors.isDark) Color.Black else Color.White
    Surface(
        onClick = onClick,
        enabled = enabled,
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f, pressedScale = 0.98f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = colors.textPrimary.copy(alpha = 0.1f),
            contentColor = if (enabled) contentColor else colors.textPrimary.copy(alpha = 0.3f),
            focusedContainerColor = colors.textPrimary,
            focusedContentColor = focusedContent,
            pressedContainerColor = colors.textPrimary.copy(alpha = 0.85f),
            pressedContentColor = focusedContent,
        ),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        modifier = modifier.width(width).height(height).alpha(if (enabled) 1f else style.disabledAlpha)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = LocalContentColor.current,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = LocalContentColor.current.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Shared semantic tiles used by both LiveTopSubMenuUI and VideoTopSubMenuUI. */
@Composable
fun PlayerAudioTile(
    subtitle: String,
    onClick: () -> Unit,
    style: PlayerMenuTileStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    PlayerMenuTile(
        title = stringResource(R.string.player_audio_switch),
        icon = Icons.Default.Audiotrack,
        subtitle = subtitle,
        onClick = onClick,
        style = style,
        modifier = modifier,
        enabled = enabled,
        contentColor = KomorebiTheme.colors.textPrimary,
    )
}

@Composable
fun PlayerSubtitleTile(
    subtitle: String,
    onClick: () -> Unit,
    style: PlayerMenuTileStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    PlayerMenuTile(
        title = stringResource(R.string.player_subtitles),
        icon = Icons.Default.Subtitles,
        subtitle = subtitle,
        onClick = onClick,
        style = style,
        modifier = modifier,
        enabled = enabled,
        contentColor = KomorebiTheme.colors.textPrimary,
    )
}

@Composable
fun PlayerSubtitleLanguageTile(
    subtitle: String,
    onClick: () -> Unit,
    style: PlayerMenuTileStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    PlayerMenuTile(
        title = stringResource(R.string.player_subtitle_language),
        icon = Icons.Default.Translate,
        subtitle = subtitle,
        onClick = onClick,
        style = style,
        modifier = modifier,
        enabled = enabled,
        contentColor = KomorebiTheme.colors.textPrimary,
    )
}

@Composable
fun PlayerLCropTile(
    enabledState: Boolean,
    onClick: () -> Unit,
    style: PlayerMenuTileStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = KomorebiTheme.colors
    PlayerMenuTile(
        title = stringResource(R.string.player_crop),
        icon = Icons.Default.Crop,
        subtitle = stringResource(if (enabledState) R.string.player_enabled else R.string.player_settings),
        onClick = onClick,
        style = style,
        modifier = modifier,
        enabled = enabled,
        contentColor = if (enabledState) colors.accent else colors.textPrimary,
    )
}

@Composable
fun PlayerCommentTile(
    isCommentEnabled: Boolean,
    onClick: () -> Unit,
    style: PlayerMenuTileStyle,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    PlayerMenuTile(
        title = stringResource(R.string.player_comments),
        icon = Icons.Default.Chat,
        subtitle = stringResource(if (isCommentEnabled) R.string.player_show else R.string.player_hide),
        onClick = onClick,
        style = style,
        modifier = modifier,
        enabled = enabled,
        contentColor = KomorebiTheme.colors.textPrimary,
    )
}

@Composable
fun PlayerCaptureTile(
    onCloseMenu: () -> Unit,
    onCaptureClick: () -> Unit,
    style: PlayerMenuTileStyle,
    modifier: Modifier = Modifier,
) {
    PlayerMenuTile(
        title = stringResource(R.string.player_capture),
        icon = Icons.Default.PhotoCamera,
        subtitle = stringResource(R.string.player_save_server),
        onClick = {
            onCloseMenu()
            onCaptureClick()
        },
        style = style,
        modifier = modifier,
        contentColor = KomorebiTheme.colors.textPrimary,
    )
}

@Composable
fun PlayerSleepTimerTile(
    sleepTimerLabel: String?,
    onClick: () -> Unit,
    style: PlayerMenuTileStyle,
    modifier: Modifier = Modifier,
) {
    val colors = KomorebiTheme.colors
    PlayerMenuTile(
        title = stringResource(R.string.player_sleep_timer_title),
        icon = Icons.Default.Schedule,
        subtitle = sleepTimerLabel ?: stringResource(R.string.player_sleep_timer_off),
        onClick = onClick,
        style = style,
        modifier = modifier,
        contentColor = if (sleepTimerLabel != null) colors.accent else colors.textPrimary,
    )
}

@Composable
fun PlayerPiPTile(
    onCloseMenu: () -> Unit,
    onPiPRequested: () -> Unit,
    style: PlayerMenuTileStyle,
    modifier: Modifier = Modifier,
) {
    PlayerMenuTile(
        title = "PiP",
        icon = Icons.Default.PictureInPictureAlt,
        subtitle = stringResource(R.string.player_small_screen),
        onClick = {
            onCloseMenu()
            onPiPRequested()
        },
        style = style,
        modifier = modifier,
        contentColor = KomorebiTheme.colors.textPrimary,
    )
}

@Composable
fun PlayerScreenOffTile(
    onCloseMenu: () -> Unit,
    onScreenOff: () -> Unit,
    style: PlayerMenuTileStyle,
    modifier: Modifier = Modifier,
) {
    PlayerMenuTile(
        title = stringResource(R.string.player_screen_off),
        icon = Icons.Default.VisibilityOff,
        subtitle = stringResource(R.string.player_audio_only),
        onClick = {
            onCloseMenu()
            onScreenOff()
        },
        style = style,
        modifier = modifier,
        contentColor = KomorebiTheme.colors.textPrimary,
    )
}
