package moe.huggy.honorebi.ui.setting

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.auth.HonomiSession
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.ui.theme.tnum
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import moe.huggy.honorebi.data.honolink.HonoLinkInstallState
import moe.huggy.honorebi.data.honolink.HonoLinkInstaller
import moe.huggy.honorebi.data.honolink.HonoLinkPlugin
import moe.huggy.honorebi.data.honolink.LinkStage
import moe.huggy.honorebi.data.honolink.LinkState
import moe.huggy.honorebi.ui.input.RemoteDialog

internal val LocalHonoLinkState = staticCompositionLocalOf<LinkState> { LinkState.Idle }

internal fun honoLinkStageMessageRes(stage: LinkStage): Int = when (stage) {
    LinkStage.SIGNAL -> R.string.honolink_stage_signal
    LinkStage.HANDSHAKE -> R.string.honolink_stage_handshake
    LinkStage.ICE -> R.string.honolink_stage_ice
    LinkStage.CHANNEL -> R.string.honolink_stage_channel
}

internal fun honoLinkFailureMessageRes(linkState: LinkState, fallback: Int, jellyfin: Boolean = false): Int = when (linkState) {
    is LinkState.Failed -> when (linkState.reason) {
        "signal_unreachable", "disconnected" -> R.string.honolink_error_signal
        "offline" -> if (jellyfin) R.string.honolink_jellyfin_offline else R.string.honolink_offline
        "ice_failed" -> R.string.honolink_error_ice
        "api_failed" -> R.string.honolink_error_api
        "HONOLINK_DISABLED" -> R.string.honolink_disabled
        "HONOLINK_LAN_REQUIRED" -> R.string.honolink_lan_required
        "HONOLINK_CAPABILITY_REQUIRED" -> R.string.honolink_relogin
        "identity" -> R.string.honolink_identity
        else -> fallback
    }
    LinkState.Connected -> R.string.honolink_error_api
    else -> fallback
}

private const val HONOLINK_PIN_TTL_SECONDS = 300

@Composable
internal fun HonoLinkDialog(settings: SettingsViewModel, tv: Boolean, dismiss: () -> Unit, localSignIn: (() -> Unit)? = null) {
    val installed by HonoLinkPlugin.installed.collectAsStateWithLifecycle()
    if (!installed) {
        HonoLinkPluginInstallDialog(
            installer = settings.honoLinkInstaller,
            tv = tv,
            dismiss = dismiss,
        )
        return
    }
    val client = settings.honoLink ?: return
    val state by client.state.collectAsStateWithLifecycle()
    val login by settings.honomiSession.collectAsStateWithLifecycle()
    DisposableEffect(client) {
        onDispose { if (client.state.value != LinkState.Connected) client.disconnect() }
    }
    HonoLinkDialogContent(
        current = state, login = login, tv = tv, localSignIn = localSignIn, dismiss = dismiss,
        start = { pair, upgrade -> client.start(pair = pair, upgrade = upgrade) },
        disconnect = client::disconnect,
    )
}

@Composable
internal fun JellyfinHonoLinkDialog(settings: SettingsViewModel, tv: Boolean, dismiss: () -> Unit) {
    val installed by HonoLinkPlugin.installed.collectAsStateWithLifecycle()
    if (!installed) {
        HonoLinkPluginInstallDialog(
            installer = settings.honoLinkInstaller,
            tv = tv,
            dismiss = dismiss,
        )
        return
    }
    val client = settings.jellyfinHonoLink ?: return
    val state by client.state.collectAsStateWithLifecycle()
    val login by settings.jellyfinSettings.collectAsStateWithLifecycle()
    val paired = login.isConfigured && login.url.endsWith(".jellyfin.honolink.invalid:8096")
    DisposableEffect(client) {
        onDispose { if (client.state.value != LinkState.Connected) client.disconnect() }
    }
    HonoLinkDialogContent(
        current = state, login = null, tv = tv, localSignIn = null, dismiss = dismiss,
        start = { pair, _ -> client.start(pair) }, disconnect = client::disconnect,
        jellyfinPaired = paired,
    )
}

