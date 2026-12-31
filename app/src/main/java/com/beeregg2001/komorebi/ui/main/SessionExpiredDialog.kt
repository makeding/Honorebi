package com.beeregg2001.komorebi.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.huggy.honorebi.ui.input.RemoteDialog
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.common.safeRequestFocusWithRetry
import com.beeregg2001.komorebi.data.JellyfinSettingsSnapshot
import com.beeregg2001.komorebi.data.model.DeviceAuthRequest
import com.beeregg2001.komorebi.ui.components.DialogActionButton
import com.beeregg2001.komorebi.ui.components.DialogActionRole
import com.beeregg2001.komorebi.ui.components.ThemedDialogSurface
import com.beeregg2001.komorebi.ui.setting.HonomiLoginDialog
import com.beeregg2001.komorebi.ui.setting.JellyfinConnectionDialog
import com.beeregg2001.komorebi.ui.theme.KomorebiTheme
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun SessionExpiredDialog(viewModel: SettingsViewModel) {
    val expired by viewModel.expiredSessions.collectAsStateWithLifecycle(initialValue = false to false)
    val jellyfin by viewModel.jellyfinSessionSettings.collectAsStateWithLifecycle(initialValue = JellyfinSettingsSnapshot())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val honomiLoading by viewModel.honomiLoginInProgress.collectAsStateWithLifecycle()
    var loginService by remember { mutableStateOf<String?>(null) }
    var pairing by remember { mutableStateOf<DeviceAuthRequest?>(null) }
    var loginError by remember { mutableStateOf<String?>(null) }
    val service = if (expired.first) "Jellyfin" else if (expired.second) "KonomiTV" else null

    LaunchedEffect(pairing, loginService) {
        val request = pairing ?: return@LaunchedEffect
        if (loginService != "KonomiTV") return@LaunchedEffect
        val deadline = System.currentTimeMillis() + request.expiresIn * 1000L
        while (System.currentTimeMillis() < deadline) {
            delay(request.interval * 1000L)
            val result = viewModel.pollHonomiPairing(request)
            if (result.isFailure) {
                loginError = result.exceptionOrNull()?.message ?: context.getString(R.string.setting_text_9f58eb72cb23)
                return@LaunchedEffect
            }
            if (result.getOrNull() != null) {
                loginService = null
                pairing = null
                return@LaunchedEffect
            }
        }
        loginError = context.getString(R.string.setting_text_a1a46e8309f3)
    }

    when (loginService) {
        "Jellyfin" -> JellyfinConnectionDialog(
            initialUrl = jellyfin.url,
            initialUsername = jellyfin.username,
            isConnected = false,
            onDismiss = { loginService = null; viewModel.dismissExpiredJellyfinSession() },
            onConnect = { url, username, password, token ->
                viewModel.connectJellyfin(url, username, password, token).map { Unit }
            },
            onDisconnect = { viewModel.disconnectJellyfin(); Unit },
            onQuickStart = { viewModel.startJellyfinQuickConnect(it) },
            onQuickPoll = { viewModel.pollJellyfinQuickConnect(it) },
        )
        "KonomiTV" -> HonomiLoginDialog(
            isLoading = honomiLoading,
            error = loginError,
            onDismiss = {
                loginService = null
                pairing = null
                loginError = null
                viewModel.dismissExpiredHonomiSession()
            },
            onStart = {
                loginError = null
                pairing = null
                scope.launch {
                    viewModel.createHonomiPairing()
                        .onSuccess { pairing = it }
                        .onFailure { loginError = it.message ?: context.getString(R.string.setting_text_2b0acc0fe74d) }
                }
            },
            pairing = pairing,
            verificationUrl = pairing?.verificationUrl,
        )
        else -> if (service != null) {
            val colors = KomorebiTheme.colors
            val focus = remember(service) { FocusRequester() }
            val dismiss = {
                if (service == "Jellyfin") viewModel.dismissExpiredJellyfinSession()
                else viewModel.dismissExpiredHonomiSession()
            }
            RemoteDialog(onDismissRequest = dismiss) {
                LaunchedEffect(service) {
                    withFrameNanos { }
                    focus.safeRequestFocusWithRetry("SessionExpired_Login")
                }
                ThemedDialogSurface(width = 520.dp) {
                    Text(
                        stringResource(R.string.session_expired_title, service),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(R.string.session_expired_message, service),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                    )
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        DialogActionButton(DialogActionRole.Secondary, dismiss, Modifier.weight(1f)) {
                            Text(stringResource(R.string.session_expired_later))
                        }
                        DialogActionButton(DialogActionRole.Primary, { loginService = service }, Modifier.weight(1f).focusRequester(focus)) {
                            Text(stringResource(R.string.session_expired_sign_in))
                        }
                    }
                }
            }
        }
    }
}
