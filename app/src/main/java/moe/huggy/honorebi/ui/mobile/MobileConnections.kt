package moe.huggy.honorebi.ui.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.ConnectionSourcePolicy
import com.beeregg2001.komorebi.data.model.DeviceAuthRequest
import com.beeregg2001.komorebi.data.profile.UserProfile
import com.beeregg2001.komorebi.setup.DiscoveredServer
import com.beeregg2001.komorebi.setup.discoverServers
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun MobileServerDiscovery(type: String, onSelect: (DiscoveredServer) -> Unit) {
    var scan by remember { mutableIntStateOf(0) }
    var results by remember(type, scan) { mutableStateOf<List<DiscoveredServer>?>(null) }
    var error by remember(type, scan) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LaunchedEffect(type, scan) {
        try {
            results = discoverServers(type)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            error = context.getString(R.string.setting_text_0013c3f404a7, e.message)
        }
    }
    if (results == null && error == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(stringResource(R.string.setting_text_58df6e89ae8c))
    } else {
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (results?.isEmpty() == true) Text(stringResource(R.string.setting_text_6dc0035c7f90))
        results.orEmpty().forEach { server ->
            ListItem(
                headlineContent = { Text(server.name) },
                supportingContent = { Text(if (server.port > 0) server.address + ":" + server.port else server.address) },
                modifier = Modifier.clickable { onSelect(server) },
            )
        }
        TextButton(onClick = { scan++ }) { Text(stringResource(R.string.setting_text_ce86cb5673ac)) }
    }
}

@Composable
internal fun MobileAccounts(settings: SettingsViewModel, profile: UserProfile, configure: () -> Unit) {
    val honomi by settings.honomiSession.collectAsStateWithLifecycle()
    val address by settings.konomiIp.collectAsStateWithLifecycle()
    val jellyfin by settings.jellyfinSettings.collectAsStateWithLifecycle()
    val hasHonomi = address.isNotBlank() && address != ConnectionSourcePolicy.KONOMI_PLACEHOLDER
    var pairing by remember { mutableStateOf(false) }
    var jellyfinOpen by remember { mutableStateOf(false) }
    var logout by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(stringResource(R.string.profile_service_honomitv)) },
        supportingContent = {
            Text(honomi?.userName ?: stringResource(if (hasHonomi) R.string.setting_text_927fa2b923b8 else R.string.appstrings_settings_value_unset))
        },
        modifier = Modifier.clickable(enabled = hasHonomi || profile.isOwner) {
            when {
                honomi != null -> logout = true
                hasHonomi -> pairing = true
                else -> configure()
            }
        },
    )
    ListItem(
        headlineContent = { Text(stringResource(R.string.profile_service_jellyfin)) },
        supportingContent = {
            Text(if (jellyfin.isConfigured) jellyfin.username + " · " + ConnectionSourcePolicy.jellyfinHostLabel(jellyfin.url)
                else stringResource(R.string.setting_text_f92e5c91ca76))
        },
        modifier = Modifier.clickable { jellyfinOpen = true },
    )
    if (pairing) HonomiPairing(settings) { pairing = false }
    if (jellyfinOpen) JellyfinSignIn(settings, profile.isOwner || !profile.jellyfinAccount.useSharedServer) { jellyfinOpen = false }
    if (logout) AlertDialog(
        onDismissRequest = { logout = false },
        title = { Text(stringResource(R.string.setting_text_e552b9aaf4c6)) },
        confirmButton = {
            TextButton(onClick = { settings.logoutHonomi(); logout = false }) { Text(stringResource(R.string.setting_text_33dedd9357ad)) }
        },
        dismissButton = { TextButton(onClick = { logout = false }) { Text(stringResource(R.string.components_cancel)) } },
    )
}