@Composable
internal fun HonoLinkPluginInstallDialog(
    installer: HonoLinkInstaller,
    tv: Boolean,
    dismiss: () -> Unit,
) {
    val state by installer.state.collectAsStateWithLifecycle()
    DisposableEffect(installer) {
        onDispose { installer.reset() }
    }
    HonoLinkPluginInstallContent(
        state = state,
        tv = tv,
        onInstall = installer::startInstall,
        onDismiss = dismiss,
    )
}

@Composable
internal fun HonoLinkPluginInstallContent(
    state: HonoLinkInstallState,
    tv: Boolean,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (tv) {
        HonoLinkPluginInstallTvDialog(
            state = state,
            onInstall = onInstall,
            onDismiss = onDismiss,
        )
    } else {
        HonoLinkPluginInstallMobileDialog(
            state = state,
            onInstall = onInstall,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun HonoLinkPluginInstallTvDialog(
    state: HonoLinkInstallState,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val primaryFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }
    val canStart = state is HonoLinkInstallState.Idle ||
        state is HonoLinkInstallState.Cancelled ||
        state is HonoLinkInstallState.Error
    val headerIcon = if (state is HonoLinkInstallState.Error) Icons.Default.ErrorOutline else Icons.Default.Download
    val headerTint = if (state is HonoLinkInstallState.Error) colors.danger else colors.accent
    val headerBadgeBg = if (state is HonoLinkInstallState.Error) colors.danger.copy(alpha = 0.16f) else colors.accentSoft
    val statusBadge = when (state) {
        is HonoLinkInstallState.Downloading -> state.version.takeIf { it.isNotBlank() }
        HonoLinkInstallState.Idle -> stringResource(R.string.honolink_plugin_badge_missing)
        else -> null
    }

    RemoteDialog(onDismissRequest = onDismiss) {
        LaunchedEffect(canStart) {
            if (canStart) primaryFocus.safeRequestFocusWithRetry("HonoLink_install_primary")
            else cancelFocus.safeRequestFocusWithRetry("HonoLink_install_cancel")
        }
        ThemedDialogSurface(width = 560.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(headerBadgeBg, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = headerIcon,
                            contentDescription = null,
                            tint = headerTint,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = "HonoLink",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                    )
                    if (statusBadge != null) {
                        Box(
                            modifier = Modifier
                                .background(colors.surface2, RoundedCornerShape(6.dp))
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = statusBadge,
                                style = MaterialTheme.typography.labelMedium.tnum,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }

                when (state) {
                    HonoLinkInstallState.Idle -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.honolink_plugin_install_description),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                            )
                            Text(
                                text = stringResource(R.string.honolink_disclaimer),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textMuted,
                            )
                        }
                    }
                    HonoLinkInstallState.Resolving,
                    HonoLinkInstallState.Preparing,
                    is HonoLinkInstallState.AwaitingConfirmation,
                    HonoLinkInstallState.Installing -> {
                        val message = stringResource(
                            if (state == HonoLinkInstallState.Resolving) R.string.honolink_plugin_resolving
                            else R.string.honolink_plugin_installing,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface2, RoundedCornerShape(12.dp))
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                color = colors.accent,
                                strokeWidth = 3.dp,
                            )
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                            )
                        }
                    }
                    is HonoLinkInstallState.Downloading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface2, RoundedCornerShape(12.dp))
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.honolink_plugin_downloading, state.version, state.progress),
                                style = MaterialTheme.typography.bodyMedium.tnum,
                                color = colors.textPrimary,
                            )
                            LinearProgressIndicator(
                                progress = { state.progress / 100f },
                                modifier = Modifier.fillMaxWidth(),
                                color = colors.accent,
                                trackColor = colors.borderSubtle,
                            )
                        }
                    }
                    HonoLinkInstallState.Cancelled -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface2, RoundedCornerShape(12.dp))
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.honolink_plugin_cancelled),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                            )
                        }
                    }
                    is HonoLinkInstallState.Error -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.danger.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .border(1.dp, colors.danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = colors.danger,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.danger,
                            )
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DialogActionButton(
                        DialogActionRole.Secondary,
                        onDismiss,
                        Modifier.weight(1f).focusRequester(cancelFocus),
                    ) { Text(stringResource(R.string.components_cancel)) }
                    if (canStart) {
                        val actionLabel = if (state == HonoLinkInstallState.Idle) {
                            R.string.honolink_plugin_install_action
                        } else {
                            R.string.setting_text_5213848aa02c
                        }
                        DialogActionButton(
                            DialogActionRole.Primary,
                            onInstall,
                            Modifier.weight(1f).focusRequester(primaryFocus),
                        ) { Text(stringResource(actionLabel)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun HonoLinkPluginInstallMobileDialog(
    state: HonoLinkInstallState,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val canStart = state is HonoLinkInstallState.Idle ||
        state is HonoLinkInstallState.Cancelled ||
        state is HonoLinkInstallState.Error
    val iconVector = if (state is HonoLinkInstallState.Error) Icons.Outlined.ErrorOutline else Icons.Outlined.Download
    val iconTint = if (state is HonoLinkInstallState.Error) {
        androidx.compose.material3.MaterialTheme.colorScheme.error
    } else {
        androidx.compose.material3.MaterialTheme.colorScheme.primary
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = iconVector,
                contentDescription = null,
                tint = iconTint,
            )
        },
        title = { androidx.compose.material3.Text("HonoLink", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (state) {
                    HonoLinkInstallState.Idle -> {
                        androidx.compose.material3.Text(
                            text = stringResource(R.string.honolink_plugin_install_description),
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        )
                        androidx.compose.material3.Text(
                            text = stringResource(R.string.honolink_disclaimer),
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    HonoLinkInstallState.Resolving,
                    HonoLinkInstallState.Preparing,
                    is HonoLinkInstallState.AwaitingConfirmation,
                    HonoLinkInstallState.Installing -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        androidx.compose.material3.Text(
                            text = stringResource(
                                if (state == HonoLinkInstallState.Resolving) R.string.honolink_plugin_resolving
                                else R.string.honolink_plugin_installing,
                            ),
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is HonoLinkInstallState.Downloading -> {
                        LinearProgressIndicator(
                            progress = { state.progress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        androidx.compose.material3.Text(
                            text = stringResource(R.string.honolink_plugin_downloading, state.version, state.progress),
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    HonoLinkInstallState.Cancelled -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            androidx.compose.material3.Text(
                                text = stringResource(R.string.honolink_plugin_cancelled),
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                    }
                    is HonoLinkInstallState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            androidx.compose.material3.Text(
                                text = state.message,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onErrorContainer,
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (canStart) {
                val actionLabel = if (state == HonoLinkInstallState.Idle) {
                    R.string.honolink_plugin_install_action
                } else {
                    R.string.setting_text_5213848aa02c
                }
                FilledTonalButton(onClick = onInstall) {
                    androidx.compose.material3.Text(stringResource(actionLabel))
                }
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                androidx.compose.material3.Text(stringResource(R.string.components_cancel))
            }
        },
    )
}

@Composable
internal fun HonoLinkDialogContent(
    current: LinkState,
    login: HonomiSession?,
    tv: Boolean,
    localSignIn: (() -> Unit)?,
    dismiss: () -> Unit,
    start: (pair: Boolean, upgrade: Boolean) -> Unit,
    disconnect: () -> Unit,
    jellyfinPaired: Boolean? = null,
) {
    val jellyfin = jellyfinPaired != null
    val paired = jellyfinPaired ?: (login?.honoLink != null)
    val localLogin = login?.origin?.let { !it.endsWith(".honolink.invalid:7000") } == true
    val description = when (current) {
        LinkState.Idle -> stringResource(when {
            jellyfin && paired -> R.string.honolink_jellyfin_resume
            jellyfin -> R.string.honolink_jellyfin_intro
            paired -> R.string.honolink_resume
            localLogin -> R.string.honolink_upgrade_description
            else -> R.string.honolink_description
        })
        LinkState.Enabled -> stringResource(R.string.honolink_upgraded)
        is LinkState.Connecting -> stringResource(honoLinkStageMessageRes(current.stage))
        is LinkState.Pin -> stringResource(if (jellyfin) R.string.honolink_jellyfin_pin else R.string.honolink_pin)
        is LinkState.Verify -> stringResource(R.string.honolink_check, current.server)
        LinkState.Connected -> stringResource(if (jellyfin) R.string.honolink_jellyfin_connected else R.string.honolink_connected)
        is LinkState.Failed -> stringResource(honoLinkFailureMessageRes(current, R.string.honolink_failed, jellyfin))
    }
    val code = when (current) {
        is LinkState.Pin -> current.value.chunked(4).joinToString(" ")
        is LinkState.Verify -> current.code.chunked(5).joinToString(" ")
        else -> null
    }
    val action = when (current) {
        LinkState.Idle -> when {
            paired -> R.string.honolink_connect
            localLogin -> R.string.honolink_upgrade
            else -> R.string.honolink_start
        }
        LinkState.Connected -> R.string.honolink_disconnect
        is LinkState.Failed -> R.string.setting_text_5213848aa02c
        else -> null
    }
    val cancel = stringResource(if (current == LinkState.Connected || current == LinkState.Enabled) R.string.setting_text_3da5c1855151 else R.string.components_cancel)
    val accept = {
        when (current) {
            LinkState.Connected -> { disconnect(); dismiss() }
            else -> if (localSignIn != null && current is LinkState.Failed && current.reason == "HONOLINK_CAPABILITY_REQUIRED") {
                localSignIn()
            } else {
                start(!paired, localLogin && !paired)
            }
        }
    }

    var remainingSeconds by remember(current) {
        mutableIntStateOf(if (current is LinkState.Pin) HONOLINK_PIN_TTL_SECONDS else 0)
    }
    LaunchedEffect(current) {
        if (current !is LinkState.Pin) return@LaunchedEffect
        val deadline = SystemClock.elapsedRealtime() + HONOLINK_PIN_TTL_SECONDS * 1000L
        while (remainingSeconds > 0) {
            delay(1000)
            remainingSeconds = ((deadline - SystemClock.elapsedRealtime() + 999) / 1000).toInt().coerceAtLeast(0)
        }
    }

    if (tv) {
        HonoLinkTvDialog(
            current = current,
            paired = paired,
            description = description,
            code = code,
            remainingSeconds = remainingSeconds,
            action = action,
            cancel = cancel,
            onAccept = accept,
            onIssueNewPin = { start(true, false) },
            onDismiss = dismiss,
        )
    } else {
        HonoLinkMobileDialog(
            current = current,
            paired = paired,
            localSignIn = localSignIn,
            description = description,
            code = code,
            remainingSeconds = remainingSeconds,
            action = action,
            cancel = cancel,
            onAccept = accept,
            onIssueNewPin = { start(true, false) },
            onDismiss = dismiss,
        )
    }
}

@Composable
private fun HonoLinkTvDialog(
    current: LinkState,
    paired: Boolean,
    description: String,
    code: String?,
    remainingSeconds: Int,
    action: Int?,
    cancel: String,
    onAccept: () -> Unit,
    onIssueNewPin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = KomorebiTheme.colors
    val cancelFocus = remember { FocusRequester() }
    val statusBadge = when (current) {
        LinkState.Connected -> stringResource(R.string.honolink_status_connected)
        LinkState.Enabled -> stringResource(R.string.honolink_status_paired)
        is LinkState.Pin -> stringResource(R.string.honolink_remaining, remainingSeconds / 60, remainingSeconds % 60)
        LinkState.Idle -> stringResource(if (paired) R.string.honolink_status_paired else R.string.honolink_status_ready)
        else -> null
    }
    val headerIcon = when (current) {
        LinkState.Connected, LinkState.Enabled -> Icons.Default.CheckCircle
        is LinkState.Verify -> Icons.Default.VerifiedUser
        is LinkState.Failed -> Icons.Default.ErrorOutline
        else -> Icons.Default.Link
    }
    val headerTint = when (current) {
        is LinkState.Failed -> colors.danger
        else -> colors.accent
    }
    val headerBadgeBg = when (current) {
        is LinkState.Failed -> colors.danger.copy(alpha = 0.16f)
        else -> colors.accentSoft
    }

    RemoteDialog(onDismissRequest = onDismiss) {
        LaunchedEffect(current) {
            cancelFocus.safeRequestFocusWithRetry("HonoLink_cancel")
        }
        ThemedDialogSurface(width = 560.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(headerBadgeBg, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = headerIcon,
                            contentDescription = null,
                            tint = headerTint,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = "HonoLink",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                    )
                    if (statusBadge != null) {
                        val pillBg = if (current == LinkState.Connected) colors.accentSoft else colors.surface2
                        val pillFg = if (current == LinkState.Connected) colors.accent else colors.textSecondary
                        Box(
                            modifier = Modifier
                                .background(pillBg, RoundedCornerShape(6.dp))
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = statusBadge,
                                style = MaterialTheme.typography.labelMedium.tnum,
                                fontWeight = FontWeight.SemiBold,
                                color = pillFg,
                            )
                        }
                    }
                }

                when (current) {
                    is LinkState.Connecting -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface2, RoundedCornerShape(12.dp))
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                                .padding(horizontal = 18.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                color = colors.accent,
                                strokeWidth = 3.dp,
                            )
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                            )
                        }
                    }
                    is LinkState.Failed -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.danger.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .border(1.dp, colors.danger.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = colors.danger,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.danger,
                            )
                        }
                    }
                    LinkState.Connected, LinkState.Enabled -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.surface2, RoundedCornerShape(12.dp))
                                .border(1.dp, colors.accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                            )
                        }
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary,
                            )
                            if (current == LinkState.Idle) {
                                Text(
                                    text = stringResource(R.string.honolink_disclaimer),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textMuted,
                                )
                            }
                        }
                    }
                }

                if (code != null) {
                    val codeLabel = stringResource(
                        if (current is LinkState.Verify) R.string.honolink_verify_label else R.string.honolink_pin_label,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surface2, RoundedCornerShape(12.dp))
                            .border(1.dp, colors.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = codeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textMuted,
                        )
                        Text(
                            text = code,
                            style = MaterialTheme.typography.displaySmall.tnum,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 5.sp,
                            color = colors.accent,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DialogActionButton(
                        DialogActionRole.Secondary,
                        onDismiss,
                        Modifier.weight(1f).focusRequester(cancelFocus),
                    ) { Text(cancel) }
                    if (current is LinkState.Failed && paired) {
                        DialogActionButton(DialogActionRole.Secondary, onIssueNewPin, Modifier.weight(1f)) {
                            Text(stringResource(R.string.honolink_start))
                        }
                    }
                    if (action != null) {
                        val role = if (current == LinkState.Connected) DialogActionRole.Destructive else DialogActionRole.Primary
                        DialogActionButton(role, onAccept, Modifier.weight(1f)) {
                            Text(stringResource(action))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HonoLinkMobileDialog(
    current: LinkState,
    paired: Boolean,
    localSignIn: (() -> Unit)?,
    description: String,
    code: String?,
    remainingSeconds: Int,
    action: Int?,
    cancel: String,
    onAccept: () -> Unit,
    onIssueNewPin: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val copiedMessage = stringResource(R.string.honolink_copied)
    val iconVector = when (current) {
        LinkState.Connected, LinkState.Enabled -> Icons.Outlined.CheckCircle
        is LinkState.Verify -> Icons.Outlined.VerifiedUser
        is LinkState.Failed -> Icons.Outlined.ErrorOutline
        else -> Icons.Outlined.Link
    }
    val iconTint = when (current) {
        is LinkState.Failed -> androidx.compose.material3.MaterialTheme.colorScheme.error
        else -> androidx.compose.material3.MaterialTheme.colorScheme.primary
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = iconVector,
                contentDescription = null,
                tint = iconTint,
            )
        },
        title = { androidx.compose.material3.Text("HonoLink", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (current) {
                    LinkState.Idle -> {
                        androidx.compose.material3.Text(
                            stringResource(R.string.honolink_summary),
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        )
                        if (!paired && localSignIn != null) {
                            OutlinedButton(onClick = localSignIn, modifier = Modifier.fillMaxWidth()) {
                                androidx.compose.material3.Text(stringResource(R.string.honolink_normal_pairing))
                            }
                        }
                        FilledTonalButton(onClick = onAccept, modifier = Modifier.fillMaxWidth()) {
                            androidx.compose.material3.Text(stringResource(
                                if (paired) R.string.honolink_connect else R.string.honolink_via,
                            ))
                        }
                    }
                    is LinkState.Connecting -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        androidx.compose.material3.Text(
                            text = description,
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is LinkState.Failed -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            androidx.compose.material3.Text(
                                text = description,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onErrorContainer,
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                        if (paired) {
                            OutlinedButton(
                                onClick = onIssueNewPin,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                androidx.compose.material3.Text(stringResource(R.string.honolink_start))
                            }
                        }
                    }
                    LinkState.Connected, LinkState.Enabled -> {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            androidx.compose.material3.Text(
                                text = description,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer,
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            )
                        }
                    }
                    is LinkState.Pin -> androidx.compose.material3.Text(
                        text = description,
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    is LinkState.Verify -> {
                        androidx.compose.material3.Text(
                            text = description,
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }

                if (code != null) {
                    val isVerify = current is LinkState.Verify
                    val containerColor = if (isVerify) {
                        androidx.compose.material3.MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                    val codeColor: Color = if (isVerify) {
                        androidx.compose.material3.MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        androidx.compose.material3.MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = containerColor,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.Text(
                                    text = stringResource(if (isVerify) R.string.honolink_verify_label else R.string.honolink_pin_label),
                                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (current is LinkState.Pin) {
                                    androidx.compose.material3.Text(
                                        text = stringResource(R.string.honolink_remaining, remainingSeconds / 60, remainingSeconds % 60),
                                        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            SelectionContainer {
                                androidx.compose.material3.Text(
                                    text = code,
                                    style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 3.sp,
                                    color = codeColor,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            if (current is LinkState.Pin) {
                                androidx.compose.material3.TextButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("HonoLink PIN", current.value))
                                        Toast.makeText(context, copiedMessage, Toast.LENGTH_SHORT).show()
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    androidx.compose.material3.Text(stringResource(R.string.honolink_copy_pin))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (action != null && current != LinkState.Idle) {
                if (current == LinkState.Connected) {
                    androidx.compose.material3.TextButton(
                        onClick = onAccept,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = androidx.compose.material3.MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        androidx.compose.material3.Text(stringResource(action))
                    }
                } else {
                    FilledTonalButton(onClick = onAccept) {
                        androidx.compose.material3.Text(stringResource(action))
                    }
                }
            }
        },
        dismissButton = {
            if (current != LinkState.Idle || paired) {
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    androidx.compose.material3.Text(cancel)
                }
            }
        },
    )
}