@Composable
private fun HonomiPairing(settings: SettingsViewModel, dismiss: () -> Unit) {
    var request by remember { mutableStateOf<DeviceAuthRequest?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(attempt) {
        error = null
        request = null
        val pairing = settings.createHonomiPairing().getOrElse {
            error = it.message ?: context.getString(R.string.setting_text_2b0acc0fe74d)
            return@LaunchedEffect
        }
        request = pairing
        openInAppBrowser(context, pairing.verificationUrl)
        val completed = withTimeoutOrNull(pairing.expiresIn * 1000L) {
            while (true) {
                delay(pairing.interval * 1000L)
                val session = settings.pollHonomiPairing(pairing).getOrElse {
                    error = it.message ?: context.getString(R.string.setting_text_9f58eb72cb23)
                    return@withTimeoutOrNull false
                }
                if (session != null) break
            }
            true
        }
        if (completed == true) dismiss()
        else if (completed == null) error = context.getString(R.string.setting_text_a1a46e8309f3)
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.setting_text_927fa2b923b8)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val pairing = request
                when {
                    error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    pairing == null -> LinearProgressIndicator()
                    else -> SelectionContainer {
                        Column {
                            Text(pairing.userCode.chunked(4).joinToString(" "), style = MaterialTheme.typography.headlineMedium)
                            Text(pairing.verificationUrl)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (error != null) TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.home_retry)) }
            else request?.let { pairing ->
                TextButton(onClick = { openInAppBrowser(context, pairing.verificationUrl) }) {
                    Text(stringResource(R.string.mobile_authorize))
                }
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.components_cancel)) } },
    )
}

private enum class SignInMethod { PASSWORD, QUICK_CONNECT }

@Composable
private fun JellyfinSignIn(settings: SettingsViewModel, canEditUrl: Boolean, dismiss: () -> Unit) {
    val saved by settings.jellyfinSettings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var url by remember { mutableStateOf(saved.url) }
    var user by remember { mutableStateOf(saved.username) }
    var password by remember { mutableStateOf("") }
    var method by remember { mutableStateOf<SignInMethod?>(null) }
    var code by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val normalized = ConnectionSourcePolicy.normalizeJellyfinUrl(url)
    LaunchedEffect(method) {
        val action = method ?: return@LaunchedEffect
        error = null
        code = null
        try {
            when (action) {
                SignInMethod.PASSWORD -> settings.connectJellyfin(normalized, user.trim(), password).getOrThrow()
                SignInMethod.QUICK_CONNECT -> {
                    val session = settings.startJellyfinQuickConnect(normalized)
                    code = session.code
                    val authenticated = withTimeoutOrNull(600_000L) {
                        do { delay(5000) } while (!settings.pollJellyfinQuickConnect(session))
                        true
                    }
                    if (authenticated == null) {
                        error = context.getString(R.string.setting_text_17ccb5de9ba6)
                        method = null
                        return@LaunchedEffect
                    }
                }
            }
            dismiss()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            error = failure.message ?: context.getString(R.string.settings_jellyfin_connect_error)
            method = null
        }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.setting_text_f92e5c91ca76)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (method != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    code?.let { SelectionContainer { Text(stringResource(R.string.setting_jellyfin_quick_code, it)) } }
                } else {
                    if (canEditUrl) MobileServerDiscovery("JELLYFIN") { url = it.address }
                    OutlinedTextField(
                        url, { url = it }, readOnly = !canEditUrl, singleLine = true,
                        label = { Text(stringResource(R.string.setting_text_9b5458c5d63d)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    if (!canEditUrl) Text(stringResource(R.string.profile_backend_shared_edit_owner_only))
                    Button(enabled = normalized.isNotBlank(), onClick = { method = SignInMethod.QUICK_CONNECT }) {
                        Text(stringResource(R.string.setting_text_3344ddaead10))
                    }
                    OutlinedTextField(user, { user = it }, singleLine = true,
                        label = { Text(stringResource(R.string.setting_text_7d25d9bcaa8b)) })
                    OutlinedTextField(password, { password = it }, singleLine = true,
                        label = { Text(stringResource(R.string.setting_text_a9694dc2e83b)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (saved.isConfigured) TextButton(onClick = { settings.disconnectJellyfin(); dismiss() }) {
                        Text(stringResource(R.string.setting_text_092575584aa9))
                    }
                }
            }
        },
        confirmButton = {
            if (method == null) TextButton(
                enabled = normalized.isNotBlank() && user.isNotBlank(),
                onClick = { method = SignInMethod.PASSWORD },
            ) { Text(stringResource(R.string.setting_text_af988131e745)) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.components_cancel)) } },
    )
}
